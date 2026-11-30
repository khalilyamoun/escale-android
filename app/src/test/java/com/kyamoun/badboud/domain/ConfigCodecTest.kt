package com.kyamoun.badboud.domain

import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecTest {
    @Test fun documentRoundTripsEveryPersistedOption() {
        val config = Config(
            appearance = Appearance(selectedThemeId = "sand", layoutOverride = Layout.Compact, columnsOverride = 5, showGroups = false),
            security = AppLock(enabled = true, afterMinutes = 5),
        ).editSetup { setup ->
            setup.copy(
                vpn = VpnConfig(true, VpnProviderId.WireGuard, "home"),
                groups = listOf(Group("media", "Media")),
                services = listOf(Service("jellyfin", "Jellyfin", "https://media.example.test", "media", appPackage = "org.jellyfin.mobile", kind = ServiceKind.App, checkId = "server", needsVpn = false)),
                checks = listOf(HealthCheck("server", "Server", "http://10.0.0.1:3000/health", 2_500, "any")),
                automation = Automation(
                    listOf(VpnSchedule("night", VpnAction.On, "22:30", setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))),
                    IdleOff(true, 42, IdleMode.Hard, true), false,
                ),
            )
        }
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        assertEquals(config, ConfigCodec.encode(config).byteInputStream().use { ConfigCodec.decode(it) })
        assertTrue(ConfigCodec.encode(config).contains("MONDAY"))
    }

    @Test fun schemaOneMissingOptionalFieldsMigratesUsingDefaults() {
        val migrated = ConfigCodec.decode("""{"schemaVersion":1,"services":[{"id":"a","name":"Server","url":"https://example.test"}],"appearance":{"theme":"Paper","layout":"List","columns":2,"showGroups":true,"iconStyle":"Favicon"}}""")
        assertEquals(3, migrated.schemaVersion)
        assertEquals("paper", migrated.appearance.selectedThemeId)
        assertEquals(Layout.List, migrated.appearance.layout)
        assertEquals(2, migrated.appearance.columns)
        assertTrue(migrated.services.single().needsVpn)
        assertFalse(migrated.automation.idleOff.enabled)
        assertEquals(LeaveOff(null, IdleMode.Hard), migrated.automation.afterLeave)
        assertEquals(AppLock(), migrated.security)
        assertEquals(migrated, ConfigCodec.decode(ConfigCodec.encode(migrated)))
    }

    @Test fun olderSchemaTwoAutomationKeepsItsIdleSettingsAndDefaultsLeaveTimerToOff() {
        val config = ConfigCodec.decode("""{"schemaVersion":2,"automation":{"idleOff":{"enabled":true,"minutes":45,"mode":"Safe"}}}""")
        assertEquals(IdleOff(true, 45, IdleMode.Safe), config.automation.idleOff)
        assertEquals(LeaveOff(null, IdleMode.Hard), config.automation.afterLeave)
    }

    @Test fun leaveTimerAcceptsOnlyItsDelaysOnImportAndMigratesPreviewMinutes() {
        fun decode(minutes: Int) = ConfigCodec.decode(
            """{"schemaVersion":2,"automation":{"afterLeave":{"minutes":$minutes}}}"""
        ).automation.afterLeave
        fun decodeSeconds(seconds: Int) = ConfigCodec.decode(
            """{"schemaVersion":2,"automation":{"afterLeave":{"seconds":$seconds,"mode":"Safe"}}}"""
        ).automation.afterLeave

        assertEquals(LeaveOff(null, IdleMode.Hard), decode(0))
        for (minutes in listOf(1, 5, 10)) assertEquals(LeaveOff(minutes * 60, IdleMode.Hard), decode(minutes))
        for (minutes in listOf(-1, 2, 15)) expectInvalid { decode(minutes) }
        for (seconds in listOf(0, 30, 60, 300, 600)) {
            val leave = decodeSeconds(seconds)
            assertEquals(LeaveOff(seconds, IdleMode.Safe), leave)
            val config = Config().editSetup { it.copy(automation = Automation(afterLeave = leave)) }
            assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        }
        for (seconds in listOf(-1, 1, 45, 900)) expectInvalid { decodeSeconds(seconds) }
    }

    @Test fun unknownFieldsAreIgnoredButUnknownSchemaIsRejected() {
        assertEquals(Config(), ConfigCodec.decode("""{"schemaVersion":1,"futureFeature":true}"""))
        expectInvalid { ConfigCodec.decode("""{"schemaVersion":4}""") }
        expectInvalid { ConfigCodec.decode("""{"success":true,"data":[]}""") }
    }

    @Test fun badUrlsDuplicateIdsDanglingReferencesAndElevenChecksAreRejected() {
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(services = listOf(Service("a", "A", "javascript:alert(1)"))) }) }
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(groups = listOf(Group("a", "A"), Group("a", "B"))) }) }
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(services = listOf(Service("a", "A", "https://a.test", checkId = "missing"))) }) }
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(checks = (1..11).map { HealthCheck("$it", "Check $it", "https://a.test") }) }) }
    }

    @Test fun invalidScheduleTimesAndEmptyDaysAreRejected() {
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(automation = Automation(schedules = listOf(VpnSchedule("a", time = "24:00")))) }) }
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(automation = Automation(schedules = listOf(VpnSchedule("a", time = "9:30")))) }) }
        expectInvalid { ConfigCodec.encode(Config().editSetup { it.copy(automation = Automation(schedules = listOf(VpnSchedule("a", days = emptySet())))) }) }
    }

    @Test fun urlNormalizationKeepsPathsQueriesAndFragmentsButDedupesDefaultPorts() {
        assertEquals("https://example.test/path?q=1", WebUrl.normalize(" example.test/path?q=1 "))
        assertEquals(WebUrl.dedupeKey("https://EXAMPLE.test:443/#top"), WebUrl.dedupeKey("https://example.test/#top"))
        assertFalse(WebUrl.isValid("file:///tmp/config.json"))
    }

    @Test fun encodedDelimitersAndClientRoutesRemainDistinctWhenImporting() {
        assertFalse(WebUrl.dedupeKey("https://server/a%2Fb") == WebUrl.dedupeKey("https://server/a/b"))
        assertFalse(WebUrl.dedupeKey("https://server/#/logs") == WebUrl.dedupeKey("https://server/#/users"))
        assertFalse(WebUrl.dedupeKey("https://server/?x=1%26y=2") == WebUrl.dedupeKey("https://server/?x=1&y=2"))
        assertFalse(WebUrl.dedupeKey("https://server/ui#tab%2Fone") == WebUrl.dedupeKey("https://server/ui#tab/one"))
    }

    @Test fun backupImportAcceptsTheByteLimitAndRejectsAnExtraByteBeforeParsing() {
        val atLimit = "{}" + " ".repeat(ConfigCodec.MAX_IMPORT_BYTES - 2)
        assertEquals(Config(), ConfigCodec.decode(atLimit.byteInputStream()))
        val oversized = (atLimit + " ".repeat(8192)).byteInputStream()
        assertThrows(ConfigCodec.BackupTooLarge::class.java) { ConfigCodec.decode(oversized) }
        assertEquals(8191, oversized.available())
    }

    private fun expectInvalid(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected invalid configuration")
        } catch (_: IllegalArgumentException) {
            // Validation and serialization errors are exposed to the import UI.
        }
    }
}
