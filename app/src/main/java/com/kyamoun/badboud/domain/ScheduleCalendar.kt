package com.kyamoun.badboud.domain

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable
internal data class CalendarEntry(val schedule: VpnSchedule, val deadline: Long)

/** One unconsumed occurrence per enabled schedule, in stable ID order. */
@Serializable
internal data class ScheduleCalendar(val zoneId: String, val entries: List<CalendarEntry>) {
    fun due(now: Instant, zone: ZoneId): ScheduleEvent? {
        val dueSchedules = entries.filter { it.deadline <= now.toEpochMilli() }.map { it.schedule }
        return ScheduleMath.latestEvent(dueSchedules, now, zone)
    }

    companion object {
        fun plan(schedules: List<VpnSchedule>, now: Instant, zone: ZoneId,
                 previous: ScheduleCalendar? = null): ScheduleCalendar {
            val saved = previous?.takeIf { it.zoneId == zone.id }?.entries.orEmpty().associateBy { it.schedule }
            val entries = schedules.sortedBy { it.id }.mapNotNull { schedule ->
                saved[schedule] ?: ScheduleMath.nextTrigger(schedule, now, zone)?.let {
                    CalendarEntry(schedule, it.toEpochMilli())
                }
            }
            return ScheduleCalendar(zone.id, entries)
        }
    }
}
