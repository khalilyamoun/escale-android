package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    private val app = PinnedApp("lab.example", "lab.example.Main", 0)
    private val service = Service("s", "Files", "https://files.test", "g", checkId = "c")
    private val home = Setup(HOME_SETUP_ID, "Home",
        vpn = VpnConfig(true, VpnProviderId.WireGuard, "lab"),
        groups = listOf(Group("g", "Storage")), services = listOf(service),
        checks = listOf(HealthCheck("c", "Files", service.url)),
        automation = Automation(schedules = listOf(VpnSchedule("alarms")), askBeforeTurningOff = true),
        dockOrder = listOf("Service:s", "App:${app.id}"), blockedServices = setOf("s"))
    private val work = Setup("work", "Work", services = listOf(Service("s", "Status", "https://status.test")))
    private val config = Config(setups = listOf(home, work), activeSetupId = work.id, pinnedApps = listOf(app))

    @Test fun independentInstallsStartWithDistinctIdsAndMergeByNameOnlyWhenItMatches() {
        val first = Config.newInstall()
        val second = Config.newInstall()
        assertNotEquals(first.activeSetupId, second.activeSetupId)
        assertEquals(first, mergeBackup(first, second))
        val office = second.renameSetup(second.activeSetupId, "Office")
        assertEquals(listOf(first.activeSetupId, second.activeSetupId), mergeBackup(first, office).setups.map { it.id })
    }

    @Test fun legacyVersionsKeepAllIdentitiesAndSeparatePrivateSettings() {
        for (version in 1..2) {
            val doc = """{"schemaVersion":$version,"services":[{"id":"s","name":"Files","url":"https://f","groupId":"g","checkId":"c"}],
                "groups":[{"id":"g","name":"Files"}],"checks":[{"id":"c","name":"Health","url":"https://h"}],
                "vpn":{"required":true,"provider":"WireGuard","tunnelName":"lab","connectBeforeOpen":true},
                "automation":{"schedules":[{"id":"night"}],"idleOff":{"enabled":true},"suggestVpn":false},
                "dockOrder":["Service:s"],"privacy":{"includeExternal":true,"blocked":["Service:s","App:a"]},
                "connectionQuality":{"enabled":false},"security":{"enabled":true,"afterMinutes":5}}"""
            val migrated = ConfigCodec.decode(doc)
            assertEquals(4, migrated.schemaVersion)
            assertEquals("Home", migrated.setups.single().name)
            assertEquals(migrated.setups.single().id, migrated.activeSetupId)
            assertEquals(listOf("s", "g", "c", "night"), listOf(migrated.services.single().id,
                migrated.groups.single().id, migrated.checks.single().id, migrated.automation.schedules.single().id))
            assertEquals(listOf("Service:s"), migrated.dockOrder)
            assertEquals(VpnConfig(true, VpnProviderId.WireGuard, "lab", connectBeforeOpen = true), migrated.vpn)
            assertEquals(UsagePreferences(true, setOf("App:a")), migrated.privacy)
            assertEquals(setOf("s"), migrated.activeSetup.blockedServices)
            assertEquals(AppLock(true, 5), migrated.security)
            assertTrue(migrated.automation.idleOff.enabled)
            assertFalse(migrated.automation.suggestVpn)
            assertFalse(migrated.connectionQuality.enabled)
            assertEquals(migrated, ConfigCodec.decode(ConfigCodec.encode(migrated)))
        }
    }

    @Test fun validatesInactiveSetupsAndRoundTripsTheirOrder() {
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        val invalid = listOf(config.copy(setups = emptyList()), config.copy(activeSetupId = "gone"),
            config.copy(setups = listOf(home, work.copy(id = home.id))),
            config.copy(setups = listOf(home.copy(id = ""), work)),
            config.copy(setups = listOf(home.copy(name = "  "), work)),
            config.copy(setups = listOf(home.copy(name = " work "), work)),
            config.copy(setups = listOf(home.copy(checks = emptyList()), work)),
            config.copy(setups = (1..11).map { Setup("s$it", "Setup $it") }, activeSetupId = "s1"))
        for (value in invalid) assertThrows(IllegalArgumentException::class.java) { ConfigCodec.validate(value) }
        for (version in 3..4) for (doc in listOf("""{"schemaVersion":$version}""",
            """{"schemaVersion":$version,"activeSetupId":"home"}""", """{"schemaVersion":$version,"setups":[]}""")) {
            assertThrows(IllegalArgumentException::class.java) { ConfigCodec.decode(doc) }
        }
    }

    @Test fun earlierOrMissingVersionCannotSilentlyDiscardAMultiSetupDirectory() {
        for (version in listOf("", "\"schemaVersion\":1,", "\"schemaVersion\":2,")) {
            for (directory in listOf("\"setups\":[]", "\"activeSetupId\":\"work\"")) {
                val document = """{$version"security":{"enabled":true},$directory}"""
                assertThrows(IllegalArgumentException::class.java) { ConfigCodec.decode(document) }
            }
        }
    }

    @Test fun duplicateGetsFreshIdsAndKeepsLinksPinsAndSettingsTogether() {
        val result = config.duplicateSetup(home.id, "Second lab")
        val duplicate = result.activeSetup
        val added = duplicate.services.single()
        assertEquals(home.vpn, duplicate.vpn)
        assertTrue(duplicate.automation.askBeforeTurningOff)
        assertEquals("Second lab", duplicate.name)
        assertNotEquals(home.id, duplicate.id)
        assertNotEquals(service.id, added.id)
        assertNotEquals(service.groupId, added.groupId)
        assertNotEquals(service.checkId, added.checkId)
        assertEquals(added.groupId, duplicate.groups.single().id)
        assertEquals(added.checkId, duplicate.checks.single().id)
        assertNotEquals(home.automation.schedules.single().id, duplicate.automation.schedules.single().id)
        assertEquals(listOf("Service:${added.id}", "App:${app.id}"), duplicate.dockOrder)
        assertEquals(setOf(added.id), duplicate.blockedServices)
        assertEquals(config.setups, result.setups.dropLast(1))
        assertEquals(result, ConfigCodec.decode(ConfigCodec.encode(result)))
    }

    @Test fun addAsNewImportsOneSetupAndLeavesSharedDeviceSettingsInPlace() {
        val backup = Config(setups = listOf(home), security = AppLock(true, 15), pinnedApps = listOf(app),
            privacy = UsagePreferences(true, setOf("App:${app.id}")), appearance = Appearance(selectedThemeId = "ink"))
        val local = Config()
        val result = local.addAsNewSetup(backup)
        assertEquals(local.security, result.security)
        assertEquals(local.privacy, result.privacy)
        assertEquals(local.appearance, result.appearance)
        assertEquals(local.pinnedApps, result.pinnedApps)
        assertEquals("Home (2)", result.activeSetup.name)
        assertTrue(result.automation.askBeforeTurningOff)
        assertEquals(listOf("Service:${result.services.single().id}"), result.dockOrder)
        assertThrows(IllegalArgumentException::class.java) { result.addAsNewSetup(config) }
        assertEquals(result, ConfigCodec.decode(ConfigCodec.encode(result)))
    }

    @Test fun mergeReservesIdMatchesAndCoalescesNamesThenItemsWithinEachSetup() {
        val docs = listOf(home.copy(id = "new", name = "Home"), work.copy(id = "other", name = "WORK"),
            home.copy(name = "Previous home", services = home.services.map { it.copy(name = "Previous name") }))
        val incoming = config.copy(setups = docs, activeSetupId = "other")
        val result = mergeBackup(config, incoming)
        assertEquals(listOf("Home", "Work", "Home (2)"), result.setups.map { it.name })
        assertEquals(config.activeSetupId, result.activeSetupId)
        assertEquals(home, result.setups.first())
        assertEquals(work, result.setups[1])
        assertEquals("new", result.setups.last().id)
        assertEquals(result, mergeBackup(result, incoming))
        val full = Config(setups = (1..10).map { Setup("$it", "Name $it") }, activeSetupId = "1")
        assertThrows(SetupLimitExceeded::class.java) { mergeBackup(full, config) }
        assertThrows(IllegalArgumentException::class.java) { full.addSetup("Extra", VpnConfig()) }
    }

    @Test fun editsSuggestionsAndUndoUseTheDirectoryIdentityEvenWithIdenticalServiceIds() {
        assertFalse("Service:s" in config.blockedSuggestions)
        val edited = requireNotNull(config.saveServiceDraft(service, service.copy(notes = "NAS"), null, home.id))
        assertEquals(work, edited.activeSetup)
        assertEquals("NAS", edited.setups.first().services.single().notes)
        assertEquals(setOf("s"), edited.setups.first().blockedServices)
        val blocked = edited.setSuggestionBlocked("App:${app.id}", true)
        val other = blocked.copy(activeSetupId = home.id)
        assertEquals(setOf("App:${app.id}", "Service:s"), other.blockedSuggestions)
        val undo = requireNotNull(DeletedService.capture(other, "s"))
        val deleted = other.removeService("s").copy(activeSetupId = work.id)
        assertSame(deleted, undo.restore(deleted))
        assertEquals(work, deleted.activeSetup)
        val noApp = blocked.setAppPinned(app, false)
        assertEquals(noApp, ConfigCodec.validate(noApp))
        assertFalse("App:${app.id}" in noApp.setups.first().dockOrder)
    }

    @Test fun renameAndDeletePreserveOrderAndAlwaysKeepAnActiveSetup() {
        val renamed = config.renameSetup(work.id, " Office ")
        assertEquals("Office", renamed.activeSetup.name)
        assertEquals(work.id, renamed.activeSetupId)
        assertThrows(IllegalArgumentException::class.java) { config.renameSetup(work.id, "homE") }
        val removed = renamed.deleteSetup(work.id)
        assertEquals(home, removed.activeSetup)
        assertThrows(IllegalArgumentException::class.java) { removed.deleteSetup(home.id) }
    }
}
