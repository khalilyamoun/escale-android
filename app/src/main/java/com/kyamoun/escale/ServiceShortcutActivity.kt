package com.kyamoun.escale

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStateAtLeast
import com.kyamoun.escale.domain.Appearance
import com.kyamoun.escale.domain.AppStatus
import com.kyamoun.escale.domain.DrawerApp
import com.kyamoun.escale.domain.DirectOpen
import com.kyamoun.escale.domain.ItemKind
import com.kyamoun.escale.domain.ServiceKind
import com.kyamoun.escale.domain.ServiceTarget
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.domain.requiresVpnBeforeOpen
import com.kyamoun.escale.launcher.ServiceShortcutTarget
import com.kyamoun.escale.launcher.serviceTile
import com.kyamoun.escale.ui.service.openLink
import com.kyamoun.escale.ui.service.reachableDirectly
import com.kyamoun.escale.ui.service.resolveLink
import com.kyamoun.escale.ui.theme.EscaleTheme
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.vpn.VpnResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Behind a home screen shortcut for a service. When it needs the VPN and the VPN is off, this turns it on,
 * shows the service's icon until the tunnel is up, then opens the app or a Custom Tab. Otherwise it opens
 * at once and draws nothing. Leaving afterwards follows the setup's usual leave rule.
 */
class ServiceShortcutActivity : FragmentActivity() {
    private class Target(val shortcut: ServiceShortcutTarget, val setupName: String, val service: Service, val app: DrawerApp?)

    private var step by mutableStateOf(ShortcutStep.Starting)
    private var detail by mutableStateOf<String?>(null)
    private var icon by mutableStateOf<Bitmap?>(null)
    private var appearance by mutableStateOf<Appearance?>(null)
    private var services: AppServices? = null
    private var target: Target? = null
    private var work: Job? = null
    /** This shortcut asked for the VPN and nothing has used it yet, so cancelling turns it off again. */
    private var turnedOn = false
    /** The VPN app or the device credential screen is in front, so stopping is not leaving. */
    private var away = false
    private var done = false
    private lateinit var authenticator: LocalAuthenticator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After process death the moment has passed: the user is no longer waiting for this app.
        if (savedInstanceState != null || intent.action != ACTION) { close(); return }
        enableEdgeToEdge()
        authenticator = LocalAuthenticator(this, ViewModelProvider(this)[LockSession::class.java]) {}
        onBackPressedDispatcher.addCallback(this) { cancel() }
        setContent {
            val look = appearance ?: return@setContent
            EscaleTheme(look) {
                ShortcutSplash(icon, step, detail, onCancel = ::cancel, onOpenAnyway = ::openAnyway)
            }
        }
        work = lifecycleScope.launch { start() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A second tap while the first is still connecting: keep the first request.
    }

    override fun onStart() {
        super.onStart()
        ProcessAuthentication.onStart(services?.configStore?.config?.value?.security, interactive())
        away = false
    }

    override fun onStop() {
        ProcessAuthentication.onStop(services?.configStore?.config?.value?.security, isChangingConfigurations)
        // Going Home while the VPN connects means the user no longer wants the app. Never open it later.
        if (!done && !away && !isChangingConfigurations && step == ShortcutStep.Connecting) cancel()
        super.onStop()
    }

    private fun interactive() = getSystemService(PowerManager::class.java).isInteractive

    private suspend fun start() {
        val app = awaitAppServices()
        services = app
        ProcessAuthentication.foreground(app.configStore.config.value.security, interactive())
        val shortcut = ServiceShortcutTarget.from(intent) ?: return close()
        if (app.configStore.recoveryRequired.value) return openEscale()
        val config = app.configStore.config.value
        val setup = config.setups.find { it.id == shortcut.setupId }
        val service = shortcut.serviceIn(config)
        if (setup == null || service == null) return close(getString(R.string.shortcut_removed))
        if (ProcessAuthentication.needsUnlock(config.security) && !unlock()) return close()
        val (status, drawerApp) = if (service.kind == ServiceKind.App) app.launcherApps.resolveService(service)
            else AppStatus.Available to null
        if (status != AppStatus.Available || (service.kind == ServiceKind.App && drawerApp == null)) {
            if (status == AppStatus.WorkPaused && app.launcherApps.requestUnpause(service)) return close()
            return close(if (status == AppStatus.WorkPaused) getString(R.string.service_unpause_hint)
                else getString(R.string.shortcut_app_missing, service.name))
        }
        val current = Target(shortcut, setup.name, service, drawerApp)
        target = current
        if (!requiresVpnBeforeOpen(setup.vpn, service, explicit = false) || setup.id in app.automation.vpnUpSetups())
            return open()
        // A web service that answers on this network opens without the VPN, as it does from Home.
        if (DirectOpen.eligible(setup.vpn, service, explicit = false) && reachableDirectly(app, setup.id, service))
            return open()
        val metrics = resources.displayMetrics
        val size = (72 * metrics.density).toInt()
        icon = if (drawerApp != null) app.launcherApps.icon(drawerApp, metrics.densityDpi, size)
            else serviceTile(service, app.faviconCache.cached(service), size, round = true)
        appearance = config.appearance
        step = ShortcutStep.Connecting
        turnedOn = true
        app.notifications.connectingFor(setup.name, service.name)
        connect(app, current)
    }

    private suspend fun connect(app: AppServices, current: Target) {
        val setupId = current.shortcut.setupId
        val result = try {
            app.automation.setVpn(true, getString(R.string.shortcut_trigger), foreground = true, setupId = setupId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            VpnResult.Failed(failure.message ?: getString(R.string.vpn_action_failed))
        }
        when (result) {
            VpnResult.Sent -> if (vpnUp(app, setupId, SETTLE_MS)) open() else fail(getString(R.string.shortcut_vpn_timeout))
            is VpnResult.NeedsUser -> {
                // Some VPN apps only connect from their own screen. Wait for the tunnel, then open on return.
                step = ShortcutStep.Guided
                detail = result.message
                away = runCatching { startActivity(Intent(result.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                if (!vpnUp(app, setupId, GUIDED_MS)) return fail(getString(R.string.shortcut_vpn_timeout))
                lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {}
                open()
            }
            is VpnResult.Failed -> fail(result.reason)
        }
    }

    private suspend fun vpnUp(app: AppServices, setupId: String, timeout: Long): Boolean =
        withTimeoutOrNull(timeout) { app.automation.vpnUp.first { setupId in it } } != null

    private suspend fun unlock(): Boolean {
        step = ShortcutStep.Unlocking
        away = true
        lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {}
        authenticator.authenticate(LockSession.Purpose.Unlock)
        val phase = snapshotFlow { ProcessAuthentication.phase to ProcessAuthentication.errorMessage }.first { (phase, error) ->
            phase == ProcessAuthentication.Phase.Authenticated || phase == ProcessAuthentication.Phase.Cancelled || error != null
        }.first
        away = false
        ProcessAuthentication.errorMessage?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
        return phase == ProcessAuthentication.Phase.Authenticated
    }

    private suspend fun open() {
        val app = services ?: return
        val current = target ?: return
        val setupId = current.shortcut.setupId
        val opened = if (current.app != null) {
            // Before the launch, so the leave timer treats the app as part of the visit.
            app.automation.startAppVisit(current.service, setupId)
            app.launcherApps.open(current.app)
        } else {
            // A Custom Tab session reports when the tab is shown and hidden, which drives the leave timer.
            val tab = resolveLink(this, current.service, ServiceTarget.Default)
            openLink(this, current.service.url, ServiceTarget.Default, tab, newTask = true)
        }
        if (opened) {
            turnedOn = false
            app.recordOpen(current.service.id, ItemKind.Service, setupId)
            app.scope.launch { app.automation.recordActivity(setupId) }
            app.serviceShortcuts.reportUsed(current.shortcut)
        } else if (current.app != null) app.automation.endAppVisit()
        // Without a visit (no leave rule, or opened without the VPN) the progress notification has no successor.
        if (app.stateStore.state.value.appVisit == null) app.notifications.cancelAppVisit()
        if (opened) close() else cancel(getString(if (current.app != null) R.string.native_unavailable else R.string.service_open_failed))
    }

    private fun fail(reason: String) {
        step = ShortcutStep.Failed
        detail = reason
        services?.notifications?.cancelAppVisit()
    }

    private fun openAnyway() {
        if (done) return
        work?.cancel()
        turnedOn = false
        work = lifecycleScope.launch { open() }
    }

    private fun cancel(message: String? = null) {
        if (done) return
        work?.cancel()
        val app = services
        val setupId = target?.shortcut?.setupId
        if (app != null && setupId != null && turnedOn) {
            app.notifications.cancelAppVisit()
            val trigger = getString(R.string.shortcut_trigger)
            // A direct VPN app may still connect a moment after Cancel. Turn it off once it does.
            app.scope.launch {
                if (vpnUp(app, setupId, CANCEL_MS)) app.automation.setVpn(false, trigger, setupId = setupId)
            }
        }
        close(message)
    }

    private fun openEscale() {
        runCatching { startActivity(Intent(this, WidgetDashboard::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        close()
    }

    private fun close(message: String? = null) {
        if (done) return
        done = true
        message?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show() }
        finish()
    }

    internal companion object {
        const val ACTION = "com.kyamoun.escale.OPEN_SERVICE"
        /** A provider that reports success is normally verified already; this covers the last network callback. */
        private const val SETTLE_MS = 5_000L
        /** Matches how long a guided connection stays pending. */
        private const val GUIDED_MS = 120_000L
        private const val CANCEL_MS = 15_000L
    }
}

internal enum class ShortcutStep { Starting, Unlocking, Connecting, Guided, Failed }

@Composable
internal fun ShortcutSplash(icon: Bitmap?, step: ShortcutStep, detail: String?, onCancel: () -> Unit, onOpenAnyway: () -> Unit) {
    val colors = LocalTheme.current.colors
    val working = step == ShortcutStep.Connecting || step == ShortcutStep.Guided
    // Fade in, like an app's starting window, rather than flashing over the home screen.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "splash")
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(colors.background)) {
        // The icon sits at the exact centre of the window, where Android's own starting window puts it.
        Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(72.dp)) {
                if (icon != null) Image(icon.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (step == ShortcutStep.Connecting) stringResource(R.string.shortcut_connecting) else detail.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = if (step == ShortcutStep.Failed) colors.text else colors.textMuted)
                Spacer(Modifier.height(16.dp))
                Box(Modifier.width(96.dp).height(2.dp)) {
                    if (working) LinearProgressIndicator(Modifier.fillMaxSize(), color = colors.accent, trackColor = colors.outline)
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), color = colors.text) }
            if (step == ShortcutStep.Failed || step == ShortcutStep.Guided)
                TextButton(onClick = onOpenAnyway) { Text(stringResource(R.string.vpn_open_anyway), color = colors.accent) }
        }
    }
}
