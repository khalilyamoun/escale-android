package com.kyamoun.escale.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.awaitAppServices
import com.kyamoun.escale.domain.*
import kotlinx.coroutines.runBlocking

class WidgetCollectionService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ServiceRows(applicationContext, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
            intent.data?.lastPathSegment)
}

private class ServiceRows(private val context: Context, private val id: Int, private val setupId: String?) :
    RemoteViewsService.RemoteViewsFactory {
    private val store = WidgetStore(context)
    @Volatile private var members: List<Service> = emptyList()
    private var app: AppServices? = null

    override fun onCreate() {}
    override fun onDestroy() { members = emptyList(); app = null }
    override fun getCount() = members.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun hasStableIds() = false
    override fun getItemId(position: Int) = position.toLong()

    override fun onDataSetChanged() {
        val ready = runBlocking { context.awaitAppServices().also { it.probes.loadCached() } }
        app = ready
        val binding = store.get(id)?.takeIf { it.kind == WidgetKind.Services && it.setupId == setupId }
        val setup = ready.configStore.config.value.setups.find { it.id == setupId }
        members = if (binding != null && setup != null && !ready.configStore.recoveryRequired.value)
            binding.servicesIn(setup).orEmpty() else emptyList()
    }

    override fun getViewAt(position: Int): RemoteViews? {
        val ready = app ?: return null
        val rowId = members.getOrNull(position)?.id ?: return null
        val config = ready.configStore.config.value
        val setup = config.setups.find { it.id == setupId } ?: return null
        val binding = store.get(id)?.takeIf { it.kind == WidgetKind.Services && it.setupId == setupId } ?: return null
        if (ready.configStore.recoveryRequired.value) return null
        val service = binding.servicesIn(setup)?.find { it.id == rowId } ?: return null
        val look = widgetAppearance(context, config.appearance)
        val hidden = config.security.enabled && config.security.hideWidgetServiceNames
        val name = if (hidden) context.getString(R.string.widget_hidden_index, position + 1) else service.name
        val face = runBlocking { serviceFace(ready, setup, service, look, hidden, name) }
        return rowViews(context, look, face).apply {
            setOnClickFillInIntent(R.id.widget_row, Intent().putExtra(WidgetIntents.EXTRA_SERVICE_ID, rowId))
        }
    }
}

internal fun readingFor(app: AppServices, setup: Setup, service: Service, checks: Map<String, HealthResult>): StatusReading? {
    val series = app.probes.history.value[setup.id]?.get(service.id)?.takeIf { it.url == service.url &&
        it.configuredPin == service.probeCertificate }
    return serviceStatus(service, setup, series?.samples.orEmpty(), checks[service.checkId],
        setup.id in app.automation.vpnUpSetups(), System.currentTimeMillis())
}
