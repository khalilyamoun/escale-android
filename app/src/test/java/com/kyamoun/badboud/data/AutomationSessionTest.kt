package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.LeaveCycle
import com.kyamoun.badboud.domain.Setup
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import org.junit.Assert.*
import org.junit.Test

class AutomationSessionTest {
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
