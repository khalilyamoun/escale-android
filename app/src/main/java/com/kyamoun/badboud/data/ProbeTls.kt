package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.ProbeCertificate
import com.kyamoun.badboud.domain.ProbeError
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

internal data class ProbePeer(val pin: ProbeCertificate, val expires: Long)

/** Installed only on an individual HTTPS probe. HttpsURLConnection still checks the hostname. */
internal class ProbeLeafTrust(
    private val serviceUrl: String,
    private val requestUrl: String,
    private val expected: ProbeCertificate?,
) : X509TrustManager {
    @Volatile var peer: ProbePeer? = null
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        val leaf = chain.firstOrNull() ?: throw CertificateException("Empty certificate chain")
        val presented = ProbeCertificate.presented(serviceUrl, requestUrl, leaf.encoded)
        peer = ProbePeer(presented, leaf.notAfter.time)
        // A capture-only handshake always fails before any HTTP request can be sent.
        if (expected == null || !expected.appliesTo(serviceUrl, requestUrl) || expected != presented)
            throw CertificateException("Unapproved probe certificate")
        leaf.checkValidity()
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
        throw CertificateException("Client certificates are unsupported")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    fun socketFactory(): SSLSocketFactory = SSLContext.getInstance("TLS").also {
        it.init(null, arrayOf(this), null)
    }.socketFactory
}

internal fun tlsFailure(failure: SSLException, expected: ProbeCertificate?, peer: ProbePeer?): ProbeError {
    if (expected != null && peer != null && expected != peer.pin) return ProbeError.CertificateChanged
    if (failure is SSLPeerUnverifiedException) return ProbeError.HostnameMismatch
    val causes = generateSequence<Throwable>(failure) { it.cause }.take(12).toList()
    if (causes.any { it is CertificateExpiredException || it is CertificateNotYetValidException })
        return ProbeError.CertificateValidity
    if (causes.any { it is CertificateException || it is CertPathValidatorException ||
            it.message.orEmpty().contains("CERTIFICATE_VERIFY_FAILED", ignoreCase = true) })
        return ProbeError.CertificateUntrusted
    return ProbeError.Tls
}
