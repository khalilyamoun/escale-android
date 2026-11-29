package com.kyamoun.badboud.automation

import android.content.Context
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.PendingChange
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.VpnProviderId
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
) {
    private var waiter: CompletableDeferred<VpnResult>? = null

    suspend fun start(
        on: Boolean, trigger: String, timer: Int? = null, idle: Int? = null,
        reply: CompletableDeferred<VpnResult>? = null,
    ) {
        val vpn = configStore.config.value.vpn
        if (!vpn.required || vpn.provider == VpnProviderId.None) {
            reply?.complete(VpnResult.Failed(context.getString(R.string.no_vpn_provider)))
            return
        }
        val previous = stateStore.state.value.pendingChange
        if (previous != null) supersede()
        waiter = reply
        val now = System.currentTimeMillis()
        val change = PendingChange(vpn, on, trigger, now, now + WAIT_MS, timerMinutes = timer, idleMinutes = idle)
        stateStore.update { it.copy(
            pendingChange = change, pendingQuickMinutes = null, pendingQuickUntil = null,
            pendingPrompt = false, lastPromptAt = null, keepUntil = null,
        ) }
        notifications.cancelPrompt()
        notifications.cancelGuided()
        if (monitor.state.value.vpnActive == on && (on || !monitor.awaitingLegacyVpn) &&
            (previous == null || previous.on == on)) {
            finish(change, VpnResult.Sent)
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
        if (change.vpn != configStore.config.value.vpn) {
            supersede()
            return
        }
        val now = System.currentTimeMillis()
        if (monitor.state.value.vpnActive == change.on &&
            (change.on || !monitor.awaitingLegacyVpn || now >= change.verifyAt)) {
            finish(change, VpnResult.Sent)
            return
        }
        if (now < change.verifyAt) return
        val provider = registry.get(change.vpn.provider)
        if (provider is TailscaleController && !change.alternate) {
            val next = change.copy(alternate = true, verifyAt = now + WAIT_MS)
            stateStore.update { it.copy(pendingChange = next) }
            val result = provider.send(context, change.on, alternate = true)
            if (result != VpnResult.Sent) finish(next, result)
        } else {
            val result = when (provider) {
                is TailscaleController -> provider.fallback(context, change.on)
                is WireGuardController -> provider.fallback(context)
                else -> VpnResult.NeedsUser(guidedIntent(context, provider.packageName),
                    context.getString(R.string.vpn_state_unchanged))
            }
            finish(change, result)
        }
    }

    private suspend fun finish(change: PendingChange, result: VpnResult) {
        val now = System.currentTimeMillis()
        val timer = change.timerMinutes
        stateStore.update { state ->
            when {
                result == VpnResult.Sent && change.on -> state.copy(
                    pendingChange = null, turnedOnByUs = true, vpnSessionStart = state.vpnSessionStart ?: now,
                    lastActivity = now, quickOffAt = timer?.let { now + it * 60_000L } ?: state.quickOffAt,
                )
                result == VpnResult.Sent -> state.copy(
                    pendingChange = null, turnedOnByUs = false, vpnSessionStart = null, scheduledSession = false,
                    quickOffAt = null,
                )
                else -> state.copy(
                    pendingChange = null, lastActivity = now,
                    pendingQuickMinutes = timer.takeIf { result is VpnResult.NeedsUser },
                    // Abandoned guidance must not attach a timer to an unrelated future connection.
                    pendingQuickUntil = timer?.takeIf { result is VpnResult.NeedsUser }?.let { now + it * 60_000L },
                )
            }
        }
        val hasCaller = waiter?.isActive == true
        var description = when (result) {
            VpnResult.Sent -> context.getString(R.string.vpn_system_confirmed)
            is VpnResult.NeedsUser -> result.message
            is VpnResult.Failed -> result.reason
        }
        if (result == VpnResult.Sent) {
            if (change.on) notifications.timers(timer) else {
                notifications.cancelStatus()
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
