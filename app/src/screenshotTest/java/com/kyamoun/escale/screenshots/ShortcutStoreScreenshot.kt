package com.kyamoun.escale.screenshots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.kyamoun.escale.ShortcutSplash
import com.kyamoun.escale.ShortcutStep
import com.kyamoun.escale.domain.Appearance
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.launcher.serviceTile
import com.kyamoun.escale.ui.theme.EscaleTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/**
 * The store screenshot of a home screen icon at work: the VPN connects before Jellyfin opens.
 * Run: ./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshot*'
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w411dp-h891dp-xxhdpi", sdk = [36])
class ShortcutStoreScreenshot {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("escale.screenshots.dir") ?: "build/screenshots")

    @Test fun connecting() {
        // A web service without a favicon of its own, as the demo setup has none.
        val icon = serviceTile(Service("jellyfin", "Jellyfin", "https://jellyfin.home.example"), null, 288, round = true)
        compose.setContent {
            EscaleTheme(Appearance(selectedThemeId = "graphite")) {
                ShortcutSplash(icon, ShortcutStep.Connecting, null, {}, {})
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        out.mkdirs()
        compose.onRoot().captureRoboImage(File(out, "3_connecting.png").path)
    }
}
