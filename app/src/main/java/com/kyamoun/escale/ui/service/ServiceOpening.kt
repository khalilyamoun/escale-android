package com.kyamoun.escale.ui.service

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.ProcessAuthentication
import com.kyamoun.escale.R
import com.kyamoun.escale.data.currentNetworkValidated
import com.kyamoun.escale.data.currentRoute
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.automation.VpnActions
import com.kyamoun.escale.ui.automation.vpnActions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

internal class ServiceOpening(
    val vpn: VpnActions,
    val waiting: Boolean,
    val cancel: () -> Unit,
    val launch: (Service, ServiceTarget, Boolean) -> Unit,
    /** Opens the pending service now, without waiting for the VPN to be confirmed. */
    val openAnyway: () -> Unit = {},
)

/** Keep only the intended launch destination across rotation and trips to the VPN provider. */
@Serializable
private data class PendingOpen(
    val id: String, val kind: ServiceKind, val url: String, val appPackage: String?,
    val serial: Long?, val needsVpn: Boolean, val target: ServiceTarget, val deadline: Long,
    val awaitingCommand: Boolean = true, val connectionFailed: Boolean = false,
) {
    fun matches(service: Service) = service.id == id && service.kind == kind && service.url == url &&
        service.appPackage == appPackage && service.appUserSerial == serial && service.needsVpn == needsVpn
}

private val pendingSaver = Saver<PendingOpen?, String>(
    save = { request -> request?.let { ConfigCodec.json.encodeToString(PendingOpen.serializer(), it) } },
    restore = { ConfigCodec.json.decodeFromString(PendingOpen.serializer(), it) },
)

@Composable
internal fun serviceOpening(
    services: AppServices, config: Config, report: (String) -> Unit, onOpenFailed: (Boolean) -> Unit,
    onRemove: (Service) -> Unit,
): ServiceOpening {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val catalog = services.launcherApps
    val failed = stringResource(R.string.service_open_failed)
    val noApp = stringResource(R.string.native_unavailable)
    val unpauseHint = stringResource(R.string.service_unpause_hint)
    val timedOut = stringResource(R.string.vpn_open_timeout)
    var pending by rememberSaveable(stateSaver = pendingSaver) { mutableStateOf<PendingOpen?>(null) }
    var generation by rememberSaveable { mutableLongStateOf(0L) }
    var missing by rememberSaveable { mutableStateOf<String?>(null) }
    val actions = vpnActions(services, config.activeSetupId, report, onCancel = { generation++; pending = null }, onFailure = {
        val request = pending
        if (request != null && !request.awaitingCommand && request.kind == ServiceKind.App) {
            pending = request.copy(connectionFailed = true)
            true
        } else {
            if (request?.awaitingCommand == false) pending = null
            false
        }
    })

    val setupId = config.activeSetupId
    fun active(requestId: Long): Boolean = generation == requestId && services.configStore.config.value.activeSetupId == setupId &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !services.configStore.recoveryRequired.value &&
        !ProcessAuthentication.needsUnlock(services.configStore.config.value.security)

    fun handleUnavailable(service: Service, status: AppStatus) {
        when (status) {
            AppStatus.NotInstalled -> missing = service.id
            AppStatus.WorkPaused -> if (!catalog.requestUnpause(service))
                report(unpauseHint)
            else -> report(noApp)
        }
    }

    suspend fun open(service: Service, request: PendingOpen, requestId: Long, verify: Boolean,
                     resolvedApp: DrawerApp? = null): Boolean {
        val app = if (service.kind == ServiceKind.App && resolvedApp == null) catalog.resolveService(service) else null
        val linkIntent = if (service.kind == ServiceKind.Link) resolveLink(context, service, request.target) else null
        if (!active(requestId)) return false
        if (services.configStore.config.value.services.none(request::matches)) return true
        if (app != null && app.first != AppStatus.Available) {
            handleUnavailable(service, app.first)
            return true
        }
        val unverified = verify && !services.automation.isSelectedVpnConnected()
        // Android hides which app owns a VPN. When some VPN is up but cannot be attributed to this
        // setup, opening is more useful than keeping the service closed.
        if (unverified && service.kind == ServiceKind.Link && !services.vpnMonitor.currentVpnState().vpnActive) {
            report(timedOut)
            return true
        }
        if (service.kind == ServiceKind.App) services.automation.startAppVisit(service, setupId)
        val ok = when (service.kind) {
            ServiceKind.App -> (resolvedApp ?: app?.second)?.let(catalog::open) == true
            ServiceKind.Link -> openLink(context, service.url, request.target, linkIntent)
        }
        if (ok) {
            onOpenFailed(false)
            if (unverified) Toast.makeText(context, R.string.service_open_without_vpn, Toast.LENGTH_SHORT).show()
            services.recordOpen(service.id, ItemKind.Service, setupId)
            services.scope.launch { services.automation.recordActivity(setupId) }
        } else {
            onOpenFailed(service.needsVpn)
            if (service.kind == ServiceKind.App) {
                services.automation.endAppVisit()
                val (status, _) = catalog.resolveService(service)
                if (active(requestId)) handleUnavailable(service, status)
            } else report(if (request.target == ServiceTarget.AndroidApp) noApp else failed)
        }
        return true
    }

    LaunchedEffect(generation, pending, actions.busy, lifecycle) {
        val request = pending ?: return@LaunchedEffect
        val requestId = generation
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (request.awaitingCommand) {
                if (!actions.busy && active(requestId)) {
                    if (services.configStore.config.value.services.none(request::matches)) {
                        pending = null
                    } else {
                        pending = request.copy(awaitingCommand = false,
                            deadline = SystemClock.elapsedRealtime() + VPN_OPEN_TIMEOUT_MS)
                        if (!services.automation.isSelectedVpnConnected()) actions.toggle(true)
                    }
                }
                return@repeatOnLifecycle
            }
            val remaining = request.deadline - SystemClock.elapsedRealtime()
            if (!request.connectionFailed && remaining in 1..VPN_OPEN_TIMEOUT_MS &&
                !services.automation.isSelectedVpnConnected()) {
                withTimeoutOrNull(remaining) { services.automation.verifiedConnection.first { it } }
            }
            if (pending != request || !active(requestId)) return@repeatOnLifecycle
            val service = services.configStore.config.value.services.find(request::matches)
            val finished = service == null || open(service, request, requestId, verify = true)
            if (finished && generation == requestId) pending = null
        }
    }

    /** True when the service answers without the VPN, from a fresh measurement or one short request. */
    suspend fun reachableDirectly(service: Service): Boolean = reachableDirectly(services, setupId, service)

    fun request(service: Service, how: ServiceTarget, force: Boolean) {
        val requestId = ++generation
        pending = null
        missing = null
        scope.launch {
            val app = if (service.kind == ServiceKind.App) catalog.resolveService(service) else null
            val request = PendingOpen(service.id, service.kind, service.url, service.appPackage, service.appUserSerial,
                service.needsVpn, how, deadline = 0L)
            val current = services.configStore.config.value
            if (!active(requestId) || current.services.none(request::matches)) return@launch
            if (app != null && app.first != AppStatus.Available) {
                handleUnavailable(service, app.first)
                return@launch
            }
            if (shouldConnectBeforeOpen(current.vpn, service, services.automation.isSelectedVpnConnected(), force)) {
                if (DirectOpen.eligible(current.vpn, service, force) && reachableDirectly(service)) {
                    if (active(requestId)) open(service, request, requestId, verify = false)
                } else if (active(requestId)) pending = request
            } else {
                open(service, request, requestId, requiresVpnBeforeOpen(current.vpn, service, force), app?.second)
            }
        }
    }

    config.services.find { it.id == missing && it.kind == ServiceKind.App }?.let { service ->
        MissingAppDialog(services, service, onDismiss = { missing = null }, onRemove = {
            missing = null
            onRemove(service)
        }, report = report)
    }
    fun openAnyway() {
        val request = pending ?: return
        val requestId = ++generation
        pending = null
        val service = services.configStore.config.value.services.find(request::matches) ?: return
        scope.launch { open(service, request, requestId, verify = false) }
    }

    return ServiceOpening(actions, pending != null, { generation++; pending = null }, ::request, ::openAnyway)
}

private const val VPN_OPEN_TIMEOUT_MS = 60_000L

/** True when the service answers without the VPN, from a fresh measurement or one short request. */
internal suspend fun reachableDirectly(services: AppServices, setupId: String, service: Service): Boolean {
    val context = services.context
    val route = try { currentRoute(context) } catch (_: SecurityException) { return false }
    val validated = try { currentNetworkValidated(context) } catch (_: SecurityException) { false }
    val https = DirectOpen.isHttps(service.url)
    val latest = services.probes.history.value[setupId]?.get(service.id)
        ?.takeIf { it.url == service.url }?.samples?.lastOrNull()
    return when (DirectOpen.fromHistory(latest, route, System.currentTimeMillis(), https, validated)) {
        DirectOpen.Verdict.Open -> true
        DirectOpen.Verdict.UseVpn -> false
        DirectOpen.Verdict.Check -> DirectOpen.answered(services.probes.directCheck(service), https, validated)
    }
}
