package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class ReorderTest {
    @Test fun onlyTheActivePointersUnconsumedReleaseCommitsTheDrag() {
        assertEquals(DragStep.Move, dragStep(true, false, true, true))
        assertEquals(DragStep.Release, dragStep(true, false, true, false))
        assertEquals(DragStep.Cancel, dragStep(false, false, true, true)) // Second finger.
        assertEquals(DragStep.Cancel, dragStep(false, false, true, false)) // Another pointer released.
        assertEquals(DragStep.Cancel, dragStep(true, true, true, false)) // Consumed or cancelled up.
        assertEquals(DragStep.Cancel, dragStep(true, false, false, false))
    }

    private val groups = listOf(Group("a", "A"), Group("b", "B"), Group("c", "C"))
    private fun service(id: String, group: String?) = Service(id, id, "https://example.test/$id", groupId = group)
    private val config = Config().editSetup { setup ->
        setup.copy(
            groups = groups,
            services = listOf(service("1", "a"), service("2", "b"), service("3", "a")),
        )
    }

    @Test fun indexesClampAndStableIdsMoveOnce() {
        val end = moveItem(groups, "a", Int.MAX_VALUE, Group::id)
        assertEquals(listOf("b", "c", "a"), end.map(Group::id))
        assertEquals(groups, moveItem(end, "a", -3, Group::id))
        assertSame(groups, moveItem(groups, "missing", 0, Group::id))
    }

    @Test fun movingWithinAGroupPreservesOtherSlots() {
        val moved = moveService(config, "3", "a", -7)
        assertEquals(listOf("3", "2", "1"), moved.services.map(Service::id))
        assertSame(config.services[1], moved.services[1])
    }

    @Test fun crossGroupPositionAndEmptyTargets() {
        val moved = moveService(config, "1", "b", 0)
        assertEquals(listOf("1", "2"), moved.services.filter { it.groupId == "b" }.map(Service::id))
        assertEquals(listOf("3"), moved.services.filter { it.groupId == "a" }.map(Service::id))
        val empty = moveService(moved, "1", "c", 100)
        val ungrouped = moveService(empty, "3", null, 0)
        assertEquals("c", ungrouped.services.single { it.id == "1" }.groupId)
        assertNull(ungrouped.services.single { it.id == "3" }.groupId)
        assertEquals(config.services.map(Service::id).sorted(), ungrouped.services.map(Service::id).sorted())
        assertSame(ungrouped, moveService(ungrouped, "1", "deleted-group", 0))
    }

    @Test fun gridDropsUseStableIdsForGroupsAndChildren() {
        val moved = moveHomeSlot(config, "group:a", "service:2")
        assertEquals(listOf("b", "a", "c"), moved.groups.map(Group::id))
        assertEquals(config.services, moved.services)
        val changed = moveHomeSlot(moved, "service:1", "group:c")
        assertEquals("c", changed.services.find { it.id == "1" }?.groupId)
        val undo = ServicePosition.capture(config, "1")!!
        val edited = changed.editSetup { it.copy(services = changed.services.map { if (it.id == "3") it.copy(name = "Edited") else it }) }
        val restored = undo.restore(edited)
        assertEquals(config.services.map(Service::id), restored.services.map(Service::id))
        assertEquals("a", restored.services.first().groupId)
        assertEquals("Edited", restored.services.last().name)
        assertEquals(moved.groups, restored.groups)
    }

    @Test fun flatViewSupportsReorderingAndDestinationHeaders() {
        val flat = config.copy(appearance = Appearance(showGroups = false))
        val moved = moveHomeSlot(flat, "service:1", "service:2")
        assertEquals(listOf("2", "1", "3"), moved.services.map(Service::id))
        assertEquals("a", moved.services[1].groupId)
        assertNull(moveHomeSlot(moved, "service:1", "ungrouped").services.find { it.id == "1" }?.groupId)
        assertSame(flat, moveHomeSlot(flat, "service:missing", "group:b"))
    }
}
