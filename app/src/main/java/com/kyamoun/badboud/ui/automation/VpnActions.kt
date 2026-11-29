package com.kyamoun.badboud.ui.automation

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class VpnActions(val busy: Boolean, val toggle: (Boolean) -> Unit, val timer: (Int) -> Unit)

@Composable
internal fun vpnActions(services: AppServices, report: (String) -> Unit): VpnActions {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var busy by remember { mutableStateOf(false) }
    var pendingTimer by rememberSaveable { mutableStateOf<Int?>(null) }
    fun showVpnResult(result: VpnResult) {
        when(result) {
            VpnResult.Sent -> report(resources.getString(R.string.vpn_action_complete))
            is VpnResult.Failed -> report(result.reason)
            is VpnResult.NeedsUser -> {
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    services.notifications.guided(result)
                    return
                }
                report(result.message)
                runCatching { context.startActivity(result.intent) }.onFailure {
                    runCatching { context.startActivity(guidedIntent(context,services.vpnRegistry.selected().packageName)) }
                        .onFailure { failure -> report(failure.message ?: resources.getString(R.string.cannot_open_app)) }
                }
            }
        }
    }
    var requestedVpn by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var requestedMinutes by rememberSaveable { mutableStateOf<Int?>(null) }

    fun sendVpn(on: Boolean, minutes: Int?) {
        busy = true
        scope.launch {
            try {
                val result = if (minutes == null) services.automation.setVpn(on, "Manual", foreground = true)
                    else services.automation.quickTimer(minutes, foreground = true)
                showVpnResult(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                report(failure.message ?: resources.getString(R.string.vpn_action_failed))
            } finally {
                busy = false
            }
        }
    }
    val tunnelPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestedVpn?.let { sendVpn(it, requestedMinutes) }
        requestedVpn = null
        requestedMinutes = null
    }
    fun requestVpn(on: Boolean, minutes: Int? = null) {
        if (busy || requestedVpn != null) return
        busy = true
        scope.launch {
            services.configStore.awaitWrites()
            if (services.configStore.config.value.vpn.provider == VpnProviderId.WireGuard && needsTunnelPermission(context)) {
                requestedVpn = on
                requestedMinutes = minutes
                busy = false
                tunnelPermission.launch(CONTROL_TUNNELS)
            } else sendVpn(on, minutes)
        }
    }
    fun vpn(on: Boolean) = requestVpn(on)
    fun runTimer(minutes: Int) = requestVpn(true, minutes)
    val timerPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingTimer?.let(::runTimer); pendingTimer = null
    }
    fun timer(minutes: Int) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled())
            pendingTimer = minutes
        else runTimer(minutes)
    }
    if (pendingTimer != null) AlertDialog(onDismissRequest = { pendingTimer = null },
        title = { Text(stringResource(R.string.quick_timer)) },
        text = { Text(stringResource(R.string.notification_reason)) },
        confirmButton = { TextAction(onClick = {
            if (Build.VERSION.SDK_INT >= 33) timerPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) { Text(stringResource(R.string.allow_notifications)) } },
        dismissButton = { TextAction(onClick = { pendingTimer?.let(::runTimer); pendingTimer = null }) {
            Text(stringResource(R.string.start_timer))
        } })
    return VpnActions(busy || requestedVpn != null, ::vpn, ::timer)
}
