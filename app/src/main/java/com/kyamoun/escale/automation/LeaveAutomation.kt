package com.kyamoun.escale.automation

import android.content.Context
import com.kyamoun.escale.R
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.data.PendingChange
import com.kyamoun.escale.data.ForegroundEvents
import com.kyamoun.escale.data.StateStore
import com.kyamoun.escale.domain.allowsLeaveRetry
import com.kyamoun.escale.domain.AppVisit
import com.kyamoun.escale.domain.AppVisitPolicy
import com.kyamoun.escale.domain.LeaveAnswer
import com.kyamoun.escale.domain.LeaveCycle
import com.kyamoun.escale.domain.LeaveDecision
import com.kyamoun.escale.domain.LeaveInput
import com.kyamoun.escale.domain.LeavePolicy
import com.kyamoun.escale.domain.LeaveVisibility
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.domain.sameTunnelAs
import com.kyamoun.escale.vpn.VpnStateMonitor

/** Called under the automation engine's mutex. Visibility itself updates on the main thread. */
internal class LeaveAutomation(
    private val context: Context,
    private val configs: ConfigStore,
    private val states: StateStore,
    private val monitor: VpnStateMonitor,
    private val commands: VpnCommands,
    private val notifications: NotificationHelper,
    private val visibility: () -> LeaveVisibility.Change?,
) {
    private fun owner() = configs.config.value.setups.find { it.id == states.state.value.ownerSetupId }

    private var applied: Boolean? = null
    private var visitedSetup: String? = null
    private var lastEdge: LeaveVisibility.Change? = null

    private fun visible(id: String) = configs.config.value.activeSetupId == id && visibility()?.visible == true

    suspend fun syncVisibility() {
        val edge = visibility() ?: return // A cold alarm retains the persisted departure.
        val setup = owner()
        if (setup == null) {
            applied = null
            visitedSetup = null
            return
        }
        val visible = visible(setup.id)
        if (visitedSetup == setup.id && applied == visible) return
        val sameOwner = visitedSetup == setup.id
        val departing = !visible && ((sameOwner && applied == true) ||
            (!sameOwner && !edge.visible && configs.config.value.activeSetupId == setup.id))
        val at = if (lastEdge == edge) System.currentTimeMillis() else edge.at
        visitedSetup = setup.id
        applied = visible
        lastEdge = edge
        if (!visible && !departing) return
        if (states.state.value.pendingChange?.fromLeave == true) commands.supersede()
        // Coming back to Escale ends an app visit; leaving into an app opened from Escale continues it.
        val held = departing && AppVisitPolicy.holds(states.state.value.appVisit, setup.id, selectedHandle())
        val deadline = if (departing && !held && setup.vpn.required && setup.vpn.provider != VpnProviderId.None)
            LeavePolicy.deadline(at, setup.automation.afterLeave) else null
        val cycle = deadline?.let { LeaveCycle(it, monitor.currentVpnState().vpnHandle) }
        states.update { it.copy(leaveCycle = cycle, appVisit = it.appVisit.takeIf { held }) }
        notifications.cancelLeavePrompt()
    }

    /** Called before Escale launches the app, while Escale is still visible. */
    suspend fun startAppVisit(visit: AppVisit) {
        states.update { it.copy(appVisit = visit, leaveCycle = null) }
        notifications.cancelLeavePrompt()
        notifications.appVisit(visit.setupId, visit.name, tracksLeaving = visit.checkAt != null)
    }

    /**
     * With Usage access, find when the user left the app and start the leave timer from that moment.
     * Returns true when a departure was found, so the caller can act on a timer that is already due.
     */
    suspend fun checkAppVisit(now: Long, foreground: ForegroundEvents): Boolean {
        val visit = states.state.value.appVisit ?: return false
        if (visit.checkAt == null) return false
        if (!foreground.granted()) {
            states.update { it.copy(appVisit = it.appVisit?.copy(checkAt = null)) }
            return false
        }
        val setup = owner()
        val handle = selectedHandle()
        if (setup == null || visible(setup.id) || !AppVisitPolicy.holds(visit, setup.id, handle)) return false
        val left = AppVisitPolicy.leftAt(foreground.since(visit.startedAt - 5_000L, now), visit, context.packageName,
            AppVisitPolicy.visitPackages(setup, visit), foreground.reportsStops)
        if (!AppVisitPolicy.settled(left, now)) {
            states.update { it.copy(appVisit = it.appVisit?.copy(checkAt = now + AppVisitPolicy.CHECK_INTERVAL_MS)) }
            return false
        }
        val deadline = LeavePolicy.deadline(left!!, setup.automation.afterLeave)
        states.update { it.copy(appVisit = null, leaveCycle = deadline?.let { at -> LeaveCycle(at, handle) }) }
        return deadline != null
    }

    suspend fun endAppVisit() {
        if (states.state.value.appVisit != null) states.update { it.copy(appVisit = null) }
    }

    /** Locking the phone ends the visit: the leave timer counts from now. */
    suspend fun onScreenOff(now: Long) {
        val visit = states.state.value.appVisit ?: return
        val setup = owner()
        val handle = selectedHandle()
        val deadline = if (setup != null && !visible(setup.id) && AppVisitPolicy.holds(visit, setup.id, handle))
            LeavePolicy.deadline(now, setup.automation.afterLeave) else null
        states.update { it.copy(appVisit = null, leaveCycle = deadline?.let { at -> LeaveCycle(at, handle) } ?: it.leaveCycle) }
    }

    fun appVisitHolds(setupId: String): Boolean = AppVisitPolicy.holds(states.state.value.appVisit, setupId, selectedHandle())

    suspend fun clear() {
        states.update { it.copy(leaveCycle = null) }
        notifications.cancelLeavePrompt()
    }

    suspend fun handle(now: Long, answer: LeaveAnswer? = null) {
        val state = states.state.value
        val cycle = state.leaveCycle ?: return
        if (state.pendingChange != null) return
        val config = owner() ?: return
        val setting = config.automation.afterLeave
        val handle = cycle.vpnHandle
        val connected = handle != null && selectedHandle() == handle
        val input = LeaveInput(now, setting, cycle.deadline, connected, visible(config.id),
            state.scheduledSession, state.quickOffAt != null, state.leaveProtectedUntil, cycle.promptAt,
            askBeforeTurningOff = config.automation.askBeforeTurningOff)
        val decision = LeavePolicy.decide(input, answer)
        if (decision == LeaveDecision.Clear) {
            if (answer?.keepOn == true && connected && !input.foreground && !input.quickTimer && !input.scheduledSession) {
                states.log(context.getString(R.string.setup_trigger_notification), context.getString(R.string.keep_on_action),
                    context.getString(R.string.leave_kept_on), setupName = config.name)
            }
            clear()
            return
        }
        if (decision == LeaveDecision.Wait || handle == null) return

        val stillDue = {
            val current = owner()
            current?.id == config.id && !visible(config.id) && current.automation.afterLeave == setting &&
                current.automation.askBeforeTurningOff == config.automation.askBeforeTurningOff &&
                current.vpn.sameTunnelAs(config.vpn) && eligible(handle)
        }
        val elapsed = (setting.seconds ?: 0) + (now - cycle.deadline).coerceAtLeast(0) / 1_000L
        val reason = when {
            elapsed < 5 -> context.getString(R.string.left_setup_now, config.name)
            elapsed < 60 -> context.getString(R.string.left_setup_seconds, config.name, elapsed.toInt())
            else -> context.getString(R.string.left_setup_reason, config.name, (elapsed / 60).toInt())
        }
        if (decision == LeaveDecision.TurnOff) {
            commands.start(false, reason, setupId = config.id, stillDue = stillDue, leaveConfirmed = answer != null)
        } else {
            states.update { it.copy(leaveCycle = cycle.copy(promptAt = now)) }
            if (!stillDue()) {
                clear()
                return
            }
            val posted = notifications.leavePrompt(config.id, reason, now)
            states.log(reason, context.getString(R.string.vpn_ask_before_off), context.getString(
                if (posted) R.string.idle_waiting_answer else R.string.idle_notification_unavailable), setupName = config.name)
        }
    }

    fun mayRetry(change: PendingChange): Boolean {
        if (visible(change.setupId)) return false
        return owner()?.automation?.allowsLeaveRetry(change.leaveDelaySeconds, change.leaveConfirmed) == true &&
            change.initialHandle?.let(::eligible) == true
    }

    private fun eligible(handle: Long): Boolean {
        val state = states.state.value
        return !state.scheduledSession && state.quickOffAt == null && state.appVisit == null &&
            (state.leaveProtectedUntil ?: 0L) <= System.currentTimeMillis() && selectedHandle() == handle
    }

    private fun selectedHandle(): Long? = commands.selectedHandle(monitor.currentVpnState())
}
