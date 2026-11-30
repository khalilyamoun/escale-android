package com.kyamoun.escale.vpn

import android.content.Context
import com.kyamoun.escale.domain.VpnConfig
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.vpn.providers.GuidedController
import com.kyamoun.escale.vpn.providers.NoVpnController
import com.kyamoun.escale.vpn.providers.OpenVpnAndroidController
import com.kyamoun.escale.vpn.providers.TailscaleController
import com.kyamoun.escale.vpn.providers.WireGuardController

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
