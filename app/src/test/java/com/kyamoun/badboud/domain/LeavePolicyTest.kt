package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeavePolicyTest {
    private val minute = 60_000L
    private val leftAt = 12_345L
    private val setting = LeaveOff(300)
    private val due = LeaveInput(
        now = leftAt + 5 * minute, setting = setting, deadline = LeavePolicy.deadline(leftAt, setting),
        selectedVpnConnected = true, foreground = false, scheduledSession = false, quickTimer = false,
        keepUntil = null, promptAt = null, askBeforeTurningOff = false,
    )
    private val ask = due.copy(askBeforeTurningOff = true)

    @Test fun aLeaveRetryRequiresTheOriginalDelayAndConfirmation() {
        val rule = Automation(afterLeave = LeaveOff(0))
        assertTrue(rule.allowsLeaveRetry(0, confirmed = false))
        assertFalse(rule.allowsLeaveRetry(null, confirmed = false))
        assertFalse(rule.copy(afterLeave = LeaveOff()).allowsLeaveRetry(0, confirmed = false))
        assertFalse(rule.copy(afterLeave = LeaveOff(30)).allowsLeaveRetry(0, confirmed = false))
        val askFirst = rule.copy(askBeforeTurningOff = true)
        assertFalse(askFirst.allowsLeaveRetry(0, confirmed = false))
        assertTrue(askFirst.allowsLeaveRetry(0, confirmed = true))
        assertFalse(rule.allowsLeaveRetry(0, confirmed = true))
    }

    @Test fun savedDeadlineSurvivesEarlyAndLateDelivery() {
        for (minutes in listOf(1, 5, 10)) {
            assertEquals(leftAt + minutes * minute, LeavePolicy.deadline(leftAt, LeaveOff(minutes * 60)))
        }
        assertEquals(leftAt, LeavePolicy.deadline(leftAt, LeaveOff(0)))
        assertEquals(leftAt + 30_000L, LeavePolicy.deadline(leftAt, LeaveOff(30)))
        val immediate = LeaveOff(0)
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(due.copy(now = leftAt, setting = immediate,
            deadline = LeavePolicy.deadline(leftAt, immediate))))
        assertNull(LeavePolicy.deadline(leftAt, LeaveOff()))
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(due.copy(now = due.now - 1)))
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(due))
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(due.copy(now = due.now + 6 * minute)))
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(due.copy(setting = LeaveOff())))
    }

    @Test fun returningOrLosingVpnClearsTheCycleAndASecondDepartureGetsItsOwnDelay() {
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(due.copy(foreground = true)))
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(due.copy(selectedVpnConnected = false)))
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(due.copy(deadline = null)))
        val secondDeparture = due.now - minute
        val next = due.copy(deadline = LeavePolicy.deadline(secondDeparture, setting))
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(next))
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(next.copy(now = secondDeparture + 5 * minute)))
    }

    @Test fun idleAndLeaveEachHonorTheirOwnDeadline() {
        val idle = IdleInput(due.now, leftAt, IdleOff(true, 10), vpnOn = true, askBeforeTurningOff = false)
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(due))
        assertEquals(IdleDecision.Rearm(leftAt + 10 * minute), IdlePolicy.decide(idle))

        val earlier = idle.copy(now = leftAt + minute, idle = idle.idle.copy(minutes = 1))
        assertEquals(IdleDecision.TurnOff, IdlePolicy.decide(earlier))
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(due.copy(now = earlier.now)))
        assertEquals(IdleDecision.Disarm, IdlePolicy.decide(earlier.copy(vpnOn = false)))
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(due.copy(selectedVpnConnected = false)))
    }

    @Test fun aColdReceiverKeepsOnlyTheOriginalOrPendingConnection() {
        val waiting = LeaveCycle(due.now, vpnHandle = null)
        val connected = waiting.copy(vpnHandle = 17L)
        val restored = ConfigCodec.json.decodeFromString<LeaveCycle>(
            ConfigCodec.json.encodeToString(LeaveCycle.serializer(), connected))
        assertEquals(connected, restored.onConnection(17L, connecting = false))
        assertNull(restored.onConnection(18L, connecting = false))
        assertNull(restored.onConnection(null, connecting = false))
        assertNull(waiting.onConnection(17L, connecting = false))
        assertEquals(connected, waiting.onConnection(17L, connecting = true))
    }

    @Test fun asksOnceAndOnlyTheCurrentAnswerApplies() {
        assertEquals(LeaveDecision.Prompt, LeavePolicy.decide(ask))
        val asked = ask.copy(promptAt = ask.now, now = ask.now + 30 * minute)
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(asked))
        for (keep in listOf(false, true)) {
            assertEquals(LeaveDecision.Wait, LeavePolicy.decide(asked, LeaveAnswer(ask.now - 1, keep)))
            assertEquals(LeaveDecision.Wait, LeavePolicy.decide(ask, LeaveAnswer(ask.now, keep)))
            assertEquals(LeaveDecision.Wait, LeavePolicy.decide(ask.copy(selectedVpnConnected = false),
                LeaveAnswer(ask.now, keep)))
        }
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(asked, LeaveAnswer(ask.now, keepOn = true)))
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(asked, LeaveAnswer(ask.now, keepOn = false)))
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(asked.copy(askBeforeTurningOff = false),
            LeaveAnswer(ask.now, keepOn = false)))
    }

    @Test fun protectedSessionOrQuickTimerBlocksEvenAnAcceptedPrompt() {
        val asked = ask.copy(promptAt = ask.now)
        val turnOff = LeaveAnswer(ask.now, keepOn = false)
        for (input in listOf(asked.copy(scheduledSession = true), asked.copy(quickTimer = true),
            asked.copy(foreground = true), asked.copy(selectedVpnConnected = false))) {
            assertEquals(LeaveDecision.Clear, LeavePolicy.decide(input))
            assertEquals(LeaveDecision.Clear, LeavePolicy.decide(input, turnOff))
        }
    }

    @Test fun keepUntilCanExtendTheDeadlineAndAlsoGuardsConfirmation() {
        val until = due.now + 30 * minute
        assertEquals(until, LeavePolicy.alarmAt(due.deadline, until))
        assertEquals(due.deadline, LeavePolicy.alarmAt(due.deadline, due.now - minute))
        assertNull(LeavePolicy.alarmAt(null, until))
        val held = due.copy(keepUntil = until)
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(held))
        assertEquals(LeaveDecision.TurnOff, LeavePolicy.decide(held.copy(now = until)))
        val asked = held.copy(askBeforeTurningOff = true, promptAt = ask.now)
        assertEquals(LeaveDecision.Wait, LeavePolicy.decide(asked, LeaveAnswer(ask.now, keepOn = false)))
        assertEquals(LeaveDecision.Clear, LeavePolicy.decide(asked, LeaveAnswer(ask.now, keepOn = true)))
    }

    @Test fun identifiedOwnerOrVerifiedSessionCanMatchTheSelectedVpn() {
        val vpn = VpnConfig(true, VpnProviderId.Tailscale)
        assertTrue(LeavePolicy.matchesVpn(vpn, verified = false, ownerMatches = true))
        assertFalse(LeavePolicy.matchesVpn(vpn, verified = false, ownerMatches = null))
        assertTrue(LeavePolicy.matchesVpn(vpn, verified = true, ownerMatches = null))
        assertFalse(LeavePolicy.matchesVpn(vpn, verified = true, ownerMatches = false))
        assertFalse(LeavePolicy.matchesVpn(vpn.copy(required = false), verified = true, ownerMatches = true))
        assertFalse(LeavePolicy.matchesVpn(VpnConfig(true, VpnProviderId.None), verified = true, ownerMatches = true))
    }

    @Test fun namedProfilesNeedVerificationAndOnlyAnyVpnAcceptsAnUnknownOwnerByDefault() {
        for (provider in listOf(VpnProviderId.WireGuard, VpnProviderId.OpenVpnAndroid)) {
            val named = VpnConfig(true, provider, tunnelName = "home")
            assertFalse(LeavePolicy.matchesVpn(named, verified = false, ownerMatches = true))
            assertTrue(LeavePolicy.matchesVpn(named, verified = true, ownerMatches = true))
            assertTrue(LeavePolicy.matchesVpn(named.copy(tunnelName = null), verified = false, ownerMatches = true))
        }
        val anyVpn = VpnConfig(true, VpnProviderId.Other)
        assertTrue(LeavePolicy.matchesVpn(anyVpn, verified = false, ownerMatches = null))
        assertFalse(LeavePolicy.matchesVpn(anyVpn.copy(customPackage = "com.example.vpn"),
            verified = false, ownerMatches = null))
    }
}
