package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class ServiceEditsTest {
    private val original = Service("nas", "NAS", "https://nas.lan")
    private val group = Group("g", "Storage")

    @Test fun savingNotesPreservesAConcurrentMoveEditAndCertificate() {
        val pin = ProbeCertificate.presented(original.url, original.url, byteArrayOf(1))
        val current = original.copy(groupId = group.id, name = "Files", probeCertificate = pin, probeEnabled = false)
        val config = Config().editSetup { setup ->
            setup.copy(
                groups = listOf(group),
                services = listOf(current),
            )
        }
        val saved = config.saveServiceDraft(original, original.copy(notes = "Rack 2"), null)
        assertEquals(listOf(current.copy(notes = "Rack 2")), saved?.services)
    }

    @Test fun anEditedUrlInvalidatesAnIncompatiblePinAndAnExplicitGroupChangeWins() {
        val pin = ProbeCertificate.presented(original.url, original.url, byteArrayOf(1))
        val config = Config().editSetup { it.copy(services = listOf(original.copy(probeCertificate = pin))) }
        val draft = original.copy(url = "https://new.lan", groupId = group.id)
        val saved = config.saveServiceDraft(original, draft, group)
        assertEquals(listOf(draft), saved?.services)
        assertEquals(listOf(group), saved?.groups)
    }

    @Test fun deletedRowIsAConflictAndNewDraftCanStillBeAdded() {
        val draft = original.copy(groupId = group.id)
        assertNull(Config().saveServiceDraft(original, draft, group))
        val created = Config().saveServiceDraft(null, draft, group)
        assertEquals(listOf(draft), created?.services)
        assertEquals(listOf(group), created?.groups)
    }
}
