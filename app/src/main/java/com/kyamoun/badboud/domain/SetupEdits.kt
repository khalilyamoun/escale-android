package com.kyamoun.badboud.domain

import java.util.UUID

fun Config.isSetupNameAvailable(name: String, exceptId: String? = null): Boolean =
    name.isNotBlank() && setups.none { it.id != exceptId && it.name.trim().equals(name.trim(), ignoreCase = true) }

fun Config.nextSetupName(base: String): String {
    val name = base.trim().ifBlank { DEFAULT_SETUP_NAME }
    if (isSetupNameAvailable(name)) return name
    return generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { isSetupNameAvailable(it) }
}

fun Config.renameSetup(id: String, name: String): Config {
    require(isSetupNameAvailable(name, id)) { "Choose a unique setup name" }
    return editSetup(id) { it.copy(name = name.trim()) }
}

fun Config.deleteSetup(id: String): Config {
    require(setups.size > 1) { "Keep at least one setup" }
    val remaining = setups.filterNot { it.id == id }
    return copy(setups = remaining, activeSetupId = if (id == activeSetupId) remaining.first().id else activeSetupId)
}

fun Config.addSetup(name: String, vpn: VpnConfig, source: Setup? = null): Config {
    require(setups.size < MAX_SETUPS) { "At most ten setups are allowed" }
    require(isSetupNameAvailable(name)) { "Choose a unique setup name" }
    val newId = UUID.randomUUID().toString()
    val newSetup = source?.copyForSetup(newId, name.trim(), vpn, pinnedApps)
        ?: Setup(newId, name.trim(), vpn)
    return copy(setups = setups + newSetup, activeSetupId = newId)
}

fun Config.duplicateSetup(id: String, name: String): Config {
    val source = setups.first { it.id == id }
    return addSetup(name, source.vpn, source)
}

fun Config.addAsNewSetup(
    incoming: Config,
    name: String = nextSetupName(incoming.setups.single().name),
    vpn: VpnConfig = incoming.setups.single().vpn,
): Config = addSetup(name, vpn, incoming.setups.single())

private fun Setup.copyForSetup(id: String, name: String, vpn: VpnConfig, pinnedApps: List<PinnedApp>): Setup {
    fun newIds(items: List<String>) = items.associateWith { UUID.randomUUID().toString() }
    val groupIds = newIds(groups.map(Group::id))
    val checkIds = newIds(checks.map(HealthCheck::id))
    val serviceIds = newIds(services.map(Service::id))
    val appKeys = pinnedApps.mapTo(mutableSetOf()) { usageKey(ItemKind.App, it.id) }
    return copy(id = id, name = name, vpn = vpn,
        groups = groups.map { it.copy(id = groupIds.getValue(it.id)) },
        checks = checks.map { it.copy(id = checkIds.getValue(it.id)) },
        services = services.map {
            it.copy(id = serviceIds.getValue(it.id), groupId = groupIds[it.groupId], checkId = checkIds[it.checkId])
        },
        automation = automation.copy(schedules = automation.schedules.map { it.copy(id = UUID.randomUUID().toString()) }),
        dockOrder = dockOrder.mapNotNull { key ->
            if (key.startsWith("Service:")) serviceIds[key.substringAfter(':')]?.let { usageKey(ItemKind.Service, it) }
            else key.takeIf { it in appKeys }
        },
        blockedServices = blockedServices.mapNotNullTo(mutableSetOf()) { serviceIds[it] },
    )
}

val Config.blockedSuggestions: Set<String> get() =
    privacy.blocked + activeSetup.blockedServices.map { usageKey(ItemKind.Service, it) }

fun Config.setSuggestionBlocked(key: String, blocked: Boolean): Config {
    fun updated(keys: Set<String>, value: String): Set<String> = if (blocked) keys + value else keys - value
    return if (key.startsWith("Service:")) editSetup {
        it.copy(blockedServices = updated(it.blockedServices, key.substringAfter(':')))
    } else copy(privacy = privacy.copy(blocked = updated(privacy.blocked, key)))
}
