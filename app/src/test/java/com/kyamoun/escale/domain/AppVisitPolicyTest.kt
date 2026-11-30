package com.kyamoun.escale.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVisitPolicyTest {
    private val home = Setup("home", "Home", vpn = VpnConfig(true, VpnProviderId.Tailscale),
        automation = Automation(afterLeave = LeaveOff(0)))
    private val rdp = Service("rdp", "Windows App", kind = ServiceKind.App, appPackage = "com.microsoft.rdc.androidx")

    @Test fun anAppServiceOnTheOwnersTunnelHoldsTheVpn() {
        assertEquals(AppVisit("home", "Windows App", 7L), AppVisitPolicy.start(home, "home", rdp, 7L))
    }

    @Test fun onlyVpnAppServicesOnALiveOwnedTunnelWithALeaveTimerHold() {
        assertNull(AppVisitPolicy.start(home, "home", rdp.copy(needsVpn = false), 7L))
        assertNull(AppVisitPolicy.start(home, "home", rdp.copy(kind = ServiceKind.Link, url = "https://a.test"), 7L))
        assertNull(AppVisitPolicy.start(home, "home", rdp, null))
        assertNull(AppVisitPolicy.start(home, "work", rdp, 7L))
        assertNull(AppVisitPolicy.start(home.copy(automation = Automation()), "home", rdp, 7L))
        assertNull(AppVisitPolicy.start(home.copy(vpn = VpnConfig()), "home", rdp, 7L))
    }

    @Test fun aVisitHoldsOnlyItsSetupAndTunnel() {
        val visit = AppVisit("home", "Windows App", 7L)
        assertTrue(AppVisitPolicy.holds(visit, "home", 7L))
        assertFalse(AppVisitPolicy.holds(visit, "home", 8L))
        assertFalse(AppVisitPolicy.holds(visit, "home", null))
        assertFalse(AppVisitPolicy.holds(visit, "work", 7L))
        assertFalse(AppVisitPolicy.holds(null, "home", 7L))
    }

    @Test fun runtimeStateKeepsTheVisitAcrossProcessDeath() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val state = com.kyamoun.escale.data.RuntimeState(appVisit = AppVisit("home", "Windows App", 7L))
        val restored = json.decodeFromString(com.kyamoun.escale.data.RuntimeState.serializer(),
            json.encodeToString(com.kyamoun.escale.data.RuntimeState.serializer(), state))
        assertEquals(state.appVisit, restored.appVisit)
        assertNull(state.forVpnSession(home, 9L, 0L, 0L).appVisit)
    }
}
