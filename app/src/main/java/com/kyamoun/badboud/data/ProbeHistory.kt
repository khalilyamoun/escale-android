package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.BuildConfig
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

@Serializable data class ProbeSeries(
    val url: String, val samples: List<Probe>, val changedAt: Long, val level: QualityLevel? = null,
    val configuredPin: ProbeCertificate? = null,
)

class ProbeHistory(private val context: Context, private val configStore: ConfigStore, private val stateStore: StateStore) {
    private val series = MapSerializer(String.serializer(), ProbeSeries.serializer())
    private val legacy = HistoryFile(File(context.noBackupFilesDir, "probes.json"), series)
    private val disk = HistoryFile(File(context.noBackupFilesDir, "setup-probes.json"), MapSerializer(String.serializer(), series))
    private var loaded = false
    private val samples = MutableStateFlow(emptyMap<String, Map<String, ProbeSeries>>())
    private var savedSamples = emptyMap<String, Map<String, ProbeSeries>>()
    val history = samples.asStateFlow()
    private val prober = ServiceProber(context)
    private val parallel = Semaphore(4)
    private val batchLock = Mutex()
    private val guard = Mutex()
    private val slots = Array(64) { Mutex() }

    suspend fun refresh(setupId: String, ids: Set<String>? = null) = withContext(Dispatchers.IO) {
        val config = configStore.config.value
        if (config.activeSetupId != setupId || !config.connectionQuality.enabled) return@withContext
        val initial = guard.withLock {
            if (!loaded) {
                savedSamples = if (disk.exists() || !legacy.exists()) disk.read(emptyMap()) else {
                    val migrated = mapOf(HOME_SETUP_ID to legacy.read(emptyMap()))
                    try {
                        disk.write(migrated)
                        legacy.delete()
                    } catch (_: java.io.IOException) { /* Retry migration on the next start. */ }
                    migrated
                }
                samples.value = savedSamples
                loaded = true
            }
            samples.value[setupId].orEmpty()
        }
        val entries = config.services.filter { it.probeEnabled && it.url.isNotBlank() && (ids == null || it.id in ids) }
        val debugEvents = if (BuildConfig.DEBUG) ArrayDeque<AutomationEvent>() else null
        try {
            coroutineScope {
                for (service in entries) launch {
                    // A new Home waits for the previous attempt. If it was cancelled on stop,
                    // probe immediately; only an actual result can satisfy a duplicate refresh.
                    val slot = slots[(service.id.hashCode() and Int.MAX_VALUE) % slots.size]
                    slot.withLock {
                        val prior = samples.value[setupId]?.get(service.id)
                        if (prior !== initial[service.id] && prior?.url == service.url &&
                            prior.configuredPin == service.probeCertificate) return@withLock
                        val probe = parallel.withPermit {
                            if (configStore.config.value.activeSetupId != setupId) return@withPermit null
                            prober.probe(service.url,service.probeCertificate)
                        } ?: return@withLock
                        guard.withLock publish@{
                            val latest = configStore.config.value
                            if (latest.activeSetupId != setupId || !latest.connectionQuality.enabled || latest.services.none {
                                    it.id == service.id && it.url == service.url && it.probeEnabled &&
                                        it.probeCertificate == service.probeCertificate
                                }) return@publish
                            val old = samples.value[setupId]?.get(service.id)?.takeIf { it.url == service.url && it.configuredPin == service.probeCertificate }
                            val updated = (old?.samples.orEmpty() + probe).takeLast(50)
                            val level = qualitySummary(updated,latest.connectionQuality).level
                            val previous = old?.level ?: old?.let { qualitySummary(it.samples,latest.connectionQuality).level }
                            val changed = if (old != null && previous == level) old.changedAt else probe.time
                            val entry = ProbeSeries(service.url,updated,changed,level,service.probeCertificate)
                            samples.value += setupId to (samples.value[setupId].orEmpty() + (service.id to entry))
                            if (debugEvents != null && probe.error != null) {
                                if (debugEvents.size == 50) debugEvents.removeFirst()
                                debugEvents.addLast(AutomationEvent(probe.time,context.getString(R.string.q_service_probe),
                                    probeOrigin(service.url).orEmpty(),probe.error.name, setupName = config.activeSetup.name))
                            }
                        }
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                batchLock.withLock {
                    val snapshot = guard.withLock {
                        val setups = configStore.config.value.setups
                        samples.value = samples.value.filterKeys { id -> setups.any { it.id == id } }.toMutableMap().apply {
                            val live = setups.find { it.id == setupId }?.services?.associateBy { it.id }
                            if (live != null && setupId in this) this[setupId] = getValue(setupId).filter { (id, series) ->
                                live[id]?.let { it.url == series.url && it.probeCertificate == series.configuredPin } == true
                            }
                        }
                        samples.value
                    }
                    if (snapshot != savedSamples) {
                        try {
                            disk.write(snapshot)
                            savedSamples = snapshot
                        } catch (_: java.io.IOException) { /* Retry the in-memory changes on the next refresh. */ }
                    }
                    if (!debugEvents.isNullOrEmpty()) {
                        // One debug log write per batch, away from the probe worker slots.
                        try {
                            stateStore.update { state -> state.copy(logs =
                                (debugEvents + state.logs).sortedByDescending { it.time }.take(50)) }
                        } catch (_: IllegalStateException) { /* Storage unavailable. */ }
                    }
                }
            }
        }
    }
}
