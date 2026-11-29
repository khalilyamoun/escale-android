package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.Group
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfigStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun unreadableDocumentStaysInPlaceUntilRecovered() = runTest {
        val path = directory.newFolder("config.json")
        val store = ConfigStore(path)
        assertTrue(store.recoveryRequired.value)
        assertTrue(store.config.value.security.enabled)
        val attempt = runCatching { store.replace(Config()) }
        assertTrue(attempt.exceptionOrNull() is IllegalStateException)
        assertTrue(path.isDirectory)
        assertEquals(listOf(path), directory.root.listFiles()!!.toList())

        assertTrue(path.delete())
        val original = Config(groups = listOf(Group("lab", "Lab")))
        path.writeText(ConfigCodec.encode(original))
        store.retryLoad()
        assertFalse(store.recoveryRequired.value)
        assertEquals(original, store.config.value)
    }

    @Test fun archivesInvalidContentBeforeAcceptingEdits() = runTest {
        val path = File(directory.root, "config.json")
        path.writeText("{")
        val store = ConfigStore(path)
        assertFalse(store.recoveryRequired.value)
        assertFalse(path.exists())
        val archive = directory.root.listFiles()!!.single()
        assertTrue(archive.name.startsWith("config.corrupt-"))
        assertEquals("{", archive.readText())
        store.replace(Config())
        assertEquals(Config(), ConfigCodec.decode(path.readText()))
    }
}
