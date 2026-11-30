package com.kyamoun.badboud.domain

/** Save against the latest directory. A missing edited row or a colliding draft ID is a conflict. */
internal fun Config.saveServiceDraft(original: Service?, draft: Service, group: Group?, setupId: String = activeSetupId): Config? {
    val setup = setups.firstOrNull { it.id == setupId } ?: return null
    val saved = setup.saveServiceDraft(original, draft, group) ?: return null
    return editSetup(setupId) { saved }
}

internal class SharedServiceDuplicate(val serviceId: String) : IllegalStateException()

/** Called inside the config store transaction so another dashboard cannot insert a link between check and save. */
internal fun Config.saveSharedService(
    setupId: String, original: Service?, draft: Service, group: Group?, acknowledgedDuplicateId: String?,
): Config? {
    val setup = setups.firstOrNull { it.id == setupId } ?: return null
    val updated = setup.saveServiceDraft(original, draft, group) ?: return null
    val saved = updated.services.first { it.id == draft.id }
    val previous = setup.services.firstOrNull { it.id == draft.id }
    if (saved.kind == ServiceKind.Link && saved != previous) {
        val duplicate = duplicateSharedService(setup.services, saved.url, excludedId = saved.id)
        if (duplicate != null && duplicate.id != acknowledgedDuplicateId) throw SharedServiceDuplicate(duplicate.id)
    }
    return editSetup(setupId) { updated }.copy(activeSetupId = setupId)
}

private fun Setup.saveServiceDraft(original: Service?, draft: Service, group: Group?): Setup? {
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
        // A launcher identity is a unit. Merging its package and profile separately can select
        // the wrong installation. A stale edit to a web link must not retarget a converted app.
        val targetEdited = draft.kind != initial.kind || draft.appPackage != initial.appPackage ||
            draft.appUserSerial != initial.appUserSerial
        if (current.kind != initial.kind && (targetEdited || draft.url != initial.url)) return null
        val target = if (targetEdited) draft else current
        val url = if (draft.kind != initial.kind) draft.url else edited(Service::url)
        val saved = current.copy(name = edited(Service::name), url = url, groupId = edited(Service::groupId),
            kind = target.kind, appPackage = target.appPackage, appUserSerial = target.appUserSerial,
            iconUrl = edited(Service::iconUrl), checkId = edited(Service::checkId),
            needsVpn = edited(Service::needsVpn), probeEnabled = edited(Service::probeEnabled), notes = edited(Service::notes),
            showAddress = edited(Service::showAddress),
            probeCertificate = current.probeCertificate?.takeIf { it.matches(url) })
        services.map { if (it.id == saved.id) saved else it }
    }
    val updatedGroups = if (group != null && groups.none { it.id == group.id }) groups + group else groups
    return copy(services = updated, groups = updatedGroups)
}
