package com.kyamoun.badboud.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kyamoun.badboud.appServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                context.appServices.vpnMonitor.refresh()
                context.appServices.automation.reschedule()
                context.appServices.stateStore.log(intent.action.orEmpty(), "Reschedule", "Alarms restored")
            } catch (error: Exception) {
                runCatching {
                    context.appServices.stateStore.log(intent.action.orEmpty(), "Reschedule failed",
                        error.message ?: error.javaClass.simpleName)
                }
            } finally { pending.finish() }
        }
    }
}
