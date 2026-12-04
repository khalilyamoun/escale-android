package com.kyamoun.escale.domain

import java.time.DayOfWeek
import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

const val MAX_SETUPS = 10
const val HOME_SETUP_ID = "home"
const val DEFAULT_SETUP_NAME = "Home"

@Serializable
data class Config(
    val schemaVersion: Int = ConfigCodec.CURRENT_SCHEMA,
    val setups: List<Setup> = listOf(Setup(HOME_SETUP_ID, DEFAULT_SETUP_NAME)),
    val activeSetupId: String = HOME_SETUP_ID,
    val appearance: Appearance = Appearance(),
    val security: AppLock = AppLock(),
    val launcher: LauncherOptions = LauncherOptions(),
    val pinnedApps: List<PinnedApp> = emptyList(),
    val privacy: UsagePreferences = UsagePreferences(),
) {
    companion object {
        fun newInstall(): Config {
            val first = Setup(UUID.randomUUID().toString(), DEFAULT_SETUP_NAME)
            return Config(setups = listOf(first), activeSetupId = first.id)
        }
    }

    val activeSetup: Setup get() = setups.first { it.id == activeSetupId }
    val vpn get() = activeSetup.vpn
    val services get() = activeSetup.services
    val groups get() = activeSetup.groups
    val checks get() = activeSetup.checks
    val automation get() = activeSetup.automation
    val connectionQuality get() = activeSetup.connectionQuality
    val dockOrder get() = activeSetup.dockOrder

    fun editSetup(id: String = activeSetupId, transform: (Setup) -> Setup): Config {
        require(setups.any { it.id == id }) { "Unknown setup" }
        return copy(setups = setups.map { if (it.id == id) transform(it) else it })
    }
}

@Serializable
data class Setup(
    val id: String,
    val name: String,
    val vpn: VpnConfig = VpnConfig(),
    val groups: List<Group> = emptyList(),
    val services: List<Service> = emptyList(),
    val checks: List<HealthCheck> = emptyList(),
    val automation: Automation = Automation(),
    val connectionQuality: QualitySettings = QualitySettings(),
    val dockOrder: List<String> = emptyList(),
    val blockedServices: Set<String> = emptySet(),
)

@Serializable
data class VpnConfig(
    val required: Boolean = false,
    val provider: VpnProviderId = VpnProviderId.None,
    val tunnelName: String? = null,
    val customPackage: String? = null,
    val connectBeforeOpen: Boolean = false,
    /** Skip the VPN when a web service answers without it, for example on the home network. */
    val openDirectly: Boolean = true,
) {
    fun withProvider(choice: VpnProviderId): VpnConfig {
        if (choice == VpnProviderId.None) return copy(required = false)
        return copy(required = true, provider = choice, tunnelName = tunnelName.takeIf { choice == provider })
    }
}

@Serializable
enum class VpnProviderId { None, Tailscale, WireGuard, OpenVpnAndroid, OpenVpnConnect, Other }

@Serializable
data class Group(val id: String, val name: String)

@Serializable
enum class ServiceKind { Link, App }

/** An omitted or null App endpoint is represented by an empty string throughout the directory. */
object ServiceUrlSerializer : JsonTransformingSerializer<String>(String.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element == JsonNull) JsonPrimitive("") else element
}

@Serializable
data class Service(
    val id: String,
    val name: String,
    @Serializable(with = ServiceUrlSerializer::class) val url: String = "",
    val groupId: String? = null,
    val iconUrl: String? = null,
    val appPackage: String? = null,
    val checkId: String? = null,
    val needsVpn: Boolean = true,
    val probeEnabled: Boolean = true,
    val probeCertificate: ProbeCertificate? = null,
    val notes: String = "",
    val kind: ServiceKind = ServiceKind.Link,
    val appUserSerial: Long? = null,
    val showAddress: Boolean = true,
)

@Serializable
data class HealthCheck(
    val id: String,
    val name: String,
    val url: String,
    val timeoutMs: Int = 4_000,
    val acceptStatus: String = "2xx-3xx",
)

@Serializable
data class Automation(
    val schedules: List<VpnSchedule> = emptyList(),
    val idleOff: IdleOff = IdleOff(),
    val suggestVpn: Boolean = true,
    val afterLeave: LeaveOff = LeaveOff(),
    val askBeforeTurningOff: Boolean = false,
    /**
     * Minutes of VPN for photo and file backups, once a day while the phone charges on Wi-Fi and sits unused.
     * Null is off. See [BackupWindow].
     */
    val backupWindow: Int? = null,
)

@Serializable
data class IdleOff(
    val enabled: Boolean = false,
    val minutes: Int = 30,
    val countDeviceTraffic: Boolean = false,
)

@Serializable
data class LeaveOff(val seconds: Int? = null) {
    /** Null is off; 0 turns the VPN off as soon as Escale leaves the foreground. */
    val enabled: Boolean get() = seconds != null

    companion object {
        val choices = listOf(null, 0, 30, 60, 300, 600)
    }
}

@Serializable enum class VpnAction { On, Off }

@Serializable
data class VpnSchedule(
    val id: String,
    val action: VpnAction = VpnAction.On,
    val time: String = "22:00",
    @Serializable(with = DaysSerializer::class)
    val days: Set<DayOfWeek> = DayOfWeek.values().toSet(),
    val enabled: Boolean = true,
)

/** Java time enums are encoded as stable ISO names, independent of device locale. */
object DaysSerializer : KSerializer<Set<DayOfWeek>> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: Set<DayOfWeek>) =
        delegate.serialize(encoder, value.sortedBy { it.value }.map { it.name })

    override fun deserialize(decoder: Decoder): Set<DayOfWeek> =
        delegate.deserialize(decoder).map { DayOfWeek.valueOf(it.uppercase(java.util.Locale.ROOT)) }.toSet()
}

@Serializable
data class HealthResult(
    val checkId: String,
    val up: Boolean?,
    val latencyMs: Long?,
    val checkedAt: Long,
    val lastChangedAt: Long,
    val statusCode: Int? = null,
    val error: String? = null,
)
