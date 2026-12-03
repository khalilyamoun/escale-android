package com.kyamoun.escale

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.kyamoun.escale.domain.Appearance
import com.kyamoun.escale.ui.theme.EscaleTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/** The screen a home screen shortcut shows while the VPN connects. Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w1092dp-h760dp-night-xhdpi", sdk = [36])
class ShortcutScreenshots {
    @get:Rule val compose = createComposeRule()

    private fun sampleIcon(): Bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFFFFFF.toInt(); canvas.drawCircle(72f, 72f, 72f, paint)
        paint.color = 0xFFFA2921.toInt(); canvas.drawCircle(52f, 56f, 22f, paint)
        paint.color = 0xFF18C249.toInt(); canvas.drawCircle(92f, 56f, 22f, paint)
        paint.color = 0xFF1E83F7.toInt(); canvas.drawCircle(72f, 92f, 22f, paint)
    }

    @Test fun connectingGuidedFailed() {
        val icon = sampleIcon()
        compose.setContent {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ShortcutStep.Connecting to null, ShortcutStep.Guided to "Tap Connect in Tailscale",
                    ShortcutStep.Failed to "The VPN did not turn on.").forEach { (step, detail) ->
                    Box(Modifier.width(360.dp).fillMaxHeight()) {
                        EscaleTheme(Appearance()) { ShortcutSplash(icon, step, detail, {}, {}) }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/widget-shots/shortcut-splash.png")
    }
}
