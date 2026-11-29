package com.kyamoun.badboud.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnSessionTest {
    @Test fun changingConnectBeforeOpenKeepsTheSameSession() {
        val vpn = VpnConfig(required = true, provider = VpnProviderId.Tailscale)
        assertTrue(vpn.sameTunnelAs(vpn.copy(connectBeforeOpen = true)))
        assertTrue(vpn.sameTunnelAs(vpn.copy(tunnelName = "unused profile", customPackage = "unused.package")))
        assertFalse(vpn.sameTunnelAs(vpn.copy(provider = VpnProviderId.WireGuard)))
    }

    @Test fun onlyTheSelectedProvidersTunnelOrPackageIdentifiesIt() {
        val wireGuard = VpnConfig(provider = VpnProviderId.WireGuard, tunnelName = "home")
        assertTrue(wireGuard.sameTunnelAs(wireGuard.copy(tunnelName = " home ")))
        assertFalse(wireGuard.sameTunnelAs(wireGuard.copy(tunnelName = "work")))
        val openVpn = wireGuard.copy(provider = VpnProviderId.OpenVpnAndroid)
        assertFalse(openVpn.sameTunnelAs(openVpn.copy(tunnelName = "work")))
        val other = VpnConfig(provider = VpnProviderId.Other, customPackage = "com.example.vpn")
        assertFalse(other.sameTunnelAs(other.copy(customPackage = "com.example.different")))
    }

    @Test fun existingOrUnattributedReplacementVpnRequiresGuidance() {
        assertFalse(newCommandConnection(10, 10, null, true))
        assertFalse(newCommandConnection(10, 10, true, true))
        assertFalse(newCommandConnection(10, 20, false, true))
        assertFalse(newCommandConnection(10, 20, null, true))
        assertFalse(newCommandConnection(UNKNOWN_VPN_HANDLE, 20, null, true))
        assertTrue(newCommandConnection(10, 20, true, true))
    }

    @Test fun aNewConnectionAfterDispatchStillHonorsAnExposedOwner() {
        assertFalse(newCommandConnection(null, null, null, true))
        assertFalse(newCommandConnection(null, 20, false, true))
        assertTrue(newCommandConnection(null, 20, true, true))
        assertTrue(newCommandConnection(null, 20, null, true))
        assertFalse(newCommandConnection(null, 20, null, false))
        assertTrue(newCommandConnection(null, 20, true, false))
    }
}
