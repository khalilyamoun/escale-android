package com.kyamoun.badboud.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyamoun.badboud.awaitAppServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val services = context.awaitAppServices()
                try {
                    val clockChanged = intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED
                    val error = services.automation.reschedule(clockChanged)
                    if (error == null) services.stateStore.log(intent.action.orEmpty(), "Reschedule", "Alarms restored")
                    else Log.e("Badboud", error)
                } catch (failure: Exception) {
                    services.stateStore.log(intent.action.orEmpty(), "Reschedule failed", failure.message ?: failure.javaClass.simpleName)
                }
            } catch (failure: Exception) {
                Log.e("Badboud", "Cannot restore automation services", failure)
            } finally { pending.finish() }
        }
    }
}
