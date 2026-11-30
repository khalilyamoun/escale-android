package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeaveVisibilityTest {
    private val visibility = LeaveVisibility()

    @Test fun configurationRecreationKeepsTheSameVisit() {
        val start = visibility.activityStarted(0)
        assertNull(visibility.activityStopped(changingConfigurations = true, now = 100))
        assertNull(visibility.activityStarted(101))
        assertEquals(start, visibility.current)
        assertEquals(LeaveVisibility.Change(false, 200, 2), visibility.activityStopped(false, 200))
    }

    @Test fun lastActivityLeavingArmsAndAnyStartingActivityCancelsEvenOnTheLockScreen() {
        assertNull(visibility.current) // A receiver can start the process without a visit.
        visibility.activityStarted(0)
        assertNull(visibility.activityStarted(10))
        assertNull(visibility.activityStopped(false, 20))
        assertEquals(LeaveVisibility.Change(false, 30, 2), visibility.activityStopped(false, 30))
        assertEquals(LeaveVisibility.Change(true, 40, 3), visibility.activityStarted(40))
    }

    @Test fun screenOffOrExternalLaunchWithoutTabCallbacksStartsAFreshCycleEachTime() {
        visibility.activityStarted(0)
        val firstStop = visibility.activityStopped(false, 10)
        visibility.activityStarted(10)
        val secondStop = visibility.activityStopped(false, 10)
        // Even two visits within one clock tick must invalidate each other's queued alarm work.
        assertEquals(LeaveVisibility.Change(false, 10, 2), firstStop)
        assertEquals(LeaveVisibility.Change(false, 10, 4), secondStop)
    }

    @Test fun shownTabBridgesAStopAndArmsWhenHidden() {
        visibility.activityStarted(0)
        assertNull(visibility.tabVisibility(1, true, 10))
        assertNull(visibility.activityStopped(false, 20))
        assertEquals(LeaveVisibility.Change(false, 30, 2), visibility.tabVisibility(1, false, 30))
        assertNull(visibility.tabVisibility(1, false, 35))
        assertEquals(LeaveVisibility.Change(true, 40, 3), visibility.tabVisibility(1, true, 40))
    }

    @Test fun delayedShowCancelsAndHideAfterReturningDoesNotArm() {
        visibility.activityStarted(0)
        assertEquals(false, visibility.activityStopped(false, 10)?.visible)
        assertEquals(true, visibility.tabVisibility(1, true, 20)?.visible)
        assertNull(visibility.activityStarted(30))
        assertNull(visibility.tabVisibility(1, false, 40))
        assertEquals(false, visibility.activityStopped(false, 50)?.visible)
    }

    @Test fun hidingOneOfTwoTabsOrLosingTheBrowserUsesTheRemainingVisibility() {
        visibility.activityStarted(0)
        visibility.tabVisibility(1, true, 10)
        visibility.tabVisibility(2, true, 11)
        visibility.activityStopped(false, 20)
        assertNull(visibility.tabVisibility(1, false, 30))
        assertEquals(LeaveVisibility.Change(false, 40, 2), visibility.browserDisconnected(40))
        assertNull(visibility.tabVisibility(2, false, 50))
    }
}
