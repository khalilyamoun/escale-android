package com.kyamoun.badboud.domain

/** Older backups contain only the ordered app components. Their relative order is preserved. */
fun Config.dockKeys(): List<String> =
    (dockOrder + pinnedApps.map { usageKey(ItemKind.App, it.id) }).distinct()

fun Config.setAppPinned(app: PinnedApp, pinned: Boolean): Config {
    val key = usageKey(ItemKind.App, app.id)
    val order = dockKeys()
    return if (pinned) {
        if (key in order) this else copy(pinnedApps = pinnedApps + app, dockOrder = order + key)
    } else copy(pinnedApps = pinnedApps.filterNot { it.id == app.id }, dockOrder = order - key)
}

fun Config.setServicePinned(id: String, pinned: Boolean): Config {
    val key = usageKey(ItemKind.Service, id)
    val order = dockKeys()
    return if (pinned) {
        if (key in order || services.none { it.id == id }) this else copy(dockOrder = order + key)
    } else copy(dockOrder = order - key)
}

fun Config.removeService(id: String): Config {
    val key = usageKey(ItemKind.Service, id)
    return copy(services = services.filterNot { it.id == id }, dockOrder = dockOrder - key,
        privacy = privacy.copy(blocked = privacy.blocked - key))
}

/** Capture only the deleted item and its positions; edits made while the snackbar is shown survive undo. */
class DeletedService private constructor(
    private val service: Service,
    private val position: ServicePosition,
    private val dockIndex: Int,
    private val nextPin: String?,
    private val previousPin: String?,
    private val blocked: Boolean,
) {
    fun restore(config: Config): Config {
        if (config.services.any { it.id == service.id }) return config
        val group = service.groupId?.takeIf { id -> config.groups.any { it.id == id } }
        val check = service.checkId?.takeIf { id -> config.checks.any { it.id == id } }
        val restored = service.copy(groupId = group, checkId = check)
        var next = position.copy(groupId = group).restore(config.copy(services = config.services + restored))
        val key = usageKey(ItemKind.Service, service.id)
        if (dockIndex >= 0) {
            val pins = next.dockKeys().toMutableList()
            val after = pins.indexOf(nextPin)
            val before = pins.indexOf(previousPin)
            val index = when {
                after >= 0 -> after
                before >= 0 -> before + 1
                else -> dockIndex.coerceAtMost(pins.size)
            }
            pins.add(index, key)
            next = next.copy(dockOrder = pins)
        }
        return if (blocked) next.copy(privacy = next.privacy.copy(blocked = next.privacy.blocked + key)) else next
    }

    companion object {
        fun capture(config: Config, id: String): DeletedService? {
            val service = config.services.find { it.id == id } ?: return null
            val position = ServicePosition.capture(config, id) ?: return null
            val key = usageKey(ItemKind.Service, id)
            val pins = config.dockKeys()
            val index = pins.indexOf(key)
            return DeletedService(service, position, index, pins.getOrNull(index + 1), pins.getOrNull(index - 1),
                key in config.privacy.blocked)
        }
    }
}
