package com.kyamoun.badboud.vpn.providers

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.Capability
import com.kyamoun.badboud.vpn.VpnController
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.guidedIntent

class OpenVpnAndroidController(private val config: () -> VpnConfig) : VpnController {
    override val id = VpnProviderId.OpenVpnAndroid
    override val displayName = "OpenVPN for Android"
    override val packageName = "de.blinkt.openvpn"
    override val capability = Capability.Guided

    override suspend fun connect(ctx: Context): VpnResult = operation(ctx, true)
    override suspend fun disconnect(ctx: Context): VpnResult = operation(ctx, false)

    private fun operation(ctx: Context, on: Boolean): VpnResult {
        val intent = Intent().setComponent(ComponentName(packageName,
            if (on) "de.blinkt.openvpn.api.ConnectVPN" else "de.blinkt.openvpn.api.DisconnectVPN",
        ))
        if (on) config().tunnelName?.takeIf(String::isNotBlank)?.let {
            intent.putExtra("de.blinkt.openvpn.api.profileName", it)
        }
        @Suppress("DEPRECATION")
        val usable = runCatching {
            val info = ctx.packageManager.getActivityInfo(intent.component!!, 0)
            info.exported && (info.permission.isNullOrBlank() ||
                ctx.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
        }.getOrDefault(false)
        return VpnResult.NeedsUser(
            if (usable) intent else guidedIntent(ctx, packageName),
            ctx.getString(if (on) R.string.openvpn_connect_hint else R.string.openvpn_disconnect_hint),
        )
    }
}

class GuidedController(
    override val id: VpnProviderId,
    override val displayName: String,
    private val configuredPackage: () -> String?,
) : VpnController {
    override val packageName: String? get() = configuredPackage()
    override val capability = Capability.Guided
    override suspend fun connect(ctx: Context): VpnResult = operation(ctx, true)
    override suspend fun disconnect(ctx: Context): VpnResult = operation(ctx, false)
    private fun operation(ctx: Context, on: Boolean): VpnResult = VpnResult.NeedsUser(
        guidedIntent(ctx, packageName), ctx.getString(
            if (on) R.string.guided_connect_hint else R.string.guided_disconnect_hint, displayName,
        ),
    )
}

class NoVpnController : VpnController {
    override val id = VpnProviderId.None
    override val displayName = "None"
    override val packageName: String? = null
    override val capability = Capability.Guided
    override suspend fun connect(ctx: Context): VpnResult =
        VpnResult.Failed(ctx.getString(R.string.no_vpn_provider))
    override suspend fun disconnect(ctx: Context): VpnResult = connect(ctx)
}
