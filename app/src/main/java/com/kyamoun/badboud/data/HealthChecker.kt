package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.HealthCheck
import com.kyamoun.badboud.domain.HealthResult
import com.kyamoun.badboud.domain.HealthStatus
import com.kyamoun.badboud.domain.WebUrl
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HealthChecker {
    private val workers = HttpWorkers(10)
    private val mutex = Mutex()
    private val latestRequest = AtomicLong()
    private var previousSetup: String? = null
    private var previousChecks = emptyMap<String, HealthCheck>()
    private val _results = MutableStateFlow<Map<String, Map<String, HealthResult>>>(emptyMap())
    val results: StateFlow<Map<String, Map<String, HealthResult>>> = _results.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    suspend fun refresh(setupId: String, checks: List<HealthCheck>) {
        val request = latestRequest.incrementAndGet()
        mutex.withLock {
            // Pull-to-refresh, lifecycle and VPN changes can arrive during the same slow request.
            if (request != latestRequest.get()) return
            val definitions = checks.take(10).associateBy { it.id }
            val current = _results.value[setupId].orEmpty().filterKeys {
                previousSetup == setupId && definitions[it] == previousChecks[it] && it in definitions
            }
            previousSetup = setupId
            _results.value = mapOf(setupId to current)
            previousChecks = definitions
            _refreshing.value = true
            try {
                val checked = coroutineScope {
                    definitions.values.map { check -> async { runCheck(check, current[check.id]) } }.awaitAll()
                }
                _results.value = mapOf(setupId to checked.associateBy { it.checkId })
            } finally {
                _refreshing.value = false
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
