package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.*
import org.junit.Assert.*
import org.junit.Test

class SetupTimerDeadlinesTest {
    private val setup = Setup("a", "Home", VpnConfig(true, VpnProviderId.Tailscale),
        automation = Automation(idleOff = IdleOff(true, minutes = 2), afterLeave = LeaveOff(30)))
    private val state = RuntimeState(ownerSetupId = "a", lastActivity = 1_000, leaveCycle = LeaveCycle(31_000, 5))

    @Test fun idleAndLeaveUseTheSameSnoozeAsTheirAlarms() {
        assertEquals(SetupTimerDeadlines(idle = 121_000, leave = 31_000), state.timerDeadlines(setup, true))
        assertEquals(SetupTimerDeadlines(idle = 200_000, leave = 200_000), state.copy(keepUntil = 200_000).timerDeadlines(setup, true))
        assertEquals(SetupTimerDeadlines(idle = 124_000, leave = 60_000),
            state.copy(lastPromptAt = 4_000, leaveHoldUntil = 60_000).timerDeadlines(setup, true))
    }

    @Test fun fixedTimersAndScheduledConnectionsSuppressIdleOff() {
        assertEquals(SetupTimerDeadlines(quick = 55_000), state.copy(leaveCycle = null, quickOffAt = 55_000).timerDeadlines(setup, true))
        assertNull(state.copy(scheduledSession = true).timerDeadlines(setup, true).idle)
        assertNull(state.timerDeadlines(setup, false).idle)
        assertNull(state.copy(leaveCycle = LeaveCycle(100, 7, promptAt = 100)).timerDeadlines(setup, true).leave)
    }

    @Test fun guidedQuickTimerIsVisibleBeforeConfirmationOnlyForItsOwnSetupAndTunnel() {
        val guided = PendingChange(setup.vpn, on = true, trigger = "widget", startedAt = 10, verifyAt = 50_000,
            setupId = setup.id, timerMinutes = 30, guided = true)
        val live = state.copy(pendingChange = guided, quickOffAt = 50_000)
        assertEquals(SetupTimerDeadlines(quick = 50_000), live.widgetDeadlines(setup, ownsConnection = false))
        assertEquals(SetupTimerDeadlines(), live.widgetDeadlines(setup.copy(id = "b"), ownsConnection = false))
        assertEquals(SetupTimerDeadlines(), live.widgetDeadlines(setup.copy(vpn = VpnConfig(true, VpnProviderId.WireGuard)), false))
        assertEquals(SetupTimerDeadlines(), state.copy(quickOffAt = 50_000).widgetDeadlines(setup, ownsConnection = false))
    }

    @Test fun oneSetupsDeadlinesCannotAppearOnAnother() {
        val live = state.copy(quickOffAt = 60_000)
        assertEquals(SetupTimerDeadlines(), live.timerDeadlines(setup.copy(id = "b"), true))
        assertEquals(SetupTimerDeadlines(), live.timerDeadlines(setup.copy(vpn = VpnConfig()), true))
        assertEquals(SetupTimerDeadlines(), live.timerDeadlines(null, true))
    }
}
