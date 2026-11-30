package com.kyamoun.badboud.domain

import java.time.Instant
import java.time.ZoneId

internal data class WidgetReading(val level: QualityLevel, val checkedAt: Long?)

internal fun widgetReading(service: Service, settings: QualitySettings, samples: List<Probe>, linked: HealthResult?): WidgetReading? =
    when (service.qualitySource) {
        QualitySource.ServiceProbe -> if (service.probeEnabled && settings.enabled)
            WidgetReading(qualitySummary(samples, settings).level, samples.lastOrNull()?.time) else null
        QualitySource.LinkedCheck -> WidgetReading(when (linked?.up) {
            true -> QualityLevel.Good
            false -> QualityLevel.Unreachable
            null -> QualityLevel.Unknown
        }, linked?.checkedAt?.takeIf { it > 0 })
        null -> null
    }

internal data class WidgetStatus(val reachable: Int, val monitored: Int, val awaiting: Int, val worst: QualityLevel,
                                val checksUp: Int, val checksTotal: Int, val checkedAt: Long?)

internal fun widgetStatus(readings: List<WidgetReading>, checks: List<HealthResult?>): WidgetStatus {
    val measured = readings.filter { it.level != QualityLevel.Unknown }
    return WidgetStatus(measured.count { it.level != QualityLevel.Unreachable }, readings.size,
        readings.size - measured.size, measured.maxOfOrNull { it.level } ?: QualityLevel.Unknown,
        checks.count { it?.up == true }, checks.size, listOfNotNull(
            readings.mapNotNull { it.checkedAt }.maxOrNull(), checks.mapNotNull { it?.checkedAt?.takeIf { at -> at > 0 } }.maxOrNull()
        ).maxOrNull())
}

internal fun nextWidgetSchedule(setup: Setup, now: Instant, zone: ZoneId): ScheduleEvent? {
    if (!setup.vpn.required || setup.vpn.provider == VpnProviderId.None) return null
    return setup.automation.schedules.mapNotNull { schedule ->
        ScheduleMath.nextTrigger(schedule, now, zone)?.let { ScheduleEvent(it, schedule) }
    }.minWithOrNull(compareBy<ScheduleEvent> { it.at }.thenBy { it.schedule.action != VpnAction.Off })
}
