package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.ProbeCertificate
import com.kyamoun.badboud.domain.ProbeError
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyStore
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class ProbeLeafTrustTest {
    // Use a current, public certificate from the local JVM trust store. No keys or sockets required.
    private val leaf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
        init(null as KeyStore?)
    }.trustManagers.filterIsInstance<X509TrustManager>().first().acceptedIssuers.first {
        runCatching { it.checkValidity() }.isSuccess
    }
    private val url = "https://nas.lan:8443/files"
    private val pin = ProbeCertificate.presented(url,url,leaf.encoded)
    private val chain = arrayOf(leaf)

    @Test fun captureHandshakeAlwaysRejectsAndRecordsTheExactLeaf() {
        val capture = ProbeLeafTrust(url,url,null)
        assertThrows(CertificateException::class.java) { capture.checkServerTrusted(chain,"RSA") }
        assertEquals(pin,capture.peer?.pin)
    }

    @Test fun exactPinSucceedsAndCannotAuthorizeAnotherOrigin() {
        ProbeLeafTrust(url,url,pin).checkServerTrusted(chain,"RSA")
        assertThrows(CertificateException::class.java) {
            ProbeLeafTrust(url,"https://nas.lan/files",pin).checkServerTrusted(chain,"RSA")
        }
        assertThrows(CertificateException::class.java) {
            ProbeLeafTrust("https://other.lan",url,pin).checkServerTrusted(chain,"RSA")
        }
    }

    @Test fun certificateChangeIsDistinctFromHostnameOrProtocolErrors() {
        val old = pin.copy(sha256 = "F".repeat(64))
        val changed = ProbeLeafTrust(url,url,old)
        val rejection = assertThrows(CertificateException::class.java) { changed.checkServerTrusted(chain,"RSA") }
        val handshake = SSLHandshakeException("validation failed").apply { initCause(rejection) }
        assertEquals(ProbeError.CertificateChanged,tlsFailure(handshake,old,changed.peer))
        assertEquals(ProbeError.CertificateUntrusted,tlsFailure(handshake,null,null))
        assertEquals(ProbeError.HostnameMismatch,tlsFailure(SSLPeerUnverifiedException("hostname"),null,null))
        assertEquals(ProbeError.Tls,tlsFailure(SSLHandshakeException("no common protocol"),null,null))
    }
}
