package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable

@Serializable
enum class WidgetKind { Vpn, Services, Status, Service, Timers }

/** Launcher instances keep stable directory IDs so renaming an item also renames it on Home. */
@Serializable
data class WidgetBinding(
    val kind: WidgetKind,
    val setupId: String,
    val groupId: String? = null,
    val serviceIds: List<String> = emptyList(),
    val serviceId: String? = null,
) {
    /** A null result means the user must choose again. An existing empty group is still valid. */
    fun servicesIn(setup: Setup): List<Service>? {
        if (setup.id != setupId) return null
        if (kind == WidgetKind.Service) {
            if (groupId != null || serviceIds.isNotEmpty()) return null
            return setup.services.find { it.id == serviceId }?.let(::listOf)
        }
        if (serviceId != null) return null
        if (kind != WidgetKind.Services) {
            return if (groupId == null && serviceIds.isEmpty()) emptyList() else null
        }
        if (groupId != null) {
            if (serviceIds.isNotEmpty() || setup.groups.none { it.id == groupId }) return null
            return setup.services.filter { it.groupId == groupId }
        }
        if (serviceIds.isEmpty()) return setup.services
        val selected = serviceIds.toSet()
        return setup.services.filter { it.id in selected }.takeIf { it.size == serviceIds.size }
    }
}
