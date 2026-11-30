package com.kyamoun.escale.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import com.kyamoun.escale.WidgetDashboard
import android.net.Uri
import android.os.Build
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.WidgetBinding
import com.kyamoun.escale.domain.WidgetKind
import kotlinx.serialization.Serializable

@Serializable
internal data class WidgetServiceTarget(val widgetId: Int, val setupId: String, val serviceId: String) {
    fun isBound(context: Context, config: Config): Boolean {
        val binding = WidgetStore(context).get(widgetId) ?: return false
        if (binding.setupId != setupId || binding.kind !in setOf(WidgetKind.Service, WidgetKind.Services) ||
            widgetKind(context, widgetId) != binding.kind) return false
        val setup = config.setups.find { it.id == setupId } ?: return false
        return binding.servicesIn(setup)?.any { it.id == serviceId } == true
    }
}

internal object WidgetIntents {
    const val EXTRA_SERVICE_ID = "widget_service_id"
    private const val OPEN = "com.kyamoun.escale.widget.OPEN"
    private const val REFRESH = "com.kyamoun.escale.widget.REFRESH"
    private const val SCHEME = "escale-widget"

    private fun address(context: Context, id: Int, action: String) = Uri.Builder().scheme(SCHEME)
        .authority(context.packageName).appendPath(id.toString()).appendPath(action)

    fun configure(context: Context, id: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigureActivity::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setData(address(context, id, "configure").build()).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun service(context: Context, id: Int, binding: WidgetBinding, serviceId: String? = null): PendingIntent {
        val data = address(context, id, "open").appendPath(binding.setupId)
        if (serviceId != null) data.appendPath(serviceId)
        val intent = Intent(context, WidgetDashboard::class.java).setAction(OPEN).setData(data.build())
        // Only a collection template accepts a row's fill-in service ID. The explicit recipient,
        // action and bound widget/setup are fixed before handing the token to the launcher.
        val flags = if (serviceId != null) PendingIntent.FLAG_IMMUTABLE
            else if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getActivity(context, id, intent, flags or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun refresh(context: Context, id: Int, binding: WidgetBinding): PendingIntent {
        val intent = Intent(context, WidgetRefreshReceiver::class.java).setAction(REFRESH)
            .setData(address(context, id, "refresh").appendPath(binding.setupId).build())
        return PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun serviceTarget(context: Context, intent: Intent): WidgetServiceTarget? {
        if (intent.component?.className != WidgetDashboard::class.java.name || intent.action != OPEN) return null
        val parts = parts(context, intent, "open") ?: return null
        if (parts.size !in 3..4) return null
        val id = parts[0].toIntOrNull() ?: return null
        val service = parts.getOrNull(3) ?: intent.getStringExtra(EXTRA_SERVICE_ID) ?: return null
        return WidgetServiceTarget(id, parts[2], service)
    }

    fun refreshTarget(context: Context, intent: Intent): Pair<Int, String>? {
        if (intent.action != REFRESH) return null
        val parts = parts(context, intent, "refresh") ?: return null
        if (parts.size != 3) return null
        return (parts[0].toIntOrNull() ?: return null) to parts[2]
    }

    private fun parts(context: Context, intent: Intent, action: String): List<String>? {
        val data = intent.data ?: return null
        if (data.scheme != SCHEME || data.authority != context.packageName) return null
        return data.pathSegments.takeIf { it.getOrNull(1) == action }
    }
}
