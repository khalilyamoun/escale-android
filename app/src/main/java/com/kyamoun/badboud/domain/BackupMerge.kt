package com.kyamoun.badboud.domain

/** Local settings and order take precedence. Incoming references follow their imported records. */
fun mergeBackup(local: Config, incoming: Config): Config {
    val groups = local.groups.toMutableList()
    val groupIds = incoming.groups.associate { group ->
        val id = groups.firstOrNull { it.name.equals(group.name, true) }?.id
            ?: uniqueId(group.id, groups.map(Group::id)).also { groups.add(group.copy(id = it)) }
        group.id to id
    }
    val checks = local.checks.toMutableList()
    val checkIds = incoming.checks.associate { check ->
        val key = WebUrl.dedupeKey(check.url, includeAllFragments = false)
        val match = checks.firstOrNull { WebUrl.dedupeKey(it.url, includeAllFragments = false) == key &&
            it.acceptStatus == check.acceptStatus && it.timeoutMs == check.timeoutMs }
        val id = match?.id ?: if (checks.size < 10) uniqueId(check.id, checks.map(HealthCheck::id)).also {
            checks.add(check.copy(id = it))
        } else null
        check.id to id
    }
    val services = local.services.toMutableList()
    val block = local.privacy.blocked.toMutableSet()
    incoming.privacy.blocked.filterTo(block) { it.startsWith("App:") }
    val serviceIds = incoming.services.associate { service ->
        val match = when (service.kind) {
            ServiceKind.Link -> {
                val url = WebUrl.dedupeKey(service.url)
                services.firstOrNull { it.kind == ServiceKind.Link && WebUrl.dedupeKey(it.url) == url }
            }
            ServiceKind.App -> services.firstOrNull { it.kind == ServiceKind.App &&
                it.appPackage == service.appPackage && it.appUserSerial == service.appUserSerial }
        }
        val id = match?.id ?: uniqueId(service.id, services.map(Service::id)).also {
            services.add(service.copy(id = it, groupId = groupIds[service.groupId], checkId = checkIds[service.checkId]))
        }
        if (usageKey(ItemKind.Service,service.id) in incoming.privacy.blocked) block += usageKey(ItemKind.Service,id)
        service.id to id
    }
    val themes = local.appearance.customThemes.toMutableList()
    for (theme in incoming.appearance.customThemes) {
        if (themes.none { it.id == theme.id }) {
            val names = (BuiltInThemes.all + themes).map { it.name.lowercase() }.toSet()
            var name = theme.name
            var n = 2
            while (name.lowercase() in names) name = "${theme.name} (${n++})"
            themes += theme.copy(name = name)
        }
    }
    val schedules = local.automation.schedules.toMutableList()
    for (schedule in incoming.automation.schedules) {
        if (schedules.none { it.id == schedule.id || it.copy(id = schedule.id) == schedule }) {
            schedules += schedule
        }
    }
    val remappedDock = incoming.dockKeys().map { key ->
        if (key.startsWith("Service:")) usageKey(ItemKind.Service, serviceIds.getValue(key.substringAfter(':'))) else key
    }
    return local.copy(services = services, checks = checks, groups = groups,
        dockOrder = (local.dockKeys() + remappedDock).distinct(),
        appearance = local.appearance.copy(customThemes = themes),
        pinnedApps = (local.pinnedApps + incoming.pinnedApps).distinctBy { it.id },
        automation = local.automation.copy(schedules = schedules), privacy = local.privacy.copy(blocked = block))
}

private fun uniqueId(wanted: String, used: List<String>): String =
    if (wanted !in used) wanted else generateSequence(2) { it + 1 }.map { "$wanted-$it" }.first { it !in used }

fun validateAdditionalSettings(config: Config) {
    require(config.connectionQuality.valid()) { "Invalid quality thresholds" }
    require(config.pinnedApps.all { it.packageName.isNotBlank() && it.className.isNotBlank() && it.profileSerial >= 0 })
    require(config.pinnedApps.distinctBy { it.id }.size == config.pinnedApps.size)
    val possiblePins = config.services.mapTo(mutableSetOf()) { usageKey(ItemKind.Service, it.id) }
    config.pinnedApps.mapTo(possiblePins) { usageKey(ItemKind.App, it.id) }
    require(config.dockOrder.distinct().size == config.dockOrder.size && config.dockOrder.all { it in possiblePins }) {
        "Invalid dock entry"
    }
}
