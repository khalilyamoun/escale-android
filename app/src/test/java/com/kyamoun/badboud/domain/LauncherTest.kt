package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherTest {
    private fun app(name: String, pkg: String, user: Long = 0) =
        DrawerApp(PinnedApp(pkg, "Main", user), name, user != 0L)

    @Test fun drawerRanksMatchesAndBreaksTiesAcrossProfiles() {
        val personal = app("Mail", "mail.personal")
        val work = app("Mail", "mail.work", 11)
        val all = listOf(work, app("Notes", "mail.notes"), app("Secure Mail", "messages.work"),
            app("Mailroom", "letters"), personal, app("Chat", "messenger"))
        assertEquals(listOf(personal, work), searchApps(all, " MAil ").take(2))
        assertEquals(listOf("Mail", "Mail", "Mailroom", "Secure Mail", "Notes"),
            searchApps(all, "mail").map { it.label })
        assertEquals("Chat", searchApps(all, "").first().label)
    }

    @Test fun samePackageCanBePinnedForTwoProfiles() {
        val pins = listOf(app("Mail", "mail.app").pin, app("Mail", "mail.app", 11).pin)
        assertEquals(pins, ConfigCodec.decode(ConfigCodec.encode(Config(pinnedApps = pins))).pinnedApps)
        assertEquals(2, pins.map { it.id }.distinct().size)
    }

    @Test fun homeAndBackAreDifferentInTheOrdinaryTask() {
        assertEquals(LauncherNavigation.ResetHome, launcherNavigation(true, true, true))
        assertEquals(LauncherNavigation.CloseDrawer, launcherNavigation(false, true, true))
        assertEquals(LauncherNavigation.StayHome, launcherNavigation(false, true, false))
        assertEquals(LauncherNavigation.DefaultBack, launcherNavigation(false, false, false))
    }
}
