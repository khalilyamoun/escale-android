package com.kyamoun.badboud.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyamoun.badboud.awaitAppServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class WidgetVpnReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = readVpnCommand(intent) ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.awaitAppServices()
                app.automation.requestWidgetVpn(command, foreground = false)
                // The engine verifies via its network callback and backed-up alarm after this receiver finishes.
                app.widgets.update(intArrayOf(command.widgetId))
            } catch (failure: Exception) {
                Log.w("Badboud", "Could not dispatch widget VPN action", failure)
            } finally { result.finish() }
        }
    }
}
