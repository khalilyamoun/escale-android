package com.kyamoun.escale.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetStatusTest {
    private val instant = Instant.parse("2026-11-30T11:00:00Z")
    private val zone = ZoneId.of("Europe/Berlin")

    @Test fun summaryNamesProblemsAndCountsVpnWaitsApart() {
        val readings = listOf(WidgetReading("Photos", ServiceStatus.Up, 10), WidgetReading("Media", ServiceStatus.Slow, 9),
            WidgetReading("Files", ServiceStatus.Down, 11), WidgetReading("Docs", ServiceStatus.Unknown, null),
            WidgetReading("Vault", ServiceStatus.NeedsVpn, null))
        val checks = listOf(StatusReading(ServiceStatus.Up, StatusReason.Answering, checkedAt = 12),
            StatusReading(ServiceStatus.Down, StatusReason.NoReply, checkedAt = 8))
        assertEquals(WidgetStatus(2, 3, 1, 1, listOf("Files"), listOf("Media"), 1, 1, 2, 12), widgetStatus(readings, checks))
        assertEquals(WidgetStatus(0, 0, 0, 0, emptyList(), emptyList(), 0, 0, 0, null), widgetStatus(emptyList(), emptyList()))
    }

    @Test fun evenAUniformCustomPaletteKeepsWidgetTextReadable() {
        val original = BuiltInThemes.byId.getValue("graphite").colors
        for (intensity in 0..255) {
            val hex = "#" + intensity.toString(16).padStart(2, '0').repeat(3)
            val colors = original.copy(surface = hex, text = hex, textMuted = hex, onAccent = hex)
            assertTrue(Contrast.ratio(Contrast.readableOnSurface(colors, hex), hex) >= 4.5)
        }
        assertEquals(original.text, Contrast.readableOnSurface(original, original.text))
    }

    @Test fun upcomingScheduleUsesLocalTimeAndTheSameOffTieBreakAsAutomation() {
        val on = VpnSchedule("on", time = "14:30", days = setOf(DayOfWeek.MONDAY))
        val off = on.copy(id = "off", action = VpnAction.Off)
        val past = on.copy(id = "past", time = "11:00")
        val disabled = on.copy(id = "disabled", time = "12:01", enabled = false)
        val setup = Setup("s", "Home", VpnConfig(true, VpnProviderId.Tailscale),
            automation = Automation(schedules = listOf(past, disabled, on, off)))
        assertEquals(ScheduleEvent(Instant.parse("2026-11-30T13:30:00Z"), off), nextWidgetSchedule(setup, instant, zone))
        assertNull(nextWidgetSchedule(setup.copy(vpn = VpnConfig()), instant, zone))
        assertNull(nextWidgetSchedule(setup.copy(automation = Automation(schedules = listOf(disabled))), instant, zone))
    }
}
