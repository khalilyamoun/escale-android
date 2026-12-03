package com.kyamoun.escale.automation

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import java.util.Date
import androidx.core.app.NotificationCompat
import com.kyamoun.escale.WidgetDashboard
import com.kyamoun.escale.R
import com.kyamoun.escale.quickVpnTimers
import com.kyamoun.escale.vpn.VpnResult

class NotificationHelper(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(listOf(
            NotificationChannel(AUTOMATION_CHANNEL, context.getString(R.string.vpn_automation_channel),
                NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(ALERTS_CHANNEL, context.getString(R.string.service_alerts_channel),
                NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    fun idlePrompt(setupId: String, setupName: String, minutes: Int, promptAt: Long): Boolean {
        return post(PROMPT_ID, base(context.getString(R.string.idle_prompt_title, minutes)).setSubText(setupName)
            .addAction(action(setupId, context.getString(R.string.vpn_turn_off), AlarmScheduler.ACTION_DISCONNECT, promptAt = promptAt))
            .addAction(action(setupId, context.getString(R.string.idle_ask_again), AlarmScheduler.ACTION_KEEP, promptAt = promptAt))
            .build())
    }

    fun leavePrompt(setupId: String, reason: String, promptAt: Long): Boolean =
        post(LEAVE_PROMPT_ID, base(context.getString(R.string.leave_prompt_title))
            .setContentText(reason)
            .addAction(action(setupId, context.getString(R.string.vpn_turn_off), AlarmScheduler.ACTION_LEAVE_DISCONNECT, promptAt = promptAt))
            .addAction(action(setupId, context.getString(R.string.keep_on_action), AlarmScheduler.ACTION_LEAVE_KEEP, promptAt = promptAt))
            .build())

    /** Shown while an app opened from Escale keeps the VPN on. */
    fun appVisit(setupId: String, name: String, tracksLeaving: Boolean = false): Boolean =
        post(APP_VISIT_ID, base(context.getString(R.string.app_visit_title, name))
            .setContentText(context.getString(if (tracksLeaving) R.string.app_visit_text_tracked else R.string.app_visit_text))
            .setSilent(true).setOngoing(true).setAutoCancel(false)
            .addAction(action(setupId, context.getString(R.string.vpn_turn_off), AlarmScheduler.ACTION_APP_VISIT_OFF))
            .build())

    /**
     * Shown while a home screen shortcut turns on the VPN for an app. It shares the app visit's ID, so
     * "VPN stays on for <app>" replaces it in place once the app opens.
     */
    fun connectingFor(setupName: String, name: String): Boolean =
        post(APP_VISIT_ID, base(context.getString(R.string.shortcut_connecting_title, name)).setSubText(setupName)
            .setProgress(0, 0, true).setSilent(true).setOngoing(true).setAutoCancel(false)
            .build())

    fun turnedOff(setupId: String, setupName: String?, minutes: Int) {
        cancelPrompt()
        post(OFF_ID, base(context.getString(R.string.idle_off_title, minutes)).setSubText(setupName)
            .setSilent(true)
            .addAction(action(setupId, context.getString(R.string.vpn_turn_on), AlarmScheduler.ACTION_CONNECT))
            .build())
    }

    fun timers(setupId: String, setupName: String?, deadline: Long?) {
        cancelOff()
        val title = if (deadline == null) context.getString(R.string.vpn_is_on)
            else context.getString(R.string.quick_timer_title, DateFormat.getTimeFormat(context).format(Date(deadline)))
        val notification = base(title).setSubText(setupName).setSilent(true)
        quickVpnTimers.forEach { (duration, label) ->
            notification.addAction(action(setupId, context.getString(label), AlarmScheduler.ACTION_QUICK, duration))
        }
        post(STATUS_ID, notification.build())
    }

    /** Activity PendingIntent is required here: never launch an activity from an alarm receiver. */
    fun guided(result: VpnResult.NeedsUser): Boolean {
        val intent = Intent(result.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launch = PendingIntent.getActivity(context, 900, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return post(GUIDED_ID, base(context.getString(R.string.vpn_action_needed))
            .setContentText(result.message).setContentIntent(launch)
            .addAction(NotificationCompat.Action.Builder(0,
                context.getString(R.string.open_vpn_action), launch).build()).build())
    }

    fun cancelPrompt() = manager.cancel(PROMPT_ID)
    fun cancelLeavePrompt() = manager.cancel(LEAVE_PROMPT_ID)
    fun cancelGuided() = manager.cancel(GUIDED_ID)
    fun cancelOff() = manager.cancel(OFF_ID)
    fun cancelAppVisit() = manager.cancel(APP_VISIT_ID)
    fun cancelStatus() { manager.cancel(STATUS_ID); manager.cancel(GUIDED_ID) }

    private fun base(title: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, AUTOMATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentIntent(PendingIntent.getActivity(context, 901,
                Intent(context, WidgetDashboard::class.java).putExtra("open_automation", true),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)

    private fun action(setupId: String, label: String, action: String, minutes: Int = 0, promptAt: Long = -1): NotificationCompat.Action {
        val intent = Intent(context, AutomationReceiver::class.java).setAction(action)
            .putExtra(AlarmScheduler.EXTRA_SETUP_ID, setupId)
            .putExtra(AlarmScheduler.EXTRA_MINUTES, minutes)
            .putExtra(AlarmScheduler.EXTRA_PROMPT, promptAt)
        intent.data = Uri.Builder().scheme("escale").authority("prompt")
            .appendPath(setupId).appendPath(promptAt.toString()).build()
        val pending = PendingIntent.getBroadcast(context, minutes, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action.Builder(0, label, pending).build()
    }

    private fun post(id: Int, notification: Notification): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return false
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(AUTOMATION_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        return try {
            manager.notify(id, notification)
            true
        } catch (_: SecurityException) { false }
    }

    companion object {
        const val AUTOMATION_CHANNEL = "vpn_automation"
        const val ALERTS_CHANNEL = "service_alerts"
        private const val PROMPT_ID = 100
        private const val STATUS_ID = 101
        private const val GUIDED_ID = 102
        private const val OFF_ID = 103
        private const val LEAVE_PROMPT_ID = 104
        private const val APP_VISIT_ID = 105
    }
}
