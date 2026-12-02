package com.kyamoun.escale.domain

import java.net.URI
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Dashboards Escale can read services from, and how each one is reached. */
enum class DashboardSource(val byAddress: Boolean, val byFile: Boolean) {
    Flame(byAddress = true, byFile = false),
    Homepage(byAddress = true, byFile = true),
    Dashy(byAddress = true, byFile = true),
    Homer(byAddress = true, byFile = true),
    Heimdall(byAddress = true, byFile = false),
    Glance(byAddress = false, byFile = true),
    Homarr(byAddress = false, byFile = true),
    Bookmarks(byAddress = false, byFile = true),
}

/** One link found in a dashboard, before it becomes a service. */
data class ImportEntry(val name: String?, val url: String, val group: String? = null)

object DashboardImport {
    private val json = Json { ignoreUnknownKeys = true }

    /** Paths fetched on the address the user entered, in order; the first that parses wins. */
    fun paths(source: DashboardSource): List<String> = when (source) {
        DashboardSource.Homepage -> listOf("/api/services")
        DashboardSource.Dashy -> listOf("/conf.yml")
        DashboardSource.Homer -> listOf("/assets/config.yml")
        DashboardSource.Heimdall -> listOf("/")
        else -> emptyList()
    }

    fun parse(source: DashboardSource, text: String): List<ImportEntry> = when (source) {
        DashboardSource.Flame -> error("Flame is read through its API")
        DashboardSource.Homepage -> if (text.trimStart().startsWith("[") && looksLikeJson(text)) homepageJson(text) else homepageYaml(text)
        DashboardSource.Dashy -> dashy(text)
        DashboardSource.Homer -> homer(text)
        DashboardSource.Heimdall -> heimdall(text)
        DashboardSource.Glance -> glance(text)
        DashboardSource.Homarr -> homarr(text)
        DashboardSource.Bookmarks -> bookmarks(text)
    }

    /** Builds the preview the import screen shows: stable IDs, groups by name, duplicates and bad URLs dropped. */
    fun preview(entries: List<ImportEntry>, source: DashboardSource, origin: String): FlamePreview {
        val groups = LinkedHashMap<String, Group>()
        val services = ArrayList<Service>()
        val seen = HashSet<String>()
        val prefix = source.name.lowercase()
        for (entry in entries) {
            val url = runCatching { WebUrl.normalize(entry.url.trim()) }.getOrNull() ?: continue
            val key = WebUrl.dedupeKey(url)
            if (!seen.add(key)) continue
            val group = entry.group?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                groups.getOrPut(name.lowercase()) { Group(stableId("$prefix-group", "$origin|${name.lowercase()}"), name) }
            }
            val name = entry.name?.trim()?.takeIf { it.isNotEmpty() } ?: runCatching { URI(url).host }.getOrNull() ?: url
            services += Service(id = stableId("$prefix-service", key), name = name.take(80), url = url, groupId = group?.id)
        }
        return FlamePreview(groups.values.filter { g -> services.any { it.groupId == g.id } }, services)
    }

    // Homepage services.yaml or bookmarks.yaml: a list of single-key group maps holding single-key entries.
    private fun homepageYaml(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        fun walk(list: Any?, group: String?) {
            for (item in list as? List<*> ?: return) {
                val (name, body) = (item as? Map<*, *>)?.entries?.singleOrNull() ?: continue
                val label = name?.toString()
                when (body) {
                    is Map<*, *> -> body.text("href")?.let { out += ImportEntry(label, it, group) }
                    is List<*> -> {
                        val bookmark = body.singleOrNull() as? Map<*, *>
                        val href = bookmark?.text("href")
                        if (href != null && body.size == 1) out += ImportEntry(label, href, group) else walk(body, label)
                    }
                }
            }
        }
        walk(MiniYaml.parse(text), null)
        return out
    }

    // Homepage /api/services: [{name, services: [{name, href}], groups: [same shape]}].
    private fun homepageJson(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        fun walk(groups: JsonElement?) {
            for (group in groups as? JsonArray ?: return) {
                val g = group as? JsonObject ?: continue
                val name = g.str("name")
                (g["services"] as? JsonArray)?.forEach { s ->
                    (s as? JsonObject)?.let { o -> o.str("href")?.let { out += ImportEntry(o.str("name"), it, name) } }
                }
                (g["bookmarks"] as? JsonArray)?.forEach { s ->
                    (s as? JsonObject)?.let { o -> o.str("href")?.let { out += ImportEntry(o.str("name"), it, name) } }
                }
                walk(g["groups"])
            }
        }
        walk(json.parseToJsonElement(text))
        return out
    }

    // Dashy conf.yml: sections[].items[] with title and url, items may hold subItems.
    private fun dashy(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        val root = MiniYaml.parse(text) as? Map<*, *> ?: return out
        for (section in root["sections"] as? List<*> ?: emptyList<Any>()) {
            val s = section as? Map<*, *> ?: continue
            val group = s.text("name")
            for (item in s["items"] as? List<*> ?: emptyList<Any>()) {
                val i = item as? Map<*, *> ?: continue
                i.text("url")?.let { out += ImportEntry(i.text("title"), it, group) }
                for (sub in i["subItems"] as? List<*> ?: emptyList<Any>()) {
                    val si = sub as? Map<*, *> ?: continue
                    si.text("url")?.let { out += ImportEntry(si.text("title"), it, group) }
                }
            }
        }
        return out
    }

    // Homer assets/config.yml: services[] groups with items[] (name, url), plus the navbar links[].
    private fun homer(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        val root = MiniYaml.parse(text) as? Map<*, *> ?: return out
        for (group in root["services"] as? List<*> ?: emptyList<Any>()) {
            val g = group as? Map<*, *> ?: continue
            val name = g.text("name")
            for (item in g["items"] as? List<*> ?: emptyList<Any>()) {
                val i = item as? Map<*, *> ?: continue
                i.text("url")?.let { out += ImportEntry(i.text("name"), it, name) }
            }
        }
        return out
    }

    // Glance glance.yml: pages[].columns[].widgets[], bookmarks groups[].links[] and monitor sites[].
    private fun glance(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        val root = MiniYaml.parse(text) as? Map<*, *> ?: return out
        fun widgets(list: Any?) {
            for (widget in list as? List<*> ?: return) {
                val w = widget as? Map<*, *> ?: continue
                when (w.text("type")) {
                    "bookmarks" -> for (group in w["groups"] as? List<*> ?: emptyList<Any>()) {
                        val g = group as? Map<*, *> ?: continue
                        for (link in g["links"] as? List<*> ?: emptyList<Any>()) {
                            val l = link as? Map<*, *> ?: continue
                            l.text("url")?.let { out += ImportEntry(l.text("title"), it, g.text("title")) }
                        }
                    }
                    "monitor" -> for (site in w["sites"] as? List<*> ?: emptyList<Any>()) {
                        val s = site as? Map<*, *> ?: continue
                        s.text("url")?.let { out += ImportEntry(s.text("title"), it, w.text("title")) }
                    }
                    "group", "split-column" -> widgets(w["widgets"])
                }
            }
        }
        for (page in root["pages"] as? List<*> ?: emptyList<Any>()) {
            for (column in (page as? Map<*, *>)?.get("columns") as? List<*> ?: emptyList<Any>()) {
                widgets((column as? Map<*, *>)?.get("widgets"))
            }
        }
        return out
    }

    // Homarr 0.x board JSON: apps[] (name, url or behaviour.externalUrl) placed in categories by area.properties.id.
    private fun homarr(text: String): List<ImportEntry> {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
        val categories = (root["categories"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .mapNotNull { c -> c.str("id")?.let { id -> id to c.str("name") } }.toMap()
        return (root["apps"] as? JsonArray).orEmpty().mapNotNull { element ->
            val app = element as? JsonObject ?: return@mapNotNull null
            val behaviour = app["behaviour"] as? JsonObject
            val url = behaviour?.str("externalUrl")?.takeIf { it.isNotBlank() } ?: app.str("url") ?: return@mapNotNull null
            val area = app["area"] as? JsonObject
            val group = if (area?.str("type") == "category")
                (area["properties"] as? JsonObject)?.str("id")?.let(categories::get) else null
            ImportEntry(app.str("name"), url, group)
        }
    }

    private val heimdallItem = Regex("""<section[^>]*class="[^"]*item-container[^"]*"[^>]*>(.*?)</section>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val heimdallLink = Regex("""<a[^>]*class="[^"]*\blink\b[^"]*"[^>]*href="([^"]+)"|<a[^>]*href="([^"]+)"[^>]*class="[^"]*\blink\b""",
        RegexOption.IGNORE_CASE)
    private val heimdallTitle = Regex("""<div[^>]*class="[^"]*\btitle\b[^"]*"[^>]*>(.*?)</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    // Heimdall has no export: its home page lists each item in a section.item-container with a.link and div.title.
    private fun heimdall(html: String): List<ImportEntry> = heimdallItem.findAll(html).mapNotNull { match ->
        val body = match.groupValues[1]
        val link = heimdallLink.find(body) ?: return@mapNotNull null
        val href = decode(link.groupValues[1].ifEmpty { link.groupValues[2] })
        val title = heimdallTitle.find(body)?.groupValues?.get(1)?.let(::plainText)
        ImportEntry(title, href)
    }.toList()

    private val bookmarkToken = Regex("""<DL\b|</DL>|<H3[^>]*>(.*?)</H3>|<A\s[^>]*?HREF="([^"]*)"[^>]*>(.*?)</A>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    // Netscape bookmark file (browsers, Linkding): an H3 names the folder whose DL follows; A HREF is a link.
    private fun bookmarks(html: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        val folders = ArrayDeque<String?>()
        var named: String? = null
        for (token in bookmarkToken.findAll(html)) {
            val value = token.value
            when {
                value.startsWith("</", ignoreCase = true) -> folders.removeLastOrNull()
                value.startsWith("<DL", ignoreCase = true) -> { folders.addLast(named); named = null }
                value.startsWith("<H3", ignoreCase = true) -> named = plainText(token.groupValues[1])
                else -> {
                    val href = decode(token.groupValues[2])
                    if (href.startsWith("http://", true) || href.startsWith("https://", true))
                        out += ImportEntry(plainText(token.groupValues[3]), href, folders.lastOrNull { it != null })
                }
            }
        }
        return out
    }

    private fun looksLikeJson(text: String) = runCatching { json.parseToJsonElement(text) is JsonArray }.getOrDefault(false)
    private fun Map<*, *>.text(key: String): String? = (get(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.str(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun plainText(html: String) = decode(html.replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
    private fun decode(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&nbsp;", " ")
    private fun stableId(kind: String, value: String) = "$kind-${UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8))}"
}
