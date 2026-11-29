package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdlePolicyTest {
    private val idle = IdleOff(enabled = true, minutes = 30, mode = IdleMode.Hard)
    private val period = 30L * 60_000

    @Test fun earlyAlarmRearmsAtTheActualActivityDeadline() {
        assertEquals(IdleDecision.Rearm(100 + period), IdlePolicy.decide(IdleInput(10_000, 100, idle, true)))
    }

    @Test fun hardModeTurnsOffOnlyAtTheDeadline() {
        assertEquals(IdleDecision.TurnOff, IdlePolicy.decide(IdleInput(period, 0, idle, true)))
        assertEquals(IdleDecision.Rearm(period), IdlePolicy.decide(IdleInput(period - 1, 0, idle, true)))
    }

    @Test fun safeModePromptsAndWaitsAnotherPeriodBeforeRepeating() {
        val safe = idle.copy(mode = IdleMode.Safe)
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(IdleInput(period, 0, safe, true)))
        assertEquals(IdleDecision.Rearm(2 * period), IdlePolicy.decide(IdleInput(period + 1, 0, safe, true, lastPromptAt = period)))
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(IdleInput(2 * period, 0, safe, true, lastPromptAt = period)))
    }

    @Test fun activityInTheForegroundOrTrafficRearmsFromNow() {
        assertEquals(IdleDecision.Rearm(3 * period), IdlePolicy.decide(IdleInput(2 * period, 0, idle, true, foreground = true)))
        assertEquals(IdleDecision.Rearm(3 * period), IdlePolicy.decide(IdleInput(2 * period, 0, idle, true, trafficActive = true)))
    }

    @Test fun scheduledSessionsDisabledPolicyAndVpnOffDisarm() {
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(IdleInput(period, 0, idle, true, scheduledSession = true)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(IdleInput(period, 0, idle.copy(enabled = false), true)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(IdleInput(period, 0, idle, false)))
    }

    @Test fun keepThirtyMinutesOverridesALongerIdlePeriodAndStillHonorsProtection() {
        val keepUntil = 2 * period
        val safe = idle.copy(minutes = 120, mode = IdleMode.Safe)
        val kept = IdleInput(keepUntil - 1, period, safe, true, keepUntil = keepUntil)
        assertEquals(IdleDecision.Rearm(keepUntil), IdlePolicy.decide(kept))
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(kept.copy(now = keepUntil)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(kept.copy(scheduledSession = true)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(kept.copy(vpnOn = false)))
    }

    @Test fun backwardsClockJumpDoesNotForceShutdown() {
        assertEquals(IdleDecision.Rearm(500 + period), IdlePolicy.decide(IdleInput(500, 1_000, idle, true)))
    }

    @Test fun trafficThresholdUsesActualElapsedTimeAndHandlesUnsupportedCounters() {
        assertTrue(IdlePolicy.trafficIsActive(0, 200 * 1024, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(0, 200 * 1024 - 1, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(500, 100, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(-1, 100, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(0, 100, 0))
    }
}
