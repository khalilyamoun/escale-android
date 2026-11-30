package com.kyamoun.badboud.domain

import java.net.URI
import java.util.Locale

enum class ServiceTarget { Default, Browser, AndroidApp }

private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")

fun isValidAppPackage(value: String?): Boolean =
    value != null && value.length <= 255 && (value == "android" || packagePattern.matches(value))

fun isValidServiceUrl(kind: ServiceKind, url: String): Boolean =
    (kind == ServiceKind.App && url.isEmpty()) || WebUrl.isValid(url)

fun requiresVpnBeforeOpen(vpn: VpnConfig, service: Service, explicit: Boolean): Boolean =
    vpn.required && vpn.provider != VpnProviderId.None && when (service.kind) {
        ServiceKind.App -> service.needsVpn || explicit
        ServiceKind.Link -> service.needsVpn && (explicit || vpn.connectBeforeOpen)
    }

fun shouldConnectBeforeOpen(
    vpn: VpnConfig, service: Service, selectedVpnConnected: Boolean, explicit: Boolean = false,
): Boolean = !selectedVpnConnected && requiresVpnBeforeOpen(vpn, service, explicit)

/** The details sheet offers a second action only when it changes how the service opens. */
enum class VpnOpenAction { Open, TurnOnAndOpen, OfferBoth }

fun vpnOpenAction(vpn: VpnConfig, service: Service, verified: Boolean, suggestRecovery: Boolean): VpnOpenAction = when {
    shouldConnectBeforeOpen(vpn, service, verified) -> VpnOpenAction.TurnOnAndOpen
    (service.kind == ServiceKind.App || suggestRecovery) && shouldConnectBeforeOpen(vpn, service, verified, explicit = true) ->
        VpnOpenAction.OfferBoth
    else -> VpnOpenAction.Open
}

fun searchServices(services: List<Service>, groups: List<Group>, query: String): List<Service> {
    val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter(String::isNotBlank)
    if (words.isEmpty()) return services
    val groupNames = groups.associate { it.id to it.name }
    return services.mapNotNull { service ->
        val name = service.name.lowercase(Locale.ROOT)
        // Search the hostname, not URL credentials or signed query parameters.
        val host = runCatching { URI(service.url).host.orEmpty() }.getOrDefault("")
        val packageName = service.appPackage.takeIf { service.kind == ServiceKind.App }.orEmpty()
        val searchable = listOf(name, host, groupNames[service.groupId].orEmpty(), packageName)
            .joinToString(" ").lowercase(Locale.ROOT)
        if (words.any { it !in searchable }) null
        else service to words.sumOf<String> { if (name.startsWith(it)) 0L else if (it in name) 1L else 2L }
    }.sortedBy { it.second }.map { it.first }
}

data class OpenCounts(val count: Int, val last: Long?)
fun openCounts(events: List<OpenEvent>, kind: ItemKind, id: String, now: Long, includeExternal: Boolean): OpenCounts {
    val matches = events.filter { it.kind == kind && it.id == id && it.time in (now - 90L*86_400_000)..now &&
        (!it.external || includeExternal) }
    return OpenCounts(matches.size,matches.maxOfOrNull { it.time })
}
