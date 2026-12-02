package com.kyamoun.escale.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kyamoun.escale.R
import com.kyamoun.escale.quickVpnTimers
import com.kyamoun.escale.awaitAppServices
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
                    services.stateStore.log(context.getString(R.string.system), context.getString(actionLabel(intent)),
                        failure.message ?: failure.javaClass.simpleName, setupName = setup.name)
                }
            } catch (failure: Exception) {
                Log.e("Escale", "Cannot restore automation services", failure)
            } finally { pending.finish() }
        }
    }
    private fun actionLabel(intent: Intent): Int = when (intent.action) {
        AlarmScheduler.ACTION_CONNECT -> R.string.vpn_turn_on
        AlarmScheduler.ACTION_DISCONNECT, AlarmScheduler.ACTION_LEAVE_DISCONNECT, AlarmScheduler.ACTION_QUICK_OFF,
        AlarmScheduler.ACTION_APP_VISIT_OFF ->
            R.string.vpn_turn_off
        AlarmScheduler.ACTION_KEEP -> R.string.idle_ask_again
        AlarmScheduler.ACTION_LEAVE_KEEP -> R.string.keep_on_action
        AlarmScheduler.ACTION_QUICK -> quickVpnTimers.firstOrNull {
            it.first == intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES, 0)
        }?.second ?: R.string.quick_timer
        AlarmScheduler.ACTION_SCHEDULE -> R.string.schedules
        AlarmScheduler.ACTION_IDLE -> R.string.vpn_when_idle
        AlarmScheduler.ACTION_LEAVE, AlarmScheduler.ACTION_APP_VISIT_CHECK -> R.string.vpn_after_leaving
        else -> R.string.check_vpn_state
    }
}
