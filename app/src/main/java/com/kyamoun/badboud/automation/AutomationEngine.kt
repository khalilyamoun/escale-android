package com.kyamoun.badboud.automation

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.TrafficStats
import androidx.core.content.IntentCompat
import android.os.SystemClock
import android.provider.Settings
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.IdleDecision
import com.kyamoun.badboud.domain.IdleInput
import com.kyamoun.badboud.domain.IdleMode
import com.kyamoun.badboud.domain.IdlePolicy
import com.kyamoun.badboud.domain.ScheduleMath
import com.kyamoun.badboud.domain.VpnAction
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnRegistry
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.VpnStateMonitor
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AutomationEngine(
    private val context: Context,
    private val configStore: ConfigStore,
    private val stateStore: StateStore,
    private val monitor: VpnStateMonitor,
    registry: VpnRegistry,
    private val notifications: NotificationHelper,
    private val scheduler: AlarmScheduler,
    scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val vpnWakeup = VpnWakeup(context)
    private val commands = VpnCommands(context, configStore, stateStore, monitor, registry, notifications)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val restoredAfterReboot = stateStore.state.value.bootCount?.let { it != boot } == true
    private var lastConfig = configStore.config.value
    private var observedVpn: Boolean? = null
    @Volatile private var foreground = false

    init {
        scope.launch(Dispatchers.IO) {
            monitor.state.map { it.vpnHandle }.distinctUntilChanged().collect {
                serialized { onNetwork(monitor.state.value.vpnActive) }
            }
        }
        scope.launch(Dispatchers.IO) {
            configStore.config.map { it.vpn to it.automation }.distinctUntilChanged().collect {
                serialized {
                    val config = configStore.config.value
                    vpnWakeup.setEnabled(config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                        config.automation.idleOff.enabled)
                    reconcile(changedProvider = false)
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            // Receivers finish after dispatch. An alarm backs this timeout if the process dies.
            stateStore.state.map { it.pendingChange?.verifyAt }.distinctUntilChanged().collectLatest { at ->
                if (at != null) {
                    delay((at - System.currentTimeMillis()).coerceAtLeast(0))
                    serialized { commands.verify() }
                }
            }
        }
    }

    private suspend fun serialized(block: suspend () -> Unit) = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            adjustForClockChange()
            val current = configStore.config.value
            val changedProvider = lastConfig.vpn != current.vpn
            if (changedProvider || current.automation.idleOff != lastConfig.automation.idleOff) {
                val now = System.currentTimeMillis()
                stateStore.update { it.copy(lastActivity = now, trafficBytes = totalTraffic(), trafficAt = now,
                    pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
                notifications.cancelPrompt()
            }
            if (changedProvider) reconcile(changedProvider = true)
            lastConfig = current
            try { block() } finally { scheduler.reschedule() }
        }
    }

    /** Keep relative deadlines stable if the wall clock is adjusted during the same boot. */
    private suspend fun adjustForClockChange() {
        val offset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val state = stateStore.state.value
        val difference = if (state.bootCount == boot && state.clockOffset != null) offset - state.clockOffset else 0
        if (state.bootCount == boot && state.clockOffset != null && abs(difference) < 1_000L) return
        stateStore.update { it.copy(
            bootCount = boot, clockOffset = offset, lastActivity = it.lastActivity + difference,
            trafficAt = it.trafficAt + difference, lastPromptAt = it.lastPromptAt?.plus(difference),
            keepUntil = it.keepUntil?.plus(difference), quickOffAt = it.quickOffAt?.plus(difference),
            pendingQuickUntil = it.pendingQuickUntil?.plus(difference),
            pendingChange = it.pendingChange?.let { change -> change.copy(
                startedAt = change.startedAt + difference, verifyAt = change.verifyAt + difference) },
        ) }
        if (difference != 0L && state.pendingPrompt && state.lastPromptAt != null) {
            notifications.idlePrompt(configStore.config.value.automation.idleOff.minutes, state.lastPromptAt + difference)
        }
    }

    private suspend fun onNetwork(on: Boolean) {
        val previous = observedVpn
        observedVpn = on
        val now = System.currentTimeMillis()
        val before = stateStore.state.value
        if (on && before.vpnNetworkHandle != monitor.state.value.vpnHandle) {
            stateStore.update { it.copy(vpnNetworkHandle = monitor.state.value.vpnHandle) }
        }
        if (on && previous != true) {
            val guidedMinutes = before.pendingQuickMinutes?.takeIf { now <= (before.pendingQuickUntil ?: 0) }
            val sameSession = before.vpnSessionStart != null &&
                (before.vpnNetworkHandle == null || before.vpnNetworkHandle == monitor.state.value.vpnHandle)
            val newHandle = before.vpnNetworkHandle != null && before.vpnNetworkHandle != monitor.state.value.vpnHandle
            stateStore.update { state -> state.copy(
                vpnSessionStart = if (sameSession) state.vpnSessionStart else now,
                lastActivity = if (sameSession) state.lastActivity else now,
                quickOffAt = guidedMinutes?.let { now + it * 60_000L }
                    ?: state.quickOffAt.takeUnless { newHandle && !restoredAfterReboot },
                pendingQuickMinutes = null, pendingQuickUntil = null,
                trafficBytes = if (state.trafficAt == 0L || !sameSession) totalTraffic() else state.trafficBytes,
                trafficAt = if (state.trafficAt == 0L || !sameSession) now else state.trafficAt,
            ) }
            notifications.cancelOff()
            if (guidedMinutes != null) {
                notifications.cancelGuided()
                stateStore.log("Quick timer", "Arm hard off", context.getString(R.string.timer_minutes, guidedMinutes))
            }
            val config = configStore.config.value
            val state = stateStore.state.value
            if (state.pendingChange == null && config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                (state.turnedOnByUs || config.automation.idleOff.enabled || state.quickOffAt != null)) {
                val minutes = state.quickOffAt?.let { ((it - now + 59_999) / 60_000).coerceAtLeast(0).toInt() }
                notifications.timers(minutes)
            }
        } else if (!on && (previous == true || (before.vpnNetworkHandle != null && !monitor.awaitingLegacyVpn))) {
            stateStore.update { it.copy(vpnNetworkHandle = null, vpnSessionStart = null, turnedOnByUs = false,
                quickOffAt = it.quickOffAt.takeIf { previous == null && restoredAfterReboot },
                pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
            notifications.cancelStatus()
        }
        if (previous != null && previous != on) {
            stateStore.log("System", if (on) "VPN on" else "VPN off", context.getString(R.string.vpn_system_confirmed))
        }
        commands.verify()
    }

    suspend fun reschedule(clockChanged: Boolean = false) = serialized {
        reconcile(changedProvider = false)
        scheduler.reschedule(resetCalendar = clockChanged, restore = true)
    }

    private suspend fun reconcile(changedProvider: Boolean) {
        val config = configStore.config.value
        val state = stateStore.state.value
        val disabled = !config.vpn.required || config.vpn.provider == VpnProviderId.None
        if (disabled || changedProvider || (state.pendingChange != null && state.pendingChange.vpn != config.vpn)) {
            commands.supersede()
            stateStore.update { it.copy(scheduledSession = false, quickOffAt = null,
                pendingQuickMinutes = null, pendingQuickUntil = null, pendingPrompt = false,
                lastPromptAt = null, keepUntil = null, turnedOnByUs = false) }
            notifications.cancelPrompt()
            notifications.cancelStatus()
            notifications.cancelOff()
        } else if (state.scheduledSession && !ScheduleMath.scheduledSessionActive(config.automation.schedules,
                Instant.now(), ZoneId.systemDefault())) {
            stateStore.update { it.copy(scheduledSession = false) }
        }
    }

    suspend fun onForeground() { foreground = true; recordActivity() }
    suspend fun onBackground() { foreground = false; recordActivity() }

    suspend fun recordActivity() = serialized {
        stateStore.update { it.copy(lastActivity = System.currentTimeMillis(), pendingPrompt = false,
            lastPromptAt = null, keepUntil = null) }
        notifications.cancelPrompt()
    }

    suspend fun setVpn(on: Boolean, trigger: String, foreground: Boolean = false): VpnResult =
        request(on, trigger, null, foreground)

    suspend fun quickTimer(minutes: Int, foreground: Boolean = false): VpnResult {
        require(minutes in setOf(30, 60, 120))
        return request(true, "Quick timer", minutes, foreground)
    }

    private suspend fun request(on: Boolean, trigger: String, minutes: Int?, foreground: Boolean): VpnResult {
        val reply = CompletableDeferred<VpnResult>()
        try {
            serialized { commands.start(on, trigger, timer = minutes, reply = reply) }
            val result = reply.await()
            if (!foreground && result is VpnResult.NeedsUser) notifications.guided(result)
            return result
        } finally { reply.cancel() }
    }

    suspend fun handle(intent: Intent) = serialized {
        scheduler.delivered(intent.action)
        val vpn = configStore.config.value.vpn
        if (!vpn.required || vpn.provider == VpnProviderId.None) {
            reconcile(changedProvider = false)
            return@serialized
        }
        val state = stateStore.state.value
        val now = System.currentTimeMillis()
        when (intent.action) {
            VpnWakeup.ACTION_AVAILABLE -> {
                IntentCompat.getParcelableExtra(intent, ConnectivityManager.EXTRA_NETWORK, Network::class.java)
                    ?.let(monitor::observeAvailable)
                onNetwork(monitor.state.value.vpnActive)
            }
            AlarmScheduler.ACTION_VERIFY -> commands.verify()
            AlarmScheduler.ACTION_SCHEDULE, AlarmScheduler.ACTION_IDLE, AlarmScheduler.ACTION_QUICK_OFF -> {
                handleDeadlines(now)
                if (intent.action == AlarmScheduler.ACTION_IDLE) handleIdle(now)
            }
            AlarmScheduler.ACTION_CONNECT -> commands.start(true, "Notification")
            AlarmScheduler.ACTION_DISCONNECT, AlarmScheduler.ACTION_KEEP -> {
                val idle = configStore.config.value.automation.idleOff
                if (!state.pendingPrompt || state.lastPromptAt != intent.getLongExtra(AlarmScheduler.EXTRA_PROMPT, -1) ||
                    !idle.enabled || idle.mode != IdleMode.Safe || state.scheduledSession || foreground ||
                    !monitor.state.value.vpnActive) return@serialized
                if (intent.action == AlarmScheduler.ACTION_DISCONNECT) commands.start(false, "Notification")
                else {
                    stateStore.update { it.copy(lastActivity = now, pendingPrompt = false, lastPromptAt = null,
                        keepUntil = now + 30 * 60_000L) }
                    notifications.cancelPrompt()
                    stateStore.log("Notification", "Keep VPN", context.getString(R.string.idle_rearmed))
                }
            }
            AlarmScheduler.ACTION_QUICK -> {
                val minutes = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES, 0)
                if (minutes in setOf(30, 60, 120)) commands.start(true, "Quick timer", timer = minutes)
            }
        }
    }

    private suspend fun handleDeadlines(now: Long) {
        // Check the calendar first even if an idle alarm woke us. AlarmManager may coalesce them.
        scheduler.reschedule()
        val event = scheduler.dueSchedule()
        val quick = stateStore.state.value.quickOffAt?.takeIf { it <= now }
        if (event == null && quick == null) return
        if (quick != null) stateStore.update { it.copy(quickOffAt = null) }
        if (quick != null && (event == null || quick >= event.at.toEpochMilli())) {
            commands.start(false, "Quick timer expired")
        } else if (event != null) {
            val on = event.schedule.action == VpnAction.On
            stateStore.update { it.copy(scheduledSession = on) }
            commands.start(on, "Schedule ${event.schedule.time}")
        }
    }

    private suspend fun handleIdle(now: Long) {
        val idle = configStore.config.value.automation.idleOff
        val state = stateStore.state.value
        if (state.quickOffAt != null || state.pendingChange != null) return
        val bytes = totalTraffic()
        val traffic = idle.countDeviceTraffic && IdlePolicy.trafficIsActive(state.trafficBytes, bytes, now - state.trafficAt)
        val decision = IdlePolicy.decide(IdleInput(now, state.lastActivity, idle, monitor.state.value.vpnActive,
            state.scheduledSession, foreground, state.lastPromptAt, traffic, state.keepUntil))
        stateStore.update { it.copy(trafficBytes = bytes, trafficAt = now) }
        when (decision) {
            IdleDecision.Disarm -> Unit
            is IdleDecision.Rearm -> if (foreground || traffic) {
                stateStore.update { it.copy(lastActivity = now, keepUntil = null, pendingPrompt = false, lastPromptAt = null) }
                notifications.cancelPrompt()
                stateStore.log("Idle alarm", "Rearm", context.getString(
                    if (foreground) R.string.idle_app_active else R.string.idle_traffic_active))
            }
            IdleDecision.Prompt -> {
                stateStore.update { it.copy(pendingPrompt = true, lastPromptAt = now, keepUntil = null) }
                val posted = notifications.idlePrompt(idle.minutes, now)
                stateStore.log("Idle alarm", "Prompt", context.getString(
                    if (posted) R.string.idle_waiting_answer else R.string.idle_notification_unavailable))
            }
            IdleDecision.TurnOff -> commands.start(false, "Idle alarm", idle = idle.minutes)
        }
    }

    private fun totalTraffic(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return if (rx < 0 || tx < 0) -1 else rx + tx
    }

}
