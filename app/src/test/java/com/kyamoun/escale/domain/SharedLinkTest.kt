package com.kyamoun.escale.domain

import org.junit.Assert.*
import org.junit.Test

class SharedLinkTest {
    @Test fun preservesAUrlSharedOnItsOwn() {
        assertEquals("https://[2001:db8::20]", sharedLink("https://[2001:db8::20]"))
        assertEquals("https://wiki.lan/page(a).", sharedLink("https://wiki.lan/page(a)."))
        assertEquals("http://192.168.1.20:3000", parseSharedText(" http://192.168.1.20:3000 ").url)
    }

    @Test fun recognizesAPasteFromProseAndUsesTheFirstWebAddress() {
        assertEquals("https://wiki.lan/page(a)", sharedLink("Read (https://wiki.lan/page(a))."))
        assertEquals(SharedDraft("https://x.lan:8090/path"),
            parseSharedText("Look at this https://x.lan:8090/path and https://second.test"))
        assertEquals("https://wiki.lan/page", sharedLink("Report at <HTTPS://broken:abc> (https://wiki.lan/page)."))
        assertEquals("https://site.lan/path", sharedLink("See “https://site.lan/path”."))
        assertEquals("https://site.lan/path", sharedLink("Title:https://site.lan/path"))
        assertEquals("https://site.lan/path", sharedLink("For details,https://site.lan/path"))
    }

    @Test fun normalizesLanNamesPortsAndIpsUsingTheExistingHttpsDefault() {
        for (host in listOf("photos:8090", "192.168.1.20:3000", "photos.lan", "example.ts.net",
                "192.168.1.20", "localhost", "localhost:8443/status", "lab:65535", "[2001:db8::21]:8443/path?q=1")) {
            assertEquals(SharedDraft("https://$host"), parseSharedText(host))
        }
        assertNull(sharedLink("photos.lan:66000"))
        assertNull(sharedLink("localhost:0"))
        assertNull(sharedLink("localhost:"))
        assertNull(sharedLink("somebody@example.org"))
    }

    @Test fun opensInvalidOrEmptySharesForCorrection() {
        assertEquals(SharedDraft("Some words\non two lines"), parseSharedText(" Some words\non two lines "))
        assertEquals(SharedDraft(""), parseSharedText(null))
        assertEquals(SharedDraft("unaddressed", "My service"), parseSharedText("unaddressed", "My service"))
    }

    @Test fun rejectsUnsupportedProtocolsIncludingNestedWebUrls() {
        for (unsafe in listOf("javascript:alert('https://photos.lan')", "javascript: alert('https://x.lan')",
                "file:///tmp/notes", "file://localhost/download?url=https://a.lan", "intent://host#Intent;end",
                "intent:#Intent;S.browser_fallback_url=https://a.lan;end", "ftp://example.org",
                "tel:12345", "content://provider/https://x", "data:text/html,<img src='https://evil.lan'>",
                "mailto:name@photos.lan", "See javascript:open('https://x.lan')",
                "javascript:alert(\n'https://x.lan')", "file: 'https://x.lan'", "unknown:https://x.lan")) {
            assertEquals(unsafe, parseSharedText(unsafe).url)
            assertFalse(WebUrl.isValid(parseSharedText(unsafe).url))
        }
    }

    @Test fun skipsNonWebTokensAndKeepsTheFirstSeparateWebLink() {
        for (body in listOf("file:///notes.txt\nhttps://photos.lan", "intent://private\r\nhttps://photos.lan",
                "mailto:me@example.org https://photos.lan", "other://private https://photos.lan",
                "file:///notes?next=https://nested.lan https://photos.lan then https://last.lan")) {
            assertEquals(SharedDraft("https://photos.lan"), parseSharedText(body))
        }
        assertEquals(SharedDraft("https://photos.lan", "Photos"),
            parseSharedText("javascript:alert('https://nested.lan')\nPhotos https://photos.lan"))
    }

    @Test fun choosesSubjectThenTitleThenAConcisePrefix() {
        assertEquals("Overnight backups", parseSharedText("Catalog https://nas.lan", "Overnight backups", "Ignored").title)
        assertEquals("Photos and video", parseSharedText("Catalog https://nas.lan", " ", "Photos\nand video").title)
        assertEquals("Service catalog", parseSharedText("Service catalog — https://nas.lan").title)
        assertEquals("Monitoring", parseSharedText("A page I use.\nMonitoring\nhttps://stats.lan").title)
        assertEquals("Grafana: Monitoring", parseSharedText("https://stats.lan", "Grafana: Monitoring").title)
        assertNull(parseSharedText("https://stats.lan", "https://stats.lan").title)
        assertNull(parseSharedText("Could you check this? https://stats.lan").title)
    }

    @Test fun acceptsUrlFromTitleOrSubjectWhenTextIsMissing() {
        assertEquals(SharedDraft("https://files.lan", "File browser"),
            parseSharedText(null, "files.lan", "File browser"))
        assertEquals(SharedDraft("https://stats.lan", "Monitoring"),
            parseSharedText(null, null, "Monitoring\nhttps://stats.lan"))
    }

    @Test fun leavesAnOversizedAddressForCorrectionAndKeepsEarlierCompleteLinks() {
        val longUrl = "https://host.lan/" + "a".repeat(100_000)
        val clipped = parseSharedText(longUrl)
        assertTrue(clipped.url.length < 8300)
        assertFalse(WebUrl.isValid(clipped.url))
        assertEquals(SharedDraft("https://host.lan"), parseSharedText("https://host.lan " + "x".repeat(100_000)))
    }

    @Test fun neverBisectsUnicodeWhenBoundingTheSharedTextOrTitle() {
        val supplementary = String(Character.toChars(0x1F4C1))
        val body = "x".repeat(8191) + supplementary + "x"
        val title = "n".repeat(159) + supplementary
        val draft = parseSharedText(body, title)
        assertFalse(draft.url.any(Char::isSurrogate))
        assertEquals("n".repeat(159), draft.title)
    }

    @Test fun duplicateDetectionUsesTheSelectedDirectoryAndTheSameKeysAsBackupMerge() {
        val directory = listOf(Service("app", "Status app", "https://stats.lan/#daily", kind = ServiceKind.App),
            Service("stats", "Statistics", "https://STATS.lan:443/#daily"))
        assertEquals("stats", duplicateSharedService(directory, "https://stats.lan#daily")?.id)
        assertNull(duplicateSharedService(directory, "https://stats.lan/#weekly"))
        assertNull(duplicateSharedService(directory.take(1), "https://stats.lan#daily"))
        assertNull(duplicateSharedService(emptyList(), "https://stats.lan#daily"))
        assertNull(duplicateSharedService(directory, "file://stats.lan/#daily"))
    }
}
