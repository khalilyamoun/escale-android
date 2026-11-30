package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.domain.HealthCheck
import com.kyamoun.badboud.domain.HealthResult
import com.kyamoun.badboud.domain.HealthStatus
import com.kyamoun.badboud.domain.Setup
import com.kyamoun.badboud.domain.WebUrl
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Serializable
private data class CheckedEndpoint(val definition: HealthCheck, val result: HealthResult)

class HealthChecker(context: Context, private val configs: ConfigStore) {
    private val workers = HttpWorkers(10)
    private val mutex = Mutex()
    private val requests = mutableSetOf<String>()
    private val batches = Array(16) { Mutex() }
    private val disk = HistoryFile(File(context.noBackupFilesDir, "last-health-checks.json"),
        MapSerializer(String.serializer(), MapSerializer(String.serializer(), CheckedEndpoint.serializer())))
    @Volatile private var snapshots = disk.read(emptyMap())
    private val _results = MutableStateFlow(currentResults())
    val results = _results.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** An edited URL or acceptance rule must never inherit an old result for the same ID. */
    internal fun resultsFor(setup: Setup): Map<String, HealthResult> {
        val records = snapshots[setup.id].orEmpty()
        return setup.checks.mapNotNull { check ->
            records[check.id]?.takeIf { it.definition == check }?.let { check.id to it.result }
        }.toMap()
    }

    private fun currentResults() = configs.config.value.setups.associate { it.id to resultsFor(it) }

    suspend fun refresh(setupId: String, checks: List<HealthCheck>) = withContext(Dispatchers.IO) {
        val initial = snapshots[setupId]
        batches[(setupId.hashCode() and Int.MAX_VALUE) % batches.size].withLock {
            val setup = configs.config.value.setups.find { it.id == setupId } ?: return@withLock
            if (configs.recoveryRequired.value || setup.checks != checks) return@withLock
            val last = snapshots[setupId]
            if (last !== initial && checks.all { last?.get(it.id)?.definition == it }) return@withLock
            runBatch(setup)
        }
    }

    private suspend fun runBatch(setup: Setup) {
        val setupId = setup.id
        val previous = mutex.withLock {
            requests.add(setupId)
            _results.value = currentResults()
            _refreshing.value = configs.config.value.activeSetupId in requests
            resultsFor(setup)
        }
        try {
            val checked = coroutineScope {
                setup.checks.take(10).map { check -> async { CheckedEndpoint(check, runCheck(check, previous[check.id])) } }.awaitAll()
            }
            mutex.withLock {
                if (configs.recoveryRequired.value) return@withLock
                val setups = configs.config.value.setups
                val current = setups.find { it.id == setupId } ?: return@withLock
                val records = checked.filter { it.definition in current.checks }.associateBy { it.definition.id }
                val next = snapshots.filterKeys { id -> setups.any { it.id == id } } + (setupId to records)
                if (next != snapshots) {
                    snapshots = next
                    try { disk.write(next) } catch (_: java.io.IOException) { /* Keep the latest measurements in memory. */ }
                }
                _results.value = currentResults()
            }
        } finally {
            // Cancellation of a Home refresh (or a stopped widget job) must release its busy indicator.
            withContext(kotlinx.coroutines.NonCancellable) {
                mutex.withLock {
                    requests.remove(setupId)
                    _refreshing.value = configs.config.value.activeSetupId in requests
                }
            }
        }
    }

    private suspend fun runCheck(check: HealthCheck, previous: HealthResult?) = workers.run { active ->
        val started = android.os.SystemClock.elapsedRealtime()
        var connection: HttpURLConnection? = null
        var status: Int? = null
        var error: String? = null
        val up = try {
            val uri = URI(check.url)
            require(WebUrl.isValid(check.url)) { "HTTP or HTTPS URL required" }
            val opened = (uri.toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = check.timeoutMs.coerceIn(250, 60_000)
                readTimeout = check.timeoutMs.coerceIn(250, 60_000)
                instanceFollowRedirects = false
                requestMethod = "GET"
                useCaches = false
            }
            connection = opened
            active.set(opened)
            if (Thread.currentThread().isInterrupted) throw CancellationException()
            val responseCode = opened.responseCode
            status = responseCode
            HealthStatus.accepts(responseCode, check.acceptStatus)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: failure.javaClass.simpleName
            false
        } finally {
            active.set(null)
            connection?.disconnect()
        }
        val now = System.currentTimeMillis()
        HealthResult(
            checkId = check.id, up = up,
            latencyMs = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(0),
            checkedAt = now,
            lastChangedAt = if (previous != null && previous.up == up) previous.lastChangedAt else now,
            statusCode = status, error = error
        )
    }
}
