package com.kyamoun.badboud.domain

data class BannerInput(
    val networkAvailable: Boolean,
    val internetValidated: Boolean = true,
    val vpnRequired: Boolean,
    val vpnOn: Boolean,
    val suggestVpn: Boolean = true,
    val checks: List<HealthResult>,
    val serviceOpenFailed: Boolean = false,
)

enum class Banner { None, Offline, TurnOnVpn, VpnUnresponsive, ServicesDown }

object BannerSelector {
    fun select(input: BannerInput): Banner {
        if (!input.networkAvailable) return Banner.Offline
        val failing = input.checks.count { it.up == false }
        if (input.vpnRequired && !input.vpnOn && input.suggestVpn &&
            (failing > 0 || input.serviceOpenFailed)
        ) return Banner.TurnOnVpn
        if (input.vpnOn && input.checks.isNotEmpty() && failing == input.checks.size) return Banner.VpnUnresponsive
        if (failing > 0) return Banner.ServicesDown
        return Banner.None
    }
}
