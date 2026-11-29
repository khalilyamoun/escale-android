package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.MenuAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal const val UNGROUPED = "ungrouped"
internal fun groupKey(id: String?) = id?.let { "group:$it" } ?: UNGROUPED

internal class HomeMoves(private val services: AppServices) {
    private val config get() = services.configStore.config.value
    private var lastChange: Job? = null

    fun change(transform: (Config) -> Config) {
        lastChange = services.scope.launch { services.configStore.reorder(transform) }
    }

    fun afterChanges(action: (Config) -> Unit) {
        val latest = lastChange
        services.scope.launch { latest?.join(); action(config) }
    }

    fun nudgeService(id: String, delta: Int) = change { current ->
        val service = current.services.find { it.id == id } ?: return@change current
        if (current.appearance.showGroups) {
            val index = current.services.filter { it.groupId == service.groupId }.indexOfFirst { it.id == id }
            moveService(current, id, service.groupId, index + delta)
        } else current.copy(services = moveItem(current.services, id,
            current.services.indexOfFirst { it.id == id } + delta, Service::id))
    }

    fun nudgeGroup(id: String, delta: Int, undo: (() -> Unit) -> Unit) {
        val restore = capture("group:$id")
        change { current ->
            current.copy(groups = moveItem(current.groups, id,
                current.groups.indexOfFirst { it.id == id } + delta, Group::id))
        }
        restore?.let(undo)
    }

    /** An undo moves just the original item, preserving edits to unrelated config fields. */
    fun capture(key: String): (() -> Unit)? {
        if (key.startsWith("group:")) {
            val id = key.removePrefix("group:")
            val before = config.groups.map(Group::id)
            if (id !in before) return null
            return { change { current ->
                val index = dropIndex(id, before, current.groups.map(Group::id))
                if (index == null) current else current.copy(groups = moveItem(current.groups, id, index, Group::id))
            } }
        }
        val position = ServicePosition.capture(config, key.removePrefix("service:")) ?: return null
        return { change(position::restore) }
    }
}

@Composable
fun MoveServiceDialog(
    services: AppServices, config: Config, service: Service,
    onDismiss: () -> Unit, onUndo: (() -> Unit) -> Unit, initialDestinations: Boolean = false,
) {
    val moves = remember(services) { HomeMoves(services) }
    var destinations by rememberSaveable(service.id) { mutableStateOf(initialDestinations) }
    val siblings = if (config.appearance.showGroups) config.services.filter { it.groupId == service.groupId }
        else config.services
    val index = siblings.indexOfFirst { it.id == service.id }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(service.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (!destinations) {
                MenuAction(stringResource(R.string.order_up), index > 0) {
                    moves.nudgeService(service.id, -1); onDismiss()
                }
                MenuAction(stringResource(R.string.order_down), index >= 0 && index < siblings.lastIndex) {
                    moves.nudgeService(service.id, 1); onDismiss()
                }
                MenuAction(stringResource(R.string.order_group), config.groups.isNotEmpty()) { destinations = true }
            } else {
                val groups = config.groups.map { it.id to it.name } + (null to stringResource(R.string.ungrouped))
                groups.forEach { (id, name) ->
                    MenuAction(name, service.groupId != id) {
                        val restore = moves.capture("service:${service.id}")
                        moves.change { moveService(it, service.id, id, Int.MAX_VALUE) }
                        onDismiss()
                        restore?.let(onUndo)
                    }
                }
            }
        }
    }, confirmButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
