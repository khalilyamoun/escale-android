package com.kyamoun.badboud.widget

import android.content.Context
import android.content.Intent
import com.kyamoun.badboud.BuildConfig
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.WidgetKind
import com.kyamoun.badboud.domain.sameTunnelAs
import kotlinx.serialization.Serializable

@Serializable
internal data class WidgetVpnCommand(
    val widgetId: Int, val setupId: String, val vpn: VpnConfig, val on: Boolean,
    val minutes: Int?, val expectedHandle: Long?, val resumeAt: Long?,
) {
    fun isBound(context: Context, config: Config): Boolean {
        val setup = config.setups.find { it.id == setupId } ?: return false
        val binding = WidgetStore(context).get(widgetId) ?: return false
        if (!setup.vpn.required || !setup.vpn.sameTunnelAs(vpn) || binding.kind != widgetKind(context, widgetId) ||
            binding.setupId != setupId || binding.servicesIn(setup) == null) return false
        if (minutes != null && (!on || minutes !in listOf(30, 60, 120))) return false
        return when (binding.kind) {
            WidgetKind.Services, WidgetKind.Vpn -> minutes == null || resumeAt != null
            WidgetKind.Timers -> !on || minutes == 30 || minutes == 60 || resumeAt != null
            else -> false
        }
    }
}

internal const val WIDGET_VPN_ACTION = "com.kyamoun.badboud.widget.VPN"
internal const val WIDGET_VPN_EXTRA = "widgetVpnCommand"

internal fun widgetVpnCommand(intent: Intent?): WidgetVpnCommand? =
    if (intent?.component?.className == "${BuildConfig.APPLICATION_ID}.WidgetDashboard") readVpnCommand(intent) else null

internal fun readVpnCommand(intent: Intent): WidgetVpnCommand? {
    if (intent.action != WIDGET_VPN_ACTION) return null
    val value = intent.getStringExtra(WIDGET_VPN_EXTRA) ?: return null
    return runCatching { ConfigCodec.json.decodeFromString<WidgetVpnCommand>(value) }.getOrNull()
}
