package com.kyamoun.escale.data

import android.content.Context
import com.kyamoun.escale.BuildConfig
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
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
    val url: String, val samples: List<Probe>, val changedAt: Long, val status: ServiceStatus? = null,
    val configuredPin: ProbeCertificate? = null,
)

class ProbeHistory(private val context: Context, private val configStore: ConfigStore, private val stateStore: StateStore,
                   private val vpnUp: (setupId: String) -> Boolean) {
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

    /** One short request outside the history, to see whether a service answers without the VPN. */
    internal suspend fun directCheck(service: Service): Probe = withContext(Dispatchers.IO) {
        prober.probe(service.url, service.probeCertificate, DirectOpen.BUDGET_MS)
    }

    /** Widgets can display the last measurement without starting a probe or selecting a setup. */
    internal suspend fun loadCached() = withContext(Dispatchers.IO) {
        guard.withLock {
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
        }
    }

    suspend fun refresh(setupId: String, ids: Set<String>? = null, requireActive: Boolean = true) = withContext(Dispatchers.IO) {
        fun target(): Setup? {
            val config = configStore.config.value
            if (configStore.recoveryRequired.value || (requireActive && config.activeSetupId != setupId)) return null
            return config.setups.find { it.id == setupId && it.connectionQuality.enabled }
        }
        val setup = target() ?: return@withContext
        loadCached()
        val initial = samples.value[setupId].orEmpty()
        // A service that needs the VPN is not probed while it is off. Its mark says so instead of failing.
        val entries = setup.services.filter { it.probeEnabled && it.url.isNotBlank() && (ids == null || it.id in ids) &&
            !setup.waitsForVpn(it, vpnUp(setup.id)) }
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
                            if (target() == null) return@withPermit null
                            prober.probe(service.url,service.probeCertificate)
                        } ?: return@withLock
                        guard.withLock publish@{
                            val latest = target() ?: return@publish
                            if (latest.services.none {
                                    it.id == service.id && it.url == service.url && it.probeEnabled &&
                                        it.probeCertificate == service.probeCertificate
                                }) return@publish
                            val old = samples.value[setupId]?.get(service.id)?.takeIf { it.url == service.url && it.configuredPin == service.probeCertificate }
                            val updated = (old?.samples.orEmpty() + probe).takeLast(50)
                            val status = probeStatus(updated, latest.connectionQuality, probe.time).status
                            val previous = old?.status ?: old?.let { probeStatus(it.samples, latest.connectionQuality, probe.time).status }
                            val changed = if (old != null && previous == status) old.changedAt else probe.time
                            val entry = ProbeSeries(service.url,updated,changed,status,service.probeCertificate)
                            samples.value += setupId to (samples.value[setupId].orEmpty() + (service.id to entry))
                            if (debugEvents != null && probe.error != null) {
                                if (debugEvents.size == 50) debugEvents.removeFirst()
                                debugEvents.addLast(AutomationEvent(probe.time,context.getString(R.string.q_service_probe),
                                    probeOrigin(service.url).orEmpty(),probe.error.name, setupName = latest.name))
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
