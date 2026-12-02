package com.kyamoun.escale.widget

import android.app.PendingIntent
import android.content.Context
import android.text.format.DateUtils
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.data.widgetDeadlines
import com.kyamoun.escale.domain.*
import java.time.Instant
import java.time.ZoneId

internal fun statusFace(app: AppServices, setup: Setup): StatusFace {
    val context = app.context
    val config = app.configStore.config.value
    val hidden = config.security.enabled && config.security.hideWidgetServiceNames
    val checks = app.healthChecker.resultsFor(setup)
    val vpnActive = app.vpnMonitor.state.value.vpnActive
    val now = System.currentTimeMillis()
    val readings = setup.services.mapNotNull { service ->
        readingFor(app, setup, service, checks)?.let { WidgetReading(service.name, it.status, it.checkedAt) }
    }
    val checkReadings = setup.checks.map { setup.checkReading(checks[it.id], vpnActive, now) }
    val status = widgetStatus(readings, checkReadings)
    val hero = if (status.checked > 0) context.getString(R.string.widget_reach_count, status.answering, status.checked)
        else context.getString(R.string.widget_no_monitor_hero)
    val word = when {
        status.checked > 0 -> context.getString(R.string.widget_reach_word)
        status.offVpn > 0 && status.pending == 0 -> context.getString(R.string.status_widget_needs_vpn)
        readings.isEmpty() -> context.getString(R.string.widget_no_monitor)
        else -> context.getString(R.string.status_waiting_all)
    }
    val heroLabel = if (status.pending == 0 || status.checked == 0) word else context.getString(R.string.widget_awaiting, word, status.pending)
    // Name what needs attention. With private names on, say how many instead.
    fun list(names: List<String>) = if (hidden) context.getString(R.string.status_count, names.size) else names.joinToString(", ")
    val (problem, problemStatus) = when {
        status.down.isNotEmpty() -> context.getString(R.string.status_list, context.getString(R.string.status_down), list(status.down)) to ServiceStatus.Down
        status.slow.isNotEmpty() -> context.getString(R.string.status_list, context.getString(R.string.status_slow), list(status.slow)) to ServiceStatus.Slow
        status.checked > 0 && status.pending == 0 -> context.getString(R.string.status_all_up) to ServiceStatus.Up
        status.offVpn > 0 && status.checked == 0 -> context.getString(R.string.status_needs_vpn) to ServiceStatus.NeedsVpn
        else -> context.getString(R.string.status_waiting_all) to ServiceStatus.Unknown
    }
    // Like Home, the checks line only exists when the setup has checks.
    val health = if (status.checksTotal == 0) null else context.getString(R.string.widget_checks, status.checksUp, status.checksTotal)
    val checksStatus = when {
        status.checksDown > 0 -> ServiceStatus.Down
        status.checksUp == status.checksTotal -> ServiceStatus.Up
        else -> ServiceStatus.Unknown
    }
    val checked = status.checkedAt?.let { context.getString(R.string.widget_checked, displayTime(context, it)) }
        ?: context.getString(R.string.widget_not_checked)
    val reach = if (status.checked > 0) context.getString(R.string.widget_reachable, status.answering, status.checked) else word
    return StatusFace(setup.name, hero, heroLabel, problem, problemStatus, health, checksStatus, checked,
        listOfNotNull(setup.name, reach, problem, health, checked, context.getString(R.string.refresh)).joinToString("\n"))
}

internal fun timersFace(app: AppServices, id: Int, setup: Setup): TimersFace {
    val context = app.context
    val controls = widgetVpnControls(app, id, setup)
    val next = nextWidgetSchedule(setup, Instant.now(), ZoneId.systemDefault())
    val nextLabel = next?.let { context.getString(if (it.schedule.action == VpnAction.Off) R.string.schedule_off else R.string.schedule_on,
        displayTime(context, it.at.toEpochMilli())) } ?: context.getString(R.string.widget_no_schedule)
    val runtime = app.stateStore.state.value
    val times = runtime.widgetDeadlines(setup, controls.ownsConnection)
    val deadlines = buildList {
        if (controls.ownsConnection && runtime.ownerSetupId == setup.id && (runtime.pendingPrompt || runtime.leaveCycle?.promptAt != null))
            add(context.getString(R.string.widget_waiting_off))
        times.quick?.let { add(context.getString(R.string.widget_quick_deadline, displayTime(context, it))) }
        times.leave?.let { add(context.getString(R.string.widget_leave_deadline, displayTime(context, it))) }
        times.idle?.let { add(context.getString(R.string.widget_idle_deadline, displayTime(context, it))) }
    }
    fun action(label: Int, description: Int, click: PendingIntent?) = PillFace(context.getString(label),
        context.getString(description), if (click == null) PillTone.Disabled else PillTone.Tonal, click)
    return TimersFace(setup.name, vpnPill(controls, controls.handoff), nextLabel,
        deadlines.joinToString("\n").ifEmpty { context.getString(R.string.widget_no_timer) },
        action(R.string.widget_30_min, R.string.keep_on_30_min, controls.timer30),
        action(R.string.widget_1_h, R.string.keep_on_1_hour, controls.timer60),
        action(R.string.off, R.string.vpn_turn_off, controls.off))
}

private fun displayTime(context: Context, at: Long): String {
    val day = if (DateUtils.isToday(at)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    return DateUtils.formatDateTime(context, at, day or DateUtils.FORMAT_SHOW_TIME)
}
