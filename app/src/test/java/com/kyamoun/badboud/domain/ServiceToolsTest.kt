package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class ServiceToolsTest {
    @Test fun detailsOfferTwoActionsOnlyWhenTheyOpenDifferently() {
        val vpn = VpnConfig(required = true, provider = VpnProviderId.WireGuard)
        val web = Service("web", "Photos", "https://photos.lan")
        val app = web.copy(kind = ServiceKind.App, appPackage = "org.example.photos")
        assertEquals(VpnOpenAction.Open, vpnOpenAction(vpn, web, false, suggestRecovery = false))
        assertEquals(VpnOpenAction.OfferBoth, vpnOpenAction(vpn, web, false, suggestRecovery = true))
        assertEquals(VpnOpenAction.TurnOnAndOpen, vpnOpenAction(vpn.copy(connectBeforeOpen = true), web, false, true))
        assertEquals(VpnOpenAction.TurnOnAndOpen, vpnOpenAction(vpn, app, false, true))
        assertEquals(VpnOpenAction.OfferBoth, vpnOpenAction(vpn, app.copy(needsVpn = false), false, false))
        assertEquals(VpnOpenAction.Open, vpnOpenAction(vpn, app, verified = true, suggestRecovery = true))
        assertEquals(VpnOpenAction.Open, vpnOpenAction(vpn.copy(required = false), app, false, true))
    }

    private val nas = Service("n", "NAS", "https://login:secret@files.lan/p?token=hidden", "g")
    private val photo = Service("p", "Photos", "https://nas.lan", "g")
    private val groups = listOf(Group("g", "Storage"))
    private val services = listOf(photo, nas)

    @Test fun serviceSearchRanksNameAndMatchesAcrossFields() {
        assertEquals(listOf(nas, photo), searchServices(services, groups, "NAS"))
        assertEquals(listOf(nas), searchServices(services, groups, " storage  Files "))
        assertEquals(services, searchServices(services, groups, "Storage"))
        assertEquals(services, searchServices(services, groups, " "))
        assertTrue(searchServices(services, groups, "secret").isEmpty())
        assertTrue(searchServices(services, groups, "hidden").isEmpty())
    }

    @Test fun countsUseTheRetainedWindowAndRespectKindAndUsageAccess() {
        val now = 100 * 86_400_000L
        fun event(time: Long, kind: ItemKind = ItemKind.App, external: Boolean = false) =
            OpenEvent("s", kind, time, 12, 1, external = external)
        val start = now - 90 * 86_400_000L
        val events = listOf(event(start - 1), event(start), event(now - 1), event(now, external = true),
            event(now, ItemKind.Service), event(now + 1))
        assertEquals(OpenCounts(2, now - 1), openCounts(events, ItemKind.App, "s", now, false))
        assertEquals(OpenCounts(3, now), openCounts(events, ItemKind.App, "s", now, true))
        assertEquals(OpenCounts(1, now), openCounts(events, ItemKind.Service, "s", now, false))
        assertEquals(OpenCounts(0, null), openCounts(events, ItemKind.Service, "missing", now, true))
    }

    @Test fun vpnBeforeOpeningHonoursTheServiceProviderAndOptIn() {
        val vpn = VpnConfig(required = true, provider = VpnProviderId.WireGuard)
        assertFalse(requiresVpnBeforeOpen(vpn, nas, false))
        assertTrue(requiresVpnBeforeOpen(vpn, nas, true))
        assertTrue(requiresVpnBeforeOpen(vpn.copy(connectBeforeOpen = true), nas, false))
        assertFalse(requiresVpnBeforeOpen(vpn.copy(connectBeforeOpen = true), nas.copy(needsVpn = false), false))
        assertFalse(requiresVpnBeforeOpen(vpn.copy(provider = VpnProviderId.None), nas, true))
        assertFalse(requiresVpnBeforeOpen(vpn.copy(required = false), nas, true))
    }
}
