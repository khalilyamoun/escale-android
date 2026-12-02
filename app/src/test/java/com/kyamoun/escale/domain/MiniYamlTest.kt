package com.kyamoun.escale.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiniYamlTest {
    @Test fun readsNestedMapsAndSequences() {
        val doc = MiniYaml.parse("""
            # comment
            title: Home   # trailing comment
            sections:
              - name: Media
                items:
                  - title: Films
                    url: https://films.home.example/#/home
              - name: "Quoted: name"
                items: []
        """.trimIndent()) as Map<*, *>
        assertEquals("Home", doc["title"])
        val sections = doc["sections"] as List<*>
        val first = sections[0] as Map<*, *>
        val item = (first["items"] as List<*>)[0] as Map<*, *>
        assertEquals("https://films.home.example/#/home", item["url"])
        assertEquals("Quoted: name", (sections[1] as Map<*, *>)["name"])
        assertEquals(emptyList<Any>(), (sections[1] as Map<*, *>)["items"])
    }

    @Test fun readsSequencesAtTheKeysIndentAndSingleKeyItems() {
        val doc = MiniYaml.parse("""
            services:
            - Media:
                - Films:
                    href: http://films.home.example:8096
                    description: 'It''s here'
        """.trimIndent()) as Map<*, *>
        val group = (doc["services"] as List<*>)[0] as Map<*, *>
        val films = ((group["Media"] as List<*>)[0] as Map<*, *>)["Films"] as Map<*, *>
        assertEquals("http://films.home.example:8096", films["href"])
        assertEquals("It's here", films["description"])
    }

    @Test fun readsFlowCollectionsBlockScalarsAndNulls() {
        val doc = MiniYaml.parse("""
            links:
              - {title: Docs, url: "https://docs.home.example"}
            tags: [a, "b c"]
            note: |
              line one
              line two
            empty: ~
            after: yes
        """.trimIndent()) as Map<*, *>
        assertEquals(mapOf("title" to "Docs", "url" to "https://docs.home.example"), (doc["links"] as List<*>)[0])
        assertEquals(listOf("a", "b c"), doc["tags"])
        assertEquals("line one\nline two", doc["note"])
        assertNull(doc["empty"])
        assertEquals("yes", doc["after"])
    }

    @Test fun unescapesDoubleQuotes() {
        val doc = MiniYaml.parse("""name: "Say \"hi\"\tnow"""") as Map<*, *>
        assertEquals("Say \"hi\"\tnow", doc["name"])
    }
}
