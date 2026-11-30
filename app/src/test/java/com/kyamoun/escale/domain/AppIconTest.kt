package com.kyamoun.escale.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class AppIconTest {
    @Test fun everyChoiceHasItsOwnLauncherEntry() {
        assertEquals(listOf("LauncherDoorway", "LauncherMooring", "LauncherWaypoint", "LauncherLanding", "LauncherPixel"),
            AppIcon.entries.map { it.alias })
        assertEquals(AppIcon.Doorway, Appearance().appIcon)
    }

    @Test fun interruptedSwitchesConvergeToOneIcon() {
        for (mask in 0 until (1 shl AppIcon.entries.size)) {
            for (wanted in AppIcon.entries) {
                val enabled = AppIcon.entries.filterTo(mutableSetOf()) { mask and (1 shl it.ordinal) != 0 }
                for ((icon, enable) in wanted.changesFrom(enabled)) {
                    if (enable) enabled.add(icon) else enabled.remove(icon)
                    assertTrue(enabled.isNotEmpty())
                }
                assertEquals(setOf(wanted), enabled)
                assertTrue(wanted.changesFrom(enabled).isEmpty())
            }
        }
    }

    @Test fun onlyAnOptedInWholeRestoreChangesTheDeviceIcon() {
        val current = Config(appearance = Appearance(appIcon = AppIcon.Mooring))
        for (icon in AppIcon.entries) {
            val backup = Config(appearance = Appearance(appIcon = icon))
            val decoded = ConfigCodec.readBackup(ConfigCodec.encode(backup).byteInputStream())
            assertTrue(decoded.hasAppIcon)
            assertEquals(icon, decoded.config.appearance.appIcon)
            assertEquals(AppIcon.Mooring, backup.forRestore(current, false).appearance.appIcon)
            assertEquals(icon, backup.forRestore(current, true).appearance.appIcon)
            assertEquals(AppIcon.Mooring, mergeBackup(current, backup).appearance.appIcon)
            assertEquals(AppIcon.Mooring, current.addAsNewSetup(backup).appearance.appIcon)
        }
    }

    @Test fun olderDocumentsDoNotOfferAChoiceTheyNeverStored() {
        val current = ConfigCodec.json.parseToJsonElement(ConfigCodec.encode(Config())).jsonObject
        val appearance = JsonObject(current.getValue("appearance").jsonObject - "appIcon")
        val old = JsonObject(current + ("appearance" to appearance))
        val decoded = ConfigCodec.readBackup(old.toString().byteInputStream())
        assertFalse(decoded.hasAppIcon)
        assertEquals(AppIcon.Doorway, decoded.config.appearance.appIcon)
    }
}
