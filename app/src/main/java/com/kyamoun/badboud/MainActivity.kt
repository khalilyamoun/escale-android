package com.kyamoun.badboud

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.badboud.automation.VpnTileService
import com.kyamoun.badboud.domain.Appearance
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.LauncherNavigation
import com.kyamoun.badboud.domain.LauncherOptions
import com.kyamoun.badboud.domain.launcherNavigation
import com.kyamoun.badboud.domain.shouldAutoPromptNow
import com.kyamoun.badboud.domain.sharedLink
import com.kyamoun.badboud.ui.BadboudRoot
import com.kyamoun.badboud.ui.LockScreen
import com.kyamoun.badboud.ui.automation.ForegroundVpnRequests
import com.kyamoun.badboud.ui.launcher.AppDrawer
import com.kyamoun.badboud.ui.launcher.PublicLauncherActions
import com.kyamoun.badboud.ui.theme.BadboudTheme
import com.kyamoun.badboud.ui.theme.TextAction
import kotlinx.coroutines.launch

open class MainActivity : FragmentActivity() {
    private val homeHost get() = this !is DashboardActivity
    private lateinit var session: LockSession
    private lateinit var authenticator: LocalAuthenticator
    private var services by mutableStateOf<AppServices?>(null)
    private var deviceSecure by mutableStateOf(false)
    private var sharedUrl by mutableStateOf<String?>(null)
    private var openAutomation by mutableStateOf(false)
    private var pendingTileConnect by mutableStateOf<Boolean?>(null)
    private var drawerOpen by mutableStateOf(false)
    private var homeGeneration by mutableIntStateOf(0)
    private var protectedAreaRequested by mutableStateOf(false)
    private var fragmentsResumed by mutableStateOf(false)
    private var focused by mutableStateOf(false)
    private var interactive by mutableStateOf(false)
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    rememberProtectedDestination()
                    interactive = false
                    ProcessAuthentication.away(services?.configStore?.config?.value?.security)
                }
                Intent.ACTION_SCREEN_ON -> readScreenState()
            }
        }
    }
    private var appliedOptions: LauncherOptions? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        drawerOpen = savedInstanceState?.getBoolean(DRAWER_OPEN) == true
        homeGeneration = savedInstanceState?.getInt(HOME_GENERATION) ?: 0
        protectedAreaRequested = savedInstanceState?.getBoolean(PROTECTED_AREA) == true
        session = ViewModelProvider(this)[LockSession::class.java]
        authenticator = LocalAuthenticator(this, session) { setLockEnabled(true) }
        consumeIntent(intent)
        if (savedInstanceState != null) {
            pendingTileConnect = if (savedInstanceState.containsKey(VpnTileService.TILE_CONNECT))
                savedInstanceState.getBoolean(VpnTileService.TILE_CONNECT) else null
        }
        setContent {
            BackHandler(enabled = drawerOpen) { drawerOpen = false }
            val ready = services
            if (ready == null) {
                BackHandler(enabled = homeHost && !drawerOpen) { /* Stay at public Home. */ }
                // Show a safe first frame while the application reads the config and histories on IO.
                BadboudTheme(remember { Appearance() }) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name),
                                Modifier.size(64.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                            if (homeHost) PublicLauncherActions(::openDrawer)
                        }
                    }
                }
            } else {
                val config by ready.configStore.config.collectAsStateWithLifecycle()
                val unavailable by ready.configStore.recoveryRequired.collectAsStateWithLifecycle()
                val writeFailed by ready.stateStore.writeFailed.collectAsStateWithLifecycle()
                LaunchedEffect(writeFailed) {
                    if (writeFailed) Toast.makeText(this@MainActivity, R.string.automation_save_failed, Toast.LENGTH_LONG).show()
                }
                val locked = unavailable || (config.security.enabled && !ProcessAuthentication.authenticated)
                BadboudTheme(config.appearance, wallpaper = homeHost && config.launcher.showWallpaper && !locked) {
                    key(homeGeneration) {
                        val screens = rememberSaveableStateHolder()
                        var drawerDraft by rememberSaveable { mutableStateOf<String?>(null) }
                        when {
                            drawerOpen && (!locked || homeHost) -> AppDrawer(ready, config.pinnedApps,
                                allowPin = !locked, onClose = { drawerOpen = false }, onAddService = { service ->
                                    if (!ready.configStore.recoveryRequired.value &&
                                        !ProcessAuthentication.needsUnlock(ready.configStore.config.value.security)) {
                                        drawerDraft = ConfigCodec.json.encodeToString(Service.serializer(), service)
                                        protectedAreaRequested = true
                                        drawerOpen = false
                                    }
                                })
                            unavailable -> {
                                BackHandler(enabled = homeHost) { /* Stay at public Home. */ }
                                Surface(Modifier.fillMaxSize()) {
                                    Column(Modifier.safeDrawingPadding().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Text(stringResource(R.string.config_unavailable))
                                        TextAction(onClick = { lifecycleScope.launch { ready.configStore.retryLoad() } }) {
                                            Text(stringResource(R.string.retry))
                                        }
                                        if (homeHost) PublicLauncherActions(::openDrawer)
                                    }
                                }
                            }
                            locked -> {
                                val publicHome = homeHost && !protectedAreaRequested
                                BackHandler(enabled = homeHost) { protectedAreaRequested = false }
                                LockScreen(publicHome = publicHome, errorMessage = ProcessAuthentication.errorMessage,
                                    launcherActions = if (homeHost) {
                                        { PublicLauncherActions(::openDrawer) }
                                    } else null) {
                                    if (publicHome) protectedAreaRequested = true
                                    else authenticator.authenticate(LockSession.Purpose.Unlock)
                                }
                                AutomaticUnlock()
                            }
                            else -> screens.SaveableStateProvider("dashboard") {
                                DispatchPendingTile(ready)
                                BadboudRoot(
                                    services = ready, sharedUrl = sharedUrl, initialVpnScreen = openAutomation,
                                    deviceSecure = deviceSecure, launcherMode = homeHost,
                                    onOpenDrawer = ::openDrawer,
                                    drawerDraft = drawerDraft, onDrawerDraftConsumed = { drawerDraft = null },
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
            ProcessAuthentication.foreground(ready.configStore.config.value.security, interactive)
            services = ready
            ready.configStore.config.collect {
                // Recents can capture an unlocked frame before onStop, even with a delayed lock.
                if (it.security.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (homeHost && it.launcher != appliedOptions) applyLauncherWindow(it.launcher)
            }
        }
    }

    @Composable
    private fun DispatchPendingTile(ready: AppServices) {
        val requests: ForegroundVpnRequests = viewModel()
        LaunchedEffect(pendingTileConnect, fragmentsResumed, interactive, requests.step) {
            val connect = pendingTileConnect ?: return@LaunchedEffect
            val config = ready.configStore.config.value
            if (!fragmentsResumed || !interactive || ProcessAuthentication.needsUnlock(config.security) ||
                ready.configStore.recoveryRequired.value || requests.step != ForegroundVpnRequests.Step.Idle) return@LaunchedEffect
            pendingTileConnect = null
            intent.removeExtra(VpnTileService.TILE_CONNECT)
            requests.request(ready, ForegroundVpnRequests.Command(connect, if (connect) 30 else null, "Quick Settings"))
        }
    }

    private fun openDrawer() {
        protectedAreaRequested = false
        drawerOpen = true
    }

    private fun rememberProtectedDestination() {
        if (homeHost && !drawerOpen && ProcessAuthentication.authenticated) protectedAreaRequested = true
    }

    private fun readScreenState() {
        interactive = getSystemService(PowerManager::class.java).isInteractive
        ProcessAuthentication.foreground(services?.configStore?.config?.value?.security, interactive)
    }

    private fun canAutoPrompt(locked: Boolean, hasFocus: Boolean): Boolean {
        val phase = ProcessAuthentication.phase
        // A terminal hardware error also consumes the one automatic attempt for this event.
        return phase != ProcessAuthentication.Phase.Prompted && shouldAutoPromptNow(
            locked = locked, resumed = fragmentsResumed && interactive, hasFocus = hasFocus,
            promptInFlight = ProcessAuthentication.promptInFlight,
            userCancelledThisLockEvent = phase == ProcessAuthentication.Phase.Cancelled,
            launcherMode = homeHost, protectedAreaRequested = protectedAreaRequested && !drawerOpen,
        )
    }

    @Composable
    private fun AutomaticUnlock() {
        if (canAutoPrompt(locked = true, hasFocus = focused)) DisposableEffect(Unit) {
            val view = window.decorView
            val request = Runnable {
                // Focus, the displayed destination or the lock can change between layout and posting.
                val locked = services?.configStore?.config?.value?.security?.enabled == true &&
                    !ProcessAuthentication.authenticated
                if (canAutoPrompt(locked, view.hasWindowFocus()) && !supportFragmentManager.isStateSaved &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    authenticator.authenticate(LockSession.Purpose.Unlock)
                }
            }
            val frame = view.doOnPreDraw { it.post(request) }
            view.postInvalidateOnAnimation()
            onDispose { frame.removeListener(); view.removeCallbacks(request) }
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
        interactive = getSystemService(PowerManager::class.java).isInteractive
        ProcessAuthentication.onStart(services?.configStore?.config?.value?.security, interactive)
        super.onStart()
        ContextCompat.registerReceiver(this, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        (application as BadboudApp).setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        deviceSecure = getSystemService(KeyguardManager::class.java).isDeviceSecure
    }

    override fun onResumeFragments() {
        super.onResumeFragments()
        readScreenState()
        fragmentsResumed = true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        focused = hasFocus
    }

    override fun onPause() {
        rememberProtectedDestination()
        fragmentsResumed = false
        super.onPause()
    }

    override fun onStop() {
        unregisterReceiver(screenReceiver)
        ProcessAuthentication.onStop(services?.configStore?.config?.value?.security, isChangingConfigurations)
        (application as BadboudApp).setForeground(false)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingTileConnect?.let { outState.putBoolean(VpnTileService.TILE_CONNECT, it) }
        outState.putBoolean(PROTECTED_AREA, protectedAreaRequested)
        outState.putBoolean(DRAWER_OPEN, drawerOpen)
        outState.putInt(HOME_GENERATION, homeGeneration)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val homeIntent = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        if (launcherNavigation(homeIntent, homeHost, drawerOpen) == LauncherNavigation.ResetHome) {
            protectedAreaRequested = false
            if (session.prompt != null) authenticator.cancel()
            drawerOpen = false
            sharedUrl = null
            openAutomation = false
            homeGeneration++
        } else consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        // DashboardActivity is exported. Only the private alias accepts a tile command.
        if (intent?.component?.className == "${packageName}.TileDashboard" && intent.hasExtra(VpnTileService.TILE_CONNECT)) {
            pendingTileConnect = intent.getBooleanExtra(VpnTileService.TILE_CONNECT, false)
        }
        openAutomation = intent?.getBooleanExtra("open_automation", false) == true || intent?.action == QS_PREFERENCES
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            sharedUrl = sharedLink(text)
        }
        if (openAutomation || sharedUrl != null) {
            protectedAreaRequested = true
            drawerOpen = false
        }
    }

    private companion object {
        const val QS_PREFERENCES = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
        const val PROTECTED_AREA = "launcher_protected_area"
        const val DRAWER_OPEN = "launcher_drawer_open"
        const val HOME_GENERATION = "home_navigation_generation"
    }
}
