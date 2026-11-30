package com.kyamoun.badboud.vpn.providers

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.CONTROL_TUNNELS
import com.kyamoun.badboud.vpn.Capability
import com.kyamoun.badboud.vpn.VpnController
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.guidedVpnAction

class WireGuardController(private val config: () -> VpnConfig) : VpnController {
    override val id = VpnProviderId.WireGuard
    override val displayName = "WireGuard"
    override val packageName = "com.wireguard.android"
    override val capability = Capability.Direct
    override suspend fun connect(ctx: Context): VpnResult = send(ctx, true)
    override suspend fun disconnect(ctx: Context): VpnResult = send(ctx, false)

    private fun send(ctx: Context, on: Boolean): VpnResult {
        val tunnel = config().tunnelName?.trim()
        if (!isInstalled(ctx)) return fallback(ctx, on)
        if (tunnel.isNullOrEmpty()) return guidance(ctx, on, R.string.wireguard_tunnel_hint)
        if (ctx.checkSelfPermission(CONTROL_TUNNELS) != PackageManager.PERMISSION_GRANTED) {
            return guidance(ctx, on, R.string.wireguard_control_hint)
        }
        return runCatching {
            ctx.sendBroadcast(Intent(
                if (on) "com.wireguard.android.action.SET_TUNNEL_UP"
                else "com.wireguard.android.action.SET_TUNNEL_DOWN",
            ).setPackage(packageName).putExtra("tunnel", tunnel))
            VpnResult.Sent
        }.getOrElse { fallback(ctx, on) }
    }

    fun fallback(ctx: Context, on: Boolean): VpnResult.NeedsUser = guidance(ctx, on, R.string.wireguard_remote_hint)

    private fun guidance(ctx: Context, on: Boolean, message: Int) =
        guidedVpnAction(ctx, packageName, on, ctx.getString(message))
}
