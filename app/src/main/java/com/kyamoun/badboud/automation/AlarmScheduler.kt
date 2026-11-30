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
import com.kyamoun.badboud.domain.LeavePolicy
import com.kyamoun.badboud.domain.ScheduleCalendar
import com.kyamoun.badboud.domain.ScheduleEvent
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.VpnSchedule
import com.kyamoun.badboud.vpn.VpnStateMonitor
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.decodeFromString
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
    private var calendar: ScheduleCalendar? = null

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** The engine serializes all calls. A delayed inexact occurrence remains due through app restarts. */
    fun reschedule(resetCalendar: Boolean = false, restore: Boolean = false) {
        if (restore) armed.clear()
        val config = configStore.config.value
        val enabled = config.vpn.required && config.vpn.provider != VpnProviderId.None
        val schedules = config.automation.schedules.filter { enabled && it.enabled }
        val zone = ZoneId.systemDefault()
        val previous = if (resetCalendar) null else calendar ?: try {
            readCalendar(zone)
        } catch (_: IllegalArgumentException) {
            null // Rebuild unreadable alarm metadata from the configured schedules.
        }
        val plan = ScheduleCalendar.plan(schedules, Instant.now(), zone, previous)
        saveCalendar(plan)
        // Retire identities from the per-schedule alarm implementation on an upgrade.
        preferences.getStringSet("schedule_ids", null)?.let { old ->
            old.forEach { cancel(ACTION_SCHEDULE, it) }
            preferences.edit().remove("schedule_ids").apply()
        }
        set(ACTION_SCHEDULE, "calendar", plan.entries.minOfOrNull { it.deadline }, calendar = true)

        val state = stateStore.state.value
        val on = enabled && monitor.state.value.vpnActive
        val idle = config.automation.idleOff
        val idleDeadline = if (on && idle.enabled && !state.scheduledSession &&
            state.quickOffAt == null && state.pendingChange == null) {
            state.keepUntil ?: (maxOf(state.lastActivity, state.lastPromptAt ?: 0L) + idle.minutes * 60_000L)
        } else null
        set(ACTION_IDLE, "idle", idleDeadline)
        val leaveDeadline = if (enabled && config.automation.afterLeave.minutes > 0 &&
            state.leaveCycle?.promptAt == null && state.pendingChange == null) {
            LeavePolicy.alarmAt(state.leaveCycle?.deadline, state.leaveProtectedUntil)
        } else null
        set(ACTION_LEAVE, "leave", leaveDeadline)
        set(ACTION_QUICK_OFF, "quick", state.quickOffAt.takeIf { enabled })
        set(ACTION_VERIFY, "verify", state.pendingChange?.takeUnless { it.guidedTimer }?.verifyAt)
    }

    /** Consume the newest event since the armed deadline. An OFF at the same time wins. */
    fun dueSchedule(): ScheduleEvent? {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val plan = calendar ?: return null
        val event = plan.due(now, zone) ?: return null
        saveCalendar(ScheduleCalendar.plan(plan.entries.map { it.schedule }, now, zone))
        return event
    }

    private fun readCalendar(zone: ZoneId): ScheduleCalendar? {
        return try {
            preferences.getString("occurrences", null)?.let { return Json.decodeFromString<ScheduleCalendar>(it) }
            // Previous releases persisted the zone + schedule list and only its earliest deadline.
            val signature = preferences.getString("calendar", null) ?: return null
            val earliest = preferences.getLong("next", 0L)
            if (!signature.startsWith(zone.id + "[") || earliest <= 0) return null
            val old = Json.decodeFromString<List<VpnSchedule>>(signature.removePrefix(zone.id))
            ScheduleCalendar.plan(old, Instant.ofEpochMilli(earliest - 1), zone)
        } catch (_: IllegalArgumentException) {
            null // Rebuild an unreadable alarm cache from the current config.
        }
    }

    private fun saveCalendar(plan: ScheduleCalendar) {
        if (calendar == plan) return
        preferences.edit().putString("occurrences", Json.encodeToString(plan)).remove("calendar").remove("next").apply()
        calendar = plan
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
        const val ACTION_LEAVE = "com.kyamoun.badboud.LEAVE"
        const val ACTION_QUICK_OFF = "com.kyamoun.badboud.QUICK_OFF"
        const val ACTION_VERIFY = "com.kyamoun.badboud.VERIFY"
        const val ACTION_CONNECT = "com.kyamoun.badboud.CONNECT"
        const val ACTION_DISCONNECT = "com.kyamoun.badboud.DISCONNECT"
        const val ACTION_KEEP = "com.kyamoun.badboud.KEEP"
        const val ACTION_LEAVE_DISCONNECT = "com.kyamoun.badboud.LEAVE_DISCONNECT"
        const val ACTION_LEAVE_KEEP = "com.kyamoun.badboud.LEAVE_KEEP"
        const val ACTION_QUICK = "com.kyamoun.badboud.QUICK"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_PROMPT = "prompt"
    }
}
