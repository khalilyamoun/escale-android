package com.kyamoun.badboud.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetStatusTest {
    private val settings = QualitySettings()
    private val service = Service("service", "Photos", "https://photos.lan")
    private val instant = Instant.parse("2026-11-30T11:00:00Z")
    private val zone = ZoneId.of("Europe/Berlin")

    @Test fun unknownReadingsArePendingAndDoNotHideMeasuredWorst() {
        val up = WidgetReading(QualityLevel.Average, 10)
        val down = WidgetReading(QualityLevel.Unreachable, 9)
        val pending = WidgetReading(QualityLevel.Unknown, null)
        val checks = listOf(HealthResult("a", true, 100, 11, 10), HealthResult("b", false, null, 12, 12), null)
        assertEquals(WidgetStatus(1, 3, 1, QualityLevel.Unreachable, 1, 3, 12),
            widgetStatus(listOf(pending, down, up), checks))
        assertEquals(WidgetStatus(0, 0, 0, QualityLevel.Unknown, 0, 0, null), widgetStatus(emptyList(), emptyList()))
    }

    @Test fun unmonitoredAndUnmeasuredServicesAreDistinguished() {
        assertNull(widgetReading(service.copy(probeEnabled = false), settings, emptyList(), null))
        assertNull(widgetReading(service, settings.copy(enabled = false), emptyList(), null))
        val app = service.copy(kind = ServiceKind.App, url = "")
        assertNull(widgetReading(app, settings, emptyList(), null))
        assertEquals(WidgetReading(QualityLevel.Unknown, null), widgetReading(service, settings, emptyList(), null))
        val probe = Probe(15, LinkRoute(false, LinkNetwork.Wifi), latencyMs = 300)
        assertEquals(WidgetReading(QualityLevel.Average, 15), widgetReading(service, settings, listOf(probe), null))
        val linked = app.copy(checkId = "a")
        val down = HealthResult("a", false, null, 20, 19)
        assertEquals(WidgetReading(QualityLevel.Unreachable, 20), widgetReading(linked, settings.copy(enabled = false), emptyList(), down))
        assertEquals(WidgetReading(QualityLevel.Good, 20), widgetReading(linked, settings, emptyList(), down.copy(up = true)))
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
