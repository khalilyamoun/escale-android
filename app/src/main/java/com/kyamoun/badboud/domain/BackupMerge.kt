package com.kyamoun.badboud.domain

internal class SetupLimitExceeded : IllegalArgumentException("Merge would exceed ten setups")

/** Local settings and order take precedence. Incoming references follow their imported records. */
fun mergeBackup(local: Config, incoming: Config): Config {
    val setups = local.setups.toMutableList()
    val incomingIds = incoming.setups.mapTo(mutableSetOf()) { it.id }
    for (setup in incoming.setups) {
        val byId = setups.indexOfFirst { it.id == setup.id }
        // Reserve exact-ID matches before trying names, even when they occur later in the file.
        val index = if (byId >= 0) byId else setups.indexOfFirst {
            it.id !in incomingIds && it.name.trim().equals(setup.name.trim(), ignoreCase = true)
        }
        if (index >= 0) {
            setups[index] = mergeSetup(setups[index], setup, local.pinnedApps, incoming.pinnedApps)
        } else {
            if (setups.size >= MAX_SETUPS) throw SetupLimitExceeded()
            setups += setup.copy(name = local.copy(setups = setups).nextSetupName(setup.name))
        }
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
    return local.copy(setups = setups, appearance = local.appearance.copy(customThemes = themes),
        pinnedApps = (local.pinnedApps + incoming.pinnedApps).distinctBy { it.id },
        privacy = local.privacy.copy(blocked = local.privacy.blocked + incoming.privacy.blocked))
}

private fun mergeSetup(local: Setup, incoming: Setup, localPins: List<PinnedApp>, incomingPins: List<PinnedApp>): Setup {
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
    val blocked = local.blockedServices.toMutableSet()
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
        if (service.id in incoming.blockedServices) blocked += id
        service.id to id
    }
    val schedules = local.automation.schedules.toMutableList()
    for (schedule in incoming.automation.schedules) {
        if (schedules.none { it.id == schedule.id || it.copy(id = schedule.id) == schedule }) {
            schedules += schedule
        }
    }
    val remappedDock = incoming.dockKeys(incomingPins).map { key ->
        if (key.startsWith("Service:")) usageKey(ItemKind.Service, serviceIds.getValue(key.substringAfter(':'))) else key
    }
    val combinedOrder = (local.dockKeys(localPins) + remappedDock).distinct()
    val order = if (combinedOrder == local.dockKeys(localPins + incomingPins)) local.dockOrder else combinedOrder
    return local.copy(services = services, checks = checks, groups = groups, dockOrder = order,
        automation = local.automation.copy(schedules = schedules), blockedServices = blocked)
}

private fun uniqueId(wanted: String, used: List<String>): String =
    if (wanted !in used) wanted else generateSequence(2) { it + 1 }.map { "$wanted-$it" }.first { it !in used }
