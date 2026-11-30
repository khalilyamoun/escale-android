package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.LeavePolicy
import com.kyamoun.badboud.domain.Setup
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.domain.sameTunnelAs

internal data class SetupTimerDeadlines(val idle: Long? = null, val leave: Long? = null, val quick: Long? = null)

/** The widget and alarm scheduler read the same deadlines, including snoozes and fixed-timer precedence. */
internal fun RuntimeState.timerDeadlines(setup: Setup?, vpnActive: Boolean): SetupTimerDeadlines {
    if (setup == null || setup.id != ownerSetupId || !setup.vpn.required || setup.vpn.provider == VpnProviderId.None)
        return SetupTimerDeadlines()
    val idle = setup.automation.idleOff
    val idleAt = if (vpnActive && idle.enabled && !scheduledSession && quickOffAt == null && pendingChange == null)
        keepUntil ?: (maxOf(lastActivity, lastPromptAt ?: 0L) + idle.minutes * 60_000L) else null
    val leaveAt = if (setup.automation.afterLeave.enabled && leaveCycle?.promptAt == null && pendingChange == null)
        LeavePolicy.alarmAt(leaveCycle?.deadline, leaveProtectedUntil) else null
    return SetupTimerDeadlines(idleAt, leaveAt, quickOffAt)
}

/** A guided quick timer starts when requested, even if the user has yet to confirm in the provider. */
internal fun RuntimeState.widgetDeadlines(setup: Setup, ownsConnection: Boolean): SetupTimerDeadlines {
    val alarms = timerDeadlines(setup, ownsConnection)
    if (ownsConnection) return alarms
    val guided = pendingChange?.takeIf { it.on && it.guidedTimer && it.setupId == setup.id && it.vpn.sameTunnelAs(setup.vpn) }
    return SetupTimerDeadlines(quick = alarms.quick.takeIf { guided != null })
}
