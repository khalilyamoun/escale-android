package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthStatusTest {
    @Test fun standardPolicyAcceptsSuccessAndRedirects() {
        listOf(200, 204, 299, 301, 302, 399).forEach { assertTrue(HealthStatus.accepts(it)) }
        listOf(-1, 0, 100, 199, 400, 401, 500, 600).forEach { assertFalse(HealthStatus.accepts(it)) }
    }

    @Test fun anyPolicyAcceptsRealHttpResponsesIncludingAuthFailures() {
        listOf(100, 200, 301, 401, 500, 599).forEach { assertTrue(HealthStatus.accepts(it, "any")) }
        listOf(-1, 0, 600).forEach { assertFalse(HealthStatus.accepts(it, "any")) }
        assertFalse(HealthStatus.accepts(200, "unknown"))
    }

    @Test fun parsesHttpStatusLinesWithoutTreatingArbitraryNumbersAsHttp() {
        assertEquals(200, HealthStatus.parseStatusLine("HTTP/1.1 200 OK"))
        assertEquals(401, HealthStatus.parseStatusLine("HTTP/2 401"))
        assertNull(HealthStatus.parseStatusLine("200"))
        assertNull(HealthStatus.parseStatusLine("HTTP/1.1 999 Invalid"))
    }
}
