package com.kyamoun.badboud.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import kotlinx.coroutines.delay

/** Honor the configured count while each tile has room for a touch target and a readable name. */
internal fun dashboardGridColumns(availableWidth: Dp, preferred: Int, fontScale: Float): Int {
    val gap = 12.dp
    val minTile = 60.dp + 96.dp * (fontScale - 1f).coerceAtLeast(0f)
    val fitting = ((availableWidth + gap) / (minTile + gap)).toInt().coerceIn(1, 5)
    val wideCount = (availableWidth / 216.dp).toInt()
    return maxOf(preferred, wideCount).coerceIn(1, fitting)
}

@Composable
internal fun HomeGrid(
    services: AppServices, config: Config, editing: Boolean,
    onEditOrder: (Boolean) -> Unit, onOpen: (Service) -> Unit, onMenu: (Service) -> Unit,
    onMoveMenu: (Service) -> Unit, onUndo: (() -> Unit) -> Unit,
    qualityIndicator: @Composable (Service) -> Unit, lanRevision: Int,
    suggestionsTop: @Composable () -> Unit, suggestionsAboveDock: @Composable () -> Unit,
    statusHeader: (@Composable () -> Unit)?, onDragging: (Boolean) -> Unit,
    highlightId: String?, onHighlightShown: () -> Unit,
) {
    val moves = remember(services, config.activeSetupId) { HomeMoves(services, config.activeSetupId) }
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
    val ungrouped = stringResource(R.string.ungrouped)
    val sections = remember(display.groups, display.services, grouped, editing, ungrouped) {
        val namedGroups = display.groups.map { it.id to it.name } + (null to ungrouped)
        val groups = when {
            grouped -> namedGroups
            editing && display.groups.isNotEmpty() -> listOf(null to "") + namedGroups
            else -> listOf(null to "")
        }
        groups.map { (id, label) ->
            val members = when {
                grouped -> display.services.filter { it.groupId == id }
                label.isEmpty() -> display.services
                else -> emptyList()
            }
            HomeSection(id, label.takeIf { it.isNotEmpty() && (members.isNotEmpty() || editing) }, members)
        }
    }
    val highlightIndex = remember(highlightId, sections, statusHeader != null) {
        // One slot for suggestions, plus the status row when it scrolls with the directory.
        var index = if (statusHeader == null) 1 else 2
        if (highlightId != null) for (section in sections) {
            if (section.heading != null) index++
            val member = section.services.indexOfFirst { it.id == highlightId }
            if (member >= 0) return@remember index + member
            index += section.services.size
        }
        null
    }
    val shown by rememberUpdatedState(onHighlightShown)
    LaunchedEffect(highlightId, highlightIndex) {
        if (highlightIndex != null) {
            state.scrollToItem(highlightIndex)
            delay(1_600)
            shown()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        val grid = display.appearance.layout == Layout.Grid
        val columns = if (grid) dashboardGridColumns(maxWidth, display.appearance.columns, LocalDensity.current.fontScale) else 1
        LazyVerticalGrid(GridCells.Fixed(columns), state = state, modifier = Modifier.fillMaxSize().then(gestures),
            contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (statusHeader != null) item(key = "status", span = { GridItemSpan(maxLineSpan) }) { statusHeader() }
            item(key = "suggestions-top", span = { GridItemSpan(maxLineSpan) }) { suggestionsTop() }
            if (display.services.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(stringResource(R.string.no_services))
            }
            sections.forEach { (groupId, label, members) ->
                if (label != null) {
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
                            .heightIn(min = 48.dp).padding(top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeading(label, Modifier.weight(1f))
                            if (editing && groupId != null) LineIcon(LineGlyph.Drag)
                            Text((if (grouped) members.size else display.services.count { it.groupId == groupId }).toString(), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                itemsIndexed(members, key = { _, service -> "service:${service.id}" }) { index, service ->
                    val key = "service:${service.id}"
                    val base = if (drag.source == key) Modifier else Modifier.animateItem()
                    val highlight = if (service.id == highlightId) {
                        val accent = MaterialTheme.colorScheme.primary
                        Modifier.background(accent.copy(alpha = 0.12f), MaterialTheme.shapes.small)
                            .border(1.dp, accent, MaterialTheme.shapes.small)
                    } else Modifier
                    Column(base.fillMaxWidth().then(highlight).lifted(drag, key, slots)
                        .moveSemantics({ onMenu(service) }, up, down,
                            if (index > 0) ({ moves.nudgeService(service.id, -1) }) else null,
                            if (index < members.lastIndex) ({ moves.nudgeService(service.id, 1) }) else null,
                            if (display.groups.isNotEmpty()) groupAction to { moveDestination = service.id } else null)
                        .clickable { if (editing) onMoveMenu(service) else onOpen(service) }) {
                        ServiceEntry(services, service, display.appearance, editing,
                            lanRevision, qualityIndicator)
                        if (!grid && index < members.lastIndex) HorizontalDivider()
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
        FormDialog(onDismissRequest = dismiss, title = { Text(group.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
            Column {
                if (chooseMove) {
                    MenuAction(up, index > 0) { moves.nudgeGroup(group.id, -1, onUndo); dismiss() }
                    MenuAction(down, index < config.groups.lastIndex) { moves.nudgeGroup(group.id, 1, onUndo); dismiss() }
                } else MenuAction(stringResource(R.string.order_move)) { chooseMove = true }
            }
        }, confirmButton = { TextAction(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
    }
}

private data class HomeSection(val groupId: String?, val heading: String?, val services: List<Service>)
