package com.kyamoun.escale.launcher

import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.domain.ServiceKind
import com.kyamoun.escale.domain.Setup
import org.junit.Assert.*
import org.junit.Test

class ServiceShortcutTargetTest {
    private val immich = Service("immich", "Immich", kind = ServiceKind.App, appPackage = "app.alextran.immich")
    private val web = Service("web", "Jellyfin web", url = "https://jellyfin.home.arpa")
    private val config = Config(setups = listOf(Setup("home", "Home", services = listOf(immich, web)),
        Setup("work", "Work")), activeSetupId = "work")

    @Test fun findsItsServiceInItsOwnSetupEvenWhenAnotherIsActive() {
        assertEquals(immich, ServiceShortcutTarget("home", "immich").serviceIn(config))
    }

    @Test fun removedServicesAndOtherSetupsFindNothing() {
        assertNull(ServiceShortcutTarget("home", "gone").serviceIn(config))
        assertNull(ServiceShortcutTarget("work", "immich").serviceIn(config))
        assertNull(ServiceShortcutTarget("deleted", "immich").serviceIn(config))
    }

    @Test fun onlyAppServicesCanBeShortcuts() {
        assertNull(ServiceShortcutTarget("home", "web").serviceIn(config))
    }

    @Test fun incompleteExtrasAreRejected() {
        assertNull(ServiceShortcutTarget.from(null, "immich"))
        assertNull(ServiceShortcutTarget.from("home", " "))
        assertEquals("service:home/immich", ServiceShortcutTarget.from("home", "immich")?.id)
    }
}
