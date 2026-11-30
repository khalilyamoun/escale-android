package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.LeaveCycle
import com.kyamoun.badboud.domain.Setup
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.WidgetVpnNotice
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AutomationSessionTest {
    @Test fun idleSnoozeInvalidatesBothQuestionsAndKeepsTheDepartureDeadline() {
        val idleAt = 10L
        val leave = LeaveCycle(8L, 1L, promptAt = 9L)
        val previous = RuntimeState(pendingPrompt = true, lastPromptAt = idleAt, leaveCycle = leave)
        val snoozed = previous.snoozeIdle(20L, afterLeaveEnabled = true)
        assertFalse(snoozed.pendingPrompt)
        assertNull(snoozed.lastPromptAt)
        assertEquals(leave.copy(promptAt = null), snoozed.leaveCycle)
        assertEquals(20L + 30 * 60_000L, snoozed.keepUntil)
        assertEquals(snoozed.keepUntil, snoozed.leaveHoldUntil)
        assertEquals(snoozed.keepUntil, snoozed.copy(keepUntil = null).leaveProtectedUntil)
        assertNull(previous.snoozeIdle(20L, afterLeaveEnabled = false).leaveHoldUntil)
    }

    @Test fun pendingLeaveRemembersWhichRuleAuthorizedARepeat() {
        val old = """{"vpn":{},"on":false,"trigger":"Leave","startedAt":0,"verifyAt":10,"fromLeave":true}"""
        val pending = Json.decodeFromString(PendingChange.serializer(), old)
        assertNull(pending.leaveDelaySeconds)
        assertFalse(pending.leaveConfirmed)
        assertFalse(pending.fromWidget)
        val approved = pending.copy(leaveDelaySeconds = 30, leaveConfirmed = true)
        assertEquals(approved, Json.decodeFromString(PendingChange.serializer(),
            Json.encodeToString(PendingChange.serializer(), approved)))
    }

    @Test fun widgetVerificationAndTapSurviveRestoringRuntimeState() {
        val vpn = VpnConfig(true, VpnProviderId.WireGuard, "corp")
        val change = PendingChange(vpn, true, "Widget", 100L, 10_100L, setupId = "work", fromWidget = true)
        val pending = RuntimeState(ownerSetupId = "work", lastActivity = 100L, pendingChange = change, lastWidgetTapAt = 100L)
        fun restore(state: RuntimeState) = Json.decodeFromString(RuntimeState.serializer(),
            Json.encodeToString(RuntimeState.serializer(), state))
        assertEquals(pending, restore(pending))
        val failed = pending.copy(pendingChange = null, widgetVpnNotice = WidgetVpnNotice("work", vpn, true,
            null, 10_100L, null, "Timed out", needsApp = true, timedOut = true))
        assertEquals(failed, restore(failed))
        assertNull(failed.forVpnSession(null, null, 10_101L, 0L).widgetVpnNotice)
    }

    @Test fun adoptingAnAlreadyConnectedVpnRecordsItsHandleAndStartsFreshTimers() {
        val work = Setup("work", "Work", VpnConfig(true, VpnProviderId.Tailscale))
        val old = RuntimeState(ownerSetupId = "home", vpnNetworkHandle = 1L, bootCount = 7,
            pendingPrompt = true, quickOffAt = 40L, leaveCycle = LeaveCycle(60L, 1L), scheduledSession = true,
            setupComplete = true)
        val state = old.forVpnSession(work, 8L, 100L, 5000L)
        assertEquals("work", state.ownerSetupId)
        assertEquals(work.vpn, state.ownerVpn)
        assertEquals(8L, state.vpnNetworkHandle)
        assertEquals(100L, state.lastActivity)
        assertEquals(100L, state.vpnSessionStart)
        assertEquals(5000L, state.trafficBytes)
        assertNull(state.quickOffAt)
        assertNull(state.leaveCycle)
        assertFalse(state.scheduledSession)
        assertFalse(state.pendingPrompt)
        assertTrue(state.setupComplete)
        assertEquals(7, state.bootCount)
    }
}
