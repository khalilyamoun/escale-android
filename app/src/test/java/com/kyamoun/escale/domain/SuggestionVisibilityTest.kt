package com.kyamoun.escale.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionVisibilityTest {
    private fun theme(position: SuggestionPosition) =
        BuiltInThemes.all.first().copy(suggestions = SuggestionLayout(position))

    @Test fun unsetFollowsTheThemesOlderPlacement() {
        val appearance = Appearance()
        assertFalse(appearance.suggestionsShown(theme(SuggestionPosition.Off)))
        assertTrue(appearance.suggestionsShown(theme(SuggestionPosition.Top)))
        assertTrue(appearance.suggestionsShown(theme(SuggestionPosition.AboveDock)))
    }

    @Test fun theSwitchOverridesEveryTheme() {
        assertTrue(Appearance(showSuggestions = true).suggestionsShown(theme(SuggestionPosition.Off)))
        assertFalse(Appearance(showSuggestions = false).suggestionsShown(theme(SuggestionPosition.Top)))
    }
}
