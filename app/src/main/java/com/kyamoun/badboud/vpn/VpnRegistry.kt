package com.kyamoun.badboud.vpn

import android.content.Context
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.providers.GuidedController
import com.kyamoun.badboud.vpn.providers.NoVpnController
import com.kyamoun.badboud.vpn.providers.OpenVpnAndroidController
import com.kyamoun.badboud.vpn.providers.TailscaleController
import com.kyamoun.badboud.vpn.providers.WireGuardController

/** The complete provider list lives here. Add a controller in this one registry. */
class VpnRegistry(private val config: () -> VpnConfig) {
    private val providers: List<VpnController> = listOf(
        TailscaleController(), WireGuardController(config), OpenVpnAndroidController(config),
        GuidedController(VpnProviderId.OpenVpnConnect, "OpenVPN Connect") { "net.openvpn.openvpn" },
        GuidedController(VpnProviderId.Other, "Other VPN app") { config().customPackage },
        NoVpnController(),
    )
    fun get(id: VpnProviderId): VpnController = providers.first { it.id == id }
    fun selected(): VpnController = get(config().provider)
    fun all(context: Context): List<VpnController> = providers.sortedWith(
        compareByDescending<VpnController> { it.packageName != null && it.isInstalled(context) }
            .thenBy { it.id == VpnProviderId.None },
    )
}
