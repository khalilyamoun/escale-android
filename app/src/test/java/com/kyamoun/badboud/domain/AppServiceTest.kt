package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppServiceTest {
    private val app = Service("app", "Photos", kind = ServiceKind.App, appPackage = "app.alextran.immich")
    private val link = Service("link", "Photo server", "https://photos.lan")

    @Test fun legacyLinksWithAPackageBecomeAppServices() {
        for (version in listOf(1, 2)) {
            val config = ConfigCodec.decode("""{"schemaVersion":$version,"services":[
                {"id":"a","name":"Photos","url":"https://photos.lan","appPackage":"app.alextran.immich"},
                {"id":"b","name":"Library","url":"https://books.lan"}
            ]}""")
            assertEquals(ConfigCodec.CURRENT_SCHEMA, config.schemaVersion)
            assertEquals(listOf(ServiceKind.App, ServiceKind.Link), config.services.map { it.kind })
            assertEquals("https://photos.lan", config.services[0].url)
            assertEquals(listOf(app.appPackage, null), config.services.map { it.appPackage })
            assertTrue(config.services.all { it.appUserSerial == null })
            assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        }
    }

    @Test fun packageOnlyAppDecodesAndWorkProfileAndEndpointRoundTrip() {
        val json = """{"schemaVersion":2,"services":[
            {"id":"app","name":"Photos","kind":"App","appPackage":"app.alextran.immich"}
        ]}"""
        assertEquals(app, ConfigCodec.decode(json).services.single())
        val nullEndpoint = json.replace("\"kind\":\"App\"", "\"kind\":\"App\",\"url\":null")
        assertEquals(app, ConfigCodec.decode(nullEndpoint).services.single())
        assertThrows(IllegalArgumentException::class.java) {
            ConfigCodec.decode("""{"schemaVersion":2,"services":[{"id":"x","name":"X","kind":"Link","url":null}]}""")
        }
        val work = app.copy(appUserSerial = 14L, url = link.url)
        val config = Config().editSetup { it.copy(services = listOf(work)) }
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
    }

    @Test fun invalidPackagesEndpointsAndProfileSerialsAreRejected() {
        fun invalid(service: Service) {
            assertThrows(IllegalArgumentException::class.java) {
                ConfigCodec.validate(Config().editSetup { it.copy(services = listOf(service)) })
            }
        }
        for (name in listOf(null, "", " ", "nodots", "com..photos", "com.1photos", "com.bad-name",
            "com.photos/Main", "com.photos?track=1", "com.photos.")) invalid(app.copy(appPackage = name))
        invalid(app.copy(url = "file:///photos"))
        invalid(app.copy(appUserSerial = -1))
        invalid(link.copy(url = ""))
        invalid(link.copy(appUserSerial = 10))
    }

    @Test fun mergeUsesKindPackageAndProfileAndRemapsPinsAndExclusions() {
        val local = Config().editSetup { it.copy(services = listOf(link, app)) }
        val duplicate = app.copy(id = "old", name = "Old name", url = link.url)
        val work = app.copy(id = "work", appUserSerial = 12, url = link.url)
        val secondPackage = app.copy(id = "another", appPackage = "org.jellyfin.mobile")
        val incoming = Config().editSetup { setup ->
            setup.copy(
                services = listOf(duplicate, work, secondPackage, link.copy(id = "web")),
                dockOrder = listOf("Service:old", "Service:work", "Service:web"),
                blockedServices = setOf("old", "work"),
            )
        }
        val merged = mergeBackup(local, incoming)
        assertEquals(listOf(link, app, work, secondPackage), merged.services)
        assertEquals(listOf("Service:app", "Service:work", "Service:link"), merged.dockOrder)
        assertEquals(setOf("Service:app", "Service:work"), merged.blockedSuggestions)
        assertEquals(merged, mergeBackup(merged, incoming))
    }

    @Test fun openingUsesServiceKindNeedVerifiedTunnelAndProviderPreference() {
        val flags = listOf(false, true)
        for (candidate in listOf(app, link)) for (needsVpn in flags) for (connected in flags) for (optIn in flags) {
            val vpn = VpnConfig(required = true, provider = VpnProviderId.Tailscale, connectBeforeOpen = optIn)
            val service = candidate.copy(needsVpn = needsVpn)
            val expected = needsVpn && !connected && (candidate.kind == ServiceKind.App || optIn)
            assertEquals("kind=${candidate.kind}, need=$needsVpn, verified=$connected, optIn=$optIn",
                expected, shouldConnectBeforeOpen(vpn, service, connected))
        }
    }

    @Test fun conversionKeepsIdentityTogetherAndStaleNotesCanBeMerged() {
        val asApp = app.copy(id = link.id, appUserSerial = 15)
        val config = Config().editSetup { it.copy(services = listOf(link)) }
        val converted = requireNotNull(config.saveServiceDraft(link, asApp, null))
        assertEquals(asApp, converted.services.single())
        val afterNotes = converted.saveServiceDraft(link, link.copy(notes = "Home server"), null)
        assertEquals(asApp.copy(notes = "Home server"), afterNotes?.services?.single())
        assertNull(converted.saveServiceDraft(link, link.copy(url = "https://other.lan"), null))
        val asLinkAgain = converted.saveServiceDraft(asApp, link, null)
        assertEquals(link, asLinkAgain?.services?.single())
    }

    @Test fun explicitVpnOpenCanConnectForAnAppWhoseDefaultOpenSkipsVpn() {
        val vpn = VpnConfig(required = true, provider = VpnProviderId.Tailscale)
        val optional = app.copy(needsVpn = false)
        assertTrue(shouldConnectBeforeOpen(vpn, optional, selectedVpnConnected = false, explicit = true))
        assertEquals(false, shouldConnectBeforeOpen(vpn, optional, selectedVpnConnected = true, explicit = true))
        assertEquals(false, shouldConnectBeforeOpen(VpnConfig(), optional, selectedVpnConnected = false, explicit = true))
        assertEquals(false, shouldConnectBeforeOpen(vpn, link.copy(needsVpn = false), false, explicit = true))
    }

    @Test fun addressVisibilityDefaultsOnRoundTripsAndMergesWithStaleEdits() {
        val legacy = ConfigCodec.decode("""{"schemaVersion":2,"services":[{"id":"b","name":"Library","url":"https://books.lan"}]}""")
        assertTrue(legacy.services.single().showAddress)
        assertTrue(legacy.appearance.showAddresses)
        val hidden = Config(appearance = Appearance(showAddresses = false)).editSetup { it.copy(services = listOf(link.copy(showAddress = false))) }
        assertEquals(hidden, ConfigCodec.decode(ConfigCodec.encode(hidden)))
        val config = Config().editSetup { it.copy(services = listOf(link)) }
        val saved = requireNotNull(config.saveServiceDraft(link, link.copy(showAddress = false), null))
        assertEquals(false, saved.services.single().showAddress)
        val staleNotes = saved.saveServiceDraft(link, link.copy(notes = "Home server"), null)
        assertEquals(link.copy(showAddress = false, notes = "Home server"), staleNotes?.services?.single())
    }

    @Test fun packageIsSearchableEvenWithoutAServerUrl() {
        val group = Group("g", "Home")
        val grouped = app.copy(groupId = group.id)
        assertEquals(listOf(grouped), searchServices(listOf(link, grouped), listOf(group), "home immich"))
    }
}
