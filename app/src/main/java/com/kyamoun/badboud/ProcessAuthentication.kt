package com.kyamoun.badboud

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kyamoun.badboud.domain.AppLock
import com.kyamoun.badboud.domain.requiresUnlock

/** Both tasks share a lock event. Ownership is a retained ViewModel, never an Activity. Main thread only. */
internal object ProcessAuthentication {
    enum class Phase { Locked, Prompted, Cancelled, Authenticated }

    var phase by mutableStateOf(Phase.Locked)
        private set
    val authenticated get() = phase == Phase.Authenticated
    var errorMessage by mutableStateOf<Int?>(null)
        private set
    private var owner by mutableStateOf<LockSession?>(null)
    val promptInFlight get() = owner != null
    private var started = 0
    private var awayAt: Long? = null
    private var awayDuringPrompt = false

    fun needsUnlock(lock: AppLock): Boolean =
        requiresUnlock(lock, authenticated, awayAt, SystemClock.elapsedRealtime())

    fun onStart(lock: AppLock?, interactive: Boolean) {
        started++
        foreground(lock, interactive)
    }

    fun foreground(lock: AppLock?, interactive: Boolean) {
        if (started == 0 || !interactive || lock == null) return
        val expired = requiresUnlock(lock, authenticated = true, backgroundAt = awayAt, now = SystemClock.elapsedRealtime())
        if (expired && (!awayDuringPrompt || authenticated)) newLockEvent()
        awayAt = null
    }

    fun onStop(lock: AppLock?, changingConfigurations: Boolean) {
        started--
        if (started == 0 && !changingConfigurations) away(lock)
    }

    fun away(lock: AppLock?) {
        if (awayAt != null) return
        awayAt = SystemClock.elapsedRealtime()
        // The system credential activity can stop our Activity. Returning from it is still
        // the same prompt, even with "Lock immediately" and a cancelled credential result.
        awayDuringPrompt = promptInFlight
        if (lock?.enabled == true && lock.afterMinutes == 0 && authenticated) newLockEvent()
    }

    private fun newLockEvent() {
        phase = Phase.Locked
        errorMessage = null
    }

    fun begin(session: LockSession, purpose: LockSession.Purpose): Boolean {
        if (owner != null) return false
        owner = session
        if (purpose == LockSession.Purpose.Unlock) {
            phase = Phase.Prompted
            errorMessage = null
        }
        return true
    }

    fun finish(session: LockSession, success: Boolean = false, cancelled: Boolean = false, error: Int? = null) {
        if (owner !== session) return
        owner = null
        if (success) {
            phase = Phase.Authenticated
            errorMessage = null
            if (started > 0) awayAt = null
        } else if (session.prompt == LockSession.Purpose.Unlock) {
            phase = if (cancelled) Phase.Cancelled else Phase.Prompted
            errorMessage = error
        }
    }
}
