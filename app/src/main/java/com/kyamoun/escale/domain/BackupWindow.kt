package com.kyamoun.escale.domain

/**
 * Backup apps such as Immich or Nextcloud upload in the background and fail while the VPN is off. Once a day,
 * while the phone charges on Wi-Fi and sits unused, Escale turns the VPN on for a set time and off again.
 */
object BackupWindow {
    /** Minutes, matching the fixed timers so the same turn-off path ends the window. Null is off. */
    val choices: List<Int?> = listOf(null, 30, 60, 120)

    /** Only VPN apps Escale can switch without a tap: nobody is there to confirm at night. */
    val providers = setOf(VpnProviderId.Tailscale, VpnProviderId.WireGuard)

    fun enabled(setup: Setup): Boolean = setup.automation.backupWindow != null && setup.vpn.required &&
        setup.vpn.provider in providers

    fun wanted(config: Config): Boolean = config.setups.any(::enabled)

    /** One VPN at a time: the active setup when it has a window, otherwise the first that does. */
    fun target(config: Config): Setup? =
        config.activeSetup.takeIf(::enabled) ?: config.setups.firstOrNull(::enabled)

    sealed interface Decision {
        data class TurnOn(val setup: Setup, val minutes: Int) : Decision
        /** Someone is already using a VPN, or a command is in flight. Leave it alone. */
        data object VpnInUse : Decision
        data object NothingToDo : Decision
    }

    fun decide(config: Config, vpnActive: Boolean, commandPending: Boolean): Decision {
        val setup = target(config) ?: return Decision.NothingToDo
        if (vpnActive || commandPending) return Decision.VpnInUse
        return Decision.TurnOn(setup, setup.automation.backupWindow ?: return Decision.NothingToDo)
    }
}
