package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.domain.Config
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ServiceReorder(val modifier: Modifier, val target: String?)

@Composable
internal fun rememberServiceReorder(state: LazyGridState, config: Config, enabled: Boolean,
                                    onMove: (String, Int) -> Unit): ServiceReorder {
    var target by remember(enabled, config.services) { mutableStateOf<String?>(null) }
    val move by rememberUpdatedState(onMove)
    if (!enabled) return ServiceReorder(Modifier, null)
    val modifier = Modifier.pointerInput(state, config.services, config.appearance) {
        val leftPadding = 20.dp.toPx()
        val edge = 48.dp.toPx()
        val step = 8.dp.toPx()
        var source: String? = null
        var pointer = Offset.Zero
        var siblings = emptyList<String>()
        fun serviceAt(position: Offset): String? {
            val x = position.x - leftPadding
            val item = state.layoutInfo.visibleItemsInfo.firstOrNull {
                x >= it.offset.x && x < it.offset.x + it.size.width &&
                    position.y >= it.offset.y && position.y < it.offset.y + it.size.height
            } ?: return null
            val key = item.key as? String ?: return null
            return key.takeIf { it.startsWith("service:") }?.removePrefix("service:")
        }
        coroutineScope {
            var scrolling: Job? = null
            fun reset() {
                scrolling?.cancel()
                source = null
                target = null
            }
            detectDragGesturesAfterLongPress(
                onDragStart = { position ->
                    pointer = position
                    source = serviceAt(position)
                    val service = config.services.firstOrNull { it.id == source }
                    if (service != null) {
                        siblings = config.services.filter { !config.appearance.showGroups || it.groupId == service.groupId }.map { it.id }
                        target = source
                        scrolling = launch {
                            while (true) {
                                val amount = when {
                                    pointer.y < edge -> -step
                                    pointer.y > size.height - edge -> step
                                    else -> 0f
                                }
                                if (amount != 0f && state.scrollBy(amount) != 0f) {
                                    target = serviceAt(pointer)?.takeIf { it in siblings }
                                }
                                delay(24)
                            }
                        }
                    }
                },
                onDrag = { change, _ ->
                    if (source != null) {
                        change.consume()
                        pointer = change.position
                        target = serviceAt(pointer)?.takeIf { it in siblings }
                    }
                },
                onDragEnd = {
                    val id = source
                    val from = siblings.indexOf(id)
                    val to = siblings.indexOf(target)
                    if (id != null && from >= 0 && to >= 0 && from != to) move(id, to - from)
                    reset()
                },
                onDragCancel = { reset() }
            )
        }
    }
    return ServiceReorder(modifier, target)
}
