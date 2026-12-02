package com.kyamoun.escale.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import java.util.Locale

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
            val face = VpnFace(controls.label, context.getString(R.string.widget_pair, setup.name, provider), controls.hint,
                vpnTone(controls.phase), controls.toggle)
            responsive(manager, widgetId, SINGLE_CELL) { vpnViews(context, look, face, it) }
        }
        WidgetKind.Service -> {
            val service = members.single()
            val face = serviceFace(app, setup, service, look, hidden,
                if (hidden) context.getString(R.string.widget_hidden_service) else service.name)
            val click = WidgetIntents.service(context, widgetId, binding, service.id)
            responsive(manager, widgetId, SINGLE_CELL) { serviceViews(context, look, face, it, click) }
        }
        WidgetKind.Services -> collection(app, widgetId, binding, setup, look, hidden)
        WidgetKind.Status -> {
            val face = statusFace(app, setup)
            val click = WidgetIntents.refresh(context, widgetId, binding)
            responsive(manager, widgetId, listOf(SizeF(150f, 90f) to WidgetFit.Short, SizeF(150f, 150f) to WidgetFit.Tall)) {
                statusViews(context, look, face, it, click)
            }
        }
        WidgetKind.Timers -> {
            val face = timersFace(app, widgetId, setup)
            responsive(manager, widgetId, listOf(SizeF(150f, 90f) to WidgetFit.Compact,
                SizeF(150f, 124f) to WidgetFit.Short, SizeF(150f, 170f) to WidgetFit.Tall)) {
                timersViews(context, look, face, it)
            }
        }
    }
}

/** Layouts for a one-cell widget that can widen: the mark alone, the mark over a label, then a row with details. */
private val SINGLE_CELL = listOf(SizeF(40f, 40f) to WidgetFit.Icon, SizeF(40f, 84f) to WidgetFit.Compact,
    SizeF(110f, 40f) to WidgetFit.Wide)

/**
 * Android 12 and later pick the largest layout that fits. Older launchers report a portrait and a landscape size.
 * [fits] is ordered from the smallest layout to the largest.
 */
private fun responsive(manager: AppWidgetManager, id: Int, fits: List<Pair<SizeF, WidgetFit>>,
                       create: (WidgetFit) -> RemoteViews): RemoteViews {
    if (Build.VERSION.SDK_INT >= 31) return RemoteViews(fits.associate { (size, fit) -> size to create(fit) })
    val options = manager.getAppWidgetOptions(id)
    fun pick(width: Int, height: Int) = fits.lastOrNull { (size, _) -> size.width <= width && size.height <= height }?.second
        ?: fits.first().second
    val portrait = pick(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
    val landscape = pick(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
    return if (portrait == landscape) create(portrait) else RemoteViews(create(landscape), create(portrait))
}

internal suspend fun serviceFace(app: AppServices, setup: Setup, service: Service, look: WidgetAppearance,
                                 hidden: Boolean, name: String): ServiceFace {
    val context = app.context
    val reading = readingFor(app, setup, service, app.healthChecker.resultsFor(setup))
    val initial = service.name.trim().let {
        if (it.isEmpty()) "" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase(Locale.ROOT)
    }
    return ServiceFace(name, setup.name, widgetServiceIcon(app, service, look, hidden), framed = service.kind != ServiceKind.App,
        initial = initial, hidden = hidden, status = reading?.status ?: ServiceStatus.Unknown,
        description = context.getString(R.string.q_desc, name, context.describeReading(reading)))
}

internal fun vpnPill(controls: WidgetVpnControls, click: android.app.PendingIntent?) = PillFace(controls.label,
    listOfNotNull(controls.label, controls.hint).joinToString("\n"),
    when {
        controls.phase == WidgetVpnPhase.On -> PillTone.Accent
        click == null -> PillTone.Disabled
        else -> PillTone.Tonal
    }, click)

@Suppress("DEPRECATION") // RemoteViewsService supplies rows on every supported launcher.
private fun collection(app: AppServices, id: Int, binding: WidgetBinding, setup: Setup,
                       look: WidgetAppearance, hidden: Boolean): RemoteViews {
    val context = app.context
    val controls = widgetVpnControls(app, id, setup)
    // Extras are ignored in adapter identity. A privacy change must discard the launcher's old row cache.
    val address = Uri.Builder().scheme("escale-widget").authority(context.packageName).appendPath("collection")
        .appendPath(id.toString()).appendPath(hidden.toString()).appendPath(setup.id).build()
    val adapter = Intent(context, WidgetCollectionService::class.java).setData(address)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    return servicesViews(context, look, setup.name, vpnPill(controls, controls.toggle)).apply {
        setRemoteAdapter(R.id.widget_services_list, adapter)
        setEmptyView(R.id.widget_services_list, R.id.widget_empty)
        setPendingIntentTemplate(R.id.widget_services_list, WidgetIntents.service(context, id, binding))
    }
}
