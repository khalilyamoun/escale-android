package com.kyamoun.badboud.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleMathTest {
    private val utc = ZoneId.of("UTC")

    @Test fun reorderingSchedulesRetainsAnOverdueOccurrence() {
        val off = VpnSchedule("off", VpnAction.Off, "08:00")
        val on = VpnSchedule("on", VpnAction.On, "12:00")
        val before = Instant.parse("2026-11-24T07:59:00Z")
        val after = Instant.parse("2026-11-24T08:02:00Z")
        val original = ScheduleCalendar.plan(listOf(off, on), before, utc)
        val reordered = ScheduleCalendar.plan(listOf(on, off), after, utc, original)
        assertEquals(original, reordered)
        assertEquals(ScheduleEvent(Instant.parse("2026-11-24T08:00:00Z"), off), reordered.due(after, utc))
    }

    @Test fun editsKeepOnlyUnchangedEnabledOccurrencesDue() {
        val off = VpnSchedule("off", VpnAction.Off, "08:00")
        val on = VpnSchedule("on", VpnAction.On, "08:01")
        val before = Instant.parse("2026-11-24T07:59:00Z")
        val after = Instant.parse("2026-11-24T08:02:00Z")
        val original = ScheduleCalendar.plan(listOf(off, on.copy(enabled = false)), before, utc)
        val added = ScheduleCalendar.plan(listOf(off, on), after, utc, original)
        assertEquals(off, added.due(after, utc)?.schedule)
        assertNull(ScheduleCalendar.plan(listOf(off.copy(enabled = false), on), after, utc, added).due(after, utc))
        assertNull(ScheduleCalendar.plan(listOf(off.copy(time = "07:30")), after, utc, added).due(after, utc))
    }

    @Test fun selectsTheNextEnabledWeekday() {
        val schedule = VpnSchedule("a", time = "08:00", days = setOf(DayOfWeek.TUESDAY))
        assertEquals(Instant.parse("2026-11-24T08:00:00Z"), ScheduleMath.nextTrigger(schedule, Instant.parse("2026-11-23T23:00:00Z"), utc))
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), ScheduleMath.nextTrigger(schedule, Instant.parse("2026-11-24T08:00:00Z"), utc))
    }

    @Test fun disabledAndEmptySchedulesHaveNoAlarm() {
        val now = Instant.parse("2026-11-23T23:00:00Z")
        assertNull(ScheduleMath.nextTrigger(VpnSchedule("a", enabled = false), now, utc))
        assertNull(ScheduleMath.nextTrigger(VpnSchedule("a", days = emptySet()), now, utc))
        assertNull(ScheduleMath.nextTrigger(VpnSchedule("a", time = "25:99"), now, utc))
    }

    @Test fun springGapMovesToTheFirstCorrespondingValidTime() {
        val schedule = VpnSchedule("a", time = "02:30", days = setOf(DayOfWeek.SUNDAY))
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), ScheduleMath.nextTrigger(schedule, Instant.parse("2026-03-28T22:00:00Z"), ZoneId.of("Europe/Paris")))
    }

    @Test fun autumnOverlapFiresOnlyOnceAtTheEarlierOffset() {
        val schedule = VpnSchedule("a", time = "02:30", days = setOf(DayOfWeek.SUNDAY))
        val zone = ZoneId.of("Europe/Paris")
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), ScheduleMath.nextTrigger(schedule, Instant.parse("2026-10-24T22:00:00Z"), zone))
        assertEquals(Instant.parse("2026-11-01T01:30:00Z"), ScheduleMath.nextTrigger(schedule, Instant.parse("2026-10-25T00:45:00Z"), zone))
    }

    @Test fun changingTimeZoneChangesTheNextCalendarOccurrence() {
        val schedule = VpnSchedule("a", time = "08:00", days = setOf(DayOfWeek.MONDAY))
        val now = Instant.parse("2026-11-23T06:00:00Z")
        assertEquals(Instant.parse("2026-11-23T08:00:00Z"), ScheduleMath.nextTrigger(schedule, now, utc))
        assertEquals(Instant.parse("2026-11-29T23:00:00Z"), ScheduleMath.nextTrigger(schedule, now, ZoneId.of("Asia/Tokyo")))
    }

    @Test fun overnightSessionsStayActiveUntilTheNextOff() {
        val schedules = listOf(VpnSchedule("on", VpnAction.On, "22:00"), VpnSchedule("off", VpnAction.Off, "14:00"))
        assertTrue(ScheduleMath.scheduledSessionActive(schedules, Instant.parse("2026-11-23T23:00:00Z"), utc))
        assertTrue(ScheduleMath.scheduledSessionActive(schedules, Instant.parse("2026-11-24T13:59:00Z"), utc))
        assertFalse(ScheduleMath.scheduledSessionActive(schedules, Instant.parse("2026-11-24T14:00:00Z"), utc))
    }

    @Test fun delayedDeliveryAfterTheMorningOffSkipsTheMissedOvernightOn() {
        val schedules = listOf(VpnSchedule("on", VpnAction.On, "22:00"), VpnSchedule("off", VpnAction.Off, "08:00"))
        assertEquals(ScheduleEvent(Instant.parse("2026-11-24T08:00:00Z"), schedules[1]),
            ScheduleMath.latestEvent(schedules, Instant.parse("2026-11-24T09:00:00Z"), utc))
    }

    @Test fun repeatedAutumnHourDoesNotReplayTheEarlierOn() {
        val schedules = listOf(VpnSchedule("on", VpnAction.On, "02:20"), VpnSchedule("off", VpnAction.Off, "02:45"))
        assertEquals(ScheduleEvent(Instant.parse("2026-10-25T00:45:00Z"), schedules[1]),
            ScheduleMath.latestEvent(schedules, Instant.parse("2026-10-25T01:30:00Z"), ZoneId.of("Europe/Paris")))
    }

    @Test fun offWinsWhenScheduleTimesCollide() {
        val schedules = listOf(VpnSchedule("on", VpnAction.On, "22:00"), VpnSchedule("off", VpnAction.Off, "22:00"))
        assertFalse(ScheduleMath.scheduledSessionActive(schedules, Instant.parse("2026-11-23T23:00:00Z"), utc))
    }
}
