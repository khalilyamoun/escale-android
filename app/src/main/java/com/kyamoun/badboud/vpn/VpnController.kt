package com.kyamoun.badboud.vpn

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnProviderId

enum class Capability { Direct, Guided }

sealed interface VpnResult {
    data object Sent : VpnResult
    data class NeedsUser(val intent: Intent, val message: String) : VpnResult
    data class Failed(val reason: String) : VpnResult
}

interface VpnController {
    val id: VpnProviderId
    val displayName: String
    val packageName: String?
    val capability: Capability
    fun isInstalled(ctx: Context): Boolean = packageName?.let { name ->
        @Suppress("DEPRECATION")
        runCatching { ctx.packageManager.getApplicationInfo(name, 0) }.isSuccess
    } ?: true
    suspend fun connect(ctx: Context): VpnResult
    suspend fun disconnect(ctx: Context): VpnResult
}

fun guidedIntent(context: Context, packageName: String?): Intent =
    packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
        ?: Intent(Settings.ACTION_VPN_SETTINGS)

internal fun guidedVpnAction(context: Context, packageName: String?, on: Boolean, appHint: String): VpnResult.NeedsUser {
    val intent = guidedIntent(context, packageName)
    val hint = if (intent.action == Settings.ACTION_VPN_SETTINGS)
        context.getString(if (on) R.string.android_vpn_on_hint else R.string.android_vpn_off_hint) else appHint
    return VpnResult.NeedsUser(intent, hint)
}

fun Intent.forNewTask(): Intent = addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
