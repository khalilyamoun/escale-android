package com.kyamoun.badboud.domain

import java.net.URI
import java.util.Locale

enum class ServiceTarget { Default, Browser, AndroidApp }

fun requiresVpnBeforeOpen(vpn: VpnConfig, serviceNeedsVpn: Boolean, explicit: Boolean): Boolean =
    vpn.required && vpn.provider != VpnProviderId.None && serviceNeedsVpn && (explicit || vpn.connectBeforeOpen)

fun searchServices(services: List<Service>, groups: List<Group>, query: String): List<Service> {
    val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter(String::isNotBlank)
    if (words.isEmpty()) return services
    val groupNames = groups.associate { it.id to it.name }
    return services.mapNotNull { service ->
        val name = service.name.lowercase(Locale.ROOT)
        // Search the hostname, not URL credentials or signed query parameters.
        val host = runCatching { URI(service.url).host.orEmpty() }.getOrDefault("")
        val searchable = listOf(name,host,groupNames[service.groupId].orEmpty()).joinToString(" ").lowercase(Locale.ROOT)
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
