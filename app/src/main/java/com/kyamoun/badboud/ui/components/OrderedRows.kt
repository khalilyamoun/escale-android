package com.kyamoun.badboud.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.moveItem
import com.kyamoun.badboud.domain.dropIndex

@Composable
internal fun <T> OrderedRows(
    items: List<T>, key: (T) -> String, label: (T) -> String,
    editing: Boolean, onEditing: (Boolean) -> Unit,
    onEdit: (T) -> Unit, onMove: (String, Int) -> Unit,
    modifier: Modifier = Modifier, onMoved: ((String, Int) -> Unit)? = null, onDragging: (Boolean) -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val state = rememberLazyListState()
    val drag = remember { OrderDrag() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingMove by rememberSaveable { mutableStateOf(false) }
    val select: (String) -> Unit = { selected = it; choosingMove = false }
    val slots = { state.orderSlots() }
    var order by remember { mutableStateOf<List<String>?>(null) }
    val shown = order?.let { ids -> items.associateBy(key).let { available -> ids.mapNotNull(available::get) } } ?: items
    fun nudge(id: String, index: Int, final: Int) {
        onMove(id, final)
        onMoved?.invoke(id, index)
    }
    val selectedItem = items.firstOrNull { key(it) == selected }
    BackHandler(editing && selectedItem == null) { onEditing(false) }
    val gestures = Modifier.orderGestures(drag, state, slots, { true }, { onEditing(true) }, select,
        { _ ->
            onDragging(true)
            order = items.map(key)
            onEditing(true)
        }, { source, target ->
            val before = order.orEmpty()
            val index = before.indexOf(target)
            val next = if (index >= 0) moveItem(before, source, index) { it } else before
            if (next != before) {
                state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                order = next
                true
            } else false
        }, { id, dropped ->
            val current = items.map(key)
            val from = current.indexOf(id)
            val to = dropIndex(id, order.orEmpty(), current)
            order = null
            onDragging(false)
            if (dropped && to != null && from != to) nudge(id, from, to)
        })
    val earlier = stringResource(R.string.order_up)
    val later = stringResource(R.string.order_down)
    LazyColumn(modifier.then(gestures), state = state) {
        itemsIndexed(shown, key = { _, item -> key(item) }) { index, item ->
            val id = key(item)
            Column(Modifier.fillMaxWidth().then(if (drag.source == id) Modifier else Modifier.animateItem())
                .lifted(drag, id, slots)
                .moveSemantics({ select(id) }, earlier, later,
                    if (index > 0) ({ nudge(id, index, index - 1) }) else null,
                    if (index < items.lastIndex) ({ nudge(id, index, index + 1) }) else null)
                .clickable { if (editing) select(id) else onEdit(item) }) {
                content(item)
                HorizontalDivider()
            }
        }
    }
    val item = selectedItem ?: return
    val index = items.indexOf(item)
    val dismiss = { selected = null }
    AlertDialog(onDismissRequest = dismiss, title = { Text(label(item)) }, text = {
        Column {
            if (choosingMove) {
                MenuAction(earlier, index > 0) { nudge(key(item), index, index - 1); dismiss() }
                MenuAction(later, index < items.lastIndex) { nudge(key(item), index, index + 1); dismiss() }
            } else {
                MenuAction(stringResource(R.string.edit)) { dismiss(); onEdit(item) }
                MenuAction(stringResource(R.string.order_move)) { choosingMove = true }
            }
        }
    }, confirmButton = { TextAction(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun MenuAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    TextAction(enabled = enabled, onClick = action, modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 8.dp)) {
        Text(label, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
    }
}
