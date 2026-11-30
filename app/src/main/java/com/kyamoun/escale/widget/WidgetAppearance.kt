package com.kyamoun.escale.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import java.util.Locale

internal class WidgetAppearance(val theme: Theme) {
    private val colors = theme.colors
    val surface = Color.parseColor(colors.surface)
    val text = Color.parseColor(Contrast.readableOnSurface(colors, colors.text))
    val muted = Color.parseColor(Contrast.readableOnSurface(colors, colors.textMuted))

    fun background(views: RemoteViews) = views.setInt(android.R.id.background, "setColorFilter", surface)

    fun mark(views: RemoteViews, level: QualityLevel) {
        val id = R.id.widget_quality
        val color = when (level) {
            QualityLevel.VeryGood -> colors.qualityVeryGood
            QualityLevel.Good -> colors.qualityGood
            QualityLevel.Average -> colors.qualityAverage
            QualityLevel.Bad -> colors.qualityBad
            QualityLevel.VeryBad -> colors.qualityVeryBad
            QualityLevel.Unreachable -> colors.unreachable
            QualityLevel.Unknown -> colors.statusUnknown
        }
        views.setImageViewResource(id, when (level) {
            QualityLevel.Unreachable -> R.drawable.widget_cross
            QualityLevel.Unknown -> R.drawable.widget_ring
            else -> R.drawable.widget_dot
        })
        views.setInt(id, "setColorFilter", Color.parseColor(color))
    }
}

internal fun widgetAppearance(context: Context, appearance: Appearance): WidgetAppearance {
    val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return WidgetAppearance(appearance.resolve(dark))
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

internal fun RemoteViews.label(id: Int, value: String, color: Int) {
    // The picker uses the layout's Doorway mark. Give the installed widget its full title space.
    if (id == R.id.widget_title) setTextViewCompoundDrawablesRelative(id, 0, 0, 0, 0)
    setTextColor(id, color)
    setTextViewText(id, value)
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

internal fun RemoteViews.serviceFace(service: Service, name: String, hidden: Boolean, look: WidgetAppearance,
                                    icon: Bitmap?, reading: WidgetReading?) {
    label(R.id.widget_title, name, look.text)
    val monogram = icon == null && !hidden
    setViewVisibility(R.id.widget_icon, if (monogram) View.GONE else View.VISIBLE)
    setViewVisibility(R.id.widget_initial, if (monogram) View.VISIBLE else View.GONE)
    // Clear the previous bitmap and initial when reusing a row for a private service.
    if (icon != null) setImageViewBitmap(R.id.widget_icon, icon) else setImageViewResource(R.id.widget_icon, R.drawable.ic_escale)
    setInt(R.id.widget_icon, "setColorFilter", if (hidden) look.muted else Color.TRANSPARENT)
    val initial = if (monogram) service.name.trim().let {
        if (it.isEmpty()) "" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase(Locale.ROOT)
    } else ""
    label(R.id.widget_initial, initial, look.text)
    look.mark(this, reading?.level ?: QualityLevel.Unknown)
}
