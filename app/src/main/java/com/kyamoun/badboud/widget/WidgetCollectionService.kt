package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.awaitAppServices
import com.kyamoun.badboud.domain.*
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
        val bitmap = runBlocking { widgetServiceIcon(ready, service, look, hidden) }
        val reading = readingFor(ready, setup, service, ready.healthChecker.resultsFor(setup))
        return RemoteViews(context.packageName, R.layout.widget_row).apply {
            serviceFace(service, name, hidden, look, bitmap, reading)
            setOnClickFillInIntent(R.id.widget_row, Intent().putExtra(WidgetIntents.EXTRA_SERVICE_ID, rowId))
            setContentDescription(R.id.widget_row, context.getString(R.string.q_desc, name, context.describeReading(reading)))
        }
    }
}

internal fun readingFor(app: AppServices, setup: Setup, service: Service, checks: Map<String, HealthResult>): WidgetReading? {
    val series = app.probes.history.value[setup.id]?.get(service.id)?.takeIf { it.url == service.url &&
        it.configuredPin == service.probeCertificate }
    return widgetReading(service, setup.connectionQuality, series?.samples.orEmpty(), checks[service.checkId])
}
