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
    val checks = app.healthChecker.resultsFor(setup)
    val status = widgetStatus(setup.services.mapNotNull { readingFor(app, setup, it, checks) }, setup.checks.map { checks[it.id] })
    val monitored = status.monitored > 0
    val hero = if (monitored) context.getString(R.string.widget_reach_count, status.reachable, status.monitored)
        else context.getString(R.string.widget_no_monitor_hero)
    val word = if (monitored) context.getString(R.string.widget_reach_word) else context.getString(R.string.widget_no_monitor)
    val heroLabel = if (status.awaiting == 0 || !monitored) word else context.getString(R.string.widget_awaiting, word, status.awaiting)
    val worst = context.getString(R.string.widget_worst, context.getString(widgetQualityName(status.worst)))
    // Like Home, the checks line only exists when the setup has checks.
    val health = if (status.checksTotal == 0) null else context.getString(R.string.widget_checks, status.checksUp, status.checksTotal)
    val checked = status.checkedAt?.let { context.getString(R.string.widget_checked, displayTime(context, it)) }
        ?: context.getString(R.string.widget_not_checked)
    val reach = if (monitored) context.getString(R.string.widget_reachable, status.reachable, status.monitored) else word
    return StatusFace(setup.name, hero, heroLabel, worst, status.worst, health, when (status.checksUp) {
            status.checksTotal -> QualityLevel.VeryGood
            0 -> QualityLevel.Unreachable
            else -> QualityLevel.Bad
        }, checked,
        listOfNotNull(setup.name, reach, worst, health, checked, context.getString(R.string.refresh)).joinToString("\n"))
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
