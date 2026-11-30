package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable

internal enum class WidgetVpnPhase { Disabled, Off, On, Connecting, TurningOff, NeedsApp, Error, InUse }

internal data class WidgetVpnChange(
    val setupId: String, val on: Boolean, val minutes: Int?, val startedAt: Long,
    val verifyAt: Long, val guided: Boolean,
)

/** An outcome is tied to the command and network it describes, including a guided turn-off. */
@Serializable
data class WidgetVpnNotice(
    val setupId: String, val vpn: VpnConfig, val on: Boolean, val minutes: Int?,
    val at: Long, val handle: Long?, val detail: String, val needsApp: Boolean, val timedOut: Boolean,
)

internal data class WidgetVpnState(
    val phase: WidgetVpnPhase,
    val ownsConnection: Boolean = false,
    val handle: Long? = null,
    val otherId: String? = null,
    val detail: String? = null,
    val guided: Boolean = false,
    val targetOn: Boolean? = null,
    val guide: WidgetVpnChange? = null,
    val resumeAt: Long? = null,
) {
    fun accepts(on: Boolean, minutes: Int?): Boolean {
        if (targetOn == null) return false
        if (guide != null) return on == guide.on && minutes == guide.minutes
        if (minutes != null) return on && (minutes == 30 || minutes == 60)
        return on == targetOn
    }

    fun continuation(on: Boolean): Long? = resumeAt.takeIf { guide != null || !on }

    fun canDispatch(on: Boolean, minutes: Int?, expectedHandle: Long?, expectedContinuation: Long?,
                    foreground: Boolean, now: Long, lastTap: Long?): Boolean =
        accepts(on, minutes) && handle == expectedHandle && continuation(on) == expectedContinuation &&
            (!guided || foreground) && !WidgetVpnPolicy.recentlyTapped(now, lastTap)
}

internal object WidgetVpnPolicy {
    /** Treat a backwards wall-clock jump as an expired hint or tap. The VPN observer supplies truth. */
    fun recentlyTapped(now: Long, lastTap: Long?): Boolean = lastTap != null && now - lastTap in 0 until 900L

    fun derive(
        setup: Setup, vpnActive: Boolean, handle: Long?, ownerId: String?, pending: WidgetVpnChange?,
        notice: WidgetVpnNotice?, providerNeedsUi: Boolean, now: Long,
    ): WidgetVpnState {
        if (!setup.vpn.required || setup.vpn.provider == VpnProviderId.None)
            return WidgetVpnState(WidgetVpnPhase.Disabled)
        val owns = vpnActive && ownerId == setup.id
        val mayConfirm = ownerId == null && pending?.setupId == setup.id && pending.guided && pending.on
        if (vpnActive && !owns && !mayConfirm) return WidgetVpnState(WidgetVpnPhase.InUse, otherId = ownerId)
        if (pending != null && pending.setupId != setup.id)
            return WidgetVpnState(WidgetVpnPhase.InUse, owns, handle, otherId = pending.setupId)
        val result = notice?.takeIf { it.setupId == setup.id && it.vpn.sameTunnelAs(setup.vpn) &&
            it.handle == handle && now - it.at in 0..300_000L }
        if (pending != null) {
            if (now >= pending.verifyAt || now < pending.startedAt)
                return WidgetVpnState(WidgetVpnPhase.Error, owns, handle)
            if (pending.guided) return WidgetVpnState(
                if (result?.timedOut == true) WidgetVpnPhase.Error else WidgetVpnPhase.NeedsApp,
                owns, handle, detail = result?.detail, guided = true, targetOn = pending.on, guide = pending, resumeAt = pending.startedAt)
            return WidgetVpnState(if (pending.on) WidgetVpnPhase.Connecting else WidgetVpnPhase.TurningOff, owns, handle)
        }
        if (result != null && (owns != result.on || result.minutes != null)) {
            val phase = if (result.needsApp && !result.timedOut) WidgetVpnPhase.NeedsApp else WidgetVpnPhase.Error
            return WidgetVpnState(phase, owns, handle, detail = result.detail,
                guided = result.needsApp || providerNeedsUi, targetOn = !owns,
                resumeAt = result.at.takeIf { result.needsApp && !result.on })
        }
        val phase = when {
            providerNeedsUi -> WidgetVpnPhase.NeedsApp
            owns -> WidgetVpnPhase.On
            else -> WidgetVpnPhase.Off
        }
        return WidgetVpnState(phase, owns, handle,
            guided = providerNeedsUi, targetOn = !owns)
    }
}
