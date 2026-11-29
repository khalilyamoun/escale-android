package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlameMapperTest {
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
        val config = Config(services = listOf(Service("existing", "Media", "https://media.example.test")))
        val merged = FlameMapper.merge(config, preview, preview.services.map { it.id }.toSet())
        assertEquals(2, merged.services.size)
        assertEquals(1, merged.groups.size)
        assertEquals(config, FlameMapper.merge(config, preview, emptySet()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFlameFailureEnvelopes() {
        FlameMapper.map("""{"success":false,"data":[]}""", """{"success":true,"data":[]}""")
    }
}
