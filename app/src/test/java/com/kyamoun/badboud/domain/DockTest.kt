package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class DockTest {
    private val personal = PinnedApp("lab.example", "lab.example.Main", 0)
    private val work = personal.copy(profileSerial = 10)
    private val service = Service("1", "Console", "https://lab.example")
    private fun app(pin: PinnedApp) = usageKey(ItemKind.App, pin.id)
    private val link = usageKey(ItemKind.Service, service.id)

    @Test fun oldAppOnlyOrderCanBeInterleavedWithServicesAndRoundTrip() {
        val old = ConfigCodec.decode("""{"schemaVersion":2,"pinnedApps":[
            {"packageName":"lab.example","className":"lab.example.Main","profileSerial":0}]}""")
        assertEquals(listOf(app(personal)), old.dockKeys())
        val mixed = old.editSetup { it.copy(services = listOf(service)) }.setServicePinned(service.id, true).setAppPinned(work, true)
        assertEquals(listOf(app(personal), link, app(work)), mixed.dockKeys())
        assertEquals(mixed, ConfigCodec.decode(ConfigCodec.encode(mixed)))
        assertEquals(mixed, mixed.setAppPinned(work, true).setServicePinned(service.id, true))
        val remaining = mixed.setAppPinned(personal, false).setServicePinned(service.id, false)
        assertEquals(listOf(app(work)), remaining.dockKeys())
        assertEquals(listOf(work), remaining.pinnedApps)
    }

    @Test fun mergedDockFollowsDeduplicatedUrlsAndRenamedIds() {
        val local = Config().editSetup { it.copy(services = listOf(service.copy(id = "existing"), service.copy(url = "https://other"))) }
            .setAppPinned(personal, true)
        val twin = service.copy(id = "twin")
        val added = service.copy(url = "https://another")
        val incoming = Config().editSetup { it.copy(services = listOf(twin, added)) }.setServicePinned("twin", true)
            .setAppPinned(work, true).setServicePinned("1", true)
        val merged = mergeBackup(local, incoming)
        assertEquals(listOf(app(personal), "Service:existing", app(work), "Service:1-2"), merged.dockKeys())
        assertEquals(merged, mergeBackup(merged, incoming))
        assertEquals(merged, ConfigCodec.decode(ConfigCodec.encode(merged)))
    }

    @Test fun undoRestoresTheLinkAndDockPositionAcrossOtherEdits() {
        val linked = service.copy(groupId = "storage", checkId = "ping")
        val config = Config().editSetup { setup ->
            setup.copy(
                groups = listOf(Group("storage", "Storage")),
                services = listOf(linked),
                checks = listOf(HealthCheck("ping", "Test", service.url)),
                blockedServices = setOf(service.id),
            )
        }.setAppPinned(personal, true)
            .setServicePinned(service.id, true).setAppPinned(work, true)
        val undo = DeletedService.capture(config, service.id)!!
        val deleted = config.removeService(service.id)
        assertEquals(listOf(app(personal), app(work)), deleted.dockKeys())
        assertFalse(link in deleted.blockedSuggestions)
        val restored = undo.restore(deleted.editSetup { setup ->
            setup.copy(
                groups = emptyList(),
                checks = emptyList(),
            )
        })
        assertNull(restored.services.single().groupId)
        assertNull(restored.services.single().checkId)
        assertEquals(config.dockKeys(), restored.dockKeys())
        assertTrue(link in restored.blockedSuggestions)
        assertSame(restored, undo.restore(restored))
        assertEquals(restored, ConfigCodec.decode(ConfigCodec.encode(restored)))
    }

    @Test fun dropResolvesNeighbourIdsEvenIfTheBackingListChanged() {
        val shown = listOf("A", "C", "D", "B")
        val current = listOf("A", "B", "X", "D", "Y")
        val to = dropIndex("B", shown, current)!!
        assertEquals(listOf("A", "X", "D", "B", "Y"), moveItem(current, "B", to) { it })
        assertNull(dropIndex("absent", shown, current))
        assertNull(dropIndex("C", shown, current))
    }
}
