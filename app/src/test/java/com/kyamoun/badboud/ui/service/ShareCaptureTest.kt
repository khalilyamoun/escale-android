package com.kyamoun.badboud.ui.service

import androidx.lifecycle.SavedStateHandle
import com.kyamoun.badboud.domain.SharedDraft
import com.kyamoun.badboud.domain.parseSharedText
import org.junit.Assert.*
import org.junit.Test

class ShareCaptureTest {
    private fun restore(saved: SavedStateHandle) =
        ShareCapture(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))

    @Test fun twoIdenticalSharesStartDifferentEditorSessionsAndKeepTheTaskOrigin() {
        val saved = SavedStateHandle()
        val capture = ShareCapture(saved)
        val draft = SharedDraft("https://photos.lan", "Photos")
        capture.receive(draft, "home", newTask = true)
        val first = requireNotNull(capture.request)
        capture.receive(draft, "home", newTask = false)
        val second = requireNotNull(capture.request)
        assertNotEquals(first.id, second.id)
        assertEquals(first.copy(id = second.id), second)
        assertTrue(second.finishTaskOnCancel)
        assertEquals(second, restore(saved).request)
    }

    @Test fun restorationPreservesOnlyTheParsedDraftAndTargetWhileTheEditorIsPending() {
        val saved = SavedStateHandle()
        val capture = ShareCapture(saved)
        val rawText = "Metrics https://stats.lan " + "extra ".repeat(20_000)
        val draft = parseSharedText(rawText)
        capture.receive(draft, "work", newTask = false)
        val restored = restore(saved)
        assertEquals(capture.request, restored.request)
        assertEquals(SharedDraft("https://stats.lan", "Metrics"), restored.request?.draft)
        assertEquals("work", restored.request?.targetId)
        assertFalse(requireNotNull(restored.request).finishTaskOnCancel)
        assertEquals(1, saved.keys().size)
        val stored = requireNotNull(saved.get<String>(saved.keys().single()))
        assertTrue(stored.length < 1000)
        assertFalse(stored.contains("extra"))
    }

    @Test fun dismissedShareIsNotRestoredOrInheritedByTheNextShare() {
        val saved = SavedStateHandle()
        val capture = ShareCapture(saved)
        val draft = SharedDraft("an invalid URL")
        capture.receive(draft, "old", newTask = true)
        capture.dismiss()
        val restored = restore(saved)
        assertNull(restored.request)
        assertNull(restored.destination)
        restored.receive(draft, null, newTask = false)
        val later = requireNotNull(restored.request)
        assertNull(later.targetId)
        assertFalse(later.finishTaskOnCancel)
        assertEquals(draft, later.draft)
    }
}
