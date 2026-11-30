package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class AppInventoryTest {
    private val personal = DrawerApp(PinnedApp("org.example.photos", "Gallery", 7), "Gallery")
    private val work = DrawerApp(personal.pin.copy(profileSerial = 12), "Work gallery", otherProfile = true)
    private val personalService = personal.serviceDraft("personal")
    private val workService = work.serviceDraft("work")

    @Test fun servicesUseTheStoredProfileAndOneLauncherPerPackage() {
        val alternate = personal.copy(pin = personal.pin.copy(className = "Recorder"))
        val inventory = AppInventory(listOf(personal, alternate, work), 7, loaded = true)

        assertNull(personalService.appUserSerial)
        assertEquals(12L, workService.appUserSerial)
        assertEquals(ServiceKind.App, workService.kind)
        assertTrue(workService.needsVpn)
        assertEquals(listOf(personal, work), inventory.serviceApps)
        assertEquals(personal, inventory.appFor(personalService))
        assertEquals(personal, inventory.appFor(personalService.copy(appUserSerial = 7)))
        assertEquals(work, inventory.appFor(workService))
    }

    @Test fun samePackageInAnotherProfileCannotHidePausesOrMissingInstalls() {
        val inventory = AppInventory(listOf(personal), 7, loaded = true)
        assertEquals(AppStatus.Loading, AppInventory().status(workService))
        assertEquals(AppStatus.NotInstalled, inventory.status(workService))
        assertEquals(AppStatus.WorkPaused, inventory.copy(pausedSerials = setOf(12)).status(workService))
        assertEquals(AppStatus.Available, inventory.copy(apps = listOf(personal, work)).status(workService))
    }
}
