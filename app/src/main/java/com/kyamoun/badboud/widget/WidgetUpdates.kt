package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.content.pm.PackageManager
import android.util.Log
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.WidgetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class WidgetUpdates(private val app: AppServices) {
    private val manager = AppWidgetManager.getInstance(app.context)
    private val store = WidgetStore(app.context)
    private val publishing = Mutex()
    private val displaysServices = MutableStateFlow(false)
    @Volatile private var installed = false

    fun observe() {
        if (!app.context.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS)) return
        app.scope.launch(Dispatchers.IO) {
            update()
            merge(app.configStore.config.map {}, app.configStore.recoveryRequired.map {},
                app.stateStore.state.map {}, app.vpnMonitor.state.map {}, app.probes.history.map {},
                app.healthChecker.results.map {})
                .conflate().collect { if (installed) update() }
        }
        app.scope.launch(Dispatchers.IO) {
            displaysServices.collectLatest { displaying ->
                if (displaying) app.launcherApps.inventory.collect { update() }
            }
        }
    }

    @Suppress("DEPRECATION") // RemoteViewsService adapters need a dataset notification.
    suspend fun update(ids: IntArray? = null) = withContext(Dispatchers.IO) {
        publishing.withLock {
            val widgets = try {
                WidgetKind.entries.associateWith { manager.getAppWidgetIds(widgetProvider(app.context, it)) }
            } catch (unavailable: RuntimeException) {
                Log.w("Badboud", "Could not read launcher widget IDs", unavailable)
                return@withLock
            }
            installed = widgets.values.any { it.isNotEmpty() }
            displaysServices.value = widgets.getValue(WidgetKind.Service).isNotEmpty() ||
                widgets.getValue(WidgetKind.Services).isNotEmpty()
            if (!installed) return@withLock
            val requested = ids?.toSet()
            if (widgets.any { (kind, bound) -> kind in listOf(WidgetKind.Service, WidgetKind.Services, WidgetKind.Status) &&
                    bound.any { requested == null || it in requested } }) app.probes.loadCached()
            for ((kind, bound) in widgets) for (id in bound) {
                if (requested != null && id !in requested) continue
                try {
                    val binding = store.get(id)?.takeIf { it.kind == kind && !app.configStore.recoveryRequired.value }
                    manager.updateAppWidget(id, renderWidget(app, manager, id, kind, binding))
                    if (kind == WidgetKind.Services) manager.notifyAppWidgetViewDataChanged(id, R.id.widget_services_list)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: RuntimeException) {
                    Log.w("Badboud", "Could not render widget $id", failure)
                }
            }
        }
    }
}
