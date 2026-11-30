package com.kyamoun.escale.automation

import android.content.Context
import com.kyamoun.escale.data.RuntimeState
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.LeavePolicy
import com.kyamoun.escale.domain.SetupVpnPolicy
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.domain.VpnConfig
import com.kyamoun.escale.domain.sameTunnelAs
import com.kyamoun.escale.vpn.NetworkState
import com.kyamoun.escale.vpn.VpnRegistry

internal class SetupVpnSession(private val context: Context, private val boot: Int) {
    fun owner(config: Config, state: RuntimeState, network: NetworkState): String? {
        val handle = network.vpnHandle ?: return null
        val matches = config.setups.filter { setup ->
            val verified = state.bootCount == boot && state.verified(setup.vpn, handle, network.vpnOwnerUid)
            val anyVpn = setup.vpn.provider == VpnProviderId.Other && setup.vpn.customPackage == null
            (!anyVpn || config.setups.size == 1 || (verified && state.ownerSetupId == setup.id)) &&
                LeavePolicy.matchesVpn(setup.vpn, verified, ownerMatches(setup.vpn, network))
        }.map { it.id }
        val recorded = config.setups.find { it.id == state.ownerSetupId }
        val sameNetwork = state.bootCount == boot && state.vpnNetworkHandle == handle &&
            recorded != null && state.ownerVpn?.sameTunnelAs(recorded.vpn) == true
        val hidden = if (network.vpnOwnerUid != null) emptyList() else
            config.setups.filter { it.vpn.required && it.vpn.provider != VpnProviderId.None }.map { it.id }
        return SetupVpnPolicy.owner(recorded?.id, sameNetwork, matches, hidden)
    }

    fun packageUid(vpn: VpnConfig): Int? {
        val pkg = VpnRegistry { vpn }.selected().packageName ?: return null
        return runCatching { context.packageManager.getPackageUid(pkg, 0) }.getOrNull()
    }

    fun ownerMatches(vpn: VpnConfig, network: NetworkState): Boolean? {
        val actual = network.vpnOwnerUid ?: return null
        val expected = packageUid(vpn) ?: return null
        return expected == actual
    }
}
