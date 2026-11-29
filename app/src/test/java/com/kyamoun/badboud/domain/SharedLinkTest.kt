package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedLinkTest {
    @Test fun preservesAUrlSharedOnItsOwn() {
        assertEquals("https://[fd00::1]", sharedLink("https://[fd00::1]"))
        assertEquals("https://wiki.lan/page(a).", sharedLink("https://wiki.lan/page(a)."))
    }

    @Test fun recognizesAPasteFromProse() {
        assertEquals("https://wiki.lan/page(a)", sharedLink("Read (https://wiki.lan/page(a))."))
        assertNull(sharedLink("No link here"))
    }
}
