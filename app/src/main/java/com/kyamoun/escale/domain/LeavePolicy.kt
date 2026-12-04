package com.kyamoun.escale.domain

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

/** An app opened from Escale is part of the visit until Escale is visible again or the screen turns off. */
@Serializable
data class AppVisit(
    val setupId: String, val name: String, val vpnHandle: Long,
    val packageName: String? = null, val startedAt: Long = 0L,
    /** With Usage access, when to look again for the moment the user left the app. */
    val checkAt: Long? = null,
)

/** A foreground change reported by Android's usage events, reduced to what the visit needs. */
data class ForegroundEvent(val packageName: String, val time: Long, val type: Type, val activity: String? = null) {
    enum class Type { Resumed, Paused, Stopped }
}

object AppVisitPolicy {
    /** Only a VPN service on the owning setup's live tunnel needs protecting from the leave timer. */
    /** Look again this often while the app holds the VPN; only while Usage access is granted. */
    const val CHECK_INTERVAL_MS = 20_000L
    /** Another app must stay in front this long, so a glance at Recents or a permission dialog is not a departure. */
    const val SETTLE_MS = 10_000L

    fun start(setup: Setup, ownerSetupId: String?, service: Service, vpnHandle: Long?, now: Long = 0L,
              tracksLeaving: Boolean = false): AppVisit? =
        if (service.kind == ServiceKind.App && service.needsVpn && vpnHandle != null && ownerSetupId == setup.id &&
            setup.automation.afterLeave.enabled && setup.vpn.required && setup.vpn.provider != VpnProviderId.None)
            AppVisit(setup.id, service.name, vpnHandle, service.appPackage, now,
                checkAt = (now + CHECK_INTERVAL_MS).takeIf { tracksLeaving && service.appPackage != null })
        else null

    /**
     * When the user left the visited app: the first moment another app (not Escale) came to the front, or the
     * app's front screen stopped, after the app itself had come to the front, with no return since. Null while it
     * is still in front, or if Android never showed it in front at all. An app moving between its own screens
     * stops the previous one after the next is in front, as when Windows App opens a remote session, so only
     * the screen last in front counts.
     */
    fun leftAt(events: List<ForegroundEvent>, visit: AppVisit, ownPackage: String): Long? {
        val target = visit.packageName ?: return null
        var shown = false
        var front: String? = null
        var left: Long? = null
        for (event in events.sortedBy { it.time }) {
            if (event.time < visit.startedAt - 5_000L) continue
            when {
                event.packageName == target && event.type == ForegroundEvent.Type.Resumed -> {
                    shown = true; front = event.activity; left = null
                }
                !shown -> Unit
                event.packageName == target && event.type == ForegroundEvent.Type.Stopped ->
                    if (event.activity == front) left = left ?: event.time
                event.packageName != target && event.packageName != ownPackage &&
                    event.type == ForegroundEvent.Type.Resumed -> left = left ?: event.time
            }
        }
        return left
    }

    /** A departure counts once it has lasted [SETTLE_MS]. */
    fun settled(leftAt: Long?, now: Long): Boolean = leftAt != null && now - leftAt >= SETTLE_MS

    fun holds(visit: AppVisit?, setupId: String, vpnHandle: Long?): Boolean =
        visit != null && visit.setupId == setupId && vpnHandle != null && visit.vpnHandle == vpnHandle
}
