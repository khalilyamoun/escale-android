package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.Group
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.addSetup
import com.kyamoun.badboud.domain.renameSetup
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfigStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun newInstallKeepsItsIdAcrossColdStartsAndRejectsStaleDashboardEdits() = runTest {
        val path = File(directory.root, "config.json")
        val store = ConfigStore(path)
        val homeId = store.config.value.activeSetupId
        assertEquals(homeId, ConfigStore(path).config.value.activeSetupId)
        store.update { it.addSetup("Work", VpnConfig()) }
        val workId = store.config.value.activeSetupId
        assertNotEquals(workId, homeId)
        store.updateActive(homeId) { it.renameSetup(it.activeSetupId, "Renamed") }
        store.reorderActive(homeId) { it.copy(setups = it.setups.reversed()) }
        val reopened = ConfigStore(path).config.value
        assertEquals(workId, reopened.activeSetupId)
        assertEquals(listOf("Home", "Work"), reopened.setups.map { it.name })
    }

    @Test fun upgradesLegacyStorageOnceAndPreservesTheCurrentDocumentOnLaterReads() {
        for (version in 1..3) {
            val path = File(directory.newFolder("v$version"), "config.json")
            val fields = """"groups":[{"id":"g","name":"Media"}],"automation":{"idleOff":{"enabled":true}}"""
            path.writeText(if (version < 3) """{"schemaVersion":$version,$fields}""" else
                """{"schemaVersion":3,"setups":[{"id":"home","name":"Home",$fields}],"activeSetupId":"home"}""")
            val migrated = ConfigStore(path).config.value
            val stored = path.readText()
            assertTrue(migrated.automation.askBeforeTurningOff)
            assertFalse(ConfigCodec.decodeWithMigration(stored).migrated)
            assertEquals(migrated, ConfigCodec.decode(stored))
            assertEquals(listOf(Group("g", "Media")), migrated.groups)
            val sameVersion = stored + "\n  "
            path.writeText(sameVersion)
            assertEquals(migrated, ConfigStore(path).config.value)
            assertEquals(sameVersion, path.readText())
        }
    }

    @Test fun migrationWriteFailureKeepsOriginalAvailableForRetry() = runTest {
        val path = File(directory.root, "config.json")
        val legacy = """{"schemaVersion":2,"security":{"enabled":true},"groups":[{"id":"g","name":"Media"}]}"""
        path.writeText(legacy)
        val blockedTemp = directory.newFolder("config.json.tmp")
        val sentinel = File(blockedTemp, "occupied").apply { writeText("occupied") }
        val store = ConfigStore(path)
        assertTrue(store.recoveryRequired.value)
        assertTrue(store.config.value.security.enabled)
        assertEquals(legacy, path.readText())
        assertTrue(directory.root.listFiles()!!.none { it.name.startsWith("config.corrupt-") })
        assertTrue(sentinel.delete() && blockedTemp.delete())
        store.retryLoad()
        assertFalse(store.recoveryRequired.value)
        assertEquals(ConfigCodec.decode(legacy), store.config.value)
        assertFalse(ConfigCodec.decodeWithMigration(path.readText()).migrated)
    }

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
        val original = Config().editSetup { it.copy(groups = listOf(Group("lab", "Lab"))) }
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
