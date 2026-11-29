package com.kyamoun.badboud.ui.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.ProcessAuthentication
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.automation.VpnActions
import com.kyamoun.badboud.ui.automation.vpnActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class ServiceOpening(
    val vpn: VpnActions,
    val waiting: Boolean,
    val cancel: () -> Unit,
    val launch: (Service, ServiceTarget, Boolean) -> Unit,
)

@Composable
internal fun serviceOpening(
    services: AppServices, config: Config, report: (String) -> Unit, onOpenFailed: (Boolean) -> Unit,
): ServiceOpening {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val failed = stringResource(R.string.service_open_failed)
    val noApp = stringResource(R.string.native_unavailable)
    val timedOut = stringResource(R.string.vpn_open_timeout)
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var target by rememberSaveable { mutableStateOf(ServiceTarget.Default) }
    var until by rememberSaveable { mutableLongStateOf(0L) }
    var generation by rememberSaveable { mutableLongStateOf(0L) }
    val actions = vpnActions(services, report, onFailure = { pending = null })

    suspend fun open(service: Service, how: ServiceTarget, vpnRequired: Boolean, requestId: Long): Boolean {
        val intent = withContext(Dispatchers.IO) {
            when (how) {
                ServiceTarget.Browser -> runCatching { browserIntent(context, service.url) }.getOrNull()
                else -> service.appPackage?.let { pkg ->
                    runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
                }
            }
        }
        if (generation != requestId || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return false
        val current = services.configStore.config.value
        if (current.security.enabled && !ProcessAuthentication.authenticated) return false
        if (current.services.none { it.id == service.id && it.url == service.url }) return true
        if (vpnRequired && !services.automation.isSelectedVpnConnected()) {
            report(timedOut)
            return true
        }
        val ok = when {
            intent != null && runCatching { context.startActivity(intent) }.isSuccess -> true
            how == ServiceTarget.Default -> {
                val url = service.url.toUri()
                runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url) }
                    .recoverCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }.isSuccess
            }
            else -> false
        }
        if (ok) {
            services.recordOpen(service.id, ItemKind.Service)
            services.scope.launch { services.automation.recordActivity() }
        } else {
            onOpenFailed(service.needsVpn)
            report(if (how == ServiceTarget.AndroidApp) noApp else failed)
        }
        return true
    }
    LaunchedEffect(generation, pending, lifecycle) {
        val id = pending ?: return@LaunchedEffect
        val requestId = generation
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val remaining = until - SystemClock.elapsedRealtime()
            val connected = remaining in 1..VPN_OPEN_TIMEOUT_MS && withTimeoutOrNull(remaining) {
                services.automation.verifiedConnection.first { it }
            } == true
            if (generation != requestId) return@repeatOnLifecycle
            if (!connected) {
                pending = null
                report(timedOut)
                return@repeatOnLifecycle
            }
            val service = services.configStore.config.value.services.find { it.id == id && it.url == pendingUrl }
            // Lifecycle cancellation during package lookup leaves the request for the next resume.
            val finished = service == null || open(service, target, true, requestId)
            if (finished && generation == requestId) pending = null
        }
    }
    fun request(service: Service, how: ServiceTarget, force: Boolean) {
        val requiresVpn = requiresVpnBeforeOpen(config.vpn, service.needsVpn, force)
        val connect = requiresVpn && !services.automation.isSelectedVpnConnected()
        if (connect && actions.busy) return
        val requestId = ++generation
        if (connect) {
            pendingUrl = service.url
            target = how
            until = SystemClock.elapsedRealtime() + VPN_OPEN_TIMEOUT_MS
            pending = service.id
            actions.toggle(true)
        } else {
            pending = null
            scope.launch { open(service, how, requiresVpn, requestId) }
        }
    }
    return ServiceOpening(actions, pending != null, { generation++; pending = null }, ::request)
}

/** Resolve generic web handlers first, so a verified app link cannot capture an explicit browser action. */
private fun browserIntent(context: Context, url: String): Intent? {
    val probe = Intent(Intent.ACTION_VIEW, "https://browser.invalid/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val pm = context.packageManager
    val packages = pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo.packageName }.distinct()
    val preferred = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    if (preferred in packages) return view.setPackage(preferred)
    val choices = packages.map { Intent(view).setPackage(it) }
    val first = choices.firstOrNull() ?: return null
    if (choices.size == 1) return first
    return Intent.createChooser(first, null).putExtra(Intent.EXTRA_INITIAL_INTENTS, choices.drop(1).toTypedArray())
}

private const val VPN_OPEN_TIMEOUT_MS = 120_000L
