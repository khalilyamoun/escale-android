package com.kyamoun.badboud.domain

import java.time.DayOfWeek
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
data class Config(
    val schemaVersion: Int = 1,
    val vpn: VpnConfig = VpnConfig(),
    val groups: List<Group> = emptyList(),
    val services: List<Service> = emptyList(),
    val checks: List<HealthCheck> = emptyList(),
    val appearance: Appearance = Appearance(),
    val automation: Automation = Automation(),
    val security: AppLock = AppLock(),
)

@Serializable
data class VpnConfig(
    val required: Boolean = false,
    val provider: VpnProviderId = VpnProviderId.None,
    val tunnelName: String? = null,
    val customPackage: String? = null,
)

@Serializable
enum class VpnProviderId { None, Tailscale, WireGuard, OpenVpnAndroid, OpenVpnConnect, Other }

@Serializable
data class Group(val id: String, val name: String)

@Serializable
data class Service(
    val id: String,
    val name: String,
    val url: String,
    val groupId: String? = null,
    val iconUrl: String? = null,
    val appPackage: String? = null,
    val checkId: String? = null,
    val needsVpn: Boolean = true,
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
data class Appearance(
    val theme: ThemeId = ThemeId.Graphite,
    val layout: Layout = Layout.Grid,
    val columns: Int = 3,
    val showGroups: Boolean = true,
    val iconStyle: IconStyle = IconStyle.Favicon,
    val accent: Accent = Accent.Cobalt,
)

@Serializable enum class ThemeId { Graphite, Paper, Ink, Slate, Sand, System }
@Serializable enum class Layout { Grid, List, Compact }
@Serializable enum class IconStyle { Favicon, Monogram }
@Serializable enum class Accent { Cobalt, Indigo, Amber, Rose, Graphite }

@Serializable
data class Automation(
    val schedules: List<VpnSchedule> = emptyList(),
    val idleOff: IdleOff = IdleOff(),
    val suggestVpn: Boolean = true,
)

@Serializable
data class IdleOff(
    val enabled: Boolean = false,
    val minutes: Int = 30,
    val mode: IdleMode = IdleMode.Safe,
    val countDeviceTraffic: Boolean = false,
)

@Serializable enum class IdleMode { Hard, Safe }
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

data class HealthResult(
    val checkId: String,
    val up: Boolean?,
    val latencyMs: Long?,
    val checkedAt: Long,
    val lastChangedAt: Long,
    val statusCode: Int? = null,
    val error: String? = null,
)
