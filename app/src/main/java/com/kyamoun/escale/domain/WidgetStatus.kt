package com.kyamoun.escale.domain

import java.time.Instant
import java.time.ZoneId

internal data class WidgetReading(val name: String, val status: ServiceStatus, val checkedAt: Long?)

/** What the Status widget summarizes. Services waiting for the VPN are counted apart: they were not checked. */
internal data class WidgetStatus(
    val answering: Int, val checked: Int, val pending: Int, val offVpn: Int,
    val down: List<String>, val slow: List<String>,
    val checksUp: Int, val checksDown: Int, val checksTotal: Int, val checkedAt: Long?,
)

internal fun widgetStatus(readings: List<WidgetReading>, checks: List<StatusReading>): WidgetStatus {
    fun named(status: ServiceStatus) = readings.filter { it.status == status }.map { it.name }
    val down = named(ServiceStatus.Down)
    val slow = named(ServiceStatus.Slow)
    val up = readings.count { it.status == ServiceStatus.Up }
    return WidgetStatus(up + slow.size, up + slow.size + down.size, readings.count { it.status == ServiceStatus.Unknown },
        readings.count { it.status == ServiceStatus.NeedsVpn }, down, slow,
        checks.count { it.status == ServiceStatus.Up }, checks.count { it.status == ServiceStatus.Down }, checks.size,
        (readings.mapNotNull { it.checkedAt } + checks.mapNotNull { it.checkedAt }).maxOrNull())
}

internal fun nextWidgetSchedule(setup: Setup, now: Instant, zone: ZoneId): ScheduleEvent? {
    if (!setup.vpn.required || setup.vpn.provider == VpnProviderId.None) return null
    return setup.automation.schedules.mapNotNull { schedule ->
        ScheduleMath.nextTrigger(schedule, now, zone)?.let { ScheduleEvent(it, schedule) }
    }.minWithOrNull(compareBy<ScheduleEvent> { it.at }.thenBy { it.schedule.action != VpnAction.Off })
}
