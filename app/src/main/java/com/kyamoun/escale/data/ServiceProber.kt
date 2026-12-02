package com.kyamoun.escale.data

import android.content.Context
import android.os.SystemClock
import com.kyamoun.escale.domain.*
import java.net.*
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlinx.coroutines.withTimeoutOrNull

internal const val PROBE_BUDGET_MS = 5_000L

internal class ServiceProber(private val context: Context) {
    private val workers = HttpWorkers(4)

    suspend fun probe(address: String, pin: ProbeCertificate?, budgetMs: Long = PROBE_BUDGET_MS): Probe {
        val route = try { currentRoute(context) } catch (_: SecurityException) { LinkRoute(false, LinkNetwork.Other) }
        val request = ProbeRequest(route, SystemClock::elapsedRealtime, budgetMs = budgetMs)
        return withTimeoutOrNull(budgetMs) {
            workers.run { active -> request.run(address, pin, active) }
        } ?: request.timeout()
    }
}

internal class ProbeRequest(
    private val route: LinkRoute,
    private val elapsedMillis: () -> Long,
    private val budgetMs: Long = PROBE_BUDGET_MS,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val start = elapsedMillis()
    private val observed = AtomicReference<Probe?>()

    fun timeout(): Probe = observed.get() ?: Probe(System.currentTimeMillis(), route, error = ProbeError.Timeout)

    fun run(address: String, pin: ProbeCertificate?, active: AtomicReference<HttpURLConnection?>): Probe = try {
        fetch(address, active, pin)
    } catch (failure: Exception) {
        observed.get() ?: Probe(System.currentTimeMillis(), route, error = when (failure) {
            is UnknownHostException -> ProbeError.Dns
            is SSLException -> tlsFailure(failure, null, null)
            is SocketTimeoutException -> ProbeError.Timeout
            is NoRouteToHostException -> ProbeError.Route
            is ConnectException -> ProbeError.Refused
            else -> ProbeError.Io
        })
    }

    private fun remaining(): Int {
        val left = budgetMs - (elapsedMillis() - start)
        if (left <= 0 || Thread.currentThread().isInterrupted) throw SocketTimeoutException()
        return left.toInt()
    }

    private fun fetch(address: String, active: AtomicReference<HttpURLConnection?>, pin: ProbeCertificate?): Probe {
        var url = URL(address)
        var method = "HEAD"
        var redirects = 0
        while (true) {
            remaining()
            val connection = open(url)
            val secure = connection as? HttpsURLConnection
            val expected = pin?.takeIf { secure != null && it.appliesTo(address,url.toString()) }
            val trust = expected?.let { ProbeLeafTrust(address,url.toString(),it) }
            active.set(connection)
            try {
                if (trust != null && secure != null) secure.sslSocketFactory = trust.socketFactory()
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = remaining()
                connection.readTimeout = remaining()
                connection.requestMethod = method
                if (method == "GET") connection.setRequestProperty("Range", "bytes=0-0")
                val code = connection.responseCode
                if (code < 100) throw java.io.IOException("Invalid HTTP response")
                if (code in listOf(301,302,303,307,308) && redirects < 3) {
                    val next = connection.getHeaderField("Location")?.let { location ->
                        resolveOnOrigin(url.toString(), location)?.let(::URL)
                    }
                    if (next != null) {
                        // Even a saved HEAD fallback belongs to the previous endpoint.
                        observed.set(null)
                        url = next
                        redirects++
                        continue
                    }
                }
                val latency = elapsedMillis() - start
                val response = Probe(System.currentTimeMillis(),route,latency,code)
                observed.set(response)
                val leaf = secure?.serverCertificates?.firstOrNull() as? X509Certificate
                val candidate = leaf?.let { ProbeCertificate.presented(address,url.toString(),it.encoded) }
                // Android's HTTP stack does not expose the connected peer address. Report a DNS answer.
                val ip = runCatching { InetAddress.getByName(url.host).hostAddress }.getOrNull()
                val sample = response.copy(ip = ip, certificateExpires = leaf?.notAfter?.time, certificateCandidate = candidate)
                observed.set(sample)
                if (method == "HEAD" && code in listOf(405, 501)) {
                    method = "GET"
                    continue
                }
                return sample
            } catch (failure: SSLException) {
                val peer = trust?.peer
                val reason = tlsFailure(failure, expected, peer)
                val failed = Probe(System.currentTimeMillis(),route,error = reason,
                    certificateCandidate = peer?.pin, certificateExpires = peer?.expires)
                // A preceding redirect or HEAD response must not hide a TLS authentication failure.
                observed.set(failed)
                if (reason != ProbeError.CertificateUntrusted || expected != null || secure == null) return failed
                secure.disconnect()
                val inspected = inspectRejectedLeaf(address,url,active)
                return failed.copy(certificateCandidate = inspected?.pin, certificateExpires = inspected?.expires)
                    .also(observed::set)
            } catch (failure: java.io.IOException) {
                // Some HTTP servers close a HEAD request without returning status or headers.
                if (method != "HEAD" || failure is UnknownHostException || failure is ConnectException ||
                    failure is NoRouteToHostException || failure is SocketTimeoutException)
                    throw failure
                method = "GET"
            } finally {
                active.compareAndSet(connection, null)
                connection.disconnect()
            }
        }
    }

    private fun inspectRejectedLeaf(address: String, url: URL,
                                    active: AtomicReference<HttpURLConnection?>): ProbePeer? {
        val trust = ProbeLeafTrust(address,url.toString(),expected = null)
        val inspect = open(url) as HttpsURLConnection
        active.set(inspect)
        try {
            inspect.instanceFollowRedirects = false
            inspect.useCaches = false
            inspect.sslSocketFactory = trust.socketFactory()
            inspect.connectTimeout = remaining()
            inspect.readTimeout = remaining()
            // Drive the handshake even on URL handlers that defer it until a response is requested.
            inspect.requestMethod = "HEAD"
            inspect.responseCode
        } catch (_: java.io.IOException) {
            // The trust manager rejects this handshake after recording the offered leaf.
        } finally {
            active.compareAndSet(inspect,null)
            inspect.disconnect()
        }
        return trust.peer
    }
}
