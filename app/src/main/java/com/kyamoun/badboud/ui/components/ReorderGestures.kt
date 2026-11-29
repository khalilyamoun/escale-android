package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyamoun.badboud.domain.DragStep
import com.kyamoun.badboud.domain.dragStep
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class OrderSlot(val key: String, val bounds: Rect)

internal fun LazyGridState.orderSlots(): List<OrderSlot> = layoutInfo.visibleItemsInfo.map { item ->
    val x = item.offset.x.toFloat()
    val y = item.offset.y.toFloat()
    OrderSlot(item.key.toString(), Rect(x, y, x + item.size.width, y + item.size.height))
}

internal fun LazyListState.orderSlots(horizontal: Boolean = false, rtl: Boolean = false): List<OrderSlot> {
    val info = layoutInfo
    val extent = if (horizontal) info.viewportSize.width else info.viewportSize.height
    val cross = if (horizontal) info.viewportSize.height else info.viewportSize.width
    return info.visibleItemsInfo.map { item ->
        val start = (if (horizontal && rtl) extent - item.offset - item.size else item.offset).toFloat()
        val end = start + item.size
        OrderSlot(item.key.toString(), if (horizontal) Rect(start, 0f, end, cross.toFloat())
            else Rect(0f, start, cross.toFloat(), end))
    }
}

internal class OrderDrag {
    var source by mutableStateOf<String?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    var grab = Offset.Zero
}

/** Only the parent owns the gesture, so moving a child to a different group cannot cancel it. */
@Composable
internal fun Modifier.orderGestures(
    drag: OrderDrag,
    scroll: ScrollableState,
    slots: () -> List<OrderSlot>,
    canLift: (String) -> Boolean,
    onEmpty: () -> Unit,
    onMenu: (String) -> Unit,
    onLift: (String) -> Unit,
    onSlot: (String, String) -> Boolean,
    onFinish: (String, Boolean) -> Unit,
    horizontal: Boolean = false,
    rtl: Boolean = false,
    isEmpty: (String) -> Boolean = { false },
): Modifier {
    val haptic = LocalHapticFeedback.current
    val visible by rememberUpdatedState(slots)
    val movable by rememberUpdatedState(canLift)
    val empty by rememberUpdatedState(onEmpty)
    val emptySlot by rememberUpdatedState(isEmpty)
    val menu by rememberUpdatedState(onMenu)
    val lift by rememberUpdatedState(onLift)
    val move by rememberUpdatedState(onSlot)
    val finish by rememberUpdatedState(onFinish)
    return pointerInput(drag, scroll, horizontal, rtl, haptic) {
        val edge = 40.dp.toPx()
        val step = 10.dp.toPx()
        coroutineScope {
            val jobScope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val slot = visible().firstOrNull { it.bounds.contains(down.position) }
                if (slot != null && !emptySlot(slot.key) && !movable(slot.key)) return@awaitEachGesture
                // Let taps and ordinary scrolling proceed normally. Listening on the parent’s Initial
                // pass keeps child click handlers from cancelling the hold by consuming the down.
                var heldAt = down.position
                val endedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || !change.pressed || change.isConsumed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        heldAt = change.position
                    }
                    true
                }
                if (endedEarly == true) return@awaitEachGesture
                if (slot == null || emptySlot(slot.key)) {
                    empty()
                    return@awaitEachGesture
                }
                drag.grab = heldAt - slot.bounds.topLeft
                // The same physical slot can receive a different key after a move. Wait until the
                // pointer leaves its bounds before accepting another slot, also during auto-scroll.
                var accepted: Rect? = null
                fun updateTarget() {
                    if (accepted?.contains(drag.pointer) == true) return
                    accepted = null
                    val target = visible().firstOrNull { it.bounds.contains(drag.pointer) } ?: return
                    if (target.key != slot.key && move(slot.key, target.key)) {
                        accepted = target.bounds
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                var autoScroll: kotlinx.coroutines.Job? = null
                var released = false
                try {
                    while (true) {
                        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                        val change = changes.firstOrNull() ?: break
                        when (dragStep(changes.size == 1 && change.id == down.id, change.isConsumed,
                            change.previousPressed, change.pressed)) {
                            DragStep.Cancel -> break
                            DragStep.Release -> {
                                change.consume()
                                released = true
                                if (drag.source == null) menu(slot.key)
                                break
                            }
                            DragStep.Move -> change.consume()
                        }
                        drag.pointer = change.position
                        if (drag.source == null && (drag.pointer - heldAt).getDistance() >= viewConfiguration.touchSlop) {
                            drag.source = slot.key
                            lift(slot.key)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            autoScroll = jobScope.launch {
                                while (true) {
                                    val position = if (horizontal) drag.pointer.x else drag.pointer.y
                                    val extent = if (horizontal) size.width else size.height
                                    val delta = when {
                                        position < edge -> -step
                                        position > extent - edge -> step
                                        else -> 0f
                                    }
                                    if (delta != 0f) {
                                        val consumed = scroll.scrollBy(if (horizontal && rtl) -delta else delta)
                                        if (consumed != 0f) {
                                            val shift = if (horizontal) Offset(if (rtl) consumed else -consumed, 0f)
                                                else Offset(0f, -consumed)
                                            accepted = accepted?.translate(shift)
                                            updateTarget()
                                        }
                                    }
                                    delay(20)
                                }
                            }
                        }
                        if (drag.source != null) updateTarget()
                    }
                } finally {
                    autoScroll?.cancel()
                    val id = drag.source
                    drag.source = null
                    if (id != null) finish(id, released)
                }
            }
        }
    }
}

@Composable
internal fun Modifier.lifted(drag: OrderDrag, key: String, slots: () -> List<OrderSlot>): Modifier {
    if (drag.source != key) return this
    val outline = MaterialTheme.shapes.small
    return zIndex(1f).graphicsLayer {
        val origin = slots().firstOrNull { it.key == key }?.bounds?.topLeft ?: return@graphicsLayer
        translationX = drag.pointer.x - drag.grab.x - origin.x
        translationY = drag.pointer.y - drag.grab.y - origin.y
        scaleX = 1.025f
        scaleY = 1.025f
        shadowElevation = 4.dp.toPx()
        shape = outline
    }.background(MaterialTheme.colorScheme.surfaceVariant, outline)
}

internal fun Modifier.moveSemantics(
    menu: () -> Unit,
    earlier: String, later: String,
    up: (() -> Unit)?, down: (() -> Unit)?,
    destination: Pair<String, () -> Unit>? = null,
) = semantics {
    onLongClick { menu(); true }
    customActions = buildList {
        if (up != null) add(CustomAccessibilityAction(earlier) { up(); true })
        if (down != null) add(CustomAccessibilityAction(later) { down(); true })
        if (destination != null) add(CustomAccessibilityAction(destination.first) { destination.second(); true })
    }
}
