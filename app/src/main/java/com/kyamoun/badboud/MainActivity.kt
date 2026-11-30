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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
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
import com.kyamoun.badboud.automation.AlarmScheduler
import com.kyamoun.badboud.automation.VpnTileService
import com.kyamoun.badboud.domain.Appearance
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.LauncherNavigation
import com.kyamoun.badboud.domain.LauncherOptions
import com.kyamoun.badboud.domain.launcherNavigation
import com.kyamoun.badboud.domain.shouldAutoPromptNow
import com.kyamoun.badboud.domain.parseSharedText
import com.kyamoun.badboud.launcher.readHomeRole
import com.kyamoun.badboud.launcher.sharedSetupId
import com.kyamoun.badboud.ui.service.ShareCapture
import com.kyamoun.badboud.ui.service.ShareDestination
import com.kyamoun.badboud.widget.*
import com.kyamoun.badboud.ui.service.ShareCaptureScreen
import com.kyamoun.badboud.ui.BadboudRoot
import com.kyamoun.badboud.ui.EntryScreen
import com.kyamoun.badboud.ui.LockScreen
import com.kyamoun.badboud.ui.automation.ForegroundVpnRequests
import com.kyamoun.badboud.ui.launcher.AppDrawer
import com.kyamoun.badboud.ui.launcher.PublicLauncherActions
import com.kyamoun.badboud.ui.theme.BadboudTheme
import com.kyamoun.badboud.ui.theme.TextAction
import kotlinx.coroutines.launch

open class MainActivity : FragmentActivity() {
    private val homeHost get() = this::class.java == MainActivity::class.java
    private lateinit var session: LockSession
    private lateinit var authenticator: LocalAuthenticator
    private var services by mutableStateOf<AppServices?>(null)
    private var deviceSecure by mutableStateOf(false)
    private lateinit var widgetLaunches: WidgetLaunches
    private lateinit var capture: ShareCapture
    private var openAutomation by mutableStateOf(false)
    private var pendingTileSetupId by mutableStateOf<String?>(null)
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
        val launchIntent = intent
        // ViewModels inherit activity extras as SavedStateHandle defaults. Only the parsed draft belongs there.
        if (launchIntent.action == Intent.ACTION_SEND) clearShareIntent()
        else setIntent(Intent(launchIntent).replaceExtras(null as Bundle?))
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        drawerOpen = savedInstanceState?.getBoolean(DRAWER_OPEN) == true
        homeGeneration = savedInstanceState?.getInt(HOME_GENERATION) ?: 0
        protectedAreaRequested = savedInstanceState?.getBoolean(PROTECTED_AREA) == true
        session = ViewModelProvider(this)[LockSession::class.java]
        authenticator = LocalAuthenticator(this, session) { setLockEnabled(true) }
        capture = ViewModelProvider(this)[ShareCapture::class.java]
        widgetLaunches = ViewModelProvider(this)[WidgetLaunches::class.java]
        if (launchIntent.action != Intent.ACTION_SEND) setIntent(launchIntent)
        val fromHistory = launchIntent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        consumeIntent(launchIntent, acceptShare = savedInstanceState == null && !fromHistory, newTask = isTaskRoot)
        if (savedInstanceState != null) {
            pendingTileSetupId = savedInstanceState.getString(AlarmScheduler.EXTRA_SETUP_ID)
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
                    EntryScreen {
                        if (homeHost) PublicLauncherActions(::openDrawer)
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
                    key(homeGeneration, capture.homeRevision) {
                        val screens = rememberSaveableStateHolder()
                        val incoming = capture.request
                        val shareForm = key(incoming?.id) { rememberSaveableStateHolder() }
                        val runtime by ready.stateStore.state.collectAsStateWithLifecycle()
                        var drawerDraft by rememberSaveable { mutableStateOf<String?>(null) }
                        BackHandler(enabled = widgetLaunches.overShare && !locked && incoming != null) {
                            widgetLaunches.consumed(widgetLaunches.pending)
                            widgetLaunches.showAboveShare(false)
                        }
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
                                EntryScreen(showMark = false) {
                                    Text(stringResource(R.string.config_unavailable), style = MaterialTheme.typography.bodyLarge,
                                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                                    TextAction(onClick = { lifecycleScope.launch { ready.configStore.retryLoad() } }) {
                                        Text(stringResource(R.string.retry))
                                    }
                                    if (homeHost) PublicLauncherActions(::openDrawer)
                                }
                            }
                            locked -> {
                                val publicHome = homeHost && !protectedAreaRequested
                                BackHandler(enabled = homeHost || incoming != null || widgetLaunches.pending != null) {
                                    if (widgetLaunches.pending != null) {
                                        widgetLaunches.consumed(widgetLaunches.pending)
                                        widgetLaunches.showAboveShare(false)
                                        if (incoming == null && !homeHost) moveTaskToBack(true)
                                    } else if (incoming != null) cancelShare() else protectedAreaRequested = false
                                }
                                LockScreen(publicHome = publicHome, errorMessage = ProcessAuthentication.errorMessage,
                                    launcherActions = if (homeHost) {
                                        { PublicLauncherActions(::openDrawer) }
                                    } else null) {
                                    if (publicHome) protectedAreaRequested = true
                                    else authenticator.authenticate(LockSession.Purpose.Unlock)
                                }
                                AutomaticUnlock()
                            }
                            this@MainActivity is WidgetConfigureActivity -> screens.SaveableStateProvider("widget-config") {
                                this@MainActivity.WidgetConfiguration(ready, config)
                            }
                            incoming != null && !widgetLaunches.overShare && runtime.setupComplete -> shareForm.SaveableStateProvider("form") {
                                ShareCaptureScreen(ready, config, capture, incoming, ::cancelShare)
                            }
                            else -> screens.SaveableStateProvider(if (runtime.setupComplete) "dashboard" else "onboarding") {
                                var setupStep by rememberSaveable { mutableIntStateOf(0) }
                                DispatchPendingTile(ready)
                                val widgetService = prepareWidgetLaunch(ready, widgetLaunches, config,
                                    runtime.setupComplete && fragmentsResumed && interactive)
                                val widgetDestination = widgetService?.let { ShareDestination(it.setupId, it.serviceId, open = true) }
                                key(config.activeSetupId) {
                                    BadboudRoot(
                                        services = ready, config = config, setupStep = setupStep, onSetupStep = { setupStep = it },
                                        shareDestination = widgetDestination ?: capture.destination, onShareArrived = { at ->
                                            if (widgetService != null && at == widgetDestination && widgetLaunches.pending?.service == widgetService)
                                                widgetLaunches.consumed(widgetLaunches.pending)
                                            else capture.arrived(at)
                                        },
                                        initialVpnScreen = openAutomation,
                                        deviceSecure = deviceSecure, launcherMode = homeHost,
                                        onOpenDrawer = ::openDrawer,
                                        drawerDraft = drawerDraft, onDrawerDraftConsumed = { drawerDraft = null },
                                        requestAuthentication = { action -> authenticator.authenticate(LockSession.Purpose.Restore, action) },
                                        onLockChange = { enabled ->
                                            if (enabled) authenticator.authenticate(LockSession.Purpose.Enable) else setLockEnabled(false)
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
            val setupId = pendingTileSetupId ?: config.activeSetupId
            pendingTileSetupId = null
            pendingTileConnect = null
            intent.removeExtra(AlarmScheduler.EXTRA_SETUP_ID)
            intent.removeExtra(VpnTileService.TILE_CONNECT)
            if (config.setups.any { it.id == setupId }) {
                requests.request(ready, ForegroundVpnRequests.Command(connect, if (connect) 30 else null, getString(R.string.setup_trigger_tile), setupId))
            }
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
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(AlarmScheduler.EXTRA_SETUP_ID, pendingTileSetupId)
        pendingTileConnect?.let { outState.putBoolean(VpnTileService.TILE_CONNECT, it) }
        outState.putBoolean(PROTECTED_AREA, protectedAreaRequested)
        outState.putBoolean(DRAWER_OPEN, drawerOpen)
        outState.putInt(HOME_GENERATION, homeGeneration)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND) clearShareIntent() else setIntent(intent)
        val homeIntent = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        if (launcherNavigation(homeIntent, homeHost, drawerOpen) == LauncherNavigation.ResetHome) {
            protectedAreaRequested = false
            if (session.prompt != null) authenticator.cancel()
            drawerOpen = false
            capture.dismiss()
            openAutomation = false
            homeGeneration++
        } else consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?, acceptShare: Boolean = true, newTask: Boolean = false) {
        if (this is WidgetConfigureActivity) {
            protectedAreaRequested = true
            return
        }
        // DashboardActivity is exported. Only the private alias accepts a tile command.
        if (intent?.component?.className == "${packageName}.TileDashboard" && intent.hasExtra(VpnTileService.TILE_CONNECT)) {
            pendingTileSetupId = intent.getStringExtra(AlarmScheduler.EXTRA_SETUP_ID)
            pendingTileConnect = intent.getBooleanExtra(VpnTileService.TILE_CONNECT, false)
        }
        openAutomation = intent?.getBooleanExtra("open_automation", false) == true || intent?.action == QS_PREFERENCES
        if (acceptShare && intent?.component?.className == "${packageName}.WidgetDashboard") {
            widgetLaunches.receive(this, intent, capture.request != null)
            setIntent(Intent(this, DashboardActivity::class.java).setAction(Intent.ACTION_MAIN))
        }
        if (acceptShare && intent?.action == Intent.ACTION_SEND && intent.type?.substringBefore(';')?.trim() == "text/plain") {
            val body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotEmpty() }
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
            val draft = parseSharedText(body, intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
                intent.getCharSequenceExtra(Intent.EXTRA_TITLE))
            widgetLaunches.consumed(widgetLaunches.pending)
            widgetLaunches.showAboveShare(false)
            capture.receive(draft, sharedSetupId(intent), newTask)
            openAutomation = false
        }
        if (openAutomation || capture.request != null || widgetLaunches.pending != null) {
            protectedAreaRequested = true
            drawerOpen = false
        }
    }

    private fun clearShareIntent() {
        setIntent(Intent(this, DashboardActivity::class.java).setAction(Intent.ACTION_MAIN))
    }

    private fun cancelShare() {
        val request = capture.request ?: return
        capture.dismiss()
        if (homeHost) return
        if (request.finishTaskOnCancel && !readHomeRole(this).defaultHome) finishAndRemoveTask()
        else moveTaskToBack(true)
    }

    private companion object {
        const val QS_PREFERENCES = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
        const val PROTECTED_AREA = "launcher_protected_area"
        const val DRAWER_OPEN = "launcher_drawer_open"
        const val HOME_GENERATION = "home_navigation_generation"
    }
}
