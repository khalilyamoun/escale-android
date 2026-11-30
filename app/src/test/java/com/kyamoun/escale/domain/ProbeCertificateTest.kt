package com.kyamoun.escale.domain

import org.junit.Assert.*
import org.junit.Test

class ProbeCertificateTest {
    @Test fun originAndLeafAreExactAcrossRedirects() {
        val owner = "http://user:secret@LAB:80/service?token=abc"
        val target = "https://NAS:8443/login?q=123"
        val pin = ProbeCertificate.presented(owner,target,"abc".toByteArray())
        assertEquals("http://lab",pin.serviceOrigin)
        assertEquals("https://nas:8443",pin.origin)
        assertEquals("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",pin.sha256)
        assertTrue(pin.appliesTo("http://lab/other","https://nas:8443/profile"))
        assertFalse(pin.appliesTo(owner,"https://nas/profile"))
        assertFalse(pin.appliesTo(owner,"https://api.nas:8443/login"))
        assertFalse(pin.appliesTo(owner,"http://nas:8443/login"))
        assertFalse(pin.appliesTo("http://other/service",target))
        assertFalse(pin.matches("https://lab/service"))
    }

    @Test fun originValidationAndConfigRoundTrip() {
        val url = "https://[2001:db8::20]:443/test"
        val pin = ProbeCertificate.presented(url,url,byteArrayOf(1,2,3))
        assertEquals("https://[2001:db8::20]",pin.origin)
        assertFalse(pin.copy(sha256 = "12").matches(url))
        assertFalse(pin.copy(origin = "https://[2001:db8::20]/malformed").matches(url))
        val config = Config().editSetup { it.copy(services = listOf(Service("s","Dashboard",url,probeCertificate=pin))) }
        assertEquals(config,ConfigCodec.decode(ConfigCodec.encode(config)))
        assertThrows(IllegalArgumentException::class.java) {
            ConfigCodec.validate(config.editSetup { it.copy(services = listOf(config.services.single().copy(url = "https://different"))) })
        }
    }
}
