package com.kyamoun.escale.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.TrafficStats
import androidx.core.content.IntentCompat
import android.os.SystemClock
import android.provider.Settings
import com.kyamoun.escale.ProcessAuthentication
import com.kyamoun.escale.widget.WidgetVpnCommand
import com.kyamoun.escale.domain.WidgetVpnChange
import com.kyamoun.escale.domain.WidgetVpnPolicy
import com.kyamoun.escale.domain.WidgetVpnState
import com.kyamoun.escale.vpn.Capability
import com.kyamoun.escale.vpn.CONTROL_TUNNELS
import com.kyamoun.escale.vpn.VpnRegistry
import com.kyamoun.escale.vpn.guidedIntent
import com.kyamoun.escale.R
import com.kyamoun.escale.quickVpnTimers
import com.kyamoun.escale.data.AutomationStorageException
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.data.PendingChange
import com.kyamoun.escale.data.ForegroundEvents
import com.kyamoun.escale.data.StateStore
import com.kyamoun.escale.data.RuntimeState
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.vpn.NetworkState
import com.kyamoun.escale.domain.AppVisitPolicy
import com.kyamoun.escale.domain.BackupWindow
import com.kyamoun.escale.domain.HOME_SETUP_ID
import com.kyamoun.escale.domain.IdleDecision
import com.kyamoun.escale.domain.IdleInput
import com.kyamoun.escale.domain.IdlePolicy
import com.kyamoun.escale.domain.LeaveAnswer
import com.kyamoun.escale.domain.LeaveVisibility
import com.kyamoun.escale.domain.orderedVpnAlarms
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.domain.Setup
import com.kyamoun.escale.domain.SetupVpnAlarm
import com.kyamoun.escale.domain.ScheduleMath
import com.kyamoun.escale.domain.UNKNOWN_VPN_HANDLE
import com.kyamoun.escale.domain.VpnAction
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.domain.sameTunnelAs
import com.kyamoun.escale.vpn.VpnResult
import com.kyamoun.escale.vpn.VpnStateMonitor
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
import kotlinx.coroutines.flow.flowOn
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
    private val notifications: NotificationHelper,
    private val scheduler: AlarmScheduler,
    scope: CoroutineScope,
    private val leaveVisibility: () -> LeaveVisibility.Change?,
) {
    private val mutex = Mutex()
    private val vpnWakeup = VpnWakeup(context)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val session = SetupVpnSession(context, boot)
    private val commands = VpnCommands(context, configStore, stateStore, monitor, session, notifications, ::mayRetryLeave)
    private val foregroundEvents = ForegroundEvents(context)
    private val leave = LeaveAutomation(context, configStore, stateStore, monitor, commands, notifications, leaveVisibility)
    private var lastConfig = configStore.config.value.takeUnless { configStore.recoveryRequired.value }
    private var observedVpn: Boolean? = null
    @Volatile private var foreground = false
    private var backupScheduled: Boolean? = null
    private fun owner() = configStore.config.value.setups.find { it.id == stateStore.state.value.ownerSetupId }
    private fun ownerInForeground() = foreground && configStore.config.value.activeSetupId == stateStore.state.value.ownerSetupId

    init {
        scope.launch(Dispatchers.IO) {
            monitor.state.map { it.vpnHandle to it.vpnOwnerUid }.distinctUntilChanged().collect {
                serialized { onNetwork(monitor.state.value.vpnActive) }
            }
        }
        scope.launch(Dispatchers.IO) {
            combine(configStore.config, configStore.recoveryRequired) { config, recovering ->
                Triple(config.activeSetupId, config.setups.map { Triple(it.id, it.vpn, it.automation) }, recovering)
            }.distinctUntilChanged().collect {
                serialized {
                    reconcile()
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
                    leave.syncVisibility()
                    val state = stateStore.state.value
                    if (state.appVisit == null) notifications.cancelAppVisit()
                    vpnWakeup.setEnabled(config.setups.any { it.vpn.required && it.vpn.provider != VpnProviderId.None &&
                        it.automation.idleOff.enabled } || state.leaveCycle != null || state.pendingChange?.timerMinutes != null)
                    scheduler.reschedule()
                    val backups = BackupWindow.wanted(config)
                    if (backups != backupScheduled) {
                        BackupWindowSchedule.sync(context, backups)
                        backupScheduled = backups
                    }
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
        val config = configStore.config.value
        val state = stateStore.state.value
        val current = owner()
        val previous = lastConfig?.setups?.find { it.id == state.ownerSetupId }
        val oldActive = lastConfig?.activeSetupId
        val visitChanged = foreground && oldActive != null && oldActive != config.activeSetupId &&
            (oldActive == state.ownerSetupId || config.activeSetupId == state.ownerSetupId)
        val confirmationChanged = previous?.automation?.askBeforeTurningOff != current?.automation?.askBeforeTurningOff
        if (visitChanged || confirmationChanged || previous?.automation?.idleOff != current?.automation?.idleOff) {
            val now = System.currentTimeMillis()
            stateStore.update { it.copy(lastActivity = now, trafficBytes = totalTraffic(), trafficAt = now,
                pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
            if (state.pendingChange?.idleMinutes != null) commands.supersede()
        }
        if (confirmationChanged || previous?.automation?.afterLeave != current?.automation?.afterLeave) {
            leave.clear()
            if (state.pendingChange?.fromLeave == true) commands.supersede()
        }
        if (current != null && current.vpn.required && state.pendingQuickUntil != null && state.pendingQuickMinutes != null) {
            stateStore.update { it.copy(pendingQuickMinutes = null, pendingQuickUntil = null, quickOffAt = state.pendingQuickUntil,
                pendingChange = it.pendingChange ?: PendingChange(current.vpn, true, context.getString(R.string.quick_timer),
                    state.pendingQuickUntil - state.pendingQuickMinutes * 60_000L, state.pendingQuickUntil,
                    timerMinutes = state.pendingQuickMinutes, initialHandle = state.vpnNetworkHandle, guided = true,
                    setupId = current.id, setupName = current.name)) }
        }
        reconcile()
        val network = monitor.state.value
        val live = stateStore.state.value
        // A command reserves the session through its provider callback or guided confirmation.
        if (live.pendingChange == null && network.vpnActive) {
            val id = session.owner(config, live, network)
            val replaced = live.vpnNetworkHandle != null && live.vpnNetworkHandle != network.vpnHandle
            val setup = config.setups.find { it.id == id }
            if (id != live.ownerSetupId || replaced) {
                clearSession(setup, network.vpnHandle)
            } else if (setup != null && (live.ownerVpn == null || live.vpnNetworkHandle == null)) {
                stateStore.update { it.copy(ownerVpn = setup.vpn, vpnNetworkHandle = network.vpnHandle,
                    vpnSessionStart = it.vpnSessionStart ?: System.currentTimeMillis()) }
            }
        }
        leave.syncVisibility()
        lastConfig = config
    }

    private suspend fun clearSession(owner: Setup?, handle: Long? = null) {
        commands.supersede()
        val now = System.currentTimeMillis()
        val bytes = if (handle == null) -1L else totalTraffic()
        stateStore.update { it.forVpnSession(owner, handle, now, bytes) }
        notifications.cancelPrompt()
        notifications.cancelLeavePrompt()
        notifications.cancelStatus()
        notifications.cancelOff()
    }

    /** Keep relative deadlines stable if the wall clock is adjusted during the same boot. */
    private suspend fun adjustForClockChange() {
        val offset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val state = stateStore.state.value
        if (state.bootCount != null && state.bootCount != boot) clearSession(null)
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
            owner()?.let { notifications.idlePrompt(it.id, it.name, it.automation.idleOff.minutes, state.lastPromptAt + difference) }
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
                appVisit = state.appVisit.takeUnless { newHandle },
                quickOffAt = state.quickOffAt.takeUnless { newHandle && state.verifiedHandle != handle &&
                    state.pendingChange?.on != true },
                trafficBytes = if (state.trafficAt == 0L || !sameSession) totalTraffic() else state.trafficBytes,
                trafficAt = if (state.trafficAt == 0L || !sameSession) now else state.trafficAt,
            ) }
            if (cycle == null && before.leaveCycle?.promptAt != null) notifications.cancelLeavePrompt()
            notifications.cancelOff()
            val config = owner()
            val state = stateStore.state.value
            if (state.pendingChange == null && config != null && config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                (state.turnedOnByUs || config.automation.idleOff.enabled || state.quickOffAt != null)) {
                notifications.timers(config.id, config.name, state.quickOffAt)
            }
        } else if (!on && (previous == true || (before.vpnNetworkHandle != null && !monitor.awaitingLegacyVpn))) {
            stateStore.update { state -> state.copy(vpnNetworkHandle = null, vpnSessionStart = null, turnedOnByUs = false,
                scheduledSession = state.scheduledSession && state.pendingChange?.on == true,
                verifiedVpn = null, verifiedHandle = null,
                leaveCycle = null, leaveHoldUntil = null, appVisit = null,
                quickOffAt = state.quickOffAt.takeIf { state.pendingChange?.on == true },
                pendingPrompt = false, lastPromptAt = null, keepUntil = null) }
            notifications.cancelPrompt()
            notifications.cancelLeavePrompt()
            notifications.cancelStatus()
        }
        if (previous != null && previous != on && owner() != null) {
            stateStore.log(context.getString(R.string.system), context.getString(if (on) R.string.tile_vpn_on else R.string.tile_vpn_off), context.getString(R.string.vpn_action_complete), setupName = owner()?.name)
        }
        if (on && before.pendingChange?.guidedTimer == true && before.quickOffAt != null && before.quickOffAt <= now) {
            handleDeadlines(now)
        } else commands.verify()
    }

    suspend fun reschedule(clockChanged: Boolean = false) = serialized {
        reconcile()
        scheduler.reschedule(resetCalendar = clockChanged, restore = true)
    }

    private suspend fun reconcile() {
        val state = stateStore.state.value
        val setup = owner()
        if (setup == null || !setup.vpn.required || setup.vpn.provider == VpnProviderId.None ||
            state.ownerVpn?.sameTunnelAs(setup.vpn) == false || state.pendingChange?.vpn?.sameTunnelAs(setup.vpn) == false) {
            if (state.ownerSetupId != null || state.pendingChange != null) clearSession(null)
            return
        }
        if (!setup.automation.afterLeave.enabled && state.leaveCycle != null) leave.clear()
        if (state.scheduledSession && !ScheduleMath.scheduledSessionActive(setup.automation.schedules,
                Instant.now(), ZoneId.systemDefault())) {
            stateStore.update { it.copy(scheduledSession = false) }
        }
    }

    suspend fun onForeground() { foreground = true; recordActivity() }
    suspend fun onBackground() { foreground = false; recordActivity() }

    suspend fun onLeaveVisibilityChanged(change: LeaveVisibility.Change) = serialized {
        if (change == leaveVisibility()) leave.syncVisibility()
    }

    private fun mayRetryLeave(change: PendingChange): Boolean = leave.mayRetry(change)

    /** Call before launching an app service, so leaving Escale for it keeps the VPN on. */
    suspend fun startAppVisit(service: Service, setupId: String) {
        serialized {
            val setup = configStore.config.value.setups.find { it.id == setupId } ?: return@serialized
            AppVisitPolicy.start(setup, stateStore.state.value.ownerSetupId, service,
                commands.selectedHandle(monitor.currentVpnState()), System.currentTimeMillis(),
                tracksLeaving = foregroundEvents.granted())?.let { leave.startAppVisit(it) }
        }
    }

    suspend fun endAppVisit() { serialized { leave.endAppVisit() } }

    suspend fun onScreenOff() {
        if (stateStore.state.value.appVisit != null) serialized { leave.onScreenOff(System.currentTimeMillis()) }
    }

    /** Verified by Escale, or an already-connected tunnel that can only belong to the active setup. */
    val verifiedConnection = combine(configStore.config, monitor.state, stateStore.state) { config, network, state ->
        (state.ownerSetupId == config.activeSetupId && state.bootCount == boot && state.verified(config.vpn, network.vpnHandle, network.vpnOwnerUid)) ||
            session.owner(config, state, network) == config.activeSetupId
    }.flowOn(Dispatchers.IO)

    val selectedConnection = combine(configStore.config, monitor.state, stateStore.state) { config, network, state ->
        session.owner(config, state, network) == config.activeSetupId
    }.flowOn(Dispatchers.IO)

    /**
     * Setups whose own VPN is connected, by the same owner rule as Home's VPN control. Another app's VPN
     * (a private DNS or ad blocker) does not count, unless the setup accepts any VPN.
     */
    private fun vpnUpSetups(config: Config, state: RuntimeState, network: NetworkState): Set<String> {
        val owner = session.owner(config, state, network)
        return config.setups.filter { it.id == owner || (network.vpnActive &&
            it.vpn.provider == VpnProviderId.Other && it.vpn.customPackage == null) }.map { it.id }.toSet()
    }

    fun vpnUpSetups(): Set<String> = vpnUpSetups(configStore.config.value, stateStore.state.value, monitor.state.value)

    val vpnUp = combine(configStore.config, monitor.state, stateStore.state) { config, network, state ->
        vpnUpSetups(config, state, network)
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun isSelectedVpnInUse(): Boolean {
        val config = configStore.config.value
        return session.owner(config, stateStore.state.value, monitor.state.value) == config.activeSetupId
    }

    fun isSelectedVpnConnected(): Boolean {
        val state = stateStore.state.value
        val network = monitor.state.value
        return (state.ownerSetupId == configStore.config.value.activeSetupId && state.bootCount == boot && state.verified(configStore.config.value.vpn, network.vpnHandle, network.vpnOwnerUid)) ||
            isSelectedVpnInUse()
    }

    suspend fun confirmGuided(change: PendingChange, handle: Long): Boolean {
        var confirmed = false
        serialized { confirmed = commands.confirmGuided(change, handle) }
        return confirmed
    }

    suspend fun recordActivity(setupId: String = configStore.config.value.activeSetupId) = serialized {
        if (setupId != stateStore.state.value.ownerSetupId) return@serialized
        stateStore.update { it.copy(lastActivity = System.currentTimeMillis(), pendingPrompt = false,
            lastPromptAt = null, keepUntil = null) }
        notifications.cancelPrompt()
    }

    /** The VPN app would need a tap: guided apps, a missing app, or WireGuard without a tunnel or permission. */
    private fun needsTap(setup: Setup): Boolean {
        val provider = VpnRegistry { setup.vpn }.selected()
        return provider.capability == Capability.Guided || !provider.isInstalled(context) ||
            (setup.vpn.provider == VpnProviderId.WireGuard && (setup.vpn.tunnelName.isNullOrBlank() ||
                context.checkSelfPermission(CONTROL_TUNNELS) != PackageManager.PERMISSION_GRANTED))
    }

    /**
     * The daily backup window, from [BackupWindowJob]. It turns the VPN on with a fixed timer, so the usual
     * turn-off alarm ends it. A VPN already in use, by Escale or anyone else, is left alone.
     */
    suspend fun backupWindow() = serialized {
        val config = configStore.config.value
        val trigger = context.getString(R.string.backup_window_trigger)
        val decision = BackupWindow.decide(config, monitor.currentVpnState().vpnActive,
            stateStore.state.value.pendingChange != null)
        val setup = BackupWindow.target(config) ?: return@serialized
        when (decision) {
            BackupWindow.Decision.NothingToDo -> Unit
            BackupWindow.Decision.VpnInUse -> stateStore.log(trigger, context.getString(R.string.vpn_turn_on),
                context.getString(R.string.backup_window_vpn_in_use), setupName = setup.name)
            is BackupWindow.Decision.TurnOn -> if (needsTap(decision.setup)) {
                stateStore.log(trigger, context.getString(R.string.vpn_turn_on),
                    context.getString(R.string.backup_window_needs_tap), setupName = decision.setup.name)
            } else commands.start(true, trigger, timer = decision.minutes, setupId = decision.setup.id)
        }
    }

    /** Widgets are bound to their own setup even when another dashboard is active. Call on IO. */
    internal fun widgetVpn(setup: Setup): WidgetVpnState {
        val config = configStore.config.value
        val runtime = stateStore.state.value
        val network = monitor.currentVpnState()
        val guided = needsTap(setup)
        val change = runtime.pendingChange?.let {
            WidgetVpnChange(it.setupId, it.on, it.timerMinutes, it.startedAt, it.verifyAt, it.guided)
        }
        return WidgetVpnPolicy.derive(setup, network.vpnActive, network.vpnHandle, session.owner(config, runtime, network),
            change, runtime.widgetVpnNotice, guided, System.currentTimeMillis())
    }

    /** A broadcast dispatches and returns. The existing verification alarm survives process death. */
    internal suspend fun requestWidgetVpn(command: WidgetVpnCommand, foreground: Boolean): VpnResult {
        val reply = if (foreground) CompletableDeferred<VpnResult>() else null
        var accepted = false
        suspend fun authorized(): Boolean {
            val config = configStore.config.value
            if (configStore.recoveryRequired.value || !command.isBound(context, config)) return false
            return !config.security.enabled || foreground && withContext(Dispatchers.Main.immediate) {
                !ProcessAuthentication.needsUnlock(configStore.config.value.security)
            }
        }
        try {
            val error = serialized {
                if (!authorized()) return@serialized
                val config = configStore.config.value
                val setup = config.setups.find { it.id == command.setupId } ?: return@serialized
                val now = System.currentTimeMillis()
                val runtime = stateStore.state.value
                val state = widgetVpn(setup)
                if (!state.canDispatch(command.on, command.minutes, command.expectedHandle, command.resumeAt,
                        foreground, now, runtime.lastWidgetTapAt)) return@serialized
                accepted = true
                if (command.resumeAt != null) {
                    // Continue an existing handoff without issuing a duplicate provider command.
                    stateStore.update { it.copy(lastWidgetTapAt = now) }
                    val provider = VpnRegistry { setup.vpn }.selected()
                    reply?.complete(VpnResult.NeedsUser(guidedIntent(context, provider.packageName),
                        state.detail ?: context.getString(R.string.widget_vpn_needs_app)))
                } else {
                    // Use background precedence even for the activity path. A widget never takes over another VPN.
                    commands.start(command.on, context.getString(R.string.widget_vpn_trigger), timer = command.minutes,
                        setupId = setup.id, reply = reply, widgetStillValid = {
                            authorized() && monitor.currentVpnState().vpnHandle == command.expectedHandle
                        })
                }
            }
            if (error != null) return VpnResult.Failed(error)
            if (!accepted) return VpnResult.Failed(context.getString(R.string.widget_vpn_stale))
            return reply?.await() ?: VpnResult.Sent
        } finally { reply?.cancel() }
    }

    suspend fun setVpn(on: Boolean, trigger: String, foreground: Boolean = false,
                       setupId: String = configStore.config.value.activeSetupId): VpnResult =
        request(on, trigger, null, foreground, setupId)

    suspend fun quickTimer(minutes: Int, foreground: Boolean = false,
                           setupId: String = configStore.config.value.activeSetupId,
                           trigger: String = context.getString(R.string.quick_timer)): VpnResult {
        require(quickVpnTimers.any { it.first == minutes })
        return request(true, trigger, minutes, foreground, setupId)
    }

    private suspend fun request(on: Boolean, trigger: String, minutes: Int?, foreground: Boolean, setupId: String): VpnResult {
        val reply = CompletableDeferred<VpnResult>()
        try {
            val error = serialized { commands.start(on, trigger, timer = minutes, setupId = setupId, foreground = foreground, reply = reply) }
            if (error != null) return VpnResult.Failed(error)
            val result = reply.await()
            if (!foreground && result is VpnResult.NeedsUser) notifications.guided(result)
            return result
        } finally { reply.cancel() }
    }

    suspend fun handle(intent: Intent) = serialized {
        scheduler.delivered(intent.action)
        val state = stateStore.state.value
        val targetId = intent.getStringExtra(AlarmScheduler.EXTRA_SETUP_ID) ?: HOME_SETUP_ID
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
                if (!handleDeadlines(now) && (intent.action == AlarmScheduler.ACTION_LEAVE || state.ownerSetupId == targetId)) {
                    val answer = if (intent.action == AlarmScheduler.ACTION_LEAVE) null else
                        LeaveAnswer(intent.getLongExtra(AlarmScheduler.EXTRA_PROMPT, -1), intent.action == AlarmScheduler.ACTION_LEAVE_KEEP)
                    leave.handle(now, answer)
                }
            }
            AlarmScheduler.ACTION_APP_VISIT_CHECK -> {
                if (leave.checkAppVisit(now, foregroundEvents) && !handleDeadlines(now)) leave.handle(now)
            }
            AlarmScheduler.ACTION_APP_VISIT_OFF -> {
                val setup = owner() ?: return@serialized
                if (setup.id != targetId || !leave.appVisitHolds(setup.id)) return@serialized
                leave.endAppVisit()
                commands.start(false, context.getString(R.string.setup_trigger_notification), setupId = targetId)
            }
            AlarmScheduler.ACTION_CONNECT -> commands.start(true, context.getString(R.string.setup_trigger_notification), setupId = targetId)
            AlarmScheduler.ACTION_DISCONNECT, AlarmScheduler.ACTION_KEEP -> {
                val setup = owner() ?: return@serialized
                if (setup.id != targetId || commands.selectedHandle(monitor.currentVpnState()) == null) return@serialized
                val idle = setup.automation.idleOff
                if (!state.pendingPrompt || state.lastPromptAt != intent.getLongExtra(AlarmScheduler.EXTRA_PROMPT, -1) ||
                    !idle.enabled || !setup.automation.askBeforeTurningOff || state.scheduledSession || ownerInForeground() ||
                    !monitor.state.value.vpnActive) return@serialized
                if (intent.action == AlarmScheduler.ACTION_DISCONNECT) commands.start(false, context.getString(R.string.setup_trigger_notification), setupId = targetId)
                else {
                    stateStore.update { it.snoozeIdle(now, setup.automation.afterLeave.enabled) }
                    notifications.cancelPrompt()
                    notifications.cancelLeavePrompt()
                    stateStore.log(context.getString(R.string.setup_trigger_notification), context.getString(R.string.idle_ask_again), context.getString(R.string.idle_rearmed), setupName = setup.name)
                }
            }
            AlarmScheduler.ACTION_QUICK -> {
                val minutes = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES, 0)
                if (quickVpnTimers.any { it.first == minutes }) commands.start(true,
                    context.getString(R.string.setup_trigger_notification), timer = minutes, setupId = targetId)
            }
        }
    }

    private suspend fun handleDeadlines(now: Long): Boolean {
        // AlarmManager may coalesce a calendar occurrence with either automatic off timer.
        scheduler.reschedule()
        val events = scheduler.dueSchedules(Instant.ofEpochMilli(now))
        val state = stateStore.state.value
        val ownerId = state.ownerSetupId
        val quick = state.quickOffAt?.takeIf { it <= now }
        if (events.isEmpty() && quick == null) return false
        if (quick != null) stateStore.update { it.copy(quickOffAt = null) }
        val schedules = events.map { (id, event) -> SetupVpnAlarm(id, event.at.toEpochMilli(), event.schedule) }
        val expiry = if (quick != null && ownerId != null) SetupVpnAlarm(ownerId, quick, null) else null
        for (alarm in orderedVpnAlarms(schedules, expiry)) {
            val schedule = alarm.schedule
            if (schedule != null) {
                commands.start(schedule.action == VpnAction.On, context.getString(R.string.setup_trigger_schedule, schedule.time),
                    setupId = alarm.setupId, scheduled = true)
            } else {
                val live = monitor.currentVpnState()
                if (commands.selectedHandle(live) != null || (!live.vpnActive && state.pendingChange?.setupId == ownerId)) {
                    commands.start(false, context.getString(R.string.setup_trigger_timer_expired), setupId = alarm.setupId)
                }
                // A guided connection without a matching network can expire without sending an OFF.
                if (stateStore.state.value.pendingChange?.let { it.guidedTimer && it.setupId == alarm.setupId } == true)
                    commands.supersede()
            }
        }
        return true
    }

    private suspend fun handleIdle(now: Long) {
        val setup = owner() ?: return
        if (commands.selectedHandle(monitor.currentVpnState()) == null) return
        val idle = setup.automation.idleOff
        val foreground = ownerInForeground()
        val state = stateStore.state.value
        if (state.quickOffAt != null || state.pendingChange != null) return
        val bytes = totalTraffic()
        val traffic = idle.countDeviceTraffic && IdlePolicy.trafficIsActive(state.trafficBytes, bytes, now - state.trafficAt)
        val decision = IdlePolicy.decide(IdleInput(now, state.lastActivity, idle, monitor.state.value.vpnActive,
            state.scheduledSession, foreground, state.lastPromptAt, traffic, state.keepUntil,
            askBeforeTurningOff = setup.automation.askBeforeTurningOff))
        stateStore.update { it.copy(trafficBytes = bytes, trafficAt = now) }
        when (decision) {
            IdleDecision.Disarm -> Unit
            is IdleDecision.Rearm -> if (foreground || traffic) {
                stateStore.update { it.copy(lastActivity = now, keepUntil = null, pendingPrompt = false, lastPromptAt = null) }
                notifications.cancelPrompt()
                stateStore.log(context.getString(R.string.vpn_when_idle), context.getString(R.string.setup_idle_rearm), context.getString(
                    if (foreground) R.string.idle_app_active else R.string.idle_traffic_active), setupName = setup.name)
            }
            IdleDecision.Prompt -> {
                stateStore.update { it.copy(pendingPrompt = true, lastPromptAt = now, keepUntil = null) }
                val posted = notifications.idlePrompt(setup.id, setup.name, idle.minutes, now)
                stateStore.log(context.getString(R.string.vpn_when_idle), context.getString(R.string.vpn_ask_before_off), context.getString(
                    if (posted) R.string.idle_waiting_answer else R.string.idle_notification_unavailable), setupName = setup.name)
            }
            IdleDecision.TurnOff -> commands.start(false, context.getString(R.string.vpn_when_idle), idle = idle.minutes, setupId = setup.id)
        }
    }

    private fun totalTraffic(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return if (rx < 0 || tx < 0) -1 else rx + tx
    }

}
