package com.kyamoun.badboud.domain

import java.io.InputStream
import java.net.URI
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull

/** The exported document is also the on-disk format. Unknown fields remain forward compatible. */
object ConfigCodec {
    const val CURRENT_SCHEMA = 1
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = false
    }

    fun encode(config: Config): String = json.encodeToString(validate(config))

    fun decode(text: String): Config {
        val document = json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("Configuration must be a JSON object")
        val version = (document["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: 1
        require(version == CURRENT_SCHEMA) { "Unsupported configuration schema: $version" }
        // Schema 1 documents from early builds lack accent, needsVpn and automation fields.
        // Serializable defaults migrate these omissions without changing their stored links.
        return validate(json.decodeFromJsonElement<Config>(document))
    }

    /** SAF backups can be as large as the directory that produced them. */
    @OptIn(ExperimentalSerializationApi::class)
    fun decode(input: InputStream): Config = validate(json.decodeFromStream<Config>(input))

    fun validate(config: Config): Config {
        require(config.schemaVersion == CURRENT_SCHEMA) { "Unsupported configuration schema" }
        require(config.checks.size <= 10) { "At most 10 health checks are allowed" }
        require(config.appearance.columns in 2..5) { "Grid columns must be between 2 and 5" }
        require(config.automation.idleOff.minutes in 1..10_080) { "Idle minutes must be between 1 and 10080" }
        require(config.security.afterMinutes in setOf(0, 1, 5, 15)) { "Invalid app lock delay" }
        requireUnique(config.groups.map { it.id }, "group")
        requireUnique(config.services.map { it.id }, "service")
        requireUnique(config.checks.map { it.id }, "health check")
        requireUnique(config.automation.schedules.map { it.id }, "schedule")
        config.groups.forEach { require(it.name.isNotBlank()) { "Group name is required" } }
        config.services.forEach {
            require(it.name.isNotBlank()) { "Service name is required" }
            require(WebUrl.isValid(it.url)) { "Invalid service URL: ${it.url}" }
            require(it.iconUrl.isNullOrBlank() || WebUrl.isValid(it.iconUrl)) { "Invalid icon URL" }
            require(it.groupId == null || config.groups.any { group -> group.id == it.groupId }) { "Unknown service group" }
            require(it.checkId == null || config.checks.any { check -> check.id == it.checkId }) { "Unknown linked health check" }
        }
        config.checks.forEach {
            require(it.name.isNotBlank()) { "Health check name is required" }
            require(WebUrl.isValid(it.url)) { "Invalid health check URL: ${it.url}" }
            require(it.timeoutMs in 250..60_000) { "Health timeout must be between 250 and 60000 ms" }
            require(it.acceptStatus in setOf("2xx-3xx", "any")) { "Invalid accepted HTTP status" }
        }
        config.automation.schedules.forEach {
            require(it.time.matches(Regex("\\d{2}:\\d{2}"))) { "Schedule time must be HH:mm" }
            val parsed = runCatching {
                LocalTime.parse(it.time, DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT))
            }
            require(parsed.isSuccess) { "Invalid schedule time: ${it.time}" }
            require(it.days.isNotEmpty()) { "Choose at least one schedule day" }
        }
        return config
    }

    private fun requireUnique(ids: List<String>, label: String) {
        require(ids.all { it.isNotBlank() } && ids.distinct().size == ids.size) { "Invalid or duplicate $label IDs" }
    }
}

object WebUrl {
    fun isValid(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme?.lowercase(java.util.Locale.ROOT) in setOf("http", "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)

    fun normalize(value: String): String {
        val trimmed = value.trim()
        val url = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        require(isValid(url)) { "Enter an HTTP or HTTPS URL" }
        return url
    }

    fun dedupeKey(value: String): String = runCatching {
        val uri = URI(normalize(value)).normalize()
        val scheme = uri.scheme.lowercase(java.util.Locale.ROOT)
        val host = uri.host.lowercase(java.util.Locale.ROOT)
        val port = if ((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)) -1 else uri.port
        // Rebuilding from decoded URI components conflates encoded slashes and query delimiters.
        buildString {
            append(scheme).append("://")
            uri.rawUserInfo?.let { append(it).append('@') }
            append(host)
            if (port != -1) append(':').append(port)
            append(uri.rawPath.orEmpty().trimEnd('/'))
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.takeIf { it.startsWith('/') || it.startsWith("!/") }
                ?.let { append('#').append(it) }
        }
    }.getOrElse { value.trim().trimEnd('/') }
}
