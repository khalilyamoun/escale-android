package com.kyamoun.badboud

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kyamoun.badboud.domain.Appearance
import com.kyamoun.badboud.domain.LauncherNavigation
import com.kyamoun.badboud.domain.LauncherOptions
import com.kyamoun.badboud.domain.launcherNavigation
import com.kyamoun.badboud.domain.sharedLink
import com.kyamoun.badboud.ui.BadboudRoot
import com.kyamoun.badboud.ui.LockScreen
import com.kyamoun.badboud.ui.launcher.AppDrawer
import com.kyamoun.badboud.ui.launcher.PublicLauncherActions
import com.kyamoun.badboud.ui.theme.BadboudTheme
import kotlinx.coroutines.launch

open class MainActivity : FragmentActivity() {
    private val homeHost get() = this !is DashboardActivity
    private lateinit var session: LockSession
    private lateinit var authenticator: LocalAuthenticator
    private var services by mutableStateOf<AppServices?>(null)
    private var deviceSecure by mutableStateOf(false)
    private var sharedUrl by mutableStateOf<String?>(null)
    private var openAutomation by mutableStateOf(false)
    private var drawerOpen by mutableStateOf(false)
    private var homeGeneration by mutableIntStateOf(0)
    private var appliedOptions: LauncherOptions? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        drawerOpen = savedInstanceState?.getBoolean(DRAWER_OPEN) == true
        homeGeneration = savedInstanceState?.getInt(HOME_GENERATION) ?: 0
        session = ViewModelProvider(this)[LockSession::class.java]
        authenticator = LocalAuthenticator(this, session) { setLockEnabled(true) }
        consumeIntent(intent)
        setContent {
            BackHandler(enabled = homeHost || drawerOpen) {
                if (launcherNavigation(false, homeHost, drawerOpen) == LauncherNavigation.CloseDrawer) drawerOpen = false
            }
            val ready = services
            if (ready == null) {
                // Show a safe first frame while the application reads the config and histories on IO.
                BadboudTheme(remember { Appearance() }) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name),
                                Modifier.size(64.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                            if (homeHost) PublicLauncherActions { drawerOpen = true }
                        }
                    }
                }
            } else {
                val config by ready.configStore.config.collectAsStateWithLifecycle()
                val locked = config.security.enabled && !ProcessAuthentication.authenticated
                BadboudTheme(config.appearance, wallpaper = homeHost && config.launcher.showWallpaper && !locked) {
                    key(homeGeneration) {
                        val screens = rememberSaveableStateHolder()
                        when {
                            drawerOpen && (!locked || homeHost) -> AppDrawer(ready, config.pinnedApps,
                                allowPin = !locked, onClose = { drawerOpen = false })
                            locked -> LockScreen(launcherActions = if (homeHost) {
                                { PublicLauncherActions { drawerOpen = true } }
                            } else null) { authenticator.authenticate(LockSession.Purpose.Unlock) }
                            else -> screens.SaveableStateProvider("dashboard") {
                                BadboudRoot(
                                    services = ready, sharedUrl = sharedUrl, initialVpnScreen = openAutomation,
                                    deviceSecure = deviceSecure, launcherMode = homeHost,
                                    onOpenDrawer = { drawerOpen = true },
                                    requestAuthentication = { action -> authenticator.authenticate(LockSession.Purpose.Restore, action) },
                                    onLockChange = { enabled ->
                                        if (enabled) authenticator.authenticate(LockSession.Purpose.Enable) else setLockEnabled(false)
                                    },
                                    onShareConsumed = {
                                        sharedUrl = null
                                        intent.removeExtra(Intent.EXTRA_TEXT)
                                        if (intent.action == Intent.ACTION_SEND) intent.action = Intent.ACTION_MAIN
                                    },
                                    onAutomationConsumed = {
                                        openAutomation = false
                                        intent.removeExtra("open_automation")
                                        if (intent.action == QS_PREFERENCES) intent.action = Intent.ACTION_MAIN
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            val ready = awaitAppServices()
            ProcessAuthentication.loaded(ready.configStore.config.value.security)
            services = ready
            ready.configStore.config.collect {
                // Recents can capture an unlocked frame before onStop, even with a delayed lock.
                if (it.security.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (homeHost && it.launcher != appliedOptions) applyLauncherWindow(it.launcher)
            }
        }
    }

    private fun applyLauncherWindow(options: LauncherOptions) {
        appliedOptions = options
        if (options.showWallpaper) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            when {
                options.immersive -> hide(WindowInsetsCompat.Type.systemBars())
                options.hideStatusBar -> {
                    show(WindowInsetsCompat.Type.navigationBars())
                    hide(WindowInsetsCompat.Type.statusBars())
                }
                else -> show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    private fun setLockEnabled(enabled: Boolean) {
        val app = application as BadboudApp
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        app.scope.launch {
            try {
                app.services.await().configStore.update { it.copy(security = it.security.copy(enabled = enabled)) }
            } catch (_: java.io.IOException) {
                Toast.makeText(applicationContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
            } catch (_: IllegalStateException) {
                Toast.makeText(applicationContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onStart() {
        ProcessAuthentication.onStart(services?.configStore?.config?.value?.security)
        super.onStart()
        (application as BadboudApp).setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        deviceSecure = getSystemService(KeyguardManager::class.java).isDeviceSecure
    }

    override fun onStop() {
        ProcessAuthentication.onStop(services?.configStore?.config?.value?.security, isChangingConfigurations)
        (application as BadboudApp).setForeground(false)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(DRAWER_OPEN, drawerOpen)
        outState.putInt(HOME_GENERATION, homeGeneration)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val homeIntent = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        if (launcherNavigation(homeIntent, homeHost, drawerOpen) == LauncherNavigation.ResetHome) {
            if (session.prompt != null) authenticator.cancel()
            drawerOpen = false
            sharedUrl = null
            openAutomation = false
            homeGeneration++
        } else consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        openAutomation = intent?.getBooleanExtra("open_automation", false) == true || intent?.action == QS_PREFERENCES
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            sharedUrl = sharedLink(text)
        }
        if (openAutomation || sharedUrl != null) drawerOpen = false
    }

    private companion object {
        const val QS_PREFERENCES = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
        const val DRAWER_OPEN = "launcher_drawer_open"
        const val HOME_GENERATION = "home_navigation_generation"
    }
}
