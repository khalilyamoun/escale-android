package com.kyamoun.badboud.domain

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** The exported document is also the on-disk format. Unknown fields remain forward compatible. */
object ConfigCodec {
    const val CURRENT_SCHEMA = 2
    const val MAX_IMPORT_BYTES = 1024 * 1024
    class BackupTooLarge : IllegalArgumentException("Backup exceeds the 1 MiB import limit")
    private val knownKeys = setOf("schemaVersion","vpn","groups","services","checks","appearance","automation",
        "security","launcher","pinnedApps","privacy","connectionQuality","dockOrder")
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = false
    }

    fun encode(config: Config): String = json.encodeToString(validate(config))

    fun decode(text: String): Config = decodeDocument(json.parseToJsonElement(text))

    fun decode(input: InputStream): Config {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val remaining = MAX_IMPORT_BYTES - bytes.size()
            val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (count < 0) return decode(bytes.toString("UTF-8"))
            if (count > remaining) throw BackupTooLarge()
            bytes.write(buffer, 0, count)
        }
    }

    private fun decodeDocument(element: JsonElement): Config {
        val document = element as? JsonObject ?: throw IllegalArgumentException("Configuration must be an object")
        // Pre-versioned files contain at least one original config field. A generic JSON response
        // should never open a destructive "replace all" preview as an empty config.
        require(document.isEmpty() || document.keys.any { it in knownKeys }) { "Unrecognized configuration" }
        val version = document["schemaVersion"]?.let {
            (it as? JsonPrimitive)?.takeUnless { value -> value.isString }?.intOrNull
                ?: throw IllegalArgumentException("Invalid schema version")
        } ?: 1
        val current = when (version) {
            CURRENT_SCHEMA -> document
            1 -> migrateAppearance(document)
            else -> throw IllegalArgumentException("Unsupported configuration schema: $version")
        }
        return validate(linksWithAppsBecomeApps(json.decodeFromJsonElement<Config>(leaveMinutesToSeconds(current))))
    }

    /** Preview builds stored the leave timer as {"minutes": 0|1|5|10}, where 0 meant off. */
    private fun leaveMinutesToSeconds(document: JsonObject): JsonObject {
        val automation = document["automation"] as? JsonObject ?: return document
        val leave = automation["afterLeave"] as? JsonObject ?: return document
        if ("minutes" !in leave || "seconds" in leave) return document
        val minutes = (leave["minutes"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            ?: throw IllegalArgumentException("Invalid leave timer delay")
        val migrated = leave - "minutes" + if (minutes == 0) emptyMap() else mapOf("seconds" to JsonPrimitive(minutes * 60L))
        return JsonObject(document + ("automation" to JsonObject(automation + ("afterLeave" to JsonObject(migrated)))))
    }

    /** Older links could name an Android app to open instead of the URL; that is an App service now. */
    private fun linksWithAppsBecomeApps(config: Config): Config = config.copy(services = config.services.map {
        if (it.kind == ServiceKind.Link && !it.appPackage.isNullOrBlank()) it.copy(kind = ServiceKind.App) else it
    })

    @Serializable
    private data class LegacyAppearance(
        val theme: String = "Graphite", val layout: Layout = Layout.Grid, val columns: Int = 3,
        val showGroups: Boolean = true, val iconStyle: IconStyle = IconStyle.Favicon,
    )

    private fun migrateAppearance(document: JsonObject): JsonObject {
        val old = document["appearance"]?.let { json.decodeFromJsonElement<LegacyAppearance>(it) } ?: LegacyAppearance()
        val id = old.theme.lowercase(java.util.Locale.ROOT)
        require(id in setOf("graphite", "paper", "ink", "slate", "sand", "system")) { "Unknown legacy theme" }
        val base = BuiltInThemes.byId.getValue(if (id == "system") "paper" else id)
        val appearance = Appearance(
            selectedThemeId = id, showGroups = old.showGroups,
            layoutOverride = old.layout.takeIf { it != base.layout },
            columnsOverride = old.columns.takeIf { it != base.columns },
            iconStyleOverride = old.iconStyle.takeIf { it != base.iconStyle },
        )
        return JsonObject(document + mapOf(
            "schemaVersion" to JsonPrimitive(CURRENT_SCHEMA), "appearance" to json.encodeToJsonElement(appearance),
        ))
    }

    fun validate(config: Config): Config {
        require(config.schemaVersion == CURRENT_SCHEMA) { "Unsupported configuration schema" }
        require(config.checks.size <= 10) { "At most 10 health checks are allowed" }
        config.appearance.validate()
        validateAdditionalSettings(config)
        require(config.automation.idleOff.minutes in 1..10_080) { "Idle minutes must be between 1 and 10080" }
        require(config.automation.afterLeave.seconds in LeaveOff.choices) { "Invalid leave timer delay" }
        require(config.security.afterMinutes in setOf(0, 1, 5, 15)) { "Invalid app lock delay" }
        requireUnique(config.groups.map { it.id }, "group")
        requireUnique(config.services.map { it.id }, "service")
        requireUnique(config.checks.map { it.id }, "health check")
        requireUnique(config.automation.schedules.map { it.id }, "schedule")
        config.groups.forEach { require(it.name.isNotBlank()) { "Group name is required" } }
        config.services.forEach {
            require(it.name.isNotBlank()) { "Service name is required" }
            require(isValidServiceUrl(it.kind, it.url)) { "Invalid service URL: ${it.url}" }
            if (it.kind == ServiceKind.App) {
                require(isValidAppPackage(it.appPackage)) { "Invalid app package" }
            }
            val serial = it.appUserSerial
            require(serial == null || (it.kind == ServiceKind.App && serial >= 0)) {
                "Invalid app profile serial"
            }
            require(it.probeCertificate?.matches(it.url) != false) { "Invalid probe certificate pin" }
            val icon = it.iconUrl
            require(icon.isNullOrBlank() || WebUrl.isValid(icon)) { "Invalid icon URL" }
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

    fun dedupeKey(value: String, includeAllFragments: Boolean = true): String = runCatching {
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
            uri.rawFragment?.takeIf { includeAllFragments || it.startsWith('/') || it.startsWith("!/") }
                ?.let { append('#').append(it) }
        }
    }.getOrElse { value.trim().trimEnd('/') }
}
