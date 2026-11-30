package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class SetupVpnPolicyTest {
    @Test fun choosingNoVpnPausesTheConnectionAndAnotherAppGetsItsOwnTunnel() {
        val vpn = VpnConfig(true, VpnProviderId.WireGuard, tunnelName = "home", connectBeforeOpen = true)
        val paused = vpn.withProvider(VpnProviderId.None)
        assertFalse(paused.required)
        assertEquals(vpn, paused.withProvider(VpnProviderId.WireGuard))
        assertEquals(VpnConfig(true, VpnProviderId.OpenVpnAndroid, connectBeforeOpen = true),
            paused.withProvider(VpnProviderId.OpenVpnAndroid))
        val custom = VpnConfig(true, VpnProviderId.Other, customPackage = "example.vpn")
        assertEquals(custom, custom.withProvider(VpnProviderId.Tailscale).withProvider(VpnProviderId.Other))
    }

    @Test fun twoSetupsUsingOneProviderNeedAnOwnerForThisNetwork() {
        val matches = listOf("home", "work")
        assertNull(SetupVpnPolicy.owner(null, false, matches))
        assertEquals("work", SetupVpnPolicy.owner("work", true, matches))
        assertNull(SetupVpnPolicy.owner("work", false, matches))
    }

    @Test fun externalNetworkIsUsableOnlyWhenItIdentifiesOneSetup() {
        assertNull(SetupVpnPolicy.owner("home", true, emptyList()))
        assertEquals("work", SetupVpnPolicy.owner("home", false, listOf("work")))
        assertEquals("work", SetupVpnPolicy.owner(null, false, listOf("work")))
    }

    @Test fun differentOffEventsCannotEndTheOwnersSession() {
        for (foreground in listOf(true, false)) {
            assertFalse(SetupVpnPolicy.mayCommand("work", false, foreground, true, "home", null))
            assertFalse(SetupVpnPolicy.mayCommand("work", false, foreground, true, null, null))
            assertTrue(SetupVpnPolicy.mayCommand("work", false, foreground, true, "work", null))
        }
    }

    @Test fun anExplicitConnectCanUseAnUnattributedVpnButNeverPreemptsAnotherSetup() {
        assertFalse(SetupVpnPolicy.mayCommand("work", true, true, true, "home", null))
        assertTrue(SetupVpnPolicy.mayCommand("work", true, true, true, null, null))
        assertFalse(SetupVpnPolicy.mayCommand("work", true, true, false, null, "home"))
        assertFalse(SetupVpnPolicy.mayCommand("work", true, false, true, "home", null))
        assertFalse(SetupVpnPolicy.mayCommand("work", true, false, true, null, null))
        assertFalse(SetupVpnPolicy.mayCommand("work", true, false, false, null, "home"))
        assertTrue(SetupVpnPolicy.mayCommand("work", true, false, false, null, null))
    }

    @Test fun aPendingConnectCanOnlyBeStoppedByItsOwnSetup() {
        assertFalse(SetupVpnPolicy.mayCommand("work", false, false, false, null, "home"))
        assertTrue(SetupVpnPolicy.mayCommand("work", false, false, false, null, "work"))
    }

    @Test fun delayedSchedulesRunInTimeOrderAndEqualTimeKeepsSetupOrder() {
        val home = SetupVpnAlarm("home", 20, VpnSchedule("same"))
        val work = SetupVpnAlarm("work", 20, VpnSchedule("same"))
        val lab = SetupVpnAlarm("lab", 10, VpnSchedule("other"))
        assertEquals(listOf(lab, work, home), orderedVpnAlarms(listOf(work, lab, home), null))
    }

    @Test fun aQuickExpiryOnlyCompetesWithItsOwnCalendar() {
        val home = SetupVpnAlarm("home", 20, VpnSchedule("on"))
        val work = SetupVpnAlarm("work", 25, VpnSchedule("off", VpnAction.Off))
        val expiry = SetupVpnAlarm("home", 20, null)
        assertEquals(listOf(expiry, work), orderedVpnAlarms(listOf(home, work), expiry))
        assertEquals(listOf(home, work), orderedVpnAlarms(listOf(home, work), expiry.copy(at = 15)))
    }

    @Test fun hiddenOwnerFallsBackToTheOnlyVpnSetupOrTheLastOwnerOfThisNetwork() {
        assertEquals("home", SetupVpnPolicy.owner(null, false, emptyList(), listOf("home")))
        assertNull(SetupVpnPolicy.owner(null, false, emptyList(), listOf("home", "work")))
        assertEquals("work", SetupVpnPolicy.owner("work", true, emptyList(), listOf("home", "work")))
        assertNull(SetupVpnPolicy.owner("work", false, emptyList(), listOf("home", "work")))
        assertEquals("work", SetupVpnPolicy.owner(null, false, listOf("work"), listOf("home")))
        assertNull(SetupVpnPolicy.owner(null, false, listOf("home", "work"), listOf("home")))
    }
}
