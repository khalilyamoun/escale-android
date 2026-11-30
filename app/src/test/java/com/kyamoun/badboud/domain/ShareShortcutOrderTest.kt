package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareShortcutOrderTest {
    private val setups = listOf("home", "work", "media", "office", "lab", "backup")

    @Test fun visitsSurviveRestartAndDropDeletedIds() {
        val previous = listOf("media", "removed", "work", "media", "home")
        val recent = recentShareSetups("work", setups, previous)
        assertEquals(listOf("work", "media", "home"), recent)
        assertEquals(listOf("work", "media", "home", "office"), shareShortcutOrder(setups, recent, 20))
    }

    @Test fun unvisitedDestinationsUseCurrentSetupOrderAndFitAvailableSlots() {
        val reordered = setups.reversed()
        val recent = recentShareSetups("lab", reordered, emptyList())
        assertEquals(listOf("lab", "backup"), shareShortcutOrder(reordered, recent, 2))
        assertEquals(emptyList<String>(), shareShortcutOrder(reordered, recent, 0))
    }
}
