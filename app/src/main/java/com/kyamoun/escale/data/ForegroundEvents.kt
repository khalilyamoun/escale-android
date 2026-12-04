package com.kyamoun.escale.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.kyamoun.escale.domain.ForegroundEvent

/** Reads Android's foreground events on the device. Nothing leaves the phone. */
internal class ForegroundEvents(private val context: Context) {
    fun granted(): Boolean = context.getSystemService(AppOpsManager::class.java)
        .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    /** Android 10 added the event for a screen that is no longer visible. */
    val reportsStops: Boolean get() = Build.VERSION.SDK_INT >= 29

    fun since(from: Long, now: Long): List<ForegroundEvent> = try {
        val feed = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return emptyList()
        val row = UsageEvents.Event()
        val found = ArrayList<ForegroundEvent>()
        while (feed.hasNextEvent()) {
            feed.getNextEvent(row)
            val type = when (row.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> ForegroundEvent.Type.Resumed
                UsageEvents.Event.MOVE_TO_BACKGROUND -> ForegroundEvent.Type.Paused
                else -> if (Build.VERSION.SDK_INT >= 29 && row.eventType == UsageEvents.Event.ACTIVITY_STOPPED)
                    ForegroundEvent.Type.Stopped else null
            } ?: continue
            found += ForegroundEvent(row.packageName, row.timeStamp, type, row.className)
        }
        found
    } catch (_: SecurityException) { emptyList() }
}
