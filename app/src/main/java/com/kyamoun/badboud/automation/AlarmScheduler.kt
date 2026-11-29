package com.kyamoun.badboud.automation

import android.app.AlarmManager
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.ScheduleMath
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnStateMonitor
import java.time.Instant
import java.time.ZoneId

class AlarmScheduler(
    private val context: Context,
    private val configStore: ConfigStore,
    private val stateStore: StateStore,
    private val monitor: VpnStateMonitor,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val preferences = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Rebuild durable alarm identities whenever settings, wall clock or timezone changes. */
    @Synchronized
    fun reschedule() {
        val oldIds = preferences.getStringSet("schedule_ids", emptySet()).orEmpty()
        oldIds.forEach { cancel(ACTION_SCHEDULE, it) }
        val config = configStore.config.value
        if (!config.vpn.required || config.vpn.provider == VpnProviderId.None) {
            preferences.edit().putStringSet("schedule_ids", emptySet()).apply()
            cancelIdle()
            cancel(ACTION_QUICK_OFF, "quick")
            return
        }
        val now = Instant.now()
        val ids = config.automation.schedules.filter { it.enabled }.mapNotNull { schedule ->
            ScheduleMath.nextTrigger(schedule, now, ZoneId.systemDefault())?.also {
                arm(ACTION_SCHEDULE, schedule.id, it.toEpochMilli())
            }?.let { schedule.id }
        }.toSet()
        preferences.edit().putStringSet("schedule_ids", ids).apply()
        val state = stateStore.state.value
        state.quickOffAt?.let { arm(ACTION_QUICK_OFF, "quick", it) }
            ?: cancel(ACTION_QUICK_OFF, "quick")
        val idle = config.automation.idleOff
        if (idle.enabled && monitor.state.value.vpnActive && !state.scheduledSession) {
            val reference = maxOf(state.lastActivity, state.lastPromptAt ?: 0)
            scheduleIdle(state.keepUntil ?: (reference + idle.minutes.coerceAtLeast(1) * 60_000L))
        } else cancelIdle()
    }

    @Synchronized
    fun scheduleIdle(at: Long) = arm(ACTION_IDLE, "idle", at)
    @Synchronized
    fun cancelIdle() = cancel(ACTION_IDLE, "idle")

    @SuppressLint("ScheduleExactAlarm") // Checked immediately and SecurityException has an inexact fallback.
    private fun arm(action: String, id: String, at: Long) {
        val pending = pending(action, id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val trigger = at.coerceAtLeast(System.currentTimeMillis() + 1_000)
        // Exact-alarm access can be revoked between the check and the actual call.
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                return
            } catch (_: SecurityException) { /* Fall through to inexact scheduling. */ }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
    }

    private fun cancel(action: String, id: String) {
        pending(action, id, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
    }

    private fun pending(action: String, id: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, AutomationReceiver::class.java).setAction(action)
                .setData(Uri.Builder().scheme("badboud").authority("alarm")
                    .appendPath(action).appendPath(id).build()).putExtra(EXTRA_ID, id),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val ACTION_SCHEDULE = "com.kyamoun.badboud.SCHEDULE"
        const val ACTION_IDLE = "com.kyamoun.badboud.IDLE"
        const val ACTION_QUICK_OFF = "com.kyamoun.badboud.QUICK_OFF"
        const val ACTION_CONNECT = "com.kyamoun.badboud.CONNECT"
        const val ACTION_DISCONNECT = "com.kyamoun.badboud.DISCONNECT"
        const val ACTION_KEEP = "com.kyamoun.badboud.KEEP"
        const val ACTION_QUICK = "com.kyamoun.badboud.QUICK"
        const val EXTRA_ID = "id"
        const val EXTRA_MINUTES = "minutes"
    }
}
