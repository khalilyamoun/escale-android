package com.kyamoun.escale.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.BuiltInThemes
import com.kyamoun.escale.domain.QualityLevel
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every widget layout on a mock home screen, in a dark and a light theme, so a layout change can be seen
 * without a phone. Run: ./gradlew testDebugUnitTest -Pscreenshots --tests '*WidgetScreenshots*'
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w411dp-h891dp-xhdpi", sdk = [36])
class WidgetScreenshots {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density = context.resources.displayMetrics.density
    private val out = File(System.getProperty("escale.widgets.dir") ?: "build/widget-shots").apply { mkdirs() }

    private fun dp(value: Int) = (value * density).toInt()

    private fun appIcon(color: Int): Bitmap = Bitmap.createBitmap(dp(40), dp(40), Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawOval(RectF(0f, 0f, it.width.toFloat(), it.height.toFloat()), paint)
        paint.color = Color.WHITE
        canvas.drawRoundRect(RectF(it.width * .3f, it.height * .3f, it.width * .7f, it.height * .7f), 6f, 6f, paint)
    }

    private fun face(name: String, level: QualityLevel, icon: Bitmap? = null) =
        ServiceFace(name, "Home lab", icon, framed = false, initial = name.take(1), hidden = false, level = level, description = name)

    private fun pill(label: String, tone: PillTone) = PillFace(label, label, tone, null)

    private fun apply(views: RemoteViews, width: Int, height: Int): View {
        val host = FrameLayout(context)
        val view = views.apply(context, host)
        host.addView(view, FrameLayout.LayoutParams(dp(width), dp(height)))
        return host
    }

    private fun services(look: WidgetAppearance, width: Int, height: Int, vpn: PillFace): View {
        val host = apply(servicesViews(context, look, "Home lab", vpn), width, height)
        val grid = host.findViewById<GridView>(R.id.widget_services_list)
        val parent = grid.parent as ViewGroup
        val index = parent.indexOfChild(grid)
        parent.removeView(grid)
        val rows = listOf(face("Jellyfin", QualityLevel.VeryGood), face("Immich", QualityLevel.Good),
            face("Nextcloud", QualityLevel.Average), face("Windows App", QualityLevel.Unknown, appIcon(0xFF0067B8.toInt())),
            face("Paperless", QualityLevel.Unreachable), face("Vaultwarden", QualityLevel.VeryGood))
        val columns = if (width >= 136 * 2 + 24) 2 else 1
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        rows.chunked(columns).forEach { pair ->
            val line = LinearLayout(context)
            pair.forEach { line.addView(rowViews(context, look, it).apply(context, line), LinearLayout.LayoutParams(0, dp(52), 1f)) }
            list.addView(line)
        }
        parent.addView(list, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return host
    }

    private fun sheet(themeId: String, file: String) {
        val look = WidgetAppearance(BuiltInThemes.byId.getValue(themeId))
        val on = VpnFace("VPN on", "Home lab · Tailscale", null, VpnTone.On, null)
        val off = VpnFace("VPN off", "Home lab · Tailscale", null, VpnTone.Off, null)
        val busy = VpnFace("Connecting…", "Home lab · Tailscale", null, VpnTone.Busy, null)
        val error = VpnFace("Error · VPN off", "Home lab · Tailscale", "The VPN change timed out.", VpnTone.Problem, null)
        val status = StatusFace("Home lab", "5/6", "reachable", "Worst: Not reachable", QualityLevel.Unreachable,
            "Checks: 2 of 3 up", QualityLevel.Bad, "Checked 14:05", "")
        val timers = TimersFace("Home lab", pill("VPN on", PillTone.Accent), "Turn off at 23:00", "Leave timer · 15:30",
            pill("30 min", PillTone.Tonal), pill("1 h", PillTone.Tonal), pill("Off", PillTone.Tonal))
        val idle = timers.copy(state = pill("VPN off", PillTone.Tonal), schedule = "No scheduled change", deadlines = "No active timer",
            off = pill("Off", PillTone.Disabled))
        val cell = 76
        val rows: List<List<View>> = listOf(
            listOf(apply(vpnViews(context, look, on, WidgetFit.Compact), cell, 96), apply(vpnViews(context, look, off, WidgetFit.Compact), cell, 96),
                apply(vpnViews(context, look, busy, WidgetFit.Compact), cell, 96), apply(vpnViews(context, look, error, WidgetFit.Compact), cell, 96)),
            listOf(apply(vpnViews(context, look, on, WidgetFit.Wide), 168, 72), apply(vpnViews(context, look, error, WidgetFit.Wide), 168, 72)),
            listOf(apply(serviceViews(context, look, face("Jellyfin", QualityLevel.VeryGood), WidgetFit.Compact, null), cell, 96),
                apply(serviceViews(context, look, face("Paperless", QualityLevel.Unreachable), WidgetFit.Compact, null), cell, 96),
                apply(serviceViews(context, look, face("Windows App", QualityLevel.Unknown, appIcon(0xFF0067B8.toInt())), WidgetFit.Compact, null), cell, 96),
                apply(serviceViews(context, look, face("Immich", QualityLevel.Average), WidgetFit.Icon, null), cell, 60)),
            listOf(apply(serviceViews(context, look, face("Jellyfin", QualityLevel.VeryGood), WidgetFit.Wide, null), 168, 72),
                apply(serviceViews(context, look, face("Windows App", QualityLevel.Good, appIcon(0xFF0067B8.toInt())), WidgetFit.Wide, null), 168, 72)),
            listOf(apply(statusViews(context, look, status, WidgetFit.Tall, null), 250, 180)),
            listOf(apply(statusViews(context, look, status.copy(checks = null), WidgetFit.Short, null), 250, 110)),
            listOf(apply(timersViews(context, look, timers, WidgetFit.Tall), 250, 190)),
            listOf(apply(timersViews(context, look, idle, WidgetFit.Short), 250, 128)),
            listOf(apply(timersViews(context, look, idle, WidgetFit.Compact), 250, 104)),
            listOf(services(look, 345, 260, pill("VPN on", PillTone.Accent))),
            listOf(services(look, 250, 220, pill("VPN off", PillTone.Tonal))),
        )
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        rows.forEach { row ->
            val line = LinearLayout(context).apply { setPadding(0, 0, 0, dp(16)) }
            row.forEach { line.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(12) }) }
            column.addView(line)
        }
        val width = dp(411)
        column.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        column.layout(0, 0, width, column.measuredHeight)
        val bitmap = Bitmap.createBitmap(width, column.measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // A soft wallpaper, so the widget edges read the way they do on a home screen.
        val dark = look.theme.isDark
        canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), bitmap.height.toFloat(),
            if (dark) 0xFF33415C.toInt() else 0xFFC9D6EA.toInt(), if (dark) 0xFF1B1F2A.toInt() else 0xFFEFE6DA.toInt(), Shader.TileMode.CLAMP) })
        column.draw(canvas)
        File(out, file).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The picker images for launchers before Android 12, which cannot show a preview layout. */
    @Test fun pickerPreviews() {
        val look = WidgetAppearance(BuiltInThemes.byId.getValue("graphite"))
        val status = StatusFace("Home lab", "5/6", "reachable", "Worst: Not reachable", QualityLevel.Unreachable,
            "Checks: 2 of 3 up", QualityLevel.Bad, "Checked 14:05", "")
        val timers = TimersFace("Home lab", pill("VPN on", PillTone.Accent), "Turn off at 23:00", "Leave timer · 15:30",
            pill("30 min", PillTone.Tonal), pill("1 h", PillTone.Tonal), pill("Off", PillTone.Tonal))
        mapOf(
            "widget_preview_vpn" to apply(vpnViews(context, look, VpnFace("VPN on", "", null, VpnTone.On, null), WidgetFit.Compact), 76, 96),
            "widget_preview_service" to apply(serviceViews(context, look, face("Jellyfin", QualityLevel.VeryGood), WidgetFit.Compact, null), 76, 96),
            "widget_preview_services" to services(look, 250, 220, pill("VPN on", PillTone.Accent)),
            "widget_preview_status" to apply(statusViews(context, look, status, WidgetFit.Tall, null), 250, 180),
            "widget_preview_timers" to apply(timersViews(context, look, timers, WidgetFit.Tall), 250, 190),
        ).forEach { (name, view) ->
            view.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun graphite() = sheet("graphite", "widgets-graphite.png")
    @Test fun paper() = sheet("paper", "widgets-paper.png")
}
