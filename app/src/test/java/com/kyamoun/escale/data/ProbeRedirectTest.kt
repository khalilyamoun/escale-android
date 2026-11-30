package com.kyamoun.escale.data

import com.kyamoun.escale.domain.*
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class ProbeRedirectTest {
    private val proxy = "http://192.168.1.20/ui"
    private val destination = "http://192.168.1.20/login"
    private val route = LinkRoute(false, LinkNetwork.Wifi)

    // An IP literal keeps the optional DNS metadata lookup for the HEAD fallback offline.
    private fun response(url: URL, status: Int, location: String? = null) = object : HttpURLConnection(url) {
        override fun getResponseCode() = status
        override fun getHeaderField(name: String) = location.takeIf { name == "Location" }
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
    }

    @Test fun redirectCannotMaskDestinationDnsFailure() {
        val request = ProbeRequest(route, { 0L }) { url ->
            if (url.toString() == proxy) response(url, 302, destination) else throw UnknownHostException(url.host)
        }
        val sample = request.run(proxy, null, AtomicReference())
        assertEquals(ProbeError.Dns, sample.error)
        assertNull(sample.httpCode)
        assertNull(sample.latencyMs)
    }

    @Test fun redirectToAnotherHostNeverOpensTheDestination() {
        val request = ProbeRequest(route, { 0L }) { url ->
            assertEquals(proxy, url.toString())
            response(url, 302, "https://other.example.test/login")
        }
        assertEquals(302, request.run(proxy, null, AtomicReference()).httpCode)
    }

    @Test fun redirectWithoutAFollowableLocationIsTheTerminalResponse() {
        val request = ProbeRequest(route, { 0L }) { url -> response(url, 302, "http://[") }
        assertEquals(302, request.run(proxy, null, AtomicReference()).httpCode)
    }

    @Test fun redirectDiscardsAnEarlierHeadFallbackOnBothTimeoutPaths() {
        var calls = 0
        val request = ProbeRequest(route, { 0L }) { url ->
            when (++calls) {
                1 -> response(url, 405)
                2 -> response(url, 302, destination)
                else -> throw SocketTimeoutException()
            }
        }
        val sample = request.run(proxy, null, AtomicReference())
        assertEquals(3, calls)
        assertEquals(ProbeError.Timeout, sample.error)
        assertEquals(ProbeError.Timeout, request.timeout().error)
    }
}
