package com.kyamoun.badboud.data

import java.net.HttpURLConnection
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine

/** Android DNS may finish after interruption. Keep a hard bound on actual network workers. */
internal class HttpWorkers(limit: Int) {
    private val pool = Executors.newFixedThreadPool(limit) as ThreadPoolExecutor

    suspend fun <T> run(block: (AtomicReference<HttpURLConnection?>) -> T): T =
        suspendCancellableCoroutine { waiting ->
            val active = AtomicReference<HttpURLConnection?>()
            val job = pool.submit {
                if (waiting.isActive) waiting.resumeWith(runCatching { block(active) })
            }
            waiting.invokeOnCancellation {
                job.cancel(true)
                (job as? Runnable)?.let(pool::remove)
                active.getAndSet(null)?.let { connection ->
                    Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() }
                }
            }
        }
}
