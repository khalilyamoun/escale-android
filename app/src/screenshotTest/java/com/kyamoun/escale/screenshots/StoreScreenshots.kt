package com.kyamoun.escale.screenshots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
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
import com.kyamoun.escale.data.ProbeHistory
import com.kyamoun.escale.data.ProbeSeries
import com.kyamoun.escale.vpn.NetworkState
import com.kyamoun.escale.vpn.VpnStateMonitor
import com.kyamoun.escale.domain.*
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the store screenshots from a demo setup. Never put real addresses here.
 * Run: ./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshot*'
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w411dp-h891dp-xxhdpi", sdk = [36])
class StoreScreenshots {
    @get:Rule val compose = createEmptyComposeRule()

    private val out = File(System.getProperty("escale.screenshots.dir") ?: "build/screenshots")

    /** Exposed services are checked with the VPN off; the rest wait for it. */
    private fun service(id: String, name: String, host: String, group: String, needsVpn: Boolean = true) =
        Service(id, name, "https://$host.home.example", groupId = group, needsVpn = needsVpn)

    private val homeLab = Setup("home", "Home lab",
        vpn = VpnConfig(required = true, provider = VpnProviderId.Tailscale, connectBeforeOpen = true),
        groups = listOf(Group("media", "Media"), Group("monitor", "Monitoring"), Group("files", "Files & docs")),
        services = listOf(
            service("jellyfin", "Jellyfin", "jellyfin", "media"),
            service("immich", "Immich", "photos", "media"),
            service("navidrome", "Navidrome", "music", "media"),
            service("kuma", "Uptime Kuma", "status", "monitor", needsVpn = false),
            service("beszel", "Beszel", "metrics", "monitor"),
            service("nextcloud", "Nextcloud", "cloud", "files", needsVpn = false),
            service("paperless", "Paperless", "docs", "files"),
            service("vault", "Vaultwarden", "vault", "files", needsVpn = false),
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
            online(services.vpnMonitor)
            demoChecks(services.probes, config)
        }
        out.mkdirs()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            steps(0)
        }
    }

    private fun field(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }

    /** Robolectric has no validated internet, which Home would report. Show a phone on Wi-Fi with the VPN off. */
    @Suppress("UNCHECKED_CAST")
    private fun online(monitor: VpnStateMonitor) {
        (field(monitor, "mutable").get(monitor) as MutableStateFlow<NetworkState>).value =
            NetworkState(hasNetwork = true, internetValidated = true)
    }

    /**
     * Recent checks for the services reachable without the VPN: two answer, Nextcloud's proxy returns 502.
     * Every probe slot is taken, so nothing reaches the network and these readings stay as they are.
     */
    @Suppress("UNCHECKED_CAST")
    private fun demoChecks(probes: ProbeHistory, config: Config) {
        field(probes, "parallel").set(probes, Semaphore(4, acquiredPermits = 4))
        field(probes, "loaded").setBoolean(probes, true)
        val now = System.currentTimeMillis()
        val wifi = LinkRoute(vpn = false, network = LinkNetwork.Wifi)
        fun answers(ms: Long) = (5 downTo 1).map { Probe(now - it * 60_000L, wifi, ms + it * 7, 200) }
        val readings = mapOf("kuma" to answers(84), "vault" to answers(121),
            "nextcloud" to answers(140).dropLast(2) + listOf(2L, 1L).map { Probe(now - it * 30_000L, wifi, 31, 502) })
        val setups = config.setups.associate { setup ->
            setup.id to setup.services.mapNotNull { service ->
                readings[service.id]?.let { service.id to ProbeSeries(service.url, it, now - 60_000L) }
            }.toMap()
        }
        (field(probes, "samples").get(probes) as MutableStateFlow<Map<String, Map<String, ProbeSeries>>>).value = setups
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        captureScreenRoboImage(File(out, "$name.png").path)
    }

    private fun appearance(theme: String, layout: Layout? = null) = Appearance(selectedThemeId = theme,
        layoutOverride = layout, iconStyleOverride = IconStyle.Monogram, showAddresses = true, showSuggestions = true)

    private val demo get() = Config(setups = listOf(homeLab, work), activeSetupId = "home",
        appearance = appearance("graphite", Layout.List))

    /** The list with the VPN off: two services answer, one is down, the rest wait for the VPN. */
    @Test fun home() = launch(demo) { shot("1_home") }

    /** A service that needs the VPN: what its mark means, and the two ways to open it. */
    @Test fun serviceDetails() = launch(demo) {
        compose.onAllNodes(hasText("Jellyfin") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            .let { rows -> rows.fetchSemanticsNodes().size.let { rows[it - 1] } }
            .performSemanticsAction(SemanticsActions.OnLongClick)
        shot("2_service")
    }

    @Test fun automation() = launch(demo) {
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("VPN & automation").performClick()
        shot("4_automation")
    }

    @Test fun setups() = launch(demo) {
        compose.onAllNodesWithText("Home lab")[0].performClick()
        shot("5_setups")
    }

    @Test fun gridInLightTheme() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "home",
        appearance = appearance("paper", Layout.Grid))) {
        shot("6_grid")
    }

    @Test fun addService() = launch(Config(setups = listOf(homeLab, work), activeSetupId = "work",
        appearance = appearance("ink", Layout.List))) {
        compose.onNodeWithContentDescription("Add service").performClick()
        shot("7_add_service")
    }
}
