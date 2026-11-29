package com.kyamoun.badboud.vpn.providers

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.Capability
import com.kyamoun.badboud.vpn.VpnController
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.guidedIntent

class TailscaleController : VpnController {
    override val id = VpnProviderId.Tailscale
    override val displayName = "Tailscale"
    override val packageName = "com.tailscale.ipn"
    override val capability = Capability.Direct

    override suspend fun connect(ctx: Context): VpnResult = send(ctx, true, false)
    override suspend fun disconnect(ctx: Context): VpnResult = send(ctx, false, false)

    fun send(ctx: Context, on: Boolean, alternate: Boolean): VpnResult {
        if (!isInstalled(ctx)) return fallback(ctx, on)
        val action = when {
            alternate && on -> "com.tailscale.ipn.VPN_CONNECT"
            alternate -> "com.tailscale.ipn.VPN_DISCONNECT"
            on -> "com.tailscale.ipn.CONNECT_VPN"
            else -> "com.tailscale.ipn.DISCONNECT_VPN"
        }
        return runCatching {
            ctx.sendBroadcast(Intent(action).setComponent(
                ComponentName(packageName, "com.tailscale.ipn.IPNReceiver"),
            ))
            VpnResult.Sent
        }.getOrElse { fallback(ctx, on) }
    }

    fun fallback(ctx: Context, on: Boolean): VpnResult.NeedsUser = VpnResult.NeedsUser(
        guidedIntent(ctx, packageName),
        ctx.getString(if (on) R.string.tailscale_connect_hint else R.string.tailscale_disconnect_hint),
    )
}
