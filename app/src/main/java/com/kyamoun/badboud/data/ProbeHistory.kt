package com.kyamoun.badboud.data

import android.content.Context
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

@Serializable data class ProbeSeries(val url: String, val samples: List<Probe>, val changedAt: Long, val level: QualityLevel? = null)

class ProbeHistory(context: Context, private val configStore: ConfigStore) {
    private val disk = HistoryFile(File(context.noBackupFilesDir, "probes.json"), MapSerializer(String.serializer(), ProbeSeries.serializer()))
    private var loaded = false
    private val samples = MutableStateFlow(emptyMap<String,ProbeSeries>())
    val history = samples.asStateFlow()
    private val prober = ServiceProber(context)
    private val parallel = Semaphore(4)
    private val batchLock = Mutex()
    private val guard = Mutex()
    private val pending = mutableSetOf<String>()

    suspend fun refresh(ids: Set<String>? = null) = withContext(Dispatchers.IO) {
        val config = configStore.config.value
        if (!config.connectionQuality.enabled) return@withContext
        guard.withLock {
            if (!loaded) {
                samples.value = disk.read(emptyMap())
                loaded = true
            }
        }
        val entries = config.services.filter { it.probeEnabled && (ids == null || it.id in ids) }
        try {
            coroutineScope {
                entries.forEach { service -> launch {
                    if (!guard.withLock { pending.add(service.id) }) return@launch
                    try {
                        val probe = parallel.withPermit { prober.probe(service.url) }
                        guard.withLock {
                            val latest = configStore.config.value
                            if (latest.connectionQuality.enabled && latest.services.any { it.id == service.id && it.url == service.url && it.probeEnabled }) {
                                val old = samples.value[service.id]?.takeIf { it.url == service.url }
                                val updated = (old?.samples.orEmpty() + probe).takeLast(50)
                                val level = qualitySummary(updated,latest.connectionQuality).level
                                val previous = old?.level ?: old?.let { qualitySummary(it.samples,latest.connectionQuality).level }
                                val changed = if (old != null && previous == level) old.changedAt else probe.time
                                samples.value += service.id to ProbeSeries(service.url, updated, changed, level)
                            }
                        }
                    } finally { withContext(NonCancellable) { guard.withLock { pending.remove(service.id) } } }
                } }
            }
        } finally {
            withContext(NonCancellable) {
                batchLock.withLock {
                    if (entries.isEmpty() && samples.value.isEmpty()) return@withLock
                    val snapshot = guard.withLock {
                        val live = configStore.config.value.services.associate { it.id to it.url }
                        samples.value = samples.value.filter { live[it.key] == it.value.url }
                        samples.value
                    }
                    try { disk.write(snapshot) } catch (_: java.io.IOException) { /* Memory samples remain available. */ }
                }
            }
        }
    }
}
