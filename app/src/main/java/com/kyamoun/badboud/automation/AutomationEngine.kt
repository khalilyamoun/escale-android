package com.kyamoun.badboud.automation

import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.net.TrafficStats
import android.os.SystemClock
import android.service.quicksettings.TileService
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.IdleDecision
import com.kyamoun.badboud.domain.IdleInput
import com.kyamoun.badboud.domain.IdlePolicy
import com.kyamoun.badboud.domain.ScheduleMath
import com.kyamoun.badboud.domain.VpnAction
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnRegistry
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.VpnStateMonitor
import com.kyamoun.badboud.vpn.guidedIntent
import com.kyamoun.badboud.vpn.providers.TailscaleController
import com.kyamoun.badboud.vpn.providers.WireGuardController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/** No foreground service or polling. Every deadline is a system alarm. */
class AutomationEngine(
    private val context: Context,
    private val configStore: ConfigStore,
    private val stateStore: StateStore,
    private val monitor: VpnStateMonitor,
    private val registry: VpnRegistry,
    private val notifications: NotificationHelper,
    private val scheduler: AlarmScheduler,
    scope: CoroutineScope,
) {
    private val commands = Mutex()
    @Volatile private var foreground = false

    init {
        scope.launch {
            var previousVpn: Boolean? = null
            monitor.state.map { it.vpnActive }.distinctUntilChanged().collect { on ->
                val now = System.currentTimeMillis()
                stateStore.update { previous ->
                    if (on) previous.copy(
                        vpnSessionStart = previous.vpnSessionStart ?: now,
                        lastActivity = if (previous.vpnSessionStart == null) now else previous.lastActivity,
                        quickOffAt = previous.pendingQuickMinutes?.let { now + it * 60_000L }
                            ?: previous.quickOffAt,
                        pendingQuickMinutes = null,
                        trafficBytes = totalTraffic(), trafficAt = now,
                    ) else previous.copy(
                        vpnSessionStart = null, turnedOnByUs = false, scheduledSession = false,
                        quickOffAt = null, pendingPrompt = false, lastPromptAt = null,
                        keepUntil = null,
                        // Keep a guided timer request until the user actually connects.
                    )
                }
                if (!on) { notifications.cancelPrompt(); notifications.cancelStatus() }
                else notifications.cancelOff()
                if (previousVpn != null) stateStore.log("System", if (on) "VPN on" else "VPN off",
                    context.getString(R.string.vpn_system_confirmed))
                previousVpn = on
                scheduler.reschedule()
                updateTile()
            }
        }
        scope.launch { configStore.config.collect { reschedule() } }
    }

    suspend fun reschedule() {
        val config = configStore.config.value
        val now = System.currentTimeMillis()
        if (!config.vpn.required || config.vpn.provider == VpnProviderId.None) {
            stateStore.update { it.copy(scheduledSession = false, quickOffAt = null,
                pendingQuickMinutes = null, pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
            notifications.cancelStatus()
            notifications.cancelOff()
        } else {
            stateStore.update { it.copy(
                lastActivity = it.lastActivity.coerceAtMost(now),
                lastPromptAt = if (config.automation.idleOff.enabled) it.lastPromptAt?.coerceAtMost(now) else null,
                scheduledSession = it.scheduledSession && ScheduleMath.scheduledSessionActive(
                    config.automation.schedules, Instant.ofEpochMilli(now), ZoneId.systemDefault(),
                ),
                pendingPrompt = it.pendingPrompt && config.automation.idleOff.enabled,
                keepUntil = if (config.automation.idleOff.enabled) it.keepUntil else null,
            ) }
            if (!config.automation.idleOff.enabled) notifications.cancelPrompt()
        }
        scheduler.reschedule()
        updateTile()
    }

    suspend fun onForeground() { foreground = true; recordActivity() }
    suspend fun onBackground() { foreground = false; recordActivity() }

    suspend fun recordActivity() {
        stateStore.update { it.copy(
            lastActivity = System.currentTimeMillis(), pendingPrompt = false, lastPromptAt = null,
            keepUntil = null,
        ) }
        notifications.cancelPrompt()
        scheduler.reschedule()
    }

    suspend fun setVpn(on: Boolean, trigger: String, foreground: Boolean = false): VpnResult =
        commands.withLock { changeVpn(on, trigger, foreground) }

    private suspend fun changeVpn(on: Boolean, trigger: String, foreground: Boolean): VpnResult {
        val started = SystemClock.elapsedRealtime()
        val vpn = configStore.config.value.vpn
        if (!vpn.required || vpn.provider == VpnProviderId.None) {
            return VpnResult.Failed(context.getString(R.string.no_vpn_provider))
        }
        monitor.refresh()
        val provider = registry.selected()
        val result = if (monitor.state.value.vpnActive == on) {
            VpnResult.Sent
        } else {
            var sent = if (on) provider.connect(context) else provider.disconnect(context)
            if (sent == VpnResult.Sent && !monitor.awaitVpn(on)) {
                if (provider is TailscaleController) {
                    sent = provider.send(context, on, alternate = true)
                    if (sent == VpnResult.Sent && !monitor.awaitVpn(on)) sent = provider.fallback(context, on)
                } else if (provider is WireGuardController) {
                    sent = provider.fallback(context)
                } else {
                    sent = VpnResult.NeedsUser(guidedIntent(context, provider.packageName),
                        context.getString(R.string.vpn_state_unchanged))
                }
            }
            sent
        }
        if (result == VpnResult.Sent) {
            val now = System.currentTimeMillis()
            stateStore.update { previous ->
                if (on) previous.copy(
                    turnedOnByUs = true, vpnSessionStart = previous.vpnSessionStart ?: now,
                    lastActivity = now, pendingPrompt = false, lastPromptAt = null, keepUntil = null,
                ) else previous.copy(
                    vpnSessionStart = null, turnedOnByUs = false, scheduledSession = false,
                    quickOffAt = null, pendingQuickMinutes = null,
                    pendingPrompt = false, lastPromptAt = null,
                    keepUntil = null,
                )
            }
            notifications.cancelPrompt()
            if (on) notifications.timers() else notifications.cancelStatus()
        } else if (result is VpnResult.NeedsUser && !foreground) notifications.guided(result)
        stateStore.log(trigger, if (on) "Connect" else "Disconnect", when (result) {
            VpnResult.Sent -> context.getString(R.string.vpn_system_confirmed)
            is VpnResult.NeedsUser -> result.message
            is VpnResult.Failed -> result.reason
        }, SystemClock.elapsedRealtime() - started)
        scheduler.reschedule()
        return result
    }

    suspend fun quickTimer(minutes: Int, foreground: Boolean = false): VpnResult = commands.withLock {
        require(minutes in 1..1440)
        // Persist before handing off to a guided provider; start duration at the real VPN transition.
        stateStore.update { it.copy(pendingQuickMinutes = minutes) }
        val result = changeVpn(true, "Quick timer", foreground)
        if (result == VpnResult.Sent) {
            stateStore.update { it.copy(
                quickOffAt = System.currentTimeMillis() + minutes * 60_000L, pendingQuickMinutes = null,
            ) }
            notifications.timers(minutes)
            stateStore.log("Quick timer", "Arm hard off", context.getString(R.string.timer_minutes, minutes))
        } else if (result is VpnResult.Failed) {
            stateStore.update { it.copy(pendingQuickMinutes = null) }
        }
        scheduler.reschedule()
        result
    }

    suspend fun handle(intent: Intent) {
        val vpn = configStore.config.value.vpn
        if (!vpn.required || vpn.provider == VpnProviderId.None) {
            reschedule()
            return
        }
        try {
            when (intent.action) {
                AlarmScheduler.ACTION_SCHEDULE -> {
                    val id = intent.getStringExtra(AlarmScheduler.EXTRA_ID)
                    commands.withLock {
                        // Read the current config after acquiring the same lock as manual commands.
                        val schedule = configStore.config.value.automation.schedules
                            .firstOrNull { it.id == id && it.enabled } ?: return@withLock
                        val on = schedule.action == VpnAction.On
                        stateStore.update { it.copy(scheduledSession = on) }
                        changeVpn(on, "Schedule ${schedule.time}", foreground = false)
                    }
                }
                AlarmScheduler.ACTION_IDLE -> handleIdle()
                AlarmScheduler.ACTION_QUICK_OFF -> {
                    commands.withLock {
                        val deadline = stateStore.state.value.quickOffAt
                        if (deadline != null && System.currentTimeMillis() >= deadline) {
                            // A guided provider can require a human; consume this deadline exactly once.
                            stateStore.update { it.copy(quickOffAt = null, pendingQuickMinutes = null) }
                            changeVpn(false, "Quick timer expired", foreground = false)
                        }
                    }
                }
                AlarmScheduler.ACTION_CONNECT -> setVpn(true, "Notification")
                AlarmScheduler.ACTION_DISCONNECT -> setVpn(false, "Notification")
                AlarmScheduler.ACTION_KEEP -> {
                    commands.withLock {
                        val now = System.currentTimeMillis()
                        stateStore.update { it.copy(lastActivity = now, pendingPrompt = false,
                            lastPromptAt = null, keepUntil = now + 30 * 60_000L) }
                        notifications.cancelPrompt()
                        stateStore.log("Notification", "Keep VPN", context.getString(R.string.idle_rearmed))
                    }
                }
                AlarmScheduler.ACTION_QUICK -> quickTimer(
                    intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES, 30).coerceIn(1, 1440),
                )
            }
        } finally { scheduler.reschedule() }
    }

    private suspend fun handleIdle() = commands.withLock {
        monitor.refresh()
        val now = System.currentTimeMillis()
        val idle = configStore.config.value.automation.idleOff
        val snapshot = stateStore.state.value
        val bytes = totalTraffic()
        val elapsed = now - snapshot.trafficAt
        val trafficActive = idle.countDeviceTraffic && IdlePolicy.trafficIsActive(
            snapshot.trafficBytes, bytes, elapsed,
        )
        stateStore.update { it.copy(trafficBytes = bytes, trafficAt = now) }
        val decision = if (snapshot.keepUntil != null && now < snapshot.keepUntil &&
            !foreground && !trafficActive) IdleDecision.Rearm(snapshot.keepUntil) else IdlePolicy.decide(IdleInput(
            now = now, lastActivity = if (snapshot.keepUntil != null) now - idle.minutes * 60_000L
                else snapshot.lastActivity, idle = idle,
            vpnOn = monitor.state.value.vpnActive, scheduledSession = snapshot.scheduledSession,
            foreground = foreground, lastPromptAt = snapshot.lastPromptAt, trafficActive = trafficActive,
        ))
        when (decision) {
            IdleDecision.Disarm -> scheduler.cancelIdle()
            is IdleDecision.Rearm -> {
                if (foreground || trafficActive) stateStore.update {
                    it.copy(lastActivity = now, keepUntil = null, lastPromptAt = null)
                }
                scheduler.scheduleIdle(decision.at)
                stateStore.log("Idle alarm", "Rearm", context.getString(when {
                    foreground -> R.string.idle_app_active
                    trafficActive -> R.string.idle_traffic_active
                    else -> R.string.idle_rearmed
                }))
            }
            IdleDecision.Prompt -> {
                stateStore.update { it.copy(pendingPrompt = true, lastPromptAt = now, keepUntil = null) }
                notifications.idlePrompt(idle.minutes)
                stateStore.log("Idle alarm", "Prompt", context.getString(R.string.idle_waiting_answer))
                scheduler.scheduleIdle(now + idle.minutes * 60_000L)
            }
            IdleDecision.TurnOff -> {
                if (changeVpn(false, "Idle alarm", foreground = false) == VpnResult.Sent)
                    notifications.turnedOff(idle.minutes)
                else stateStore.update { it.copy(lastActivity = now, keepUntil = null, lastPromptAt = null) }
            }
        }
    }

    private fun totalTraffic(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) -1
            else rx + tx
    }

    private fun updateTile() {
        TileService.requestListeningState(context, ComponentName(context, VpnTileService::class.java))
    }
}
