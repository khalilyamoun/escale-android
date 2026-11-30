package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class WidgetVpnPolicyTest {
    private val setup = Setup(id = "work", name = "Work", vpn = VpnConfig(true, VpnProviderId.WireGuard, "corp"))
    private val now = 1_000_000L
    private fun state(active: Boolean = false, owner: String? = null, change: WidgetVpnChange? = null,
                      notice: WidgetVpnNotice? = null, guided: Boolean = false, at: Long = now) =
        WidgetVpnPolicy.derive(setup, active, if (active) 8L else null, owner, change, notice, guided, at)

    private fun change(on: Boolean = true, guided: Boolean = false, minutes: Int? = null) =
        WidgetVpnChange("work", on, minutes, now, now + 10_000L, guided)

    @Test fun verifiedOwnerIsTheOnlySetupWithATurnOffAction() {
        val off = state()
        assertEquals(WidgetVpnPhase.Off, off.phase)
        assertFalse(off.accepts(false, null))
        assertTrue(off.accepts(true, null))
        val on = state(active = true, owner = "work")
        assertEquals(WidgetVpnPhase.On, on.phase)
        assertTrue(on.accepts(false, null))
        assertFalse(on.accepts(true, null))
        assertTrue(on.accepts(true, 30))
        for (owner in listOf(null, "home")) {
            val other = state(active = true, owner = owner)
            assertEquals(WidgetVpnPhase.InUse, other.phase)
            assertEquals(owner, other.otherId)
            assertFalse(other.accepts(false, null))
            assertFalse(other.accepts(true, 60))
        }
    }

    @Test fun pendingCommandsDebounceAllWidgetsAndSurviveARestoredTimestamp() {
        for (on in listOf(true, false)) {
            val pending = change(on)
            val busy = state(active = !on, owner = if (on) null else "work", change = pending)
            assertEquals(if (on) WidgetVpnPhase.Connecting else WidgetVpnPhase.TurningOff, busy.phase)
            assertFalse(busy.accepts(!on, null))
            assertFalse(busy.accepts(true, 30))
            assertEquals(WidgetVpnPhase.Error, state(change = pending, at = pending.verifyAt).phase)
        }
        val foreign = state(change = change().copy(setupId = "home"))
        assertEquals(WidgetVpnPhase.InUse, foreign.phase)
        assertEquals("home", foreign.otherId)
        assertFalse(foreign.accepts(true, null))
        assertTrue(WidgetVpnPolicy.recentlyTapped(now, now - 15L))
        assertFalse(WidgetVpnPolicy.recentlyTapped(now, now - 1_000L))
        assertFalse(WidgetVpnPolicy.recentlyTapped(now, now + 100L))
    }

    @Test fun guidedHandoffCanOnlyContinueTheReservedAction() {
        val idle = state(guided = true)
        assertEquals(WidgetVpnPhase.NeedsApp, idle.phase)
        assertFalse(idle.ownsConnection)
        assertTrue(state(active = true, owner = "work", guided = true).ownsConnection)
        val pending = change(guided = true, minutes = 60)
        val guide = state(change = pending)
        assertEquals(WidgetVpnPhase.NeedsApp, guide.phase)
        assertEquals(pending.startedAt, guide.resumeAt)
        assertTrue(guide.accepts(true, 60))
        assertTrue(state(change = pending.copy(minutes = 120)).accepts(true, 120))
        assertFalse(state().accepts(true, 120))
        assertFalse(guide.accepts(true, 30))
        assertFalse(guide.accepts(false, null))
        // A named tunnel can need confirmation after Android first reports an unattributed VPN.
        assertEquals(WidgetVpnPhase.NeedsApp, state(active = true, change = pending).phase)
        assertEquals(WidgetVpnPhase.InUse, state(active = true, owner = "home", change = pending).phase)
    }

    @Test fun staleHandlesHandoffsAndRapidTapsCannotDispatch() {
        val on = state(active = true, owner = "work")
        assertTrue(on.canDispatch(false, null, 8L, null, false, now, null))
        assertFalse(on.canDispatch(false, null, 7L, null, false, now, null))
        assertFalse(on.canDispatch(false, null, 8L, null, false, now, now - 100))
        val guided = state(change = change(guided = true))
        assertTrue(guided.canDispatch(true, null, null, now, true, now, null))
        assertFalse(guided.canDispatch(true, null, null, null, true, now, null))
        assertFalse(guided.canDispatch(true, null, null, now, false, now, null))
    }

    @Test fun timeoutAndFailureKeepTheRealStateAndDiscardStaleFeedback() {
        val timeout = WidgetVpnNotice("work", setup.vpn, false, null, now, 8L, "timed out", true, true)
        val error = state(true, "work", notice = timeout)
        assertEquals(WidgetVpnPhase.Error, error.phase)
        assertTrue(error.ownsConnection)
        assertTrue(error.guided)
        assertEquals(now, error.resumeAt)
        assertEquals(WidgetVpnPhase.Off, state(notice = timeout).phase)
        assertEquals(WidgetVpnPhase.On, state(true, "work", notice = timeout.copy(vpn = setup.vpn.copy(tunnelName = "old"))).phase)
        assertEquals(WidgetVpnPhase.On, state(true, "work", notice = timeout, at = now + 300_001).phase)
        val turnOn = timeout.copy(on = true, handle = null, needsApp = false, timedOut = false)
        assertEquals(WidgetVpnPhase.Error, state(notice = turnOn).phase)
        assertFalse(state(notice = turnOn).ownsConnection)
    }

    @Test fun unconfiguredSetupsCannotArmTimers() {
        val noVpn = setup.copy(vpn = setup.vpn.copy(required = false))
        val value = WidgetVpnPolicy.derive(noVpn, false, null, null, null, null, false, now)
        assertEquals(WidgetVpnPhase.Disabled, value.phase)
        assertFalse(value.accepts(true, 30))
    }
}
