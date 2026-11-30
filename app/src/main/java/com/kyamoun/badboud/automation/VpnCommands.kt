package com.kyamoun.badboud.automation

import android.content.Context
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.PendingChange
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.SetupVpnPolicy
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.newCommandConnection
import com.kyamoun.badboud.domain.sameTunnelAs
import com.kyamoun.badboud.vpn.NetworkState
import com.kyamoun.badboud.vpn.VpnRegistry
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.VpnStateMonitor
import com.kyamoun.badboud.vpn.guidedIntent
import com.kyamoun.badboud.vpn.providers.TailscaleController
import com.kyamoun.badboud.vpn.providers.WireGuardController
import kotlinx.coroutines.CompletableDeferred

/** Called under the engine mutex. Never hold a receiver or the mutex open waiting for a provider. */
internal class VpnCommands(
    private val context: Context,
    private val configStore: ConfigStore,
    private val stateStore: StateStore,
    private val monitor: VpnStateMonitor,
    private val session: SetupVpnSession,
    private val notifications: NotificationHelper,
    private val mayRetryLeave: (PendingChange) -> Boolean,
) {
    private var waiter: CompletableDeferred<VpnResult>? = null

    fun failWaiter(reason: String) {
        waiter?.complete(VpnResult.Failed(reason))
        waiter = null
    }

    suspend fun start(
        on: Boolean, trigger: String, timer: Int? = null, idle: Int? = null,
        setupId: String, foreground: Boolean = false, scheduled: Boolean = false,
        reply: CompletableDeferred<VpnResult>? = null, stillDue: (() -> Boolean)? = null,
    ) {
        val config = configStore.config.value
        val setup = config.setups.find { it.id == setupId }
        if (setup == null || !setup.vpn.required || setup.vpn.provider == VpnProviderId.None) {
            reply?.complete(VpnResult.Failed(context.getString(R.string.no_vpn_provider)))
            return
        }
        val vpn = setup.vpn
        if (stillDue != null && !stillDue()) {
            stateStore.update { it.copy(leaveCycle = null) }
            notifications.cancelLeavePrompt()
            return
        }
        val state = stateStore.state.value
        val network = monitor.currentVpnState()
        val previous = state.pendingChange
        val initialHandle = network.vpnHandle ?: monitor.handleBeforeCommand()
        if (!on && initialHandle == null && previous == null) {
            stateStore.log(trigger, context.getString(R.string.automation_disconnect),
                context.getString(R.string.tile_vpn_off), setupName = setup.name)
            reply?.complete(VpnResult.Sent)
            return
        }
        val owner = session.owner(config, state, network)
        if (!SetupVpnPolicy.mayCommand(setupId, on, foreground, initialHandle != null, owner, previous?.setupId)) {
            val blocker = previous?.setupId?.takeIf { it != setupId } ?: owner?.takeIf { it != setupId }
            val other = config.setups.find { it.id == blocker }
            val reason = when {
                other == null -> context.getString(R.string.setup_vpn_unmatched)
                previous != null -> context.getString(R.string.setup_vpn_request_busy, other.name)
                else -> context.getString(R.string.setup_vpn_disconnect_first, other.name)
            }
            stateStore.log(trigger, context.getString(if (on) R.string.automation_connect else R.string.automation_disconnect),
                reason, setupName = setup.name)
            reply?.complete(VpnResult.Failed(reason))
            return
        }
        if (previous != null) supersede()
        waiter = reply
        val now = System.currentTimeMillis()
        val change = PendingChange(vpn, on, trigger, now, now + WAIT_MS, timerMinutes = timer,
            idleMinutes = idle, initialHandle = initialHandle, fromLeave = stillDue != null, setupId = setupId, foreground = foreground, setupName = setup.name)
        stateStore.update { it.copy(
            ownerSetupId = setupId, ownerVpn = vpn,
            quickOffAt = it.quickOffAt.takeIf { _ -> it.ownerSetupId == setupId },
            scheduledSession = if (scheduled) on else it.scheduledSession && it.ownerSetupId == setupId,
            pendingChange = change, pendingQuickMinutes = null, pendingQuickUntil = null,
            pendingPrompt = false, lastPromptAt = null, keepUntil = null,
            leaveCycle = null, leaveHoldUntil = null,
        ) }
        notifications.cancelPrompt()
        notifications.cancelLeavePrompt()
        notifications.cancelGuided()
        // Persisting the command can suspend while the activity returns or the VPN changes.
        if (stillDue != null && !stillDue()) {
            supersede()
            return
        }
        val current = monitor.currentVpnState()
        val target = configStore.config.value.setups.find { it.id == setupId }
        val allowed = SetupVpnPolicy.mayCommand(setupId, on, foreground, current.vpnActive,
            session.owner(configStore.config.value, state, current), previous?.setupId)
        if (!allowed || target == null || !target.vpn.required || !target.vpn.sameTunnelAs(vpn) ||
            (!on && (current.vpnHandle != initialHandle || (initialHandle != null &&
                session.owner(configStore.config.value, state, current) != setupId)))) {
            supersede()
            return
        }
        val alreadyReached = if (on) stateStore.state.value.verified(vpn, current.vpnHandle, current.vpnOwnerUid)
            else initialHandle == null
        if (alreadyReached && (previous == null || previous.on == on)) {
            finish(change, VpnResult.Sent, current.vpnHandle)
            return
        }
        val provider = VpnRegistry { vpn }.selected()
        val result = if (on) provider.connect(context) else provider.disconnect(context)
        // A guided notification can outlive this network. Open the app for a human decision,
        // including providers whose Disconnect activity would immediately tear down their current tunnel.
        val guided = if (!on && result is VpnResult.NeedsUser)
            VpnResult.NeedsUser(guidedIntent(context, provider.packageName), result.message) else result
        if (guided != VpnResult.Sent) finish(change, guided)
    }

    suspend fun supersede() {
        val change = stateStore.state.value.pendingChange ?: return
        val reason = context.getString(R.string.vpn_request_replaced)
        waiter?.complete(VpnResult.Failed(reason))
        waiter = null
        stateStore.update { it.copy(pendingChange = null) }
        log(change, reason)
    }

    suspend fun verify() {
        val change = stateStore.state.value.pendingChange ?: return
        val selected = configStore.config.value.setups.find { it.id == change.setupId }?.vpn
        if (selected?.required != true || !change.vpn.sameTunnelAs(selected)) {
            supersede()
            return
        }
        val now = System.currentTimeMillis()
        val network = if (change.fromLeave) monitor.currentVpnState() else monitor.state.value
        if (change.guided && now >= change.verifyAt) {
            // The timer's hard-off alarm consumes its deadline together with due calendar alarms.
            if (change.timerMinutes == null) stateStore.update { it.copy(pendingChange = null) }
            return
        }
        val reached = if (change.on) {
            val named = change.vpn.provider in setOf(VpnProviderId.WireGuard, VpnProviderId.OpenVpnAndroid) &&
                !change.vpn.tunnelName.isNullOrBlank()
            (!change.guided || !named) && newCommandConnection(change.initialHandle, network.vpnHandle, session.ownerMatches(change.vpn, network),
                withinDirectWait = !change.guided && now <= change.verifyAt)
        } else !network.vpnActive && (change.fromLeave || !monitor.awaitingLegacyVpn || now >= change.verifyAt)
        if (reached) {
            finish(change, VpnResult.Sent, network.vpnHandle)
            return
        }
        if (now < change.verifyAt) return
        val provider = VpnRegistry { change.vpn }.selected()
        if (provider is TailscaleController && !change.alternate) {
            val next = change.copy(alternate = true, verifyAt = now + WAIT_MS,
                initialHandle = change.initialHandle ?: monitor.handleBeforeCommand())
            stateStore.update { it.copy(pendingChange = next) }
            if (!retryAllowed(next)) return
            val result = provider.send(context, change.on, alternate = true)
            if (result != VpnResult.Sent) finish(next, result)
        } else {
            if (!retryAllowed(change)) return
            val result = when (provider) {
                is TailscaleController -> provider.fallback(context, change.on)
                is WireGuardController -> provider.fallback(context)
                else -> VpnResult.NeedsUser(guidedIntent(context, provider.packageName),
                    context.getString(R.string.vpn_state_unchanged))
            }
            finish(change, result)
        }
    }

    private suspend fun retryAllowed(change: PendingChange): Boolean {
        val network = monitor.currentVpnState()
        if (change.on && !change.foreground && network.vpnActive && selectedHandle(network) == null) {
            supersede()
            return false
        }
        if (!change.on) {
            if (network.vpnHandle != change.initialHandle || selectedHandle(network) == null ||
                (change.fromLeave && !mayRetryLeave(change))) {
                supersede()
                return false
            }
        }
        return true
    }

    fun selectedHandle(network: NetworkState): Long? {
        val state = stateStore.state.value
        return network.vpnHandle?.takeIf { it == state.vpnNetworkHandle && state.ownerSetupId != null &&
            session.owner(configStore.config.value, state, network) == state.ownerSetupId }
    }

    suspend fun confirmGuided(change: PendingChange, handle: Long): Boolean {
        val network = monitor.state.value
        if (!change.guided || change != stateStore.state.value.pendingChange ||
            change.verifyAt <= System.currentTimeMillis() || configStore.config.value.setups.none { it.id == change.setupId && it.vpn.required && it.vpn.sameTunnelAs(change.vpn) } ||
            network.vpnHandle != handle || session.ownerMatches(change.vpn, network) == false) return false
        finish(change, VpnResult.Sent, handle)
        return true
    }

    private suspend fun finish(change: PendingChange, result: VpnResult, handle: Long? = null) {
        val now = System.currentTimeMillis()
        val timer = change.timerMinutes
        val guidedDeadline = timer?.let { change.startedAt + it * 60_000L }
        stateStore.update { state ->
            when {
                result == VpnResult.Sent && change.on -> state.copy(
                    pendingChange = null, turnedOnByUs = true, vpnSessionStart = state.vpnSessionStart ?: now,
                    verifiedVpn = change.vpn, verifiedHandle = handle, vpnNetworkHandle = handle,
                    leaveCycle = state.leaveCycle?.onConnection(handle, connecting = true),
                    verifiedPackageUid = session.packageUid(change.vpn), lastActivity = now,
                    quickOffAt = timer?.let { if (change.guided) change.verifyAt else now + it * 60_000L }
                        ?: state.quickOffAt,
                )
                result == VpnResult.Sent -> state.copy(
                    pendingChange = null, turnedOnByUs = false, vpnSessionStart = null, scheduledSession = false,
                    quickOffAt = null, verifiedVpn = null, verifiedHandle = null,
                    leaveCycle = null, leaveHoldUntil = null,
                )
                result is VpnResult.NeedsUser && change.on -> state.copy(
                    pendingChange = change.copy(guided = true, verifyAt = guidedDeadline ?: (now + 120_000L)),
                    quickOffAt = guidedDeadline ?: state.quickOffAt, lastActivity = now)
                else -> state.copy(pendingChange = null, lastActivity = now)
            }
        }
        val hasCaller = waiter?.isActive == true
        var description = when (result) {
            VpnResult.Sent -> context.getString(R.string.vpn_system_confirmed)
            is VpnResult.NeedsUser -> result.message
            is VpnResult.Failed -> result.reason
        }
        if (result == VpnResult.Sent) {
            if (change.on) {
                notifications.cancelGuided()
                val remaining = stateStore.state.value.quickOffAt?.let { ((it - now + 59_999) / 60_000).coerceAtLeast(0).toInt() }
                notifications.timers(change.setupId, remaining)
            } else {
                notifications.cancelStatus()
                notifications.cancelLeavePrompt()
                change.idleMinutes?.let { notifications.turnedOff(change.setupId, it) }
            }
        } else if (result is VpnResult.NeedsUser && !hasCaller && !notifications.guided(result)) {
            description = context.getString(R.string.guided_notification_unavailable, result.message)
        }
        log(change, description)
        waiter?.complete(result)
        waiter = null
    }

    private suspend fun log(change: PendingChange, result: String) {
        val name = configStore.config.value.setups.find { it.id == change.setupId }?.name ?: change.setupName ?: change.setupId
        stateStore.log(change.trigger, action(change), result, elapsed(change), name)
    }

    private fun action(change: PendingChange) = context.getString(
        if (change.on) R.string.automation_connect else R.string.automation_disconnect)
    private fun elapsed(change: PendingChange) = (System.currentTimeMillis() - change.startedAt).coerceAtLeast(0)
    private companion object { const val WAIT_MS = 10_000L }
}
