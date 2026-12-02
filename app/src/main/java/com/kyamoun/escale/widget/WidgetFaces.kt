package com.kyamoun.escale.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.ServiceStatus
import com.kyamoun.escale.domain.WidgetVpnPhase

// What each widget shows, apart from how the app works it out. The faces carry finished strings,
// so these functions only lay them out and can be rendered on their own.

/** How much room the launcher gives a widget. Each kind picks the layouts that fit. */
internal enum class WidgetFit { Icon, Compact, Wide, Short, Tall }


internal enum class VpnTone { On, Off, Busy, Problem, Idle }

internal fun vpnTone(phase: WidgetVpnPhase) = when (phase) {
    WidgetVpnPhase.On -> VpnTone.On
    WidgetVpnPhase.Off -> VpnTone.Off
    WidgetVpnPhase.Connecting, WidgetVpnPhase.TurningOff -> VpnTone.Busy
    WidgetVpnPhase.NeedsApp, WidgetVpnPhase.Error -> VpnTone.Problem
    WidgetVpnPhase.InUse, WidgetVpnPhase.Disabled -> VpnTone.Idle
}

internal data class VpnFace(val label: String, val subtitle: String, val hint: String?, val tone: VpnTone,
                            val toggle: PendingIntent?)

internal enum class PillTone { Accent, Tonal, Disabled }

internal data class PillFace(val label: String, val description: String, val tone: PillTone, val click: PendingIntent?)

internal data class ServiceFace(val name: String, val setupName: String, val icon: Bitmap?, val framed: Boolean,
                                val initial: String, val hidden: Boolean, val status: ServiceStatus, val description: String)

internal data class StatusFace(val title: String, val hero: String, val heroLabel: String, val problem: String,
                               val problemStatus: ServiceStatus, val checks: String?, val checksStatus: ServiceStatus,
                               val checked: String, val description: String)

internal data class TimersFace(val title: String, val state: PillFace, val schedule: String, val deadlines: String,
                               val timer30: PillFace, val timer60: PillFace, val off: PillFace)

/** The VPN widget is the switch: on fills it with the accent, so its state reads from across the room. */
internal fun vpnViews(context: Context, look: WidgetAppearance, face: VpnFace, fit: WidgetFit): RemoteViews {
    val wide = fit == WidgetFit.Wide
    return RemoteViews(context.packageName, if (wide) R.layout.widget_vpn else R.layout.widget_vpn_compact).apply {
        val on = face.tone == VpnTone.On
        look.background(this, when (face.tone) { VpnTone.On -> look.accent; VpnTone.Busy -> look.raised; else -> look.surface })
        val ink = when (face.tone) {
            VpnTone.On -> look.onAccent
            VpnTone.Problem -> look.warning
            VpnTone.Idle -> look.muted
            else -> look.text
        }
        when (face.tone) {
            VpnTone.On -> tint(R.id.widget_knob, look.onAccent, 46)
            VpnTone.Busy -> tint(R.id.widget_knob, look.surface)
            else -> tint(R.id.widget_knob, look.raised)
        }
        tint(R.id.widget_vpn_icon, ink)
        label(R.id.widget_title, face.label, ink)
        setViewVisibility(R.id.widget_title, if (fit == WidgetFit.Icon) View.GONE else View.VISIBLE)
        if (wide) label(R.id.widget_subtitle, face.hint ?: face.subtitle,
            if (on) withAlpha(look.onAccent, 0xCC) else if (face.hint != null) look.warning else look.muted)
        setContentDescription(R.id.widget_root, listOfNotNull(face.subtitle, face.label, face.hint).joinToString("\n"))
        setOnClickPendingIntent(R.id.widget_root, face.toggle)
    }
}

internal fun serviceViews(context: Context, look: WidgetAppearance, face: ServiceFace, fit: WidgetFit,
                          click: PendingIntent?): RemoteViews {
    val wide = fit == WidgetFit.Wide
    return RemoteViews(context.packageName, if (wide) R.layout.widget_service else R.layout.widget_service_compact).apply {
        look.background(this)
        serviceIcon(context, look, face, insetDp = 7)
        label(R.id.widget_title, face.name, look.text)
        setViewVisibility(R.id.widget_title, if (fit == WidgetFit.Icon) View.GONE else View.VISIBLE)
        if (wide) label(R.id.widget_subtitle, face.setupName, look.muted)
        setContentDescription(R.id.widget_root, face.description)
        setOnClickPendingIntent(R.id.widget_root, click)
    }
}

internal fun rowViews(context: Context, look: WidgetAppearance, face: ServiceFace): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_row).apply {
        serviceIcon(context, look, face, insetDp = 6)
        label(R.id.widget_title, face.name, look.text)
        setContentDescription(R.id.widget_row, face.description)
    }

/** Bitmaps from the app list are already shaped. Favicons and monograms sit on a tile so a list reads as one set. */
private fun RemoteViews.serviceIcon(context: Context, look: WidgetAppearance, face: ServiceFace, insetDp: Int) {
    val monogram = face.icon == null && !face.hidden
    val tiled = monogram || face.hidden || face.framed
    setViewVisibility(R.id.widget_tile, if (tiled) View.VISIBLE else View.GONE)
    tint(R.id.widget_tile, look.raised)
    setViewVisibility(R.id.widget_icon, if (monogram) View.GONE else View.VISIBLE)
    setViewVisibility(R.id.widget_initial, if (monogram) View.VISIBLE else View.GONE)
    // Rows are recycled: always replace the previous bitmap, tint and initial.
    if (face.icon != null) setImageViewBitmap(R.id.widget_icon, face.icon) else setImageViewResource(R.id.widget_icon, R.drawable.ic_escale)
    tint(R.id.widget_icon, if (face.hidden) look.muted else Color.TRANSPARENT)
    val inset = if (tiled && !monogram) (insetDp * context.resources.displayMetrics.density).toInt() else 0
    setViewPadding(R.id.widget_icon, inset, inset, inset, inset)
    label(R.id.widget_initial, if (monogram) face.initial else "", look.text)
    tint(R.id.widget_badge, look.surface)
    look.mark(this, R.id.widget_quality, face.status)
}

internal fun servicesViews(context: Context, look: WidgetAppearance, title: String, vpn: PillFace): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_services).apply {
        look.background(this)
        label(R.id.widget_title, title, look.text)
        pill(look, R.id.widget_vpn_button, R.id.widget_vpn_button_pill, R.id.widget_vpn_button_label, vpn)
        label(R.id.widget_empty, context.getString(R.string.no_services), look.muted)
    }

internal fun statusViews(context: Context, look: WidgetAppearance, face: StatusFace, fit: WidgetFit,
                         click: PendingIntent?): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_status).apply {
        look.background(this)
        label(R.id.widget_title, face.title, look.text)
        label(R.id.widget_hero, face.hero, look.text)
        label(R.id.widget_hero_label, face.heroLabel, look.muted)
        setViewVisibility(R.id.widget_details, if (fit == WidgetFit.Tall) View.VISIBLE else View.GONE)
        look.mark(this, R.id.widget_quality, face.problemStatus)
        label(R.id.widget_worst, face.problem, look.text)
        setViewVisibility(R.id.widget_checks_row, if (face.checks == null) View.GONE else View.VISIBLE)
        look.mark(this, R.id.widget_checks_mark, face.checksStatus)
        label(R.id.widget_checks, face.checks.orEmpty(), look.text)
        label(R.id.widget_checked, face.checked, look.muted)
        tint(R.id.widget_refresh, look.muted)
        setContentDescription(R.id.widget_root, face.description)
        setOnClickPendingIntent(R.id.widget_root, click)
    }

internal fun timersViews(context: Context, look: WidgetAppearance, face: TimersFace, fit: WidgetFit): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_timers).apply {
        look.background(this)
        label(R.id.widget_title, face.title, look.text)
        pill(look, R.id.widget_vpn_state, R.id.widget_vpn_state_pill, R.id.widget_vpn_state_label, face.state)
        setOnClickPendingIntent(R.id.widget_title, face.state.click)
        label(R.id.widget_schedule, face.schedule, look.text)
        label(R.id.widget_deadlines, face.deadlines, look.muted)
        setViewVisibility(R.id.widget_body, if (fit == WidgetFit.Compact) View.GONE else View.VISIBLE)
        setViewVisibility(R.id.widget_deadlines, if (fit == WidgetFit.Tall) View.VISIBLE else View.GONE)
        pill(look, R.id.widget_timer30, R.id.widget_timer30_pill, R.id.widget_timer30_label, face.timer30)
        pill(look, R.id.widget_timer60, R.id.widget_timer60_pill, R.id.widget_timer60_label, face.timer60)
        pill(look, R.id.widget_off, R.id.widget_off_pill, R.id.widget_off_label, face.off)
    }

/** A control that looks pressable when it is: accent when it shows the active state, tonal when it acts, faded when it cannot. */
private fun RemoteViews.pill(look: WidgetAppearance, frame: Int, pill: Int, label: Int, face: PillFace) {
    when (face.tone) {
        PillTone.Accent -> { tint(pill, look.accent); label(label, face.label, look.onAccent) }
        PillTone.Tonal -> { tint(pill, look.raised); label(label, face.label, look.text) }
        PillTone.Disabled -> { tint(pill, look.raised, 110); label(label, face.label, look.muted) }
    }
    setContentDescription(frame, face.description)
    setOnClickPendingIntent(frame, face.click)
}

private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
