package com.kyamoun.escale.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteRequestsTest {
    private val page = "https://photos.lan/album/index.html"

    @Test fun acceptsPathsAndEquivalentOrigins() {
        assertEquals("https://photos.lan/icon.png", resolveOnOrigin(page, "../icon.png"))
        assertEquals("https://PHOTOS.lan:443/login", resolveOnOrigin(page, "//PHOTOS.lan:443/login"))
        assertEquals("https://[2001:db8::20]/login", resolveOnOrigin("https://[2001:db8::20]/", "/login"))
    }

    @Test fun refusesServerSelectedOriginsAndInvalidLinks() {
        for (link in listOf("//icons.example.test/favicon", "//photos.lan@other.test/icon",
            "http://photos.lan/login", "//photos.lan:9443/login", "file:///tmp/icon", "https://[")) {
            assertNull(link, resolveOnOrigin(page, link))
        }
        assertNull(resolveOnOrigin("file:///tmp/site", "/icon"))
    }
}
