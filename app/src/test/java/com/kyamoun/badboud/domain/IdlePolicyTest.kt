package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdlePolicyTest {
    private val idle = IdleOff(enabled = true, minutes = 30)
    private val period = 30L * 60_000

    private val due = IdleInput(period, 0, idle, vpnOn = true, askBeforeTurningOff = false)

    @Test fun anUnattendedCommandRequiresTheSameEnabledRuleWithoutConfirmation() {
        val rule = Automation(idleOff = idle)
        assertTrue(rule.allowsIdleTurnOff(30))
        assertFalse(rule.allowsIdleTurnOff(60))
        assertFalse(rule.copy(idleOff = idle.copy(enabled = false)).allowsIdleTurnOff(30))
        assertFalse(rule.copy(askBeforeTurningOff = true).allowsIdleTurnOff(30))
    }

    @Test fun earlyAlarmRearmsAtTheActualActivityDeadline() {
        assertEquals(IdleDecision.Rearm(100 + period), IdlePolicy.decide(due.copy(now = 10_000, lastActivity = 100)))
    }

    @Test fun turnsOffOnlyAtTheDeadline() {
        assertEquals(IdleDecision.TurnOff, IdlePolicy.decide(due))
        assertEquals(IdleDecision.Rearm(period), IdlePolicy.decide(due.copy(now = period - 1)))
    }

    @Test fun askingPromptsAndWaitsAnotherPeriodBeforeRepeating() {
        val ask = due.copy(askBeforeTurningOff = true)
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(ask))
        assertEquals(IdleDecision.Rearm(2 * period), IdlePolicy.decide(ask.copy(now = period + 1, lastPromptAt = period)))
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(ask.copy(now = 2 * period, lastPromptAt = period)))
    }

    @Test fun activityInTheForegroundOrTrafficRearmsFromNow() {
        assertEquals(IdleDecision.Rearm(3 * period), IdlePolicy.decide(due.copy(now = 2 * period, foreground = true)))
        assertEquals(IdleDecision.Rearm(3 * period), IdlePolicy.decide(due.copy(now = 2 * period, trafficActive = true)))
    }

    @Test fun scheduledSessionsDisabledPolicyAndVpnOffDisarm() {
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(due.copy(scheduledSession = true)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(due.copy(idle = idle.copy(enabled = false))))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(due.copy(vpnOn = false)))
    }

    @Test fun keepThirtyMinutesOverridesALongerIdlePeriodAndStillHonorsProtection() {
        val keepUntil = 2 * period
        val kept = due.copy(now = keepUntil - 1, lastActivity = period, idle = idle.copy(minutes = 120),
            keepUntil = keepUntil, askBeforeTurningOff = true)
        assertEquals(IdleDecision.Rearm(keepUntil), IdlePolicy.decide(kept))
        assertEquals(IdleDecision.Prompt, IdlePolicy.decide(kept.copy(now = keepUntil)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(kept.copy(scheduledSession = true)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(kept.copy(vpnOn = false)))
    }

    @Test fun backwardsClockJumpDoesNotForceShutdown() {
        assertEquals(IdleDecision.Rearm(500 + period), IdlePolicy.decide(due.copy(now = 500, lastActivity = 1_000)))
    }

    @Test fun trafficThresholdUsesActualElapsedTimeAndHandlesUnsupportedCounters() {
        assertTrue(IdlePolicy.trafficIsActive(0, 200 * 1024, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(0, 200 * 1024 - 1, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(500, 100, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(-1, 100, 60_000))
        assertFalse(IdlePolicy.trafficIsActive(0, 100, 0))
    }
}
