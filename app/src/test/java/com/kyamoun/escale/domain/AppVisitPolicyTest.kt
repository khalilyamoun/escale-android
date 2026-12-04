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

    private val paused = ForegroundEvent.Type.Paused
    private val stopped = ForegroundEvent.Type.Stopped
    private val resumed = ForegroundEvent.Type.Resumed
    private val launcher = "com.android.launcher"
    private val rdpHome = "com.microsoft.a3rdc.ui.activities.HomeActivity"
    private val rdpSession = "com.microsoft.a3rdc.ui.activities.SessionActivity"
    private fun on(pkg: String, t: Long, type: ForegroundEvent.Type, activity: String = "$pkg.Main") = ForegroundEvent(pkg, t, type, activity)
    private fun left(vararg events: ForegroundEvent, packages: Set<String> = setOf(rdpPkg)) =
        AppVisitPolicy.leftAt(events.toList(), tracked, own, packages)

    /** Windows App's home screen, then a remote session, as Android reports it. */
    private val session = arrayOf(on(own, 900, paused), on(rdpPkg, 1_200, resumed, rdpHome), on(own, 1_600, stopped),
        on(rdpPkg, 8_000, paused, rdpHome), on(rdpPkg, 8_100, resumed, rdpSession), on(rdpPkg, 8_600, stopped, rdpHome))

    @Test fun beforeAndroid10LeavingIsTheFirstOtherAppInFront() {
        val events = listOf(ev(own, 900, paused), ev(rdpPkg, 1_200), ev(rdpPkg, 40_000, paused),
            ev(launcher, 40_100), ev("com.example.mail", 45_000))
        assertEquals(40_100L, AppVisitPolicy.leftAt(events, tracked, own, reportsStops = false))
    }

    @Test fun leavingIsWhenTheAppStopsBeingVisible() {
        assertEquals(40_500L, left(*session, on(rdpPkg, 40_000, paused, rdpSession), on(launcher, 40_100, resumed),
            on(rdpPkg, 40_500, stopped, rdpSession)))
    }

    @Test fun movingBetweenTheAppsOwnScreensIsNotLeaving() {
        assertNull(left(*session))
        // A second copy of the same screen, as some apps open for a new document or connection.
        assertNull(left(*session, on(rdpPkg, 20_000, paused, rdpSession), on(rdpPkg, 20_100, resumed, rdpSession),
            on(rdpPkg, 20_600, stopped, rdpSession)))
        assertNull(left(*session, on(rdpPkg, 30_000, paused, rdpSession), on(rdpPkg, 30_400, stopped, rdpSession),
            on(rdpPkg, 30_500, resumed, rdpSession)))
    }

    @Test fun lockingThePhoneIsLeaving() {
        assertEquals(90_400L, left(*session, on(rdpPkg, 90_000, paused, rdpSession), on(rdpPkg, 90_400, stopped, rdpSession)))
    }

    @Test fun stillVisibleBesideAnotherAppIsNotLeaving() {
        // Split screen, or Jellyfin playing in picture in picture after Home: paused, never stopped.
        assertNull(left(*session, on(rdpPkg, 50_000, paused, rdpSession), on(launcher, 50_100, resumed)))
        assertNull(left(*session, on("com.example.chat", 50_000, resumed)))
    }

    @Test fun pickersAndPromptsTheAppOpensArePartOfTheVisit() {
        val picker = "com.google.android.documentsui"
        val choosing = arrayOf(*session, on(rdpPkg, 60_000, paused, rdpSession), on(picker, 60_100, resumed),
            on(rdpPkg, 60_600, stopped, rdpSession))
        assertNull(left(*choosing))
        assertNull(left(*choosing, on(picker, 90_000, paused), on(rdpPkg, 90_100, resumed, rdpSession), on(picker, 90_500, stopped)))
        assertEquals(90_500L, left(*choosing, on(picker, 90_000, paused), on(launcher, 90_100, resumed), on(picker, 90_500, stopped)))
        // A picker another app opens later does not bring the visit back.
        val gone = arrayOf(*session, on(rdpPkg, 40_000, paused, rdpSession), on(launcher, 40_100, resumed),
            on(rdpPkg, 40_500, stopped, rdpSession))
        assertEquals(40_500L, left(*gone, on("com.example.mail", 50_000, resumed), on("com.example.mail", 52_000, paused),
            on(picker, 52_100, resumed)))
    }

    @Test fun switchingToAnotherAppOfTheSetupThatNeedsTheVpnKeepsTheVisit() {
        val jellyfin = "org.jellyfin.mobile"
        val switched = arrayOf(*session, on(rdpPkg, 70_000, paused, rdpSession), on(jellyfin, 70_100, resumed),
            on(rdpPkg, 70_600, stopped, rdpSession))
        assertNull(left(*switched, packages = setOf(rdpPkg, jellyfin)))
        assertEquals(70_600L, left(*switched))
        assertEquals(setOf(rdpPkg), AppVisitPolicy.visitPackages(home.copy(services = listOf(rdp)), tracked))
    }

    @Test fun comingBackToTheAppCancelsTheDeparture() {
        val events = listOf(ev(rdpPkg, 1_200), ev(rdpPkg, 30_000, paused), ev("com.android.systemui", 30_000),
            ev(rdpPkg, 30_200, stopped), ev(rdpPkg, 33_000))
        assertNull(AppVisitPolicy.leftAt(events, tracked, own))
    }

    @Test fun escaleItselfAndEventsBeforeTheAppShowedDoNotCount() {
        assertNull(AppVisitPolicy.leftAt(listOf(ev(launcher, 1_100), ev(rdpPkg, 1_200), ev(own, 50_000)), tracked, own))
        assertNull(AppVisitPolicy.leftAt(listOf(ev(launcher, 1_100)), tracked, own))
        assertNull(AppVisitPolicy.leftAt(listOf(ev(launcher, 1_100), ev(rdpPkg, 1_150, stopped)), tracked, own))
    }

    @Test fun aDepartureCountsOnlyOnceItHasLasted() {
        assertFalse(AppVisitPolicy.settled(null, 100_000))
        assertFalse(AppVisitPolicy.settled(95_000, 100_000))
        assertTrue(AppVisitPolicy.settled(90_000, 100_000))
    }
}
