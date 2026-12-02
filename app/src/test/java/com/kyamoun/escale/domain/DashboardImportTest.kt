package com.kyamoun.escale.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardImportTest {
    private fun names(source: DashboardSource, text: String) =
        DashboardImport.parse(source, text).map { Triple(it.name, it.url, it.group) }

    @Test fun homepageServicesYamlWithNestedGroups() {
        val yaml = """
            - Media:
                - Films:
                    icon: films.png
                    href: https://films.home.example/
                    description: Movies
                - Downloads:
                    - Torrents:
                        href: http://torrents.home.example:8081
        """.trimIndent()
        assertEquals(listOf(
            Triple("Films", "https://films.home.example/", "Media"),
            Triple("Torrents", "http://torrents.home.example:8081", "Downloads"),
        ), names(DashboardSource.Homepage, yaml))
    }

    @Test fun homepageBookmarksYaml() {
        val yaml = """
            - Developer:
                - Forge:
                    - abbr: FG
                      href: https://git.home.example/
        """.trimIndent()
        assertEquals(listOf(Triple("Forge", "https://git.home.example/", "Developer")), names(DashboardSource.Homepage, yaml))
    }

    @Test fun homepageApiJson() {
        val body = """[{"name":"Media","services":[{"name":"Films","href":"https://films.home.example"}],
            "groups":[{"name":"Admin","services":[{"name":"Router","href":"http://192.168.1.1"}],"groups":[]}]}]"""
        assertEquals(listOf(
            Triple("Films", "https://films.home.example", "Media"),
            Triple("Router", "http://192.168.1.1", "Admin"),
        ), names(DashboardSource.Homepage, body))
    }

    @Test fun dashySectionsItemsAndSubItems() {
        val yaml = """
            pageInfo:
              title: Lab
            sections:
              - name: Media
                items:
                  - title: Films
                    url: https://films.home.example
                    subItems:
                      - {title: Films admin, url: https://films.home.example/admin}
                  - title: No link
        """.trimIndent()
        assertEquals(listOf(
            Triple("Films", "https://films.home.example", "Media"),
            Triple("Films admin", "https://films.home.example/admin", "Media"),
        ), names(DashboardSource.Dashy, yaml))
    }

    @Test fun homerServicesItems() {
        val yaml = """
            title: "Lab"
            services:
              - name: "Apps"
                icon: "fas fa-code"
                items:
                  - name: "Photos"
                    subtitle: "Library"
                    url: "https://photos.home.example"
              - items:
                  - name: "Wiki"
                    url: "https://wiki.home.example"
        """.trimIndent()
        assertEquals(listOf(
            Triple("Photos", "https://photos.home.example", "Apps"),
            Triple("Wiki", "https://wiki.home.example", null),
        ), names(DashboardSource.Homer, yaml))
    }

    @Test fun glanceBookmarksAndMonitorWidgets() {
        val yaml = """
            pages:
              - name: Home
                columns:
                  - size: full
                    widgets:
                      - type: bookmarks
                        groups:
                          - title: Work
                            links:
                              - title: Docs
                                url: https://docs.home.example
                      - type: monitor
                        title: Services
                        sites:
                          - {title: Status, url: "https://status.home.example", icon: "si:x"}
                      - type: calendar
        """.trimIndent()
        assertEquals(listOf(
            Triple("Docs", "https://docs.home.example", "Work"),
            Triple("Status", "https://status.home.example", "Services"),
        ), names(DashboardSource.Glance, yaml))
    }

    @Test fun homarrLegacyBoard() {
        val body = """{"categories":[{"id":"c1","name":"Media","position":0}],
            "apps":[{"id":"a","name":"Films","url":"http://films:8096","behaviour":{"externalUrl":"https://films.home.example"},
              "area":{"type":"category","properties":{"id":"c1"}}},
              {"id":"b","name":"Router","url":"http://192.168.1.1","behaviour":{"externalUrl":""},"area":{"type":"wrapper","properties":{"id":"w"}}}]}"""
        assertEquals(listOf(
            Triple("Films", "https://films.home.example", "Media"),
            Triple("Router", "http://192.168.1.1", null),
        ), names(DashboardSource.Homarr, body))
    }

    @Test fun heimdallHomePage() {
        val html = """<div id="sortable">
            <section class="item-container" data-id="3"><div class="item" style="x">
              <img class="app-icon" src="i.png"><div class="details"><div class="title white">Photos</div></div>
              <a class="link white" href="https://photos.home.example/"><i class="fas fa-arrow-alt-to-right"></i></a>
            </div></section>
            <section class="item-container" data-id="4"><div class="item"><div class="title black">A &amp; B</div>
              <a href="http://ab.home.example" class="link black" target="_blank"></a></div></section></div>"""
        assertEquals(listOf(
            Triple("Photos", "https://photos.home.example/", null),
            Triple("A & B", "http://ab.home.example", null),
        ), names(DashboardSource.Heimdall, html))
    }

    @Test fun netscapeBookmarksKeepTheNearestFolder() {
        val html = """<!DOCTYPE NETSCAPE-Bookmark-file-1>
            <TITLE>Bookmarks</TITLE><H1>Bookmarks</H1>
            <DL><p>
              <DT><A HREF="https://top.home.example" ADD_DATE="1">Top</A>
              <DT><H3 ADD_DATE="1">Lab</H3>
              <DL><p>
                <DT><A HREF="https://photos.home.example" TAGS="x">Photos</A>
                <DT><H3>Admin</H3>
                <DL><p><DT><A HREF="http://192.168.1.1">Router</A></DL><p>
                <DT><A HREF="https://wiki.home.example">Wiki</A>
              </DL><p>
              <DT><A HREF="javascript:alert(1)">Script</A>
            </DL><p>"""
        assertEquals(listOf(
            Triple("Top", "https://top.home.example", null),
            Triple("Photos", "https://photos.home.example", "Lab"),
            Triple("Router", "http://192.168.1.1", "Admin"),
            Triple("Wiki", "https://wiki.home.example", "Lab"),
        ), names(DashboardSource.Bookmarks, html))
    }

    @Test fun previewDropsDuplicatesAndBadUrlsAndGroupsByName() {
        val preview = DashboardImport.preview(listOf(
            ImportEntry("Photos", "https://photos.home.example", "Media"),
            ImportEntry("Photos again", "https://photos.home.example/", "media"),
            ImportEntry("Broken", "not a url", "Media"),
            ImportEntry(null, "https://wiki.home.example", null),
        ), DashboardSource.Dashy, "https://dash.home.example")
        assertEquals(listOf("Photos", "wiki.home.example"), preview.services.map { it.name })
        assertEquals(listOf("Media"), preview.groups.map { it.name })
        assertEquals(preview.groups[0].id, preview.services[0].groupId)
        assertTrue(preview.services.all { it.id.startsWith("dashy-service-") })
    }

    @Test fun eachSourceSaysHowItIsReached() {
        assertEquals(listOf("/conf.yml"), DashboardImport.paths(DashboardSource.Dashy))
        assertEquals(listOf("/assets/config.yml"), DashboardImport.paths(DashboardSource.Homer))
        assertTrue(DashboardSource.Bookmarks.byFile && !DashboardSource.Bookmarks.byAddress)
        assertTrue(DashboardSource.Glance.byFile && !DashboardSource.Glance.byAddress)
    }
}
