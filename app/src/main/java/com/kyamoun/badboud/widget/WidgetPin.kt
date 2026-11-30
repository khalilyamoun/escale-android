package com.kyamoun.badboud.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.kyamoun.badboud.BadboudApp
import com.kyamoun.badboud.awaitAppServices
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.WidgetBinding
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val EXTRA_BINDING = "widget_binding"

internal fun requestWidgetPin(context: Context, binding: WidgetBinding): Boolean {
    val manager = AppWidgetManager.getInstance(context)
    if (!manager.isRequestPinAppWidgetSupported) return false
    // Android supplies EXTRA_APPWIDGET_ID only after the launcher accepts the pin.
    val request = UUID.randomUUID()
    val callback = Intent(context, WidgetPinReceiver::class.java)
        .setData(Uri.Builder().scheme("badboud-widget").authority("pin").appendPath(request.toString()).build())
        .putExtra(EXTRA_BINDING, ConfigCodec.json.encodeToString(WidgetBinding.serializer(), binding))
    val flags = PendingIntent.FLAG_ONE_SHOT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    val success = PendingIntent.getBroadcast(context, request.hashCode(), callback, flags)
    return try {
        manager.requestPinAppWidget(widgetProvider(context, binding.kind), null, success).also { if (!it) success.cancel() }
    } catch (_: RuntimeException) {
        success.cancel()
        false
    }
}

class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val kind = widgetKind(context, id) ?: return
        val json = intent.getStringExtra(EXTRA_BINDING) ?: return
        val binding = runCatching { ConfigCodec.json.decodeFromString(WidgetBinding.serializer(), json) }.getOrNull() ?: return
        if (binding.kind != kind) return
        val result = goAsync()
        (context.applicationContext as BadboudApp).scope.launch(Dispatchers.IO) {
            try {
                if (WidgetStore(context).put(id, binding, onlyIfAbsent = true)) {
                    context.awaitAppServices().widgets.update(intArrayOf(id))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("Badboud", "Could not finish pinning widget", failure)
            } finally {
                result.finish()
            }
        }
    }
}
