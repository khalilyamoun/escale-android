package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable

/** An old pending command without its original delay cannot establish that it is still due. */
internal fun Automation.allowsLeaveRetry(seconds: Int?, confirmed: Boolean): Boolean =
    seconds != null && afterLeave.seconds == seconds && askBeforeTurningOff == confirmed

@Serializable
data class LeaveCycle(val deadline: Long, val vpnHandle: Long?, val promptAt: Long? = null) {
    /** A departure during a connect request can follow that connection when Android assigns its handle. */
    fun onConnection(handle: Long?, connecting: Boolean): LeaveCycle? = when {
        handle == null -> null
        vpnHandle == handle -> this
        vpnHandle == null && connecting -> copy(vpnHandle = handle)
        else -> null
    }
}

data class LeaveInput(
    val now: Long,
    val setting: LeaveOff,
    val deadline: Long?,
    val selectedVpnConnected: Boolean,
    val foreground: Boolean,
    val scheduledSession: Boolean,
    val quickTimer: Boolean,
    val keepUntil: Long?,
    val promptAt: Long?,
    val askBeforeTurningOff: Boolean,
)

data class LeaveAnswer(val promptAt: Long, val keepOn: Boolean)
enum class LeaveDecision { Clear, Wait, Prompt, TurnOff }

object LeavePolicy {
    fun deadline(leftAt: Long, setting: LeaveOff): Long? =
        setting.seconds?.let { leftAt + it * 1_000L }

    fun alarmAt(deadline: Long?, keepUntil: Long?): Long? =
        deadline?.let { maxOf(it, keepUntil ?: it) }

    fun decide(input: LeaveInput, answer: LeaveAnswer? = null): LeaveDecision {
        if (answer != null && (!input.askBeforeTurningOff || answer.promptAt != input.promptAt)) {
            return LeaveDecision.Wait
        }
        val due = alarmAt(input.deadline, input.keepUntil) ?: return LeaveDecision.Clear
        if (!input.setting.enabled || input.foreground || !input.selectedVpnConnected ||
            input.scheduledSession || input.quickTimer) return LeaveDecision.Clear
        if (answer?.keepOn == true) return LeaveDecision.Clear
        if (input.now < due) return LeaveDecision.Wait
        if (answer != null || !input.askBeforeTurningOff) return LeaveDecision.TurnOff
        return if (input.promptAt == null) LeaveDecision.Prompt else LeaveDecision.Wait
    }

    /** A package identifies a provider, but cannot distinguish a named profile within it. */
    fun matchesVpn(vpn: VpnConfig, verified: Boolean, ownerMatches: Boolean?): Boolean {
        if (!vpn.required || vpn.provider == VpnProviderId.None) return false
        if (vpn.provider == VpnProviderId.Other && vpn.customPackage == null) return true
        if (ownerMatches == false) return false
        if (verified) return true
        return ownerMatches == true && when (vpn.provider) {
            VpnProviderId.WireGuard, VpnProviderId.OpenVpnAndroid -> vpn.tunnelName.isNullOrBlank()
            else -> true
        }
    }
}
