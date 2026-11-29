package com.kyamoun.badboud.data

import android.content.Context
import android.os.SystemClock
import com.kyamoun.badboud.domain.*
import java.net.*
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlinx.coroutines.withTimeoutOrNull

internal class ServiceProber(private val context: Context) {
    private val workers = HttpWorkers(4)
    suspend fun probe(address: String): Probe {
        val route = currentRoute(context)
        val start = SystemClock.elapsedRealtime()
        val observed = AtomicReference<Probe?>()
        return withTimeoutOrNull(5_000) {
            workers.run { active ->
                try { fetch(address, route, start, active, observed) }
                catch (failure: Exception) {
                    observed.get() ?: Probe(System.currentTimeMillis(), route, error = when(failure) {
                        is UnknownHostException -> ProbeError.Dns
                        is SSLException -> ProbeError.Tls
                        is SocketTimeoutException -> ProbeError.Timeout
                        is NoRouteToHostException -> ProbeError.Route
                        is ConnectException -> ProbeError.Refused
                        else -> ProbeError.Io
                    })
                }
            }
        } ?: observed.get() ?: Probe(System.currentTimeMillis(), route, error = ProbeError.Timeout)
    }

    private fun fetch(address: String, route: LinkRoute, start: Long,
                      active: AtomicReference<HttpURLConnection?>, observed: AtomicReference<Probe?>): Probe {
        var url = URL(address)
        var method = "HEAD"
        var redirects = 0
        fun remaining(): Int {
            val left = 5_000 - (SystemClock.elapsedRealtime() - start)
            if (left <= 0 || Thread.currentThread().isInterrupted) throw SocketTimeoutException()
            return left.toInt()
        }
        while (true) {
            remaining()
            val connection = url.openConnection() as HttpURLConnection
            active.set(connection)
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = remaining()
                connection.readTimeout = remaining()
                connection.requestMethod = method
                if (method == "GET") connection.setRequestProperty("Range", "bytes=0-0")
                val code = connection.responseCode
                if (code < 100) throw java.io.IOException("Invalid HTTP response")
                val latency = SystemClock.elapsedRealtime() - start
                // A later redirect, DNS metadata lookup or fallback may outlast the deadline.
                val response = Probe(System.currentTimeMillis(),route,latency,code)
                observed.set(response)
                val expiry = (connection as? HttpsURLConnection)?.let {
                    (it.serverCertificates.firstOrNull() as? X509Certificate)?.notAfter?.time
                }
                // Android's HTTP stack does not expose the connected peer address. Report a DNS answer.
                val ip = runCatching { InetAddress.getByName(url.host).hostAddress }.getOrNull()
                val sample = response.copy(ip = ip, certificateExpires = expiry)
                observed.set(sample)
                if (method == "HEAD" && code in listOf(405, 501)) {
                    method = "GET"
                    continue
                }
                val location = connection.getHeaderField("Location")
                if (code in listOf(301,302,303,307,308) && redirects < 3 && location != null) {
                    val next = URL(url, location)
                    if (next.protocol in listOf("http","https")) {
                        url = next
                        redirects++
                        continue
                    }
                }
                return sample
            } catch (failure: java.io.IOException) {
                // Some HTTP servers close a HEAD request without returning status or headers.
                if (method != "HEAD" || failure is UnknownHostException || failure is SSLException ||
                    failure is ConnectException || failure is NoRouteToHostException || failure is SocketTimeoutException)
                    throw failure
                method = "GET"
            } finally {
                active.compareAndSet(connection, null)
                connection.disconnect()
            }
        }
    }
}
