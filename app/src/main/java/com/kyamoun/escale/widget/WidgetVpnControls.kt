package com.kyamoun.escale.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kyamoun.escale.WidgetDashboard
import android.net.Uri
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.ConfigCodec
import com.kyamoun.escale.domain.Setup
import com.kyamoun.escale.domain.WidgetVpnPhase

internal data class WidgetVpnControls(
    val label: String, val hint: String?, val phase: WidgetVpnPhase, val ownsConnection: Boolean, val toggle: PendingIntent?,
    val timer30: PendingIntent?, val timer60: PendingIntent?, val off: PendingIntent?, val handoff: PendingIntent?,
)

internal fun widgetVpnControls(app: AppServices, widgetId: Int, setup: Setup): WidgetVpnControls {
    val context = app.context
    val config = app.configStore.config.value
    val state = app.automation.widgetVpn(setup)
    val other = config.setups.find { it.id == state.otherId }
    val label = when (state.phase) {
        WidgetVpnPhase.Disabled -> context.getString(R.string.setup_no_vpn)
        WidgetVpnPhase.Off -> context.getString(R.string.tile_vpn_off)
        WidgetVpnPhase.On -> context.getString(R.string.tile_vpn_on)
        WidgetVpnPhase.Connecting -> context.getString(R.string.widget_vpn_connecting)
        WidgetVpnPhase.TurningOff -> context.getString(R.string.widget_vpn_turning_off)
        WidgetVpnPhase.NeedsApp -> context.getString(R.string.widget_vpn_needs_app)
        WidgetVpnPhase.Error -> context.getString(when {
            state.ownsConnection -> R.string.widget_vpn_error_on
            state.handle != null -> R.string.widget_vpn_error_unconfirmed
            else -> R.string.widget_vpn_error_off
        })
        WidgetVpnPhase.InUse -> if (other == null) context.getString(R.string.widget_vpn_other_connection)
            else context.getString(R.string.widget_vpn_other_setup, other.name)
    }
    val hint = state.detail ?: when (state.phase) {
        WidgetVpnPhase.Error -> context.getString(R.string.widget_vpn_timed_out)
        WidgetVpnPhase.NeedsApp -> context.getString(when {
            state.ownsConnection -> R.string.tile_vpn_on
            state.handle != null -> R.string.provider_unconfirmed
            else -> R.string.tile_vpn_off
        })
        else -> null
    }
    fun click(on: Boolean, minutes: Int? = null): PendingIntent? {
        if (!state.accepts(on, minutes)) return null
        val command = WidgetVpnCommand(widgetId, setup.id, setup.vpn, on, minutes, state.handle,
            state.continuation(on))
        return vpnPendingIntent(context, command, config.security.enabled || state.guided)
    }
    val toggle = state.targetOn?.let { click(it, state.guide?.minutes) }
    return WidgetVpnControls(label, hint, state.phase, state.ownsConnection, toggle, click(true, 30), click(true, 60), click(false),
        toggle.takeIf { state.resumeAt != null })
}

private fun vpnPendingIntent(context: Context, command: WidgetVpnCommand, activity: Boolean): PendingIntent {
    val intent = if (activity) Intent(context, WidgetDashboard::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else Intent(context, WidgetVpnReceiver::class.java)
    intent.action = WIDGET_VPN_ACTION
    intent.data = Uri.Builder().scheme("escale-widget").authority("vpn").appendPath(command.widgetId.toString())
        .appendPath(command.setupId).appendPath(command.on.toString()).appendPath(command.minutes?.toString().orEmpty())
        .appendPath(command.expectedHandle?.toString().orEmpty()).appendPath(command.resumeAt?.toString().orEmpty())
        .appendPath(command.vpn.provider.name).appendPath(command.vpn.tunnelName.orEmpty())
        .appendPath(command.vpn.customPackage.orEmpty()).build()
    intent.putExtra(WIDGET_VPN_EXTRA, ConfigCodec.json.encodeToString(WidgetVpnCommand.serializer(), command))
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    return if (activity) PendingIntent.getActivity(context, command.widgetId, intent, flags)
        else PendingIntent.getBroadcast(context, command.widgetId, intent, flags)
}
