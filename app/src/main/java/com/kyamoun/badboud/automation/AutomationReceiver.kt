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

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val services = context.awaitAppServices()
                try {
                    services.automation.handle(intent)
                } catch (failure: Exception) {
                    val config = services.configStore.config.value
                    val id = intent.getStringExtra(AlarmScheduler.EXTRA_SETUP_ID) ?: services.stateStore.state.value.ownerSetupId
                    val setup = config.setups.find { it.id == id } ?: config.activeSetup
                    services.stateStore.log(context.getString(R.string.system), intent.action.orEmpty(),
                        failure.message ?: failure.javaClass.simpleName, setupName = setup.name)
                }
            } catch (failure: Exception) {
                Log.e("Badboud", "Cannot restore automation services", failure)
            } finally { pending.finish() }
        }
    }
}
