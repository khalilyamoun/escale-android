package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable

@Serializable
data class AppLock(
    val enabled: Boolean = false,
    val afterMinutes: Int = 0,
    val hideWidgetServiceNames: Boolean = false,
)

/** Times are elapsed-realtime milliseconds, independent of clock and time-zone changes. */
fun requiresUnlock(lock: AppLock, authenticated: Boolean, backgroundAt: Long?, now: Long): Boolean {
    if (!lock.enabled) return false
    if (!authenticated) return true
    if (backgroundAt == null) return false
    return now < backgroundAt || now - backgroundAt >= lock.afterMinutes * 60_000L
}

/** The platform prompt belongs to the resumed, focused window requesting protected content. */
fun shouldAutoPromptNow(
    locked: Boolean,
    resumed: Boolean,
    hasFocus: Boolean,
    promptInFlight: Boolean,
    userCancelledThisLockEvent: Boolean,
    launcherMode: Boolean,
    protectedAreaRequested: Boolean,
): Boolean = locked && resumed && hasFocus && !promptInFlight && !userCancelledThisLockEvent &&
    (!launcherMode || protectedAreaRequested)
