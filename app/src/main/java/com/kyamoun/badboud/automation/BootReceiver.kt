package com.kyamoun.badboud.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyamoun.badboud.R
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
                val reason = context.getString(when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED -> R.string.system_restart
                    Intent.ACTION_MY_PACKAGE_REPLACED -> R.string.setup_app_update
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> R.string.system_clock_changed
                    else -> R.string.system
                })
                try {
                    val clockChanged = intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED
                    val error = services.automation.reschedule(clockChanged)
                    if (error == null) {
                        services.configStore.config.value.setups.filter { it.vpn.required }.forEach { setup ->
                            services.stateStore.log(reason, context.getString(R.string.setup_reschedule),
                                context.getString(R.string.setup_alarms_restored), setupName = setup.name)
                        }
                    } else Log.e("Badboud", error)
                } catch (failure: Exception) {
                    services.stateStore.log(reason, context.getString(R.string.setup_reschedule),
                        failure.message ?: failure.javaClass.simpleName, setupName = services.configStore.config.value.activeSetup.name)
                } finally {
                    services.widgets.update()
                }
            } catch (failure: Exception) {
                Log.e("Badboud", "Cannot restore automation services", failure)
            } finally { pending.finish() }
        }
    }
}
