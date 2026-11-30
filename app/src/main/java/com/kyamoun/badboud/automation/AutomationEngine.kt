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
import com.kyamoun.badboud.data.AutomationStorageException
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.PendingChange
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.IdleDecision
import com.kyamoun.badboud.domain.IdleInput
import com.kyamoun.badboud.domain.IdleMode
import com.kyamoun.badboud.domain.IdlePolicy
import com.kyamoun.badboud.domain.LeaveAnswer
import com.kyamoun.badboud.domain.LeaveVisibility
import com.kyamoun.badboud.domain.ScheduleMath
import com.kyamoun.badboud.domain.UNKNOWN_VPN_HANDLE
import com.kyamoun.badboud.domain.VpnAction
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.sameTunnelAs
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
import kotlinx.coroutines.flow.combine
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
    leaveVisibility: () -> LeaveVisibility.Change?,
) {
    private val mutex = Mutex()
    private val vpnWakeup = VpnWakeup(context)
    private val commands = VpnCommands(context, configStore, stateStore, monitor, registry, notifications, ::mayRetryLeave)
    private val leave = LeaveAutomation(context, configStore, stateStore, monitor, commands, notifications, leaveVisibility)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val restoredAfterReboot = stateStore.state.value.bootCount?.let { it != boot } == true
    private var lastConfig = configStore.config.value.takeUnless { configStore.recoveryRequired.value }
    private var observedVpn: Boolean? = null
    @Volatile private var foreground = false

    init {
        scope.launch(Dispatchers.IO) {
            monitor.state.map { it.vpnHandle to it.vpnOwnerUid }.distinctUntilChanged().collect {
                serialized { onNetwork(monitor.state.value.vpnActive) }
            }
        }
        scope.launch(Dispatchers.IO) {
            combine(configStore.config, configStore.recoveryRequired) { config, recovering ->
                Triple(config.vpn, config.automation, recovering)
            }.distinctUntilChanged().collect {
                serialized {
                    reconcile(changedProvider = false)
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            // Receivers finish after dispatch. An alarm backs this timeout if the process dies.
            stateStore.state.map { state -> state.pendingChange?.takeUnless { it.guidedTimer }?.verifyAt }
                .distinctUntilChanged().collectLatest { at ->
                if (at != null) {
                    delay((at - System.currentTimeMillis()).coerceAtLeast(0))
                    serialized { commands.verify() }
                }
            }
        }
    }

    private suspend fun serialized(block: suspend () -> Unit): String? = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            if (configStore.recoveryRequired.value) return@withLock context.getString(R.string.config_unavailable)
            try {
                prepare()
                try { block() } finally {
                    val config = configStore.config.value
                    val state = stateStore.state.value
                    vpnWakeup.setEnabled(config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                        (config.automation.idleOff.enabled || state.leaveCycle != null || state.pendingChange?.timerMinutes != null))
                    scheduler.reschedule()
                }
                null
            } catch (_: AutomationStorageException) {
                val reason = context.getString(R.string.automation_save_failed)
                commands.failWaiter(reason)
                reason
            }
        }
    }

    private suspend fun prepare() {
        adjustForClockChange()
        val current = configStore.config.value
        val previous = lastConfig
        val changedProvider = previous?.vpn?.sameTunnelAs(current.vpn) == false
        if (changedProvider || (previous != null && current.automation.idleOff != previous.automation.idleOff)) {
            val now = System.currentTimeMillis()
            stateStore.update { it.copy(lastActivity = now, trafficBytes = totalTraffic(), trafficAt = now,
                pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
        }
        if (changedProvider) reconcile(changedProvider = true)
        if (previous != null && previous.automation.afterLeave != current.automation.afterLeave) {
            leave.clear()
            if (stateStore.state.value.pendingChange?.fromLeave == true) commands.supersede()
        }
        // Upgrade a guided timer written by versions that only saved its duration and deadline.
        val state = stateStore.state.value
        if (!changedProvider && current.vpn.required && state.pendingQuickUntil != null && state.pendingQuickMinutes != null) {
            stateStore.update { it.copy(pendingQuickMinutes = null, pendingQuickUntil = null, quickOffAt = state.pendingQuickUntil,
                pendingChange = it.pendingChange ?: PendingChange(current.vpn, true, "Quick timer",
                    state.pendingQuickUntil - state.pendingQuickMinutes * 60_000L, state.pendingQuickUntil,
                    timerMinutes = state.pendingQuickMinutes, initialHandle = state.vpnNetworkHandle, guided = true)) }
        }
        if (previous == null) {
            reconcile(changedProvider = false)
            onNetwork(monitor.state.value.vpnActive)
        }
        lastConfig = current
    }

    /** Keep relative deadlines stable if the wall clock is adjusted during the same boot. */
    private suspend fun adjustForClockChange() {
        val offset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val state = stateStore.state.value
        val difference = if (state.bootCount == boot && state.clockOffset != null) offset - state.clockOffset else 0
        if (state.bootCount == boot && state.clockOffset != null && abs(difference) < 1_000L) return
        stateStore.update { it.copy(
            bootCount = boot, clockOffset = offset, lastActivity = it.lastActivity + difference,
            verifiedVpn = if (it.bootCount == boot) it.verifiedVpn else null,
            verifiedHandle = if (it.bootCount == boot) it.verifiedHandle else null,
            trafficAt = it.trafficAt + difference, lastPromptAt = it.lastPromptAt?.plus(difference),
            keepUntil = it.keepUntil?.plus(difference), quickOffAt = it.quickOffAt?.plus(difference),
            // Reboot ends the VPN session this departure belonged to.
            leaveCycle = if (it.bootCount == boot) it.leaveCycle?.let { cycle ->
                cycle.copy(deadline = cycle.deadline + difference)
            } else null,
            leaveHoldUntil = if (it.bootCount == boot) it.leaveHoldUntil?.plus(difference) else null,
            pendingQuickUntil = it.pendingQuickUntil?.plus(difference),
            pendingChange = it.pendingChange?.takeUnless { change -> change.fromLeave && state.bootCount != boot }?.let { change ->
                change.copy(startedAt = change.startedAt + difference, verifyAt = change.verifyAt + difference,
                    initialHandle = if (it.bootCount == boot) change.initialHandle else UNKNOWN_VPN_HANDLE)
            },
        ) }
        if (state.bootCount != boot && state.leaveCycle?.promptAt != null) notifications.cancelLeavePrompt()
        if (difference != 0L && state.pendingPrompt && state.lastPromptAt != null) {
            notifications.idlePrompt(configStore.config.value.automation.idleOff.minutes, state.lastPromptAt + difference)
        }
    }

    private suspend fun onNetwork(on: Boolean) {
        val previous = observedVpn
        observedVpn = on
        val now = System.currentTimeMillis()
        val before = stateStore.state.value
        val handle = monitor.state.value.vpnHandle
        if (on && (previous != true || before.vpnNetworkHandle != handle)) {
            val sameSession = before.vpnSessionStart != null &&
                (before.vpnNetworkHandle == null || before.vpnNetworkHandle == handle)
            val newHandle = before.vpnNetworkHandle != null && before.vpnNetworkHandle != handle
            val cycle = before.leaveCycle?.onConnection(handle, connecting = before.pendingChange?.on == true)
            stateStore.update { state -> state.copy(
                vpnNetworkHandle = handle,
                verifiedVpn = state.verifiedVpn.takeIf { state.verifiedHandle == handle },
                verifiedHandle = state.verifiedHandle.takeIf { it == handle },
                turnedOnByUs = state.turnedOnByUs && (!newHandle || state.verifiedHandle == handle),
                vpnSessionStart = if (sameSession) state.vpnSessionStart else now,
                lastActivity = if (sameSession) state.lastActivity else now,
                leaveCycle = cycle,
                leaveHoldUntil = state.leaveHoldUntil.takeUnless { newHandle },
                quickOffAt = state.quickOffAt.takeUnless { newHandle && state.verifiedHandle != handle &&
                    state.pendingChange?.on != true && !restoredAfterReboot },
                trafficBytes = if (state.trafficAt == 0L || !sameSession) totalTraffic() else state.trafficBytes,
                trafficAt = if (state.trafficAt == 0L || !sameSession) now else state.trafficAt,
            ) }
            if (cycle == null && before.leaveCycle?.promptAt != null) notifications.cancelLeavePrompt()
            notifications.cancelOff()
            val config = configStore.config.value
            val state = stateStore.state.value
            if (state.pendingChange == null && config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                (state.turnedOnByUs || config.automation.idleOff.enabled || state.quickOffAt != null)) {
                val minutes = state.quickOffAt?.let { ((it - now + 59_999) / 60_000).coerceAtLeast(0).toInt() }
                notifications.timers(minutes)
            }
        } else if (!on && (previous == true || (before.vpnNetworkHandle != null && !monitor.awaitingLegacyVpn))) {
            stateStore.update { state -> state.copy(vpnNetworkHandle = null, vpnSessionStart = null, turnedOnByUs = false,
                verifiedVpn = null, verifiedHandle = null,
                leaveCycle = null, leaveHoldUntil = null,
                quickOffAt = state.quickOffAt.takeIf { state.pendingChange?.on == true ||
                    (previous == null && restoredAfterReboot) },
                pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
            notifications.cancelLeavePrompt()
            notifications.cancelStatus()
        }
        if (previous != null && previous != on) {
            stateStore.log("System", if (on) "VPN on" else "VPN off", context.getString(R.string.vpn_system_confirmed))
        }
        if (on && before.pendingChange?.guidedTimer == true && before.quickOffAt != null && before.quickOffAt <= now) {
            handleDeadlines(now)
        } else commands.verify()
    }

    suspend fun reschedule(clockChanged: Boolean = false) = serialized {
        reconcile(changedProvider = false)
        scheduler.reschedule(resetCalendar = clockChanged, restore = true)
    }

    private suspend fun reconcile(changedProvider: Boolean) {
        val config = configStore.config.value
        val state = stateStore.state.value
        val disabled = !config.vpn.required || config.vpn.provider == VpnProviderId.None
        if (config.automation.afterLeave.minutes == 0 && state.leaveCycle != null) leave.clear()
        if (disabled || changedProvider || state.pendingChange?.vpn?.sameTunnelAs(config.vpn) == false ||
            state.verifiedVpn?.sameTunnelAs(config.vpn) == false) {
            commands.supersede()
            stateStore.update { it.copy(scheduledSession = false, quickOffAt = null,
                leaveCycle = null, leaveHoldUntil = null,
                pendingQuickMinutes = null, pendingQuickUntil = null, pendingPrompt = false,
                lastPromptAt = null, keepUntil = null, turnedOnByUs = false, verifiedVpn = null, verifiedHandle = null) }
            notifications.cancelPrompt()
            notifications.cancelLeavePrompt()
            notifications.cancelStatus()
            notifications.cancelOff()
        } else if (state.scheduledSession && !ScheduleMath.scheduledSessionActive(config.automation.schedules,
                Instant.now(), ZoneId.systemDefault())) {
            stateStore.update { it.copy(scheduledSession = false) }
        }
    }

    suspend fun onForeground() { foreground = true; recordActivity() }
    suspend fun onBackground() { foreground = false; recordActivity() }

    suspend fun onLeaveVisibilityChanged(change: LeaveVisibility.Change) = serialized { leave.visibilityChanged(change) }

    private fun mayRetryLeave(change: PendingChange): Boolean = leave.mayRetry(change)

    val verifiedConnection = combine(configStore.config, monitor.state, stateStore.state) { config, network, state ->
        state.bootCount == boot && state.verified(config.vpn, network.vpnHandle, network.vpnOwnerUid)
    }

    fun isSelectedVpnConnected(): Boolean {
        val state = stateStore.state.value
        val network = monitor.state.value
        return state.bootCount == boot && state.verified(configStore.config.value.vpn, network.vpnHandle, network.vpnOwnerUid)
    }

    suspend fun confirmGuided(change: PendingChange, handle: Long): Boolean {
        var confirmed = false
        serialized { confirmed = commands.confirmGuided(change, handle) }
        return confirmed
    }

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
            val error = serialized { commands.start(on, trigger, timer = minutes, reply = reply) }
            if (error != null) return VpnResult.Failed(error)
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
                val handled = handleDeadlines(now)
                if (!handled && intent.action == AlarmScheduler.ACTION_IDLE) handleIdle(now)
            }
            AlarmScheduler.ACTION_LEAVE, AlarmScheduler.ACTION_LEAVE_DISCONNECT, AlarmScheduler.ACTION_LEAVE_KEEP -> {
                if (!handleDeadlines(now)) {
                    val answer = if (intent.action == AlarmScheduler.ACTION_LEAVE) null else
                        LeaveAnswer(intent.getLongExtra(AlarmScheduler.EXTRA_PROMPT, -1), intent.action == AlarmScheduler.ACTION_LEAVE_KEEP)
                    leave.handle(now, answer)
                }
            }
            AlarmScheduler.ACTION_CONNECT -> commands.start(true, "Notification")
            AlarmScheduler.ACTION_DISCONNECT, AlarmScheduler.ACTION_KEEP -> {
                val idle = configStore.config.value.automation.idleOff
                if (!state.pendingPrompt || state.lastPromptAt != intent.getLongExtra(AlarmScheduler.EXTRA_PROMPT, -1) ||
                    !idle.enabled || idle.mode != IdleMode.Safe || state.scheduledSession || foreground ||
                    !monitor.state.value.vpnActive) return@serialized
                if (intent.action == AlarmScheduler.ACTION_DISCONNECT) commands.start(false, "Notification")
                else {
                    val until = now + 30 * 60_000L
                    stateStore.update { it.copy(lastActivity = now, pendingPrompt = false, lastPromptAt = null,
                        keepUntil = until, leaveHoldUntil = until.takeIf { configStore.config.value.automation.afterLeave.minutes > 0 }) }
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

    private suspend fun handleDeadlines(now: Long): Boolean {
        // AlarmManager may coalesce a calendar occurrence with either automatic off timer.
        scheduler.reschedule()
        val event = scheduler.dueSchedule()
        val quick = stateStore.state.value.quickOffAt?.takeIf { it <= now }
        if (event == null && quick == null) return false
        if (quick != null) stateStore.update { it.copy(quickOffAt = null) }
        if (quick != null && (event == null || quick >= event.at.toEpochMilli())) {
            commands.start(false, "Quick timer expired")
        } else if (event != null) {
            val on = event.schedule.action == VpnAction.On
            stateStore.update { it.copy(scheduledSession = on) }
            commands.start(on, "Schedule ${event.schedule.time}")
        }
        return true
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
