package com.kyamoun.badboud.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyamoun.badboud.awaitAppServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val services = context.awaitAppServices()
                try {
                    services.automation.handle(intent)
                } catch (failure: Exception) {
                    services.stateStore.log("Receiver", intent.action.orEmpty(), failure.message ?: failure.javaClass.simpleName)
                }
            } catch (failure: Exception) {
                Log.e("Badboud", "Cannot restore automation services", failure)
            } finally { pending.finish() }
        }
    }
}
