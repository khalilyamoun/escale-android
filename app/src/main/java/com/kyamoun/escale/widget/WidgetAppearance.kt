package com.kyamoun.escale.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.RemoteViews
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*

/** The theme's colors, resolved once per render so every widget draws from the same palette. */
internal class WidgetAppearance(val theme: Theme) {
    private val colors = theme.colors
    val surface = Color.parseColor(colors.surface)
    val raised = Color.parseColor(colors.surfaceRaised)
    val text = Color.parseColor(Contrast.readableOnSurface(colors, colors.text))
    val muted = Color.parseColor(Contrast.readableOnSurface(colors, colors.textMuted))
    val warning = Color.parseColor(Contrast.readableOnSurface(colors, colors.warning))
    val accent = Color.parseColor(colors.accent)
    /** An imported theme can pair an accent with an unreadable label. Fall back to white or black, whichever reads. */
    val onAccent = Color.parseColor(if (Contrast.ratio(colors.onAccent, colors.accent) >= 4.5) colors.onAccent
        else listOf("#FFFFFF", "#000000").maxBy { Contrast.ratio(it, colors.accent) })

    fun quality(level: QualityLevel) = Color.parseColor(when (level) {
        QualityLevel.VeryGood -> colors.qualityVeryGood
        QualityLevel.Good -> colors.qualityGood
        QualityLevel.Average -> colors.qualityAverage
        QualityLevel.Bad -> colors.qualityBad
        QualityLevel.VeryBad -> colors.qualityVeryBad
        QualityLevel.Unreachable -> colors.unreachable
        QualityLevel.Unknown -> colors.statusUnknown
    })

    fun background(views: RemoteViews, color: Int = surface) = views.tint(android.R.id.background, color)

    /** A dot for a measured level, a cross for unreachable and a ring for unknown, so the mark never depends on color alone. */
    fun mark(views: RemoteViews, id: Int, level: QualityLevel) {
        views.setImageViewResource(id, when (level) {
            QualityLevel.Unreachable -> R.drawable.widget_cross
            QualityLevel.Unknown -> R.drawable.widget_ring
            else -> R.drawable.widget_dot
        })
        views.tint(id, quality(level))
    }
}

internal fun widgetAppearance(context: Context, appearance: Appearance): WidgetAppearance {
    val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return WidgetAppearance(appearance.resolve(dark))
}

internal fun RemoteViews.tint(id: Int, color: Int, alpha: Int = 255) {
    setInt(id, "setColorFilter", color)
    setInt(id, "setImageAlpha", alpha)
}

internal fun RemoteViews.label(id: Int, value: CharSequence, color: Int) {
    setTextColor(id, color)
    setTextViewText(id, value)
}

internal fun Context.describeReading(reading: WidgetReading?) =
    getString(reading?.let { widgetQualityName(it.level) } ?: R.string.widget_unmonitored)

internal fun widgetQualityName(level: QualityLevel) = when (level) {
    QualityLevel.VeryGood -> R.string.q_very_good
    QualityLevel.Good -> R.string.q_good
    QualityLevel.Average -> R.string.q_average
    QualityLevel.Bad -> R.string.q_bad
    QualityLevel.VeryBad -> R.string.q_very_bad
    QualityLevel.Unreachable -> R.string.q_unreachable
    QualityLevel.Unknown -> R.string.unknown
}

internal suspend fun widgetServiceIcon(app: AppServices, service: Service, look: WidgetAppearance, hidden: Boolean): Bitmap? {
    if (hidden) return null
    if (service.kind == ServiceKind.App) {
        val appInfo = app.launcherApps.inventory.value.appFor(service) ?: return null
        return app.launcherApps.icon(appInfo, app.context.resources.displayMetrics.densityDpi, 64)
    }
    val style = look.theme.iconStyle
    return if (style == IconStyle.Favicon || style == IconStyle.FaviconTinted) app.faviconCache.cached(service) else null
}
