package com.kyamoun.badboud.automation

import android.content.Context
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.PendingChange
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.LeavePolicy
import com.kyamoun.badboud.domain.VpnConfig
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
    private val registry: VpnRegistry,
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
        reply: CompletableDeferred<VpnResult>? = null, stillDue: (() -> Boolean)? = null,
    ) {
        val vpn = configStore.config.value.vpn
        if (!vpn.required || vpn.provider == VpnProviderId.None) {
            reply?.complete(VpnResult.Failed(context.getString(R.string.no_vpn_provider)))
            return
        }
        if (stillDue != null && !stillDue()) {
            stateStore.update { it.copy(leaveCycle = null) }
            notifications.cancelLeavePrompt()
            return
        }
        val previous = stateStore.state.value.pendingChange
        if (previous != null) supersede()
        waiter = reply
        val now = System.currentTimeMillis()
        val network = if (stillDue != null) monitor.currentVpnState() else monitor.state.value
        val initialHandle = if (stillDue != null) network.vpnHandle else monitor.handleBeforeCommand()
        val change = PendingChange(vpn, on, trigger, now, now + WAIT_MS, timerMinutes = timer,
            idleMinutes = idle, initialHandle = initialHandle, fromLeave = stillDue != null)
        stateStore.update { it.copy(
            pendingChange = change, pendingQuickMinutes = null, pendingQuickUntil = null,
            pendingPrompt = false, lastPromptAt = null, keepUntil = null,
            leaveCycle = null, leaveHoldUntil = null,
        ) }
        notifications.cancelPrompt()
        notifications.cancelLeavePrompt()
        notifications.cancelGuided()
        // Persisting the command can suspend while the activity returns or the VPN changes.
        if (stillDue != null && !stillDue()) {
            stateStore.update { it.copy(pendingChange = null) }
            return
        }
        val alreadyReached = if (on) stateStore.state.value.verified(vpn, network.vpnHandle, network.vpnOwnerUid)
            else initialHandle == null
        if (alreadyReached && (previous == null || previous.on == on)) {
            finish(change, VpnResult.Sent, network.vpnHandle)
            return
        }
        val provider = registry.get(vpn.provider)
        val result = if (on) provider.connect(context) else provider.disconnect(context)
        if (result != VpnResult.Sent) finish(change, result)
    }

    suspend fun supersede() {
        val change = stateStore.state.value.pendingChange ?: return
        val reason = context.getString(R.string.vpn_request_replaced)
        waiter?.complete(VpnResult.Failed(reason))
        waiter = null
        stateStore.update { it.copy(pendingChange = null) }
        stateStore.log(change.trigger, action(change), reason, elapsed(change))
    }

    suspend fun verify() {
        val change = stateStore.state.value.pendingChange ?: return
        val selected = configStore.config.value.vpn
        if (!selected.required || !change.vpn.sameTunnelAs(selected)) {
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
            newCommandConnection(change.initialHandle, network.vpnHandle, ownerMatches(change.vpn, network),
                withinDirectWait = !change.guided && now <= change.verifyAt)
        } else !network.vpnActive && (change.fromLeave || !monitor.awaitingLegacyVpn || now >= change.verifyAt)
        if (reached) {
            finish(change, VpnResult.Sent, network.vpnHandle)
            return
        }
        if (now < change.verifyAt) return
        val provider = registry.get(change.vpn.provider)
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
        if (!change.fromLeave || mayRetryLeave(change)) return true
        stateStore.update { it.copy(pendingChange = null) }
        return false
    }

    fun selectedHandle(network: NetworkState): Long? {
        val handle = network.vpnHandle ?: return null
        if (!network.vpnActive) return null
        val vpn = configStore.config.value.vpn
        val verified = stateStore.state.value.verified(vpn, handle, network.vpnOwnerUid)
        return handle.takeIf { LeavePolicy.matchesVpn(vpn, verified, ownerMatches(vpn, network)) }
    }

    private fun ownerMatches(vpn: VpnConfig, network: NetworkState): Boolean? {
        val uid = network.vpnOwnerUid ?: return null
        val pkg = registry.get(vpn.provider).packageName ?: return null
        return packageUid(pkg) == uid
    }

    private fun packageUid(pkg: String?) =
        pkg?.let { runCatching { context.packageManager.getPackageUid(it, 0) }.getOrNull() }

    suspend fun confirmGuided(change: PendingChange, handle: Long): Boolean {
        val network = monitor.state.value
        if (!change.guided || change != stateStore.state.value.pendingChange ||
            change.verifyAt <= System.currentTimeMillis() || !change.vpn.sameTunnelAs(configStore.config.value.vpn) ||
            network.vpnHandle != handle || ownerMatches(change.vpn, network) == false) return false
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
                    verifiedVpn = change.vpn, verifiedHandle = handle,
                    leaveCycle = state.leaveCycle?.onConnection(handle, connecting = true),
                    verifiedPackageUid = packageUid(registry.get(change.vpn.provider).packageName), lastActivity = now,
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
                notifications.timers(remaining)
            } else {
                notifications.cancelStatus()
                notifications.cancelLeavePrompt()
                change.idleMinutes?.let(notifications::turnedOff)
            }
        } else if (result is VpnResult.NeedsUser && !hasCaller && !notifications.guided(result)) {
            description = context.getString(R.string.guided_notification_unavailable, result.message)
        }
        stateStore.log(change.trigger, action(change), description, elapsed(change))
        waiter?.complete(result)
        waiter = null
    }

    private fun action(change: PendingChange) = context.getString(
        if (change.on) R.string.automation_connect else R.string.automation_disconnect)
    private fun elapsed(change: PendingChange) = (System.currentTimeMillis() - change.startedAt).coerceAtLeast(0)
    private companion object { const val WAIT_MS = 10_000L }
}
