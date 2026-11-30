package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*

internal suspend fun renderWidget(app: AppServices, manager: AppWidgetManager, widgetId: Int, kind: WidgetKind,
                                  binding: WidgetBinding?): RemoteViews {
    val context = app.context
    val config = app.configStore.config.value
    val setup = config.setups.find { it.id == binding?.setupId }
    val look = widgetAppearance(context, config.appearance)
    val members = setup?.let { binding?.servicesIn(it) }
    if (binding == null || kind != binding.kind || setup == null || members == null) {
        return RemoteViews(context.packageName, R.layout.widget_message).apply {
            look.background(this)
            label(R.id.widget_message, context.getString(R.string.widget_removed), look.text)
            setOnClickPendingIntent(R.id.widget_root, WidgetIntents.configure(context, widgetId))
        }
    }
    val hidden = config.security.enabled && config.security.hideWidgetServiceNames
    return when (kind) {
        WidgetKind.Vpn -> {
            val controls = widgetVpnControls(app, widgetId, setup)
            val provider = when (if (setup.vpn.required) setup.vpn.provider else VpnProviderId.None) {
                VpnProviderId.None -> context.getString(R.string.setup_no_vpn)
                VpnProviderId.Other -> context.getString(R.string.setup_other_vpn)
                else -> app.vpnRegistry.get(setup.vpn.provider).displayName
            }
            val subtitle = context.getString(R.string.widget_pair, setup.name, provider)
            sized(manager, widgetId) { wide ->
                RemoteViews(context.packageName, if (wide) R.layout.widget_vpn else R.layout.widget_vpn_compact).apply {
                    look.background(this)
                    if (wide) {
                        setInt(R.id.widget_vpn_icon, "setColorFilter", look.text)
                        setViewVisibility(R.id.widget_vpn_icon, if (controls.hint == null) View.VISIBLE else View.GONE)
                        label(R.id.widget_subtitle, subtitle, look.muted)
                        setViewVisibility(R.id.widget_subtitle, if (controls.hint == null) View.VISIBLE else View.GONE)
                    }
                    label(R.id.widget_title, controls.label, look.text)
                    label(R.id.widget_hint, controls.hint.orEmpty(), look.muted)
                    setViewVisibility(R.id.widget_hint, if (controls.hint == null) View.GONE else View.VISIBLE)
                    setContentDescription(R.id.widget_root, listOfNotNull(subtitle, controls.label, controls.hint).joinToString("\n"))
                    setOnClickPendingIntent(R.id.widget_root, controls.toggle)
                }
            }
        }
        WidgetKind.Service -> {
            val service = members.single()
            val name = if (hidden) context.getString(R.string.widget_hidden_service) else service.name
            val icon = widgetServiceIcon(app, service, look, hidden)
            val reading = readingFor(app, setup, service, app.healthChecker.resultsFor(setup))
            sized(manager, widgetId) { wide ->
                RemoteViews(context.packageName, if (wide) R.layout.widget_service else R.layout.widget_service_compact).apply {
                    look.background(this)
                    serviceFace(service, name, hidden, look, icon, reading)
                    if (wide) label(R.id.widget_subtitle, setup.name, look.muted)
                    setContentDescription(R.id.widget_root, listOf(setup.name, name, context.describeReading(reading)).joinToString("\n"))
                    setOnClickPendingIntent(R.id.widget_root, WidgetIntents.service(context, widgetId, binding, service.id))
                }
            }
        }
        WidgetKind.Services -> collection(app, widgetId, binding, setup, look, hidden)
        WidgetKind.Status -> statusViews(app, widgetId, binding, setup, look)
        WidgetKind.Timers -> timerViews(app, widgetId, setup, look)
    }
}

private fun sized(manager: AppWidgetManager, id: Int, create: (wide: Boolean) -> RemoteViews): RemoteViews {
    if (Build.VERSION.SDK_INT >= 31) return RemoteViews(mapOf(
        SizeF(40f, 40f) to create(false), SizeF(103f, 40f) to create(true)))
    val options = manager.getAppWidgetOptions(id)
    val portraitWide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 103
    val landscapeWide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) >= 103
    return if (portraitWide == landscapeWide) create(portraitWide) else RemoteViews(create(landscapeWide), create(portraitWide))
}

@Suppress("DEPRECATION") // RemoteViewsService supplies rows on every supported launcher.
private fun collection(app: AppServices, id: Int, binding: WidgetBinding, setup: Setup,
                       look: WidgetAppearance, hidden: Boolean): RemoteViews {
    val context = app.context
    val controls = widgetVpnControls(app, id, setup)
    // Extras are ignored in adapter identity. A privacy change must discard the launcher's old row cache.
    val address = Uri.Builder().scheme("badboud-widget").authority(context.packageName).appendPath("collection")
        .appendPath(id.toString()).appendPath(hidden.toString()).appendPath(setup.id).build()
    val adapter = Intent(context, WidgetCollectionService::class.java).setData(address)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    return RemoteViews(context.packageName, R.layout.widget_services).apply {
        look.background(this)
        label(R.id.widget_title, setup.name, look.text)
        label(R.id.widget_vpn_button, controls.label, if (controls.toggle == null) look.muted else look.text)
        setContentDescription(R.id.widget_vpn_button, listOfNotNull(controls.label, controls.hint).joinToString("\n"))
        setOnClickPendingIntent(R.id.widget_vpn_button, controls.toggle)
        label(R.id.widget_empty, context.getString(R.string.no_services), look.muted)
        setRemoteAdapter(R.id.widget_services_list, adapter)
        setEmptyView(R.id.widget_services_list, R.id.widget_empty)
        setPendingIntentTemplate(R.id.widget_services_list, WidgetIntents.service(context, id, binding))
    }
}
