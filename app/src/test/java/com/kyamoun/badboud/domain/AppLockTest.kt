package com.kyamoun.badboud.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test fun disabledAndColdStart() {
        assertFalse(requiresUnlock(AppLock(), false, null, 0))
        assertTrue(requiresUnlock(AppLock(enabled = true, afterMinutes = 15), false, null, 0))
    }

    @Test fun immediateRequiresAnActualBackgroundTransition() {
        val lock = AppLock(enabled = true)
        assertFalse(requiresUnlock(lock, true, null, 10))
        assertTrue(requiresUnlock(lock, true, 10, 10))
    }

    @Test fun locksAtEachDeadlineAndFailsClosedIfClockResets() {
        for (minutes in listOf(1, 5, 15)) {
            val lock = AppLock(true, minutes)
            val deadline = 17L + minutes * 60_000
            assertFalse(requiresUnlock(lock, true, 17, deadline - 1))
            assertTrue(requiresUnlock(lock, true, 17, deadline))
            assertTrue(requiresUnlock(lock, true, 17, 0))
        }
    }

    @Test fun promptWaitsForAResumedFocusedLockedActivity() {
        assertTrue(shouldAutoPromptNow(true,true,true,false,false,false,false))
        assertFalse(shouldAutoPromptNow(false,true,true,false,false,false,false))
        assertFalse(shouldAutoPromptNow(true,false,true,false,false,false,false))
        assertFalse(shouldAutoPromptNow(true,true,false,false,false,false,false))
    }

    @Test fun cancelledAndOutstandingPromptsCannotStartAnAutomaticRetry() {
        assertFalse(shouldAutoPromptNow(true,true,true,true,false,false,true))
        assertFalse(shouldAutoPromptNow(true,true,true,false,true,false,true))
    }

    @Test fun launcherPromptsOnlyForAProtectedDestination() {
        assertFalse(shouldAutoPromptNow(true,true,true,false,false,true,false))
        assertTrue(shouldAutoPromptNow(true,true,true,false,false,true,true))
        assertFalse(shouldAutoPromptNow(false,true,true,false,false,true,true))
        assertFalse(shouldAutoPromptNow(true,true,true,false,true,true,true))
    }
}
