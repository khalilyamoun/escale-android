package com.kyamoun.badboud.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kyamoun.badboud.appServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        receiverScope.launch {
            try {
                // Tailscale's primary and legacy actions each receive their 10-second observation window.
                withTimeout(27_000) { context.appServices.automation.handle(intent) }
            } catch (error: Exception) {
                runCatching {
                    context.appServices.stateStore.log("Receiver", intent.action.orEmpty(),
                        error.message ?: error.javaClass.simpleName)
                }
            } finally { pending.finish() }
        }
    }

    companion object {
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
