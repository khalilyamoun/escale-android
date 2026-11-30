package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class WidgetRefreshTest {
    @Test fun rateLimitAcceptsFirstTapBoundaryAndNewBoot() {
        assertTrue(allowWidgetRefresh(0, null))
        assertFalse(allowWidgetRefresh(10_000, 10_000))
        assertFalse(allowWidgetRefresh(69_999, 10_000))
        assertTrue(allowWidgetRefresh(70_000, 10_000))
        assertTrue(allowWidgetRefresh(100, 90_000))
    }
}
