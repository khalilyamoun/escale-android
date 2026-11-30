package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class WidgetBindingTest {
    private val photos = Service("1", "Photos", groupId = "media")
    private val library = Service("2", "Library")
    private val setup = Setup("host", "Home", services = listOf(library, photos), groups = listOf(Group("media", "Media")))
    private val list = WidgetBinding(WidgetKind.Services, setup.id)
    private val single = WidgetBinding(WidgetKind.Service, setup.id, serviceId = photos.id)

    @Test fun selectionSurvivesRenamesAndUsesTheDirectoryOrder() {
        assertEquals(setup.services, list.servicesIn(setup))
        assertEquals(setup.services, list.copy(serviceIds = listOf("1", "2")).servicesIn(setup))
        assertEquals(listOf(photos), list.copy(groupId = "media").servicesIn(setup))
        val renamed = setup.copy(name = "Studio", services = listOf(photos.copy(name = "Albums")))
        assertEquals(renamed.services, single.servicesIn(renamed))
        assertEquals(single, ConfigCodec.json.decodeFromString(WidgetBinding.serializer(),
            ConfigCodec.json.encodeToString(WidgetBinding.serializer(), single)))
    }

    @Test fun staleIdsNeverSelectServicesInAnotherSetupOrWidenASelection() {
        assertNull(single.servicesIn(setup.copy(id = "other")))
        assertNull(single.servicesIn(setup.copy(services = listOf(library))))
        assertNull(list.copy(serviceIds = listOf("1", "missing")).servicesIn(setup))
        val group = list.copy(groupId = "media")
        assertNull(group.servicesIn(setup.copy(groups = emptyList())))
        assertEquals(emptyList<Service>(), group.servicesIn(setup.copy(services = emptyList())))
        assertNull(list.copy(serviceId = "2").servicesIn(setup))
        assertNull(group.copy(serviceIds = listOf("2")).servicesIn(setup))
    }

    @Test fun unrelatedWidgetKindsNeverReturnServiceRows() {
        for (kind in listOf(WidgetKind.Status, WidgetKind.Timers, WidgetKind.Vpn)) {
            assertEquals(emptyList<Service>(), WidgetBinding(kind, setup.id).servicesIn(setup))
            assertNull(WidgetBinding(kind, setup.id, serviceIds = listOf("1")).servicesIn(setup))
        }
    }

    @Test fun oldLockSettingsDefaultToVisibleNamesAndNewChoiceRoundTrips() {
        val original = ConfigCodec.json.decodeFromString(AppLock.serializer(), """{"enabled":true,"afterMinutes":5}""")
        assertFalse(original.hideWidgetServiceNames)
        val withPrivacy = original.copy(hideWidgetServiceNames = true)
        val config = Config(security = withPrivacy)
        assertEquals(withPrivacy, ConfigCodec.decode(ConfigCodec.encode(config)).security)
    }
}
