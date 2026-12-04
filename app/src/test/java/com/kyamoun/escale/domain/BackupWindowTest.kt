package com.kyamoun.escale.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupWindowTest {
    private fun setup(id: String, provider: VpnProviderId, minutes: Int?) = Setup(id, id,
        vpn = VpnConfig(required = provider != VpnProviderId.None, provider = provider),
        automation = Automation(backupWindow = minutes))

    private val home = setup("home", VpnProviderId.Tailscale, 60)
    private val work = setup("work", VpnProviderId.WireGuard, 30)

    @Test fun offByDefaultAndForVpnAppsThatNeedATap() {
        assertNull(Automation().backupWindow)
        assertFalse(BackupWindow.enabled(setup("a", VpnProviderId.Tailscale, null)))
        assertFalse(BackupWindow.enabled(setup("b", VpnProviderId.OpenVpnAndroid, 60)))
        assertFalse(BackupWindow.enabled(setup("c", VpnProviderId.None, 60)))
        assertTrue(BackupWindow.enabled(home))
        assertFalse(BackupWindow.wanted(Config(setups = listOf(setup("home", VpnProviderId.Other, 60)))))
    }

    @Test fun prefersTheActiveSetupThenSetupOrder() {
        assertEquals("work", BackupWindow.target(Config(setups = listOf(home, work), activeSetupId = "work"))?.id)
        val idle = home.copy(automation = Automation())
        assertEquals("work", BackupWindow.target(Config(setups = listOf(idle, work), activeSetupId = "home"))?.id)
    }

    @Test fun turnsOnForTheChosenMinutesOnlyWhenNoVpnIsInUse() {
        val config = Config(setups = listOf(home, work))
        assertEquals(BackupWindow.Decision.TurnOn(home, 60), BackupWindow.decide(config, vpnActive = false, commandPending = false))
        assertEquals(BackupWindow.Decision.VpnInUse, BackupWindow.decide(config, vpnActive = true, commandPending = false))
        assertEquals(BackupWindow.Decision.VpnInUse, BackupWindow.decide(config, vpnActive = false, commandPending = true))
        val off = Config(setups = listOf(home.copy(automation = Automation())))
        assertEquals(BackupWindow.Decision.NothingToDo, BackupWindow.decide(off, vpnActive = false, commandPending = false))
    }

    @Test fun survivesABackupAndRejectsOtherLengths() {
        val config = Config(setups = listOf(home))
        assertEquals(config, ConfigCodec.decode(ConfigCodec.encode(config)))
        assertThrows(IllegalArgumentException::class.java) {
            ConfigCodec.encode(Config(setups = listOf(setup("home", VpnProviderId.Tailscale, 45))))
        }
        assertNull(ConfigCodec.decode("""{"schemaVersion":2,"automation":{"idleOff":{"enabled":false}}}""").automation.backupWindow)
    }
}
