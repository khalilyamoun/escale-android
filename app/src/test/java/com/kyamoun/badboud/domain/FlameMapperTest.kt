package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlameMapperTest {
    @Test fun importsDistinctBookmarksWithNamedFragments() {
        val apps = """[{"url":"https://lab/ui#status"},{"url":"https://lab/ui#backups"}]"""
        val preview = FlameMapper.map(apps, "[]")
        val local = Config().editSetup { it.copy(services = listOf(Service("local", "Status", "https://lab/ui#status"))) }
        val merged = FlameMapper.merge(local, preview, preview.services.map { it.id }.toSet())
        assertEquals(listOf("https://lab/ui#status", "https://lab/ui#backups"), merged.services.map { it.url })
    }

    private val apps = """{"success":true,"data":[{"id":1,"name":"Media","url":"https://media.example.test/","icon":"mdi-video"},{"id":2,"name":"Invalid","url":"javascript:alert(1)"}]}"""
    private val categories = """{"success":true,"data":[{"id":4,"name":"Monitoring","bookmarks":[{"id":1,"name":"Beszel","url":"beszel.example.test"},{"id":2,"name":"Media again","url":"https://media.example.test"}]}]}"""

    @Test fun mapsApplicationsCategoriesAndBookmarksAndDedupesUrls() {
        val preview = FlameMapper.map(apps, categories)
        assertEquals(listOf("Media", "Beszel"), preview.services.map { it.name })
        assertEquals("Monitoring", preview.groups.single().name)
        assertNull(preview.services[0].groupId)
        assertEquals(preview.groups.single().id, preview.services[1].groupId)
        assertEquals("https://beszel.example.test", preview.services[1].url)
        assertTrue(preview.services.all { it.iconUrl == null })
    }

    @Test fun idsStayStableAcrossRepeatedImports() {
        assertEquals(FlameMapper.map(apps, categories), FlameMapper.map(apps, categories))
    }

    @Test fun mergesOnlyCheckedRowsAndDedupesAgainstExistingUrls() {
        val preview = FlameMapper.map(apps, categories)
        val config = Config().editSetup { it.copy(services = listOf(Service("existing", "Media", "https://media.example.test"))) }
        val merged = FlameMapper.merge(config, preview, preview.services.map { it.id }.toSet())
        assertEquals(2, merged.services.size)
        assertEquals(1, merged.groups.size)
        assertEquals(config, FlameMapper.merge(config, preview, emptySet()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFlameFailureEnvelopes() {
        FlameMapper.map("""{"success":false,"data":[]}""", """{"success":true,"data":[]}""")
    }

    @Test fun reimportAfterEditingAnImportedUrlKeepsBothValidServices() {
        val preview = FlameMapper.map(apps, categories)
        val media = preview.services.first()
        val existing = Config().editSetup { it.copy(services = listOf(media.copy(url = "https://elsewhere.test"))) }
        val merged = FlameMapper.merge(existing, preview, setOf(media.id))
        assertEquals(listOf("https://elsewhere.test", media.url), merged.services.map { it.url })
        assertEquals(merged, ConfigCodec.validate(merged))
    }

    @Test fun categoryIdsAreScopedToEachFlameInstance() {
        val one = FlameMapper.map(apps, categories, "https://one.test")
        val two = FlameMapper.map(apps, categories.replace("beszel.example.test", "grafana.example.test"), "https://two.test")
        assertTrue(one.groups.single().id != two.groups.single().id)
        val firstImport = FlameMapper.merge(Config(), one, one.services.map { it.id }.toSet())
        val both = FlameMapper.merge(firstImport, two, two.services.map { it.id }.toSet())
        assertEquals(listOf(one.groups.single(), two.groups.single()), both.groups)
    }
}
