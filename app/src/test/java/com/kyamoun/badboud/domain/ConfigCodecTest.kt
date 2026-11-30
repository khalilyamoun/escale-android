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
                    IdleOff(true, 42, countDeviceTraffic = true), suggestVpn = false, askBeforeTurningOff = true,
                ),
            )
        }
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        assertEquals(config, ConfigCodec.encode(config).byteInputStream().use { ConfigCodec.decode(it) })
        assertTrue(ConfigCodec.encode(config).contains("MONDAY"))
    }

    @Test fun schemaOneMissingOptionalFieldsMigratesUsingDefaults() {
        val migrated = ConfigCodec.decode("""{"schemaVersion":1,"services":[{"id":"a","name":"Server","url":"https://example.test"}],"appearance":{"theme":"Paper","layout":"List","columns":2,"showGroups":true,"iconStyle":"Favicon"}}""")
        assertEquals(4, migrated.schemaVersion)
        assertEquals("paper", migrated.appearance.selectedThemeId)
        assertEquals(Layout.List, migrated.appearance.layout)
        assertEquals(2, migrated.appearance.columns)
        assertTrue(migrated.services.single().needsVpn)
        assertFalse(migrated.automation.idleOff.enabled)
        assertEquals(LeaveOff(), migrated.automation.afterLeave)
        assertEquals(AppLock(), migrated.security)
        assertEquals(migrated, ConfigCodec.decode(ConfigCodec.encode(migrated)))
    }

    @Test fun olderSchemaTwoAutomationKeepsItsIdleSettingsAndDefaultsLeaveTimerToOff() {
        val config = ConfigCodec.decode("""{"schemaVersion":2,"automation":{"idleOff":{"enabled":true,"minutes":45,"mode":"Safe"}}}""")
        assertTrue(config.automation.askBeforeTurningOff)
        assertEquals(IdleOff(true, 45), config.automation.idleOff)
        assertEquals(LeaveOff(), config.automation.afterLeave)
    }

    @Test fun onlyEnabledLegacyTriggersContributeToTheSharedPrompt() {
        val rules = listOf(
            """"idleOff":{"enabled":true},"afterLeave":{"seconds":30,"mode":"Hard"}""" to true,
            """"idleOff":{"enabled":true,"mode":"Hard"},"afterLeave":{"seconds":0,"mode":"Safe"}""" to true,
            """"idleOff":{"enabled":false,"mode":"Safe"},"afterLeave":{"seconds":30}""" to false,
            """"idleOff":{"enabled":true,"mode":"Hard"},"afterLeave":{"seconds":null,"mode":"Safe"}""" to false,
            """"afterLeave":{"minutes":0,"mode":"Safe"}""" to false,
            """"afterLeave":{"minutes":5,"mode":"Safe"}""" to true,
            """"afterLeave":{"minutes":5,"seconds":null,"mode":"Safe"}""" to false,
        )
        for (version in 1..3) for ((fields, ask) in rules) {
            val config = ConfigCodec.decode(legacyAutomation(version, fields).byteInputStream())
            assertEquals("v$version $fields", ask, config.automation.askBeforeTurningOff)
            val saved = ConfigCodec.encode(config)
            assertFalse("\"mode\"" in saved)
            assertEquals(config, ConfigCodec.decode(saved))
        }
        for (version in 1..3) {
            expectInvalid { ConfigCodec.decode(legacyAutomation(version, """"idleOff":{"enabled":false,"mode":"Typo"}""")) }
            expectInvalid { ConfigCodec.decode(legacyAutomation(version, """"afterLeave":{"mode":null}""")) }
        }
    }

    @Test fun schemaThreeMigratesEachSetupIndependently() {
        val document = """{"schemaVersion":3,"activeSetupId":"office","setups":[
            {"id":"home","name":"Home","automation":{"idleOff":{"enabled":true,"mode":"Safe"}}},
            {"id":"office","name":"Office","automation":{"afterLeave":{"seconds":0,"mode":"Hard"}}}]}"""
        val decoded = ConfigCodec.decodeWithMigration(document)
        assertTrue(decoded.migrated)
        assertEquals(listOf("home", "office"), decoded.config.setups.map { it.id })
        assertEquals(listOf(true, false), decoded.config.setups.map { it.automation.askBeforeTurningOff })
        assertEquals("office", decoded.config.activeSetupId)
        assertFalse(ConfigCodec.decodeWithMigration(ConfigCodec.encode(decoded.config)).migrated)
    }

    private fun legacyAutomation(version: Int, fields: String): String {
        val automation = """"automation":{$fields}"""
        return if (version < 3) """{"schemaVersion":$version,$automation}""" else
            """{"schemaVersion":3,"activeSetupId":"home","setups":[{"id":"home","name":"Home",$automation}]}"""
    }

    @Test fun leaveTimerAcceptsOnlyItsDelaysOnImportAndMigratesPreviewMinutes() {
        fun decode(minutes: Int) = ConfigCodec.decode(
            """{"schemaVersion":2,"automation":{"afterLeave":{"minutes":$minutes}}}"""
        ).automation.afterLeave
        fun decodeSeconds(seconds: Int) = ConfigCodec.decode(
            """{"schemaVersion":2,"automation":{"afterLeave":{"seconds":$seconds,"mode":"Safe"}}}"""
        ).automation.afterLeave

        assertEquals(LeaveOff(), decode(0))
        for (minutes in listOf(1, 5, 10)) assertEquals(LeaveOff(minutes * 60), decode(minutes))
        for (minutes in listOf(-1, 2, 15)) expectInvalid { decode(minutes) }
        for (seconds in listOf(0, 30, 60, 300, 600)) {
            val leave = decodeSeconds(seconds)
            assertEquals(LeaveOff(seconds), leave)
            val config = Config().editSetup { it.copy(automation = Automation(afterLeave = leave)) }
            assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        }
        for (seconds in listOf(-1, 1, 45, 900)) expectInvalid { decodeSeconds(seconds) }
    }

    @Test fun unknownFieldsAreIgnoredButUnknownSchemaIsRejected() {
        assertEquals(Config(), ConfigCodec.decode("""{"schemaVersion":1,"futureFeature":true}"""))
        expectInvalid {
            ConfigCodec.decode("""{"schemaVersion":5,"setups":[{"id":"home","name":"Home"}],"activeSetupId":"home"}""")
        }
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
