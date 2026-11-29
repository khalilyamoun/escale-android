package com.kyamoun.badboud.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import kotlin.math.max

@Composable
internal fun HomeGrid(
    services: AppServices, config: Config, results: Map<String, HealthResult>, editing: Boolean,
    onEditOrder: (Boolean) -> Unit, onOpen: (Service) -> Unit, onMenu: (Service) -> Unit,
    onMoveMenu: (Service) -> Unit, onUndo: (() -> Unit) -> Unit,
    qualityIndicator: @Composable (Service) -> Unit, lanRevision: Int,
    suggestionsTop: @Composable () -> Unit, suggestionsAboveDock: @Composable () -> Unit,
    onDragging: (Boolean) -> Unit,
) {
    val moves = remember(services) { HomeMoves(services) }
    val drag = remember { OrderDrag() }
    val state = rememberLazyGridState()
    val slots = { state.orderSlots() }
    var groupMenu by rememberSaveable { mutableStateOf<String?>(null) }
    var moveDestination by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseMove by rememberSaveable { mutableStateOf(false) }
    val menuGroup: (String) -> Unit = { groupMenu = it; chooseMove = false }
    val selectedGroup = config.groups.firstOrNull { it.id == groupMenu }
    val destinationService = config.services.firstOrNull { it.id == moveDestination }
    BackHandler(editing && selectedGroup == null && destinationService == null) { onEditOrder(false) }
    var original by remember { mutableStateOf<Config?>(null) }
    var preview by remember { mutableStateOf<Config?>(null) }
    val targets = remember { mutableListOf<String>() }
    val display = preview ?: config
    var undoMove by remember { mutableStateOf<(() -> Unit)?>(null) }
    var originalGroup by remember { mutableStateOf<String?>(null) }
    var originalIndex by remember { mutableIntStateOf(-1) }
    val gestures = Modifier.orderGestures(drag, state, slots, { it.startsWith("group:") || it.startsWith("service:") },
        { onEditOrder(true) }, { key ->
            if (key.startsWith("group:")) menuGroup(key.removePrefix("group:"))
            else config.services.find { it.id == key.removePrefix("service:") }?.let(onMenu)
        }, { key ->
            onDragging(true)
            val before = config
            original = before
            preview = before
            targets.clear()
            undoMove = moves.capture(key)
            originalGroup = before.services.find { it.id == key.removePrefix("service:") }?.groupId
            originalIndex = before.groups.indexOfFirst { it.id == key.removePrefix("group:") }
            onEditOrder(true)
        }, { source, target ->
            val before = preview ?: config
            val next = moveHomeSlot(before, source, target)
            if (next == before) false else {
                state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                preview = next
                targets.add(target)
                true
            }
        }, finish@{ key, dropped ->
            onDragging(false)
            val path = targets.toList()
            targets.clear()
            val before = original
            val finalOrder = preview
            val restore = undoMove
            preview = null
            original = null
            undoMove = null
            if (!dropped || path.isEmpty()) return@finish
            moves.change { current ->
                if (current === before && finalOrder != null) finalOrder
                else path.fold(current) { order, target -> moveHomeSlot(order, key, target) }
            }
            val fromIndex = originalIndex
            val fromGroup = originalGroup
            moves.afterChanges { after ->
                val changed = if (key.startsWith("group:")) {
                    val index = after.groups.indexOfFirst { it.id == key.removePrefix("group:") }
                    index >= 0 && index != fromIndex
                } else {
                    val item = after.services.firstOrNull { it.id == key.removePrefix("service:") }
                    item != null && item.groupId != fromGroup
                }
                if (changed && restore != null) onUndo(restore)
            }
        }, isEmpty = { it == "empty" || it == UNGROUPED })
    val up = stringResource(R.string.order_up)
    val down = stringResource(R.string.order_down)
    val groupAction = stringResource(R.string.order_group)
    val grouped = display.appearance.showGroups
    val namedGroups = display.groups.map { it.id to it.name } + (null to stringResource(R.string.ungrouped))
    val groups = when {
        grouped -> namedGroups
        editing && display.groups.isNotEmpty() -> listOf(null to "") + namedGroups
        else -> listOf(null to "")
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        val grid = display.appearance.layout == Layout.Grid
        val columns = if (grid) max(display.appearance.columns, (maxWidth.value / 216).toInt()).coerceIn(2, 5) else 1
        LazyVerticalGrid(GridCells.Fixed(columns), state = state, modifier = Modifier.fillMaxSize().then(gestures),
            contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "suggestions-top", span = { GridItemSpan(maxLineSpan) }) { suggestionsTop() }
            if (display.services.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.no_services), Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { (groupId, label) ->
                val members = when {
                    grouped -> display.services.filter { it.groupId == groupId }
                    label.isEmpty() -> display.services
                    else -> emptyList()
                }
                if (label.isNotEmpty() && (members.isNotEmpty() || editing)) {
                    val key = groupKey(groupId)
                    item(key = key, span = { GridItemSpan(maxLineSpan) }) {
                        val base = if (drag.source == key) Modifier else Modifier.animateItem()
                        val index = display.groups.indexOfFirst { it.id == groupId }
                        val actions = if (groupId == null) Modifier else Modifier
                            .moveSemantics({ menuGroup(groupId) }, up, down,
                                if (index > 0) ({ moves.nudgeGroup(groupId, -1, onUndo) }) else null,
                                if (index < display.groups.lastIndex) ({ moves.nudgeGroup(groupId, 1, onUndo) }) else null)
                            .then(if (editing) Modifier.clickable { menuGroup(groupId) } else Modifier)
                        Row(base.fillMaxWidth().lifted(drag, key, slots).then(actions)
                            .heightIn(min = if (editing) 48.dp else 40.dp).padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                            if (editing && groupId != null) LineIcon(LineGlyph.Drag)
                            Text((if (grouped) members.size else display.services.count { it.groupId == groupId }).toString(), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                itemsIndexed(members, key = { _, service -> "service:${service.id}" }) { index, service ->
                    val key = "service:${service.id}"
                    val base = if (drag.source == key) Modifier else Modifier.animateItem()
                    Column(base.fillMaxWidth().lifted(drag, key, slots)
                        .moveSemantics({ onMenu(service) }, up, down,
                            if (index > 0) ({ moves.nudgeService(service.id, -1) }) else null,
                            if (index < members.lastIndex) ({ moves.nudgeService(service.id, 1) }) else null,
                            if (display.groups.isNotEmpty()) groupAction to { moveDestination = service.id } else null)
                        .clickable { if (editing) onMoveMenu(service) else onOpen(service) }) {
                        ServiceEntry(services, service, display.appearance, results[service.checkId]?.up, editing,
                            lanRevision, qualityIndicator)
                        HorizontalDivider()
                    }
                }
            }
            item(key = "suggestions-dock", span = { GridItemSpan(maxLineSpan) }) { suggestionsAboveDock() }
            if (config.dockKeys().isNotEmpty()) item(key = "dock", span = { GridItemSpan(maxLineSpan) }) {
                PinnedDock(services, config, moves, editing, onEditOrder, onDragging, onOpen, onMenu, qualityIndicator)
            }
        }
    }
    destinationService?.let { service ->
        MoveServiceDialog(services, config, service, { moveDestination = null }, onUndo, initialDestinations = true)
    }
    selectedGroup?.let { group ->
        val index = config.groups.indexOf(group)
        val dismiss = { groupMenu = null }
        AlertDialog(onDismissRequest = dismiss, title = { Text(group.name) }, text = {
            Column {
                if (chooseMove) {
                    MenuAction(up, index > 0) { moves.nudgeGroup(group.id, -1, onUndo); dismiss() }
                    MenuAction(down, index < config.groups.lastIndex) { moves.nudgeGroup(group.id, 1, onUndo); dismiss() }
                } else MenuAction(stringResource(R.string.order_move)) { chooseMove = true }
            }
        }, confirmButton = { TextAction(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
    }
}
