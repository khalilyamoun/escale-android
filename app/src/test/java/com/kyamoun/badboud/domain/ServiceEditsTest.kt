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

    @Test fun shareSavesOnlyInItsDestinationAndSelectsItOnSuccess() {
        val work = Setup("work", "Work")
        val home = Setup("home", "Home", services = listOf(original))
        val config = Config(setups = listOf(home, work))
        val draft = original.copy(id = "shared", groupId = group.id)
        val next = config.saveSharedService(work.id, null, draft, group, null)!!
        assertEquals(work.id, next.activeSetupId)
        assertEquals(listOf(draft), next.services)
        assertEquals(listOf(group), next.groups)
        assertEquals(home, next.setups.first())
        assertNull(config.saveSharedService("removed", null, draft, null, null))
    }

    @Test fun shareChecksTheCurrentUrlAndIdentityBeforeAdding() {
        val config = Config().editSetup { it.copy(services = listOf(original)) }
        val draft = original.copy(id = "capture", url = "https://NAS.LAN:443/")
        val duplicate = assertThrows(SharedServiceDuplicate::class.java) {
            config.saveSharedService(config.activeSetupId, null, draft, null, null)
        }
        assertEquals(original.id, duplicate.serviceId)
        val saved = config.saveSharedService(config.activeSetupId, null, draft, null, original.id)!!
        assertEquals(listOf(original, draft), saved.services)
        // A result may arrive after process recreation; a retry with the same draft ID is a no-op.
        assertEquals(saved, saved.saveSharedService(saved.activeSetupId, null, draft, null, null))
        val changed = config.editSetup { it.copy(services = listOf(original.copy(id = "new-owner"))) }
        assertThrows(SharedServiceDuplicate::class.java) {
            changed.saveSharedService(changed.activeSetupId, null, draft, null, original.id)
        }
    }

    @Test fun editExistingPreservesConcurrentChangesAndRejectsMissingOrCollidingRows() {
        val second = original.copy(id = "other", url = "https://other.lan")
        val current = original.copy(notes = "Another task wrote this", groupId = group.id)
        val config = Config().editSetup { it.copy(groups = listOf(group), services = listOf(current, second)) }
        val draft = original.copy(name = "Updated title")
        val saved = config.saveSharedService(config.activeSetupId, original, draft, null, null)!!
        assertEquals(listOf(current.copy(name = draft.name), second), saved.services)
        assertThrows(SharedServiceDuplicate::class.java) {
            config.saveSharedService(config.activeSetupId, original, draft.copy(url = second.url), null, null)
        }
        assertNull(config.saveSharedService(config.activeSetupId, null, draft, null, null))
        assertNull(Config().saveSharedService(config.activeSetupId, original, draft, null, null))
    }
}
