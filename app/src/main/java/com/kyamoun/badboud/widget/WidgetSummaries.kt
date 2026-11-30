package com.kyamoun.badboud.widget

import android.app.PendingIntent
import android.content.Context
import android.text.format.DateUtils
import android.widget.RemoteViews
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.widgetDeadlines
import com.kyamoun.badboud.domain.*
import java.time.Instant
import java.time.ZoneId

internal fun statusViews(app: AppServices, id: Int, binding: WidgetBinding, setup: Setup, look: WidgetAppearance): RemoteViews {
    val context = app.context
    val checks = app.healthChecker.resultsFor(setup)
    val status = widgetStatus(setup.services.mapNotNull { readingFor(app, setup, it, checks) }, setup.checks.map { checks[it.id] })
    val reach = if (status.monitored == 0) context.getString(R.string.widget_no_monitor)
        else context.getString(R.string.widget_reachable, status.reachable, status.monitored)
    val worst = context.getString(R.string.widget_worst, context.getString(widgetQualityName(status.worst)))
    val quality = if (status.awaiting == 0) worst else context.getString(R.string.widget_awaiting, worst, status.awaiting)
    val health = context.getString(R.string.widget_checks, status.checksUp, status.checksTotal)
    val checked = status.checkedAt?.let { context.getString(R.string.widget_checked, displayTime(context, it)) }
        ?: context.getString(R.string.widget_not_checked)
    return RemoteViews(context.packageName, R.layout.widget_status).apply {
        look.background(this)
        label(R.id.widget_title, setup.name, look.text)
        label(R.id.widget_reachable, reach, look.text)
        label(R.id.widget_worst, quality, look.text)
        label(R.id.widget_checks, health, look.text)
        label(R.id.widget_checked, checked, look.muted)
        setContentDescription(R.id.widget_root, listOf(setup.name, reach, quality, health, checked,
            context.getString(R.string.refresh)).joinToString("\n"))
        setOnClickPendingIntent(R.id.widget_root, WidgetIntents.refresh(context, id, binding))
    }
}

internal fun timerViews(app: AppServices, id: Int, setup: Setup, look: WidgetAppearance): RemoteViews {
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
    return RemoteViews(context.packageName, R.layout.widget_timers).apply {
        look.background(this)
        label(R.id.widget_title, setup.name, look.text)
        label(R.id.widget_vpn_state, controls.label, look.muted)
        setContentDescription(R.id.widget_vpn_state, listOfNotNull(controls.label, controls.hint).joinToString("\n"))
        setOnClickPendingIntent(R.id.widget_vpn_state, controls.handoff)
        setOnClickPendingIntent(R.id.widget_title, controls.handoff)
        label(R.id.widget_schedule, nextLabel, look.text)
        label(R.id.widget_deadlines, deadlines.joinToString("\n").ifEmpty { context.getString(R.string.widget_no_timer) }, look.muted)
        fun button(viewId: Int, description: Int, click: PendingIntent?) {
            setContentDescription(viewId, context.getString(description))
            setTextColor(viewId, if (click == null) look.muted else look.text)
            setOnClickPendingIntent(viewId, click)
        }
        button(R.id.widget_timer30, R.string.keep_on_30_min, controls.timer30)
        button(R.id.widget_timer60, R.string.keep_on_1_hour, controls.timer60)
        button(R.id.widget_off, R.string.vpn_turn_off, controls.off)
    }
}

private fun displayTime(context: Context, at: Long): String {
    val day = if (DateUtils.isToday(at)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    return DateUtils.formatDateTime(context, at, day or DateUtils.FORMAT_SHOW_TIME)
}
