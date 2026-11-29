package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class ThemeTest {
    @Test fun contrastUsesLinearSrgbAndIncludesMutedTextAndButtonLabels() {
        assertEquals(21.0, Contrast.ratio("#FFFFFF", "#000000"), 0.0001)
        assertEquals(1.0, Contrast.ratio("#5588FF", "#5588ff"), 0.0001)
        assertEquals(4.478, Contrast.ratio("#777777", "#FFFFFF"), 0.001)
        assertEquals(10, BuiltInThemes.byId.size)
        BuiltInThemes.all.forEach {
            assertTrue(it.name, Contrast.minimumTextContrast(it.colors) >= 4.5)
        }
        val bad = BuiltInThemes.all.first().colors.copy(textMuted = "#17181A")
        assertEquals(1.0, Contrast.minimumTextContrast(bad), 0.0)
    }

    @Test fun migratesAllLegacyThemesWithTheirLayoutAndGrouping() {
        for (name in listOf("Graphite", "Paper", "Ink", "Slate", "Sand", "System")) {
            val data = """{"schemaVersion":1,"appearance":{"theme":"$name","layout":"Compact","columns":4,"showGroups":false,"iconStyle":"Monogram"}}"""
            val migrated = data.byteInputStream().use { ConfigCodec.decode(it) }
            assertEquals(migrated, ConfigCodec.decode(data))
            assertEquals(name.lowercase(java.util.Locale.ROOT), migrated.appearance.selectedThemeId)
            assertEquals(Layout.Compact, migrated.appearance.layout)
            assertEquals(4, migrated.appearance.columns)
            assertEquals(IconStyle.Monogram, migrated.appearance.iconStyle)
            assertFalse(migrated.appearance.showGroups)
            assertEquals(migrated, ConfigCodec.decode(ConfigCodec.encode(migrated)))
        }
    }
    @Test fun rejectsInvalidActiveAndInactiveThemeDefinitionsOnBothImportPaths() {
        val theme = BuiltInThemes.all.first().copy(id = "local", name = "Local")
        val base = Appearance(customThemes = listOf(theme))
        val invalid = listOf(
            base.copy(selectedThemeId = "missing"),
            base.copy(customThemes = listOf(theme, theme)),
            base.copy(customThemes = listOf(theme.copy(id = "graphite"))),
            base.copy(customThemes = listOf(theme.copy(shape = ThemeShape(21)))),
            base.copy(customThemes = listOf(theme.copy(colors = theme.colors.copy(accent = "blue")))),
            base.copy(customThemes = listOf(theme.copy(suggestions = SuggestionLayout(count = 7)))),
        )
        for (appearance in invalid) {
            val json = ConfigCodec.json.encodeToString(Config.serializer(), Config(appearance = appearance))
            assertThrows(IllegalArgumentException::class.java) { ConfigCodec.decode(json) }
            assertThrows(IllegalArgumentException::class.java) { json.byteInputStream().use { ConfigCodec.decode(it) } }
        }
        assertThrows(IllegalArgumentException::class.java) { ConfigCodec.decode("""{"schemaVersion":"2"}""") }
    }

}
