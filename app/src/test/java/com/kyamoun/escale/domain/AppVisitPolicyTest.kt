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
        assertEquals(AppVisit("home", "Windows App", 7L, "com.microsoft.rdc.androidx"), AppVisitPolicy.start(home, "home", rdp, 7L))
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

    private val rdpPkg = "com.microsoft.rdc.androidx"
    private val own = "com.kyamoun.escale"
    private val tracked = AppVisit("home", "Windows App", 7L, rdpPkg, startedAt = 1_000L, checkAt = 21_000L)
    private fun ev(pkg: String, t: Long, type: ForegroundEvent.Type = ForegroundEvent.Type.Resumed) = ForegroundEvent(pkg, t, type)

    @Test fun withUsageAccessAVisitSchedulesChecks() {
        val visit = AppVisitPolicy.start(home, "home", rdp, 7L, now = 1_000L, tracksLeaving = true)!!
        assertEquals(rdpPkg, visit.packageName)
        assertEquals(1_000L + AppVisitPolicy.CHECK_INTERVAL_MS, visit.checkAt)
        assertNull(AppVisitPolicy.start(home, "home", rdp, 7L, now = 1_000L, tracksLeaving = false)!!.checkAt)
    }

    @Test fun leavingIsTheFirstOtherAppInFrontAfterTheVisitedOne() {
        val events = listOf(ev(own, 900, ForegroundEvent.Type.Paused), ev(rdpPkg, 1_200), ev(rdpPkg, 40_000, ForegroundEvent.Type.Paused),
            ev("com.android.launcher", 40_100), ev("com.example.mail", 45_000))
        assertEquals(40_100L, AppVisitPolicy.leftAt(events, tracked, own))
    }

    @Test fun comingBackToTheAppCancelsTheDeparture() {
        val events = listOf(ev(rdpPkg, 1_200), ev("com.android.systemui", 30_000), ev(rdpPkg, 33_000))
        assertNull(AppVisitPolicy.leftAt(events, tracked, own))
    }

    @Test fun escaleItselfAndEventsBeforeTheAppShowedDoNotCount() {
        assertNull(AppVisitPolicy.leftAt(listOf(ev("com.android.launcher", 1_100), ev(rdpPkg, 1_200), ev(own, 50_000)), tracked, own))
        assertNull(AppVisitPolicy.leftAt(listOf(ev("com.android.launcher", 1_100)), tracked, own))
    }

    @Test fun aStoppedAppHasLeftEvenWithoutAnotherAppInFront() {
        val events = listOf(ev(rdpPkg, 1_200), ev(rdpPkg, 60_000, ForegroundEvent.Type.Stopped))
        assertEquals(60_000L, AppVisitPolicy.leftAt(events, tracked, own))
    }

    @Test fun movingBetweenTheAppsOwnScreensIsNotLeaving() {
        val home = "com.microsoft.a3rdc.ui.activities.HomeActivity"
        val session = "com.microsoft.a3rdc.ui.activities.SessionActivity"
        fun act(t: Long, type: ForegroundEvent.Type, activity: String) = ForegroundEvent(rdpPkg, t, type, activity)
        val opened = listOf(act(1_200, ForegroundEvent.Type.Resumed, home), act(8_000, ForegroundEvent.Type.Paused, home),
            act(8_100, ForegroundEvent.Type.Resumed, session), act(8_600, ForegroundEvent.Type.Stopped, home))
        assertNull(AppVisitPolicy.leftAt(opened, tracked, own))
        val locked = opened + act(90_000, ForegroundEvent.Type.Paused, session) + act(90_400, ForegroundEvent.Type.Stopped, session)
        assertEquals(90_400L, AppVisitPolicy.leftAt(locked, tracked, own))
        val switched = opened + act(90_000, ForegroundEvent.Type.Paused, session) + ev("com.android.launcher", 90_100)
        assertEquals(90_100L, AppVisitPolicy.leftAt(switched, tracked, own))
    }

    @Test fun aDepartureCountsOnlyOnceItHasLasted() {
        assertFalse(AppVisitPolicy.settled(null, 100_000))
        assertFalse(AppVisitPolicy.settled(95_000, 100_000))
        assertTrue(AppVisitPolicy.settled(90_000, 100_000))
    }
}
