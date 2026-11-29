package com.kyamoun.badboud.domain

/** Save against the latest directory. A missing edited row or a colliding draft ID is a conflict. */
internal fun Config.saveServiceDraft(original: Service?, draft: Service, group: Group?): Config? {
    val current = services.firstOrNull { it.id == draft.id }
    val updated = if (original == null) {
        if (current != null) return takeIf { current == draft }
        services + draft
    } else {
        if (current == null || original.id != draft.id) return null
        // The editor trims text on submission. Unchanged imported text may still contain whitespace.
        val initial = original.copy(name = original.name.trim(), url = original.url.trim(),
            iconUrl = original.iconUrl?.trim()?.ifBlank { null }, appPackage = original.appPackage?.trim()?.ifBlank { null },
            notes = original.notes.trim())
        fun <T> edited(field: (Service) -> T): T =
            if (field(draft) == field(initial)) field(current) else field(draft)
        val url = edited(Service::url)
        val saved = current.copy(name = edited(Service::name), url = url, groupId = edited(Service::groupId),
            iconUrl = edited(Service::iconUrl), appPackage = edited(Service::appPackage), checkId = edited(Service::checkId),
            needsVpn = edited(Service::needsVpn), probeEnabled = edited(Service::probeEnabled), notes = edited(Service::notes),
            probeCertificate = current.probeCertificate?.takeIf { it.matches(url) })
        services.map { if (it.id == saved.id) saved else it }
    }
    val updatedGroups = if (group != null && groups.none { it.id == group.id }) groups + group else groups
    return copy(services = updated, groups = updatedGroups)
}
