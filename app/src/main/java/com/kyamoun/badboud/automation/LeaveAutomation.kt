package com.kyamoun.badboud.automation

import android.content.Context
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.PendingChange
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.domain.LeaveAnswer
import com.kyamoun.badboud.domain.LeaveCycle
import com.kyamoun.badboud.domain.LeaveDecision
import com.kyamoun.badboud.domain.LeaveInput
import com.kyamoun.badboud.domain.LeavePolicy
import com.kyamoun.badboud.domain.LeaveVisibility
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.sameTunnelAs
import com.kyamoun.badboud.vpn.VpnStateMonitor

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
    private var applied: LeaveVisibility.Change? = null

    suspend fun visibilityChanged(change: LeaveVisibility.Change) {
        if (change != visibility()) return
        val config = configs.config.value
        val deadline = if (!change.visible && config.vpn.required && config.vpn.provider != VpnProviderId.None)
            LeavePolicy.deadline(change.at, config.automation.afterLeave) else null
        val cycle = deadline?.let { LeaveCycle(it, monitor.currentVpnState().vpnHandle) }
        // An alternate provider action from the old departure must not outlive a return or a new departure.
        if (states.state.value.pendingChange?.fromLeave == true) commands.supersede()
        states.update { it.copy(leaveCycle = cycle) }
        notifications.cancelLeavePrompt()
        applied = change
    }

    suspend fun clear() {
        states.update { it.copy(leaveCycle = null) }
        notifications.cancelLeavePrompt()
    }

    suspend fun handle(now: Long, answer: LeaveAnswer? = null) {
        val state = states.state.value
        val cycle = state.leaveCycle ?: return
        val edge = visibility()
        // A rapid return and second departure can overtake delivery of the old alarm.
        if (edge != applied || state.pendingChange != null) return
        val config = configs.config.value
        val setting = config.automation.afterLeave
        val handle = cycle.vpnHandle
        val connected = handle != null && selectedHandle() == handle
        val input = LeaveInput(now, setting, cycle.deadline, connected, edge?.visible == true,
            state.scheduledSession, state.quickOffAt != null, state.leaveProtectedUntil, cycle.promptAt)
        val decision = LeavePolicy.decide(input, answer)
        if (decision == LeaveDecision.Clear) {
            clear()
            return
        }
        if (decision == LeaveDecision.Wait || handle == null) return

        val stillDue = {
            val current = configs.config.value
            edge == visibility() && current.automation.afterLeave == setting && current.vpn.sameTunnelAs(config.vpn) &&
                eligible(handle)
        }
        val elapsed = (setting.seconds ?: 0) + (now - cycle.deadline).coerceAtLeast(0) / 1_000L
        val reason = when {
            elapsed < 5 -> context.getString(R.string.left_badboud_now)
            elapsed < 60 -> context.getString(R.string.left_badboud_seconds, elapsed.toInt())
            else -> context.getString(R.string.left_badboud_reason, (elapsed / 60).toInt())
        }
        if (decision == LeaveDecision.TurnOff) {
            commands.start(false, reason, stillDue = stillDue)
        } else {
            states.update { it.copy(leaveCycle = cycle.copy(promptAt = now)) }
            if (!stillDue()) {
                clear()
                return
            }
            val posted = notifications.leavePrompt(reason, now)
            states.log(reason, context.getString(R.string.leave_ask_action), context.getString(
                if (posted) R.string.idle_waiting_answer else R.string.idle_notification_unavailable))
        }
    }

    fun mayRetry(change: PendingChange): Boolean {
        val edge = visibility()
        if (edge?.visible == true || (edge != null && edge.at >= change.startedAt)) return false
        return configs.config.value.automation.afterLeave.enabled &&
            change.initialHandle?.let(::eligible) == true
    }

    private fun eligible(handle: Long): Boolean {
        val state = states.state.value
        return !state.scheduledSession && state.quickOffAt == null &&
            (state.leaveProtectedUntil ?: 0L) <= System.currentTimeMillis() && selectedHandle() == handle
    }

    private fun selectedHandle(): Long? = commands.selectedHandle(monitor.currentVpnState())
}
