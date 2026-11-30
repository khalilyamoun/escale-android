package com.kyamoun.badboud.domain

/** Recheck the idle rule before sending or retrying an unattended turn-off command. */
internal fun Automation.allowsIdleTurnOff(minutes: Int): Boolean =
    idleOff.enabled && idleOff.minutes == minutes && !askBeforeTurningOff

data class IdleInput(
    val now: Long,
    val lastActivity: Long,
    val idle: IdleOff,
    val vpnOn: Boolean,
    val scheduledSession: Boolean = false,
    val foreground: Boolean = false,
    val lastPromptAt: Long? = null,
    val trafficActive: Boolean = false,
    val keepUntil: Long? = null,
    val askBeforeTurningOff: Boolean,
)

sealed interface IdleDecision {
    data object Disarm : IdleDecision
    data class Rearm(val at: Long) : IdleDecision
    data object Prompt : IdleDecision
    data object TurnOff : IdleDecision
}

object IdlePolicy {
    fun decide(input: IdleInput): IdleDecision {
        if (!input.idle.enabled || !input.vpnOn || input.scheduledSession) return IdleDecision.Disarm
        val period = input.idle.minutes.coerceAtLeast(1).toLong() * 60_000L
        if (input.foreground || input.trafficActive) return IdleDecision.Rearm(input.now + period)
        // A wall-clock change must not cause an immediate shutdown or defer an alarm indefinitely.
        val activity = input.lastActivity.coerceAtMost(input.now)
        val prompt = input.lastPromptAt?.coerceAtMost(input.now) ?: Long.MIN_VALUE
        val deadline = input.keepUntil ?: (maxOf(activity, prompt) + period)
        if (input.now < deadline) return IdleDecision.Rearm(deadline)
        return if (input.askBeforeTurningOff) IdleDecision.Prompt else IdleDecision.TurnOff
    }

    /** Global counters cannot identify traffic from individual third-party apps. */
    fun trafficIsActive(previousBytes: Long, currentBytes: Long, elapsedMs: Long): Boolean {
        if (previousBytes < 0 || currentBytes < previousBytes || elapsedMs <= 0) return false
        return (currentBytes - previousBytes).toDouble() * 60_000.0 / elapsedMs >= 200.0 * 1024.0
    }
}
