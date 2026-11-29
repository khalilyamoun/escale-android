package com.kyamoun.badboud.domain

import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.Serializable

/** An exact leaf certificate for one HTTPS authority, owned by one service. */
@Serializable
data class ProbeCertificate(val origin: String, val sha256: String, val serviceOrigin: String = origin) {
    fun matches(serviceUrl: String): Boolean = probeOrigin(serviceUrl) == serviceOrigin &&
        origin.startsWith("https://") && probeOrigin(origin) == origin && fingerprintPattern.matches(sha256)

    fun appliesTo(serviceUrl: String, requestUrl: String): Boolean =
        matches(serviceUrl) && probeOrigin(requestUrl) == origin

    companion object {
        private val fingerprintPattern = Regex("[0-9A-F]{64}")
        fun presented(serviceUrl: String, requestUrl: String, certificateDer: ByteArray): ProbeCertificate {
            val digest = MessageDigest.getInstance("SHA-256").digest(certificateDer)
            val digits = "0123456789ABCDEF"
            val fingerprint = buildString(64) {
                for (byte in digest) {
                    val value = byte.toInt() and 255
                    append(digits[value ushr 4])
                    append(digits[value and 15])
                }
            }
            return ProbeCertificate(requireNotNull(probeOrigin(requestUrl)), fingerprint,
                requireNotNull(probeOrigin(serviceUrl)))
        }
    }
}

/** Credentials, query, fragment and path are never included in a pin or diagnostic origin. */
fun probeOrigin(address: String): String? = runCatching {
    val uri = URI(address)
    val scheme = uri.scheme.lowercase(Locale.ROOT)
    require(scheme == "http" || scheme == "https")
    val defaultPort = if (scheme == "https") 443 else 80
    val port = if (uri.port == defaultPort) -1 else uri.port
    URI(scheme, null, requireNotNull(uri.host).lowercase(Locale.ROOT), port, null, null, null).toASCIIString()
}.getOrNull()
