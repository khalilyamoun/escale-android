package com.kyamoun.badboud.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.ScheduleEvent
import com.kyamoun.badboud.domain.ScheduleMath
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnStateMonitor
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AlarmScheduler(
    private val context: Context,
    private val configStore: ConfigStore,
    private val stateStore: StateStore,
    private val monitor: VpnStateMonitor,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val preferences = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
    private val armed = mutableMapOf<String, Long>()

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** The engine serializes all calls. A delayed inexact occurrence remains due through app restarts. */
    fun reschedule(resetCalendar: Boolean = false, restore: Boolean = false) {
        if (restore) armed.clear()
        val config = configStore.config.value
        val enabled = config.vpn.required && config.vpn.provider != VpnProviderId.None
        val schedules = config.automation.schedules.filter { enabled && it.enabled }
        val zone = ZoneId.systemDefault()
        val signature = zone.id + Json.encodeToString(schedules)
        if (resetCalendar || preferences.getString("calendar", null) != signature) {
            val next = schedules.mapNotNull { ScheduleMath.nextTrigger(it, Instant.now(), zone) }.minOrNull()
            preferences.edit().putString("calendar", signature).putLong("next", next?.toEpochMilli() ?: 0L).apply()
        }
        // Retire identities from the per-schedule alarm implementation on an upgrade.
        preferences.getStringSet("schedule_ids", null)?.let { old ->
            old.forEach { cancel(ACTION_SCHEDULE, it) }
            preferences.edit().remove("schedule_ids").apply()
        }
        set(ACTION_SCHEDULE, "calendar", preferences.getLong("next", 0L).takeIf { it > 0 }, calendar = true)

        val state = stateStore.state.value
        val on = enabled && monitor.state.value.vpnActive
        val idle = config.automation.idleOff
        val idleDeadline = if (on && idle.enabled && !state.scheduledSession &&
            state.quickOffAt == null && state.pendingChange == null) {
            state.keepUntil ?: (maxOf(state.lastActivity, state.lastPromptAt ?: 0L) + idle.minutes * 60_000L)
        } else null
        set(ACTION_IDLE, "idle", idleDeadline)
        set(ACTION_QUICK_OFF, "quick", state.quickOffAt.takeIf { enabled })
        set(ACTION_VERIFY, "verify", state.pendingChange?.verifyAt)
    }

    /** Consume the newest event since the armed deadline. An OFF at the same time wins. */
    fun dueSchedule(): ScheduleEvent? {
        val deadline = preferences.getLong("next", 0L)
        val now = Instant.now()
        if (deadline <= 0 || deadline > now.toEpochMilli()) return null
        val schedules = configStore.config.value.automation.schedules
        val zone = ZoneId.systemDefault()
        val event = ScheduleMath.latestEvent(schedules, now, zone)
        val next = schedules.mapNotNull { ScheduleMath.nextTrigger(it, now, zone) }.minOrNull()
        preferences.edit().putLong("next", next?.toEpochMilli() ?: 0L).apply()
        return event?.takeIf { it.at.toEpochMilli() >= deadline }
    }

    fun delivered(action: String?) { armed.remove(action) }

    private fun set(action: String, id: String, at: Long?, calendar: Boolean = false) {
        if (at == null) {
            if (armed[action] != 0L) cancel(action, id)
            armed[action] = 0L
            return
        }
        if (armed[action] == at) return
        val pending = pending(action, id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val type = if (calendar) AlarmManager.RTC_WAKEUP else AlarmManager.ELAPSED_REALTIME_WAKEUP
        val trigger = if (calendar) at else SystemClock.elapsedRealtime() + (at - System.currentTimeMillis())
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(type, trigger, pending)
                armed[action] = at
                return
            } catch (_: SecurityException) { /* Access may be revoked after the check. */ }
        }
        alarms.setAndAllowWhileIdle(type, trigger, pending)
        armed[action] = at
    }

    private fun cancel(action: String, id: String) {
        pending(action, id, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
    }

    private fun pending(action: String, id: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, AutomationReceiver::class.java).setAction(action)
                .setData(Uri.Builder().scheme("badboud").authority("alarm")
                    .appendPath(action).appendPath(id).build()),
            flags or PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val ACTION_SCHEDULE = "com.kyamoun.badboud.SCHEDULE"
        const val ACTION_IDLE = "com.kyamoun.badboud.IDLE"
        const val ACTION_QUICK_OFF = "com.kyamoun.badboud.QUICK_OFF"
        const val ACTION_VERIFY = "com.kyamoun.badboud.VERIFY"
        const val ACTION_CONNECT = "com.kyamoun.badboud.CONNECT"
        const val ACTION_DISCONNECT = "com.kyamoun.badboud.DISCONNECT"
        const val ACTION_KEEP = "com.kyamoun.badboud.KEEP"
        const val ACTION_QUICK = "com.kyamoun.badboud.QUICK"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_PROMPT = "prompt"
    }
}
