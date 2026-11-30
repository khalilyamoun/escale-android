package com.kyamoun.badboud.ui.automation

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import com.kyamoun.badboud.ui.components.FormDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ProcessAuthentication
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.sameTunnelAs
import com.kyamoun.badboud.vpn.*
import kotlinx.coroutines.launch

internal class VpnActions(val busy: Boolean, val toggle: (Boolean) -> Unit, val timer: (Int) -> Unit)

@Composable
internal fun vpnActions(services: AppServices, setupId: String, report: (String) -> Unit,
                        onCancel: () -> Unit, onFailure: () -> Boolean): VpnActions {
    val resources = LocalResources.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalActivity.current
    val requests: ForegroundVpnRequests = viewModel()
    val step = requests.step
    var pendingTimer by rememberSaveable(setupId) { mutableStateOf<Int?>(null) }
    val registry = checkNotNull(LocalActivityResultRegistryOwner.current).activityResultRegistry
    var permission by remember(registry) { mutableStateOf<ActivityResultLauncher<String>?>(null) }
    DisposableEffect(registry, lifecycleOwner, requests) {
        // A fixed registry key survives both rotation and the dashboard leaving composition for the lock screen.
        val launcher = registry.register("badboud.vpn.control_tunnels", ActivityResultContracts.RequestPermission()) {
            requests.permissionReturned(services)
        }
        permission = launcher
        val lifecycle = lifecycleOwner.lifecycle
        fun background() = requests.allowBackgroundNotification(
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && activity?.isChangingConfigurations != true)
        val observer = LifecycleEventObserver { _, _ -> background() }
        lifecycle.addObserver(observer)
        background()
        onDispose {
            lifecycle.removeObserver(observer)
            launcher.unregister()
            permission = null
            requests.allowBackgroundNotification(activity?.isChangingConfigurations != true)
        }
    }
    val latestReport by rememberUpdatedState(report)
    val failed by rememberUpdatedState(onFailure)
    val cancel by rememberUpdatedState(onCancel)
    val config by services.configStore.config.collectAsStateWithLifecycle()
    val allowed = !config.security.enabled || ProcessAuthentication.authenticated
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val network by services.vpnMonitor.state.collectAsStateWithLifecycle()
    val guide = runtime.pendingChange?.takeIf { it.guided && it.setupId == config.activeSetupId && it.vpn.sameTunnelAs(config.vpn) }
    val handle = network.vpnHandle
    var dismissedGuide by rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    if (allowed && guide != null && handle != null && dismissedGuide != guide.startedAt) {
        val vpn = guide.vpn
        val provider = services.vpnRegistry.get(vpn.provider).displayName
        val label = if (vpn.provider in setOf(VpnProviderId.WireGuard, VpnProviderId.OpenVpnAndroid) &&
            !vpn.tunnelName.isNullOrBlank()) "$provider (${vpn.tunnelName})" else provider
        fun dismiss() {
            dismissedGuide = guide.startedAt
            if (services.configStore.config.value.activeSetupId == guide.setupId) cancel()
        }
        FormDialog(onDismissRequest = ::dismiss,
            title = { Text(stringResource(R.string.confirm_provider_title, label)) },
            text = { Text(stringResource(R.string.confirm_provider_detail)) },
            confirmButton = { TextAction(onClick = {
                scope.launch {
                    if (!services.automation.confirmGuided(guide, handle) && services.configStore.config.value.activeSetupId == guide.setupId) {
                        if (failed()) dismissedGuide = guide.startedAt
                        else latestReport(resources.getString(R.string.provider_unconfirmed))
                    }
                }
            }) { Text(stringResource(R.string.confirm_provider_action)) } },
            dismissButton = { TextAction(onClick = ::dismiss) { Text(stringResource(R.string.cancel)) } })
    }
    LaunchedEffect(step, permission, lifecycleOwner, allowed, setupId) {
        if (!allowed) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (services.configStore.config.value.security.enabled && !ProcessAuthentication.authenticated) return@repeatOnLifecycle
            when (step) {
                is ForegroundVpnRequests.Step.TunnelPermission -> {
                    val launcher = permission
                    if (launcher != null && requests.markPermissionLaunched(step)) {
                        try { launcher.launch(CONTROL_TUNNELS) }
                        catch (_: RuntimeException) { requests.permissionReturned(services) }
                    }
                }
                is ForegroundVpnRequests.Step.Finished -> if (requests.consume(step)) {
                    if (step.setupId != null && (step.setupId != setupId ||
                            services.configStore.config.value.activeSetupId != step.setupId)) return@repeatOnLifecycle
                    when (val result = step.result) {
                        VpnResult.Sent -> latestReport(resources.getString(R.string.vpn_action_complete))
                        is VpnResult.Failed -> if (!failed()) latestReport(result.reason)
                        is VpnResult.NeedsUser -> {
                            runCatching { context.startActivity(result.intent) }
                                .recoverCatching {
                                    context.startActivity(guidedIntent(context, null))
                                }
                                .onSuccess { latestReport(result.message) }
                                .onFailure { failure ->
                                    if (!failed()) latestReport(failure.message ?: resources.getString(R.string.cannot_open_app))
                                }
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    fun vpn(on: Boolean) = requests.request(services, ForegroundVpnRequests.Command(on, null, setupId = setupId))
    fun runTimer(minutes: Int) = requests.request(services, ForegroundVpnRequests.Command(true, minutes, setupId = setupId))
    val timerPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingTimer?.let(::runTimer); pendingTimer = null
    }
    fun timer(minutes: Int) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled())
            pendingTimer = minutes
        else runTimer(minutes)
    }
    if (pendingTimer != null) FormDialog(onDismissRequest = { pendingTimer = null },
        title = { Text(stringResource(R.string.quick_timer)) },
        text = { Text(stringResource(R.string.notification_reason)) },
        confirmButton = { TextAction(onClick = {
            if (Build.VERSION.SDK_INT >= 33) timerPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) { Text(stringResource(R.string.allow_notifications)) } },
        dismissButton = { TextAction(onClick = { pendingTimer?.let(::runTimer); pendingTimer = null }) {
            Text(stringResource(R.string.start_timer))
        } })
    return VpnActions(step != ForegroundVpnRequests.Step.Idle, ::vpn, ::timer)
}
