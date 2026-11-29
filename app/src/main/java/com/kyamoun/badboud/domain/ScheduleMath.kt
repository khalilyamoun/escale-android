package com.kyamoun.badboud.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Calendar arithmetic uses the current zone each time; persisted alarms are never a fixed 24h cadence. */
object ScheduleMath {
    fun nextTrigger(schedule: VpnSchedule, now: Instant, zone: ZoneId): Instant? {
        if (!schedule.enabled || schedule.days.isEmpty()) return null
        val time = runCatching { LocalTime.parse(schedule.time) }.getOrNull() ?: return null
        val today = now.atZone(zone).toLocalDate()
        for (day in 0L..7L) {
            val date = today.plusDays(day)
            if (date.dayOfWeek !in schedule.days) continue
            val candidate = occurrence(date, time, zone)
            if (candidate > now) return candidate
        }
        return null
    }

    /** The latest enabled ON/OFF occurrence determines whether a recurring overnight session spans now. */
    fun scheduledSessionActive(schedules: List<VpnSchedule>, now: Instant, zone: ZoneId): Boolean {
        val today = now.atZone(zone).toLocalDate()
        val events = schedules.asSequence().filter { it.enabled && it.days.isNotEmpty() }.flatMap { schedule ->
            val time = runCatching { LocalTime.parse(schedule.time) }.getOrNull()
            if (time == null) emptySequence() else (0L..7L).asSequence().mapNotNull { daysAgo ->
                val date = today.minusDays(daysAgo)
                if (date.dayOfWeek !in schedule.days) null
                else occurrence(date, time, zone).takeIf { it <= now }?.let { it to schedule.action }
            }
        }
        // An OFF wins a tie, making duplicate times deterministic and conservative.
        return events.maxWithOrNull(compareBy<Pair<Instant, VpnAction>> { it.first }.thenBy { it.second == VpnAction.Off })
            ?.second == VpnAction.On
    }

    private fun occurrence(date: LocalDate, time: LocalTime, zone: ZoneId): Instant =
        // atZone moves a nonexistent spring time forward and picks the first autumn occurrence.
        date.atTime(time).atZone(zone).withEarlierOffsetAtOverlap().toInstant()
}
