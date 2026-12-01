package com.kyamoun.escale.screenshots

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.kyamoun.escale.EscaleApp
import com.kyamoun.escale.MainActivity
import com.kyamoun.escale.domain.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the store screenshots from a demo setup. Never put real addresses here.
 * Run: ./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w411dp-h891dp-xxhdpi", sdk = [36])
class StoreScreenshots {
    @get:Rule val compose = createEmptyComposeRule()

    private val out = File(System.getProperty("escale.screenshots.dir") ?: "build/screenshots")

    private fun service(id: String, name: String, host: String, group: String) =
        Service(id, name, "https://$host.home.example", groupId = group, probeEnabled = false)

    private val homeLab = Setup("home", "Home lab",
        vpn = VpnConfig(required = true, provider = VpnProviderId.Tailscale, connectBeforeOpen = true),
        groups = listOf(Group("media", "Media"), Group("monitor", "Monitoring"), Group("files", "Files & docs")),
        services = listOf(
            service("jellyfin", "Jellyfin", "jellyfin", "media"),
            service("immich", "Immich", "photos", "media"),
            service("navidrome", "Navidrome", "music", "media"),
            service("kuma", "Uptime Kuma", "status", "monitor"),
            service("beszel", "Beszel", "metrics", "monitor"),
            service("nextcloud", "Nextcloud", "cloud", "files"),
            service("paperless", "Paperless", "docs", "files"),
            service("vault", "Vaultwarden", "vault", "files"),
        ),
        automation = Automation(afterLeave = LeaveOff(60)),
        dockOrder = listOf("Service:jellyfin", "Service:immich", "Service:nextcloud"),
    )

    private val work = Setup("work", "Work",
        vpn = VpnConfig(required = true, provider = VpnProviderId.WireGuard, tunnelName = "office"),
        groups = listOf(Group("dev", "Development"), Group("ops", "Operations")),
        services = listOf(
            Service("git", "Forgejo", "https://git.work.example", groupId = "dev", probeEnabled = false),
            Service("ci", "Woodpecker CI", "https://ci.work.example", groupId = "dev", probeEnabled = false),
            Service("grafana", "Grafana", "https://grafana.work.example", groupId = "ops", probeEnabled = false),
            Service("wiki", "Wiki.js", "https://wiki.work.example", groupId = "ops", probeEnabled = false),
        ),
    )

    private fun launch(config: Config, steps: (Int) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<EscaleApp>()
        runBlocking {
            val services = app.services.await()
            services.configStore.replace(config)
            services.stateStore.update { it.copy(setupComplete = true) }
            // A little history so the suggestions row has something to rank.
            listOf("vault", "kuma", "paperless", "beszel").forEachIndexed { index, id ->
                repeat(6 - index) { services.recordOpen(id, ItemKind.Service, config.activeSetupId) }
            }
        }
        out.mkdirs()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            steps(0)
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        captureScreenRoboImage(File(out, "$name.png").path)
    }

    private fun appearance(theme: String, layout: Layout? = null) = Appearance(selectedThemeId = theme,
        layoutOverride = layout, iconStyleOverride = IconStyle.Monogram, showAddresses = true, showSuggestions = true)

    @Test fun homeAndSetups() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "home",
        appearance = appearance("graphite", Layout.List))) {
        shot("1_home")
        compose.onNodeWithText("Home lab").performClick()
        shot("2_setups")
    }

    @Test fun gridInLightTheme() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "home",
        appearance = appearance("paper", Layout.Grid))) {
        shot("3_grid")
    }

    @Test fun automation() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "home",
        appearance = appearance("graphite", Layout.List))) {
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("VPN & automation").performClick()
        shot("4_automation")
    }

    @Test fun addService() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "work",
        appearance = appearance("ink", Layout.List))) {
        compose.onNodeWithContentDescription("Add service").performClick()
        shot("5_add_service")
    }
}
