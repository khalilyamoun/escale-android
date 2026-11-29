package com.kyamoun.badboud.domain

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

data class ScheduleEvent(val at: Instant, val schedule: VpnSchedule)

object ScheduleMath {
    fun nextTrigger(schedule: VpnSchedule, now: Instant, zone: ZoneId): Instant? =
        occurrences(schedule, now, zone, 0L..7L).firstOrNull { it > now }

    /** The latest occurrence wins even when Doze delivers several overdue alarms together. */
    fun latestEvent(schedules: List<VpnSchedule>, now: Instant, zone: ZoneId): ScheduleEvent? =
        schedules.mapNotNull { schedule ->
            occurrences(schedule, now, zone, -7L..0L).lastOrNull { it <= now }
                ?.let { ScheduleEvent(it, schedule) }
        }.maxWithOrNull(compareBy<ScheduleEvent> { it.at }.thenBy { it.schedule.action == VpnAction.Off })

    fun scheduledSessionActive(schedules: List<VpnSchedule>, now: Instant, zone: ZoneId): Boolean =
        latestEvent(schedules, now, zone)?.schedule?.action == VpnAction.On

    private fun occurrences(schedule: VpnSchedule, now: Instant, zone: ZoneId, days: LongRange): Sequence<Instant> {
        if (!schedule.enabled || schedule.days.isEmpty()) return emptySequence()
        val time = runCatching { LocalTime.parse(schedule.time) }.getOrNull() ?: return emptySequence()
        val today = now.atZone(zone).toLocalDate()
        return days.asSequence().map { today.plusDays(it) }.filter { it.dayOfWeek in schedule.days }.map {
            // A spring gap moves forward by the gap; the first autumn occurrence fires once.
            it.atTime(time).atZone(zone).withEarlierOffsetAtOverlap().toInstant()
        }
    }
}
