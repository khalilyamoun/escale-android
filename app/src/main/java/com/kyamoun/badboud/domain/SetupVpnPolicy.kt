package com.kyamoun.badboud.domain

/** Android exposes one VPN. A setup owns it only for the lifetime of that network handle. */
internal object SetupVpnPolicy {
    fun owner(recorded: String?, sameNetwork: Boolean, matches: List<String>): String? {
        if (sameNetwork && recorded in matches) return recorded
        return matches.singleOrNull()
    }

    fun mayCommand(
        setupId: String, on: Boolean, foreground: Boolean, connected: Boolean,
        owner: String?, pendingOwner: String?,
    ): Boolean {
        if (pendingOwner != null && pendingOwner != setupId) return false
        if (connected) return owner == setupId || (on && foreground && owner == null)
        return on || pendingOwner == setupId
    }
}

internal data class SetupVpnAlarm(val setupId: String, val at: Long, val schedule: VpnSchedule?)

/** Per setup, a coalesced calendar delivery contains its newest occurrence. On an exact tie
 * a quick expiry beats that setup's schedule. Other setups still get their own occurrence.
 */
internal fun orderedVpnAlarms(schedules: List<SetupVpnAlarm>, expiry: SetupVpnAlarm?): List<SetupVpnAlarm> {
    val events = schedules.toMutableList()
    if (expiry != null) {
        val sameSetup = events.find { it.setupId == expiry.setupId }
        if (sameSetup == null || expiry.at >= sameSetup.at) {
            events.remove(sameSetup)
            events += expiry
        }
    }
    return events.sortedBy { it.at }
}
