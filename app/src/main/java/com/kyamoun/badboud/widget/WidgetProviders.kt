package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.kyamoun.badboud.awaitAppServices
import com.kyamoun.badboud.domain.WidgetKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VpnWidget : DashboardWidget()
class ServicesWidget : DashboardWidget()
class StatusWidget : DashboardWidget()
class ServiceWidget : DashboardWidget()
class TimersWidget : DashboardWidget()

internal fun widgetProvider(context: Context, kind: WidgetKind) = ComponentName(context, when (kind) {
    WidgetKind.Vpn -> VpnWidget::class.java
    WidgetKind.Services -> ServicesWidget::class.java
    WidgetKind.Status -> StatusWidget::class.java
    WidgetKind.Service -> ServiceWidget::class.java
    WidgetKind.Timers -> TimersWidget::class.java
})

internal fun widgetKind(context: Context, id: Int): WidgetKind? {
    val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider ?: return null
    return WidgetKind.entries.find { widgetProvider(context, it) == provider }
}

abstract class DashboardWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = publish(context, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        publish(context, intArrayOf(id))

    override fun onDeleted(context: Context, ids: IntArray) {
        val store = WidgetStore(context)
        ids.forEach(store::remove)
        publish(context, intArrayOf())
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        WidgetStore(context).remap(oldIds, newIds)
        if (Build.VERSION.SDK_INT >= 30) {
            val manager = AppWidgetManager.getInstance(context)
            val restored = Bundle().apply { putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true) }
            newIds.forEach { manager.updateAppWidgetOptions(it, restored) }
        }
        // AppWidgetProvider dispatches onUpdate with the new IDs after this callback.
    }

    private fun publish(context: Context, ids: IntArray) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                context.awaitAppServices().widgets.update(ids)
            } catch (failure: Exception) {
                Log.w("Badboud", "Could not update widgets", failure)
            } finally {
                result.finish()
            }
        }
    }
}
