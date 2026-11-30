package com.kyamoun.badboud.domain

import java.net.URI
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

data class FlamePreview(val groups: List<Group>, val services: List<Service>)

object FlameMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun map(appsJson: String, categoriesJson: String, source: String = ""): FlamePreview {
        val groups = mutableListOf<Group>()
        val services = mutableListOf<Service>()
        val seen = mutableSetOf<String>()
        val instance = source.takeIf { it.isNotEmpty() }?.let { UUID.nameUUIDFromBytes(it.toByteArray(Charsets.UTF_8)) }

        fun addService(item: JsonObject, groupId: String?) {
            val rawUrl = item.text("url") ?: return
            val url = runCatching { WebUrl.normalize(rawUrl) }.getOrNull() ?: return
            val key = WebUrl.dedupeKey(url)
            if (!seen.add(key)) return
            val name = item.text("name")?.takeIf { it.isNotBlank() } ?: URI(url).host
            services += Service(id = stableId("service", key), name = name, url = url, groupId = groupId)
        }

        payload(appsJson).forEach { element -> (element as? JsonObject)?.let { addService(it, null) } }
        payload(categoriesJson).forEachIndexed { index, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            val name = item.text("name")?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val category = item.text("id") ?: "$index:$name"
            val legacyId = stableId("group", category)
            val id = if (instance == null) legacyId else "$legacyId@$instance"
            if (groups.none { it.id == id }) groups += Group(id, name)
            val bookmarks = item["bookmarks"] as? JsonArray ?: item["apps"] as? JsonArray ?: JsonArray(emptyList())
            bookmarks.forEach { bookmark -> (bookmark as? JsonObject)?.let { addService(it, id) } }
        }
        return FlamePreview(groups, services)
    }

    fun merge(config: Config, preview: FlamePreview, selectedIds: Set<String>): Config {
        val existingUrls = config.services.mapTo(mutableSetOf()) { WebUrl.dedupeKey(it.url) }
        val existingIds = config.services.mapTo(mutableSetOf()) { it.id }
        val selected = preview.services.filter { it.id in selectedIds && existingUrls.add(WebUrl.dedupeKey(it.url)) }.map {
            // A previously imported row can retain its Flame ID after the user edits its URL.
            if (existingIds.add(it.id)) it else it.copy(id = UUID.randomUUID().toString())
        }
        val usedGroups = selected.mapNotNull { it.groupId }.toSet()
        val groups = config.groups.toMutableList()
        val groupIds = preview.groups.filter { it.id in usedGroups }.associate { candidate ->
            val legacyId = candidate.id.substringBefore('@')
            val group = groups.find { it.id == candidate.id } ?: groups.find { it.id == legacyId && it.name == candidate.name }
                ?: candidate.also(groups::add)
            candidate.id to group.id
        }
        return config.editSetup { it.copy(groups = groups, services = it.services + selected.map { service ->
            service.copy(groupId = service.groupId?.let(groupIds::get))
        }) }
    }

    private fun payload(text: String): List<JsonElement> {
        val root = json.parseToJsonElement(text)
        if (root is JsonArray) return root
        require(root is JsonObject) { "Invalid Flame response" }
        require((root["success"] as? JsonPrimitive)?.booleanOrNull != false) { "Flame returned an error" }
        return root["data"] as? JsonArray ?: throw IllegalArgumentException("Invalid Flame data")
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
    private fun stableId(kind: String, value: String): String =
        "flame-$kind-${UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8))}"
}
