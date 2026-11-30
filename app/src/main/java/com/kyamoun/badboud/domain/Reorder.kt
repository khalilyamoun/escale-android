package com.kyamoun.badboud.domain

internal enum class DragStep { Move, Release, Cancel }

/** Only an unconsumed up from the original, sole pointer completes the drag. */
internal fun dragStep(singleActivePointer: Boolean, consumed: Boolean, wasPressed: Boolean, pressed: Boolean): DragStep =
    when {
        !singleActivePointer || consumed || !wasPressed -> DragStep.Cancel
        pressed -> DragStep.Move
        else -> DragStep.Release
    }

/** Index is the item's desired final position. Unknown IDs and identical moves are no-ops. */
fun <T> moveItem(items: List<T>, id: String, index: Int, key: (T) -> String): List<T> {
    val from = items.indexOfFirst { key(it) == id }
    if (from < 0) return items
    val to = index.coerceIn(items.indices)
    if (to == from) return items
    return items.toMutableList().apply { add(to, removeAt(from)) }
}

/** Within a group, leave the storage slots of interleaved groups untouched. */
fun moveService(config: Config, id: String, groupId: String?, index: Int): Config {
    val service = config.services.firstOrNull { it.id == id } ?: return config
    if (groupId != null && config.groups.none { it.id == groupId }) return config
    val siblings = config.services.filter { it.groupId == groupId }
    if (service.groupId == groupId) {
        val moved = moveItem(siblings, id, index, Service::id)
        if (moved === siblings) return config
        val replacement = moved.iterator()
        return config.editSetup { setup -> setup.copy(services = setup.services.map { if (it.groupId == groupId) replacement.next() else it }) }
    }
    val remaining = config.services.filterNot { it.id == id }.toMutableList()
    val position = index.coerceIn(0, siblings.size)
    val before = siblings.getOrNull(position)
    val insert = when {
        before != null -> remaining.indexOf(before)
        siblings.isNotEmpty() -> remaining.indexOf(siblings.last()) + 1
        else -> remaining.size
    }
    remaining.add(insert, service.copy(groupId = groupId))
    return config.editSetup { it.copy(services = remaining) }
}

/** Resolve drop targets against the latest config, including changes that arrived during a drag. */
fun moveHomeSlot(config: Config, source: String, target: String): Config {
    val grouped = config.appearance.showGroups
    val targetService = if (target.startsWith("service:"))
        config.services.find { it.id == target.removePrefix("service:") } ?: return config else null
    val destination = when {
        targetService != null -> targetService.groupId
        target == "ungrouped" -> null
        target.startsWith("group:") -> target.removePrefix("group:")
        else -> return config
    }
    if (source.startsWith("group:")) {
        val index = config.groups.indexOfFirst { it.id == destination }
        if (index < 0) return config
        return config.editSetup { it.copy(groups = moveItem(it.groups, source.removePrefix("group:"), index, Group::id)) }
    }
    if (!source.startsWith("service:")) return config
    val id = source.removePrefix("service:")
    if (!grouped && targetService != null) {
        val index = config.services.indexOfFirst { it.id == targetService.id }
        return if (index < 0) config else config.editSetup { it.copy(services = moveItem(it.services, id, index, Service::id)) }
    }
    val siblings = config.services.filter { it.groupId == destination }
    val index = if (targetService == null) 0 else siblings.indexOfFirst { it.id == targetService.id }
    return moveService(config, id, destination, index)
}

/** Anchors let undo restore the flat layout too, even when different groups were interleaved. */
data class ServicePosition(val setupId: String, val id: String, val groupId: String?, val index: Int, val before: String?, val after: String?) {
    fun restore(config: Config): Config {
        if (config.activeSetupId != setupId) return config
        val service = config.services.find { it.id == id } ?: return config
        if (groupId != null && config.groups.none { it.id == groupId }) return config
        val rest = config.services.filterNot { it.id == id }.toMutableList()
        val next = rest.indexOfFirst { it.id == after }
        val previous = rest.indexOfFirst { it.id == before }
        val restoreAt = when {
            next >= 0 -> next
            previous >= 0 -> previous + 1
            else -> index.coerceIn(0, rest.size)
        }
        rest.add(restoreAt, service.copy(groupId = groupId))
        return config.editSetup { it.copy(services = rest) }
    }

    companion object {
        fun capture(config: Config, id: String): ServicePosition? {
            val index = config.services.indexOfFirst { it.id == id }
            if (index < 0) return null
            return ServicePosition(config.activeSetupId, id, config.services[index].groupId, index,
                config.services.getOrNull(index - 1)?.id, config.services.getOrNull(index + 1)?.id)
        }
    }
}


/** Rebase the position shown during a drag onto the latest list, preserving other items. */
fun dropIndex(id: String, shown: List<String>, current: List<String>): Int? {
    val index = shown.indexOf(id)
    if (index < 0 || id !in current) return null
    val rest = current.filterNot { it == id }
    val after = shown.asSequence().drop(index + 1).firstOrNull { it in rest }
    if (after != null) return rest.indexOf(after)
    val before = shown.take(index).lastOrNull { it in rest }
    return if (before == null) index.coerceAtMost(rest.size) else rest.indexOf(before) + 1
}
