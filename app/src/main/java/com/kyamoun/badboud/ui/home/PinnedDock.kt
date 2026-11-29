package com.kyamoun.badboud.ui.home

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.launcher.openDrawerApp
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.launcher.LauncherAppTile

@Composable
internal fun PinnedDock(services: AppServices, pins: List<PinnedApp>, moves: HomeMoves,
                        editing: Boolean, onEditing: (Boolean) -> Unit, onDragging: (Boolean) -> Unit) {
    if (pins.isEmpty()) return
    val apps by services.launcherApps.apps.collectAsStateWithLifecycle()
    val available = remember(apps) { apps.associateBy(DrawerApp::id) }
    val context = LocalContext.current
    fun outcome(ok: Boolean) {
        if (!ok) Toast.makeText(context, R.string.launcher_action_unavailable, Toast.LENGTH_SHORT).show()
    }
    val state = rememberLazyListState()
    val drag = remember { OrderDrag() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var moveMenu by rememberSaveable { mutableStateOf(false) }
    val menu: (String) -> Unit = { selected = it; moveMenu = false }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slots = { state.orderSlots(horizontal = true, rtl = rtl) }
    fun move(id: String, index: Int) = moves.change { current ->
        current.copy(pinnedApps = moveItem(current.pinnedApps, id, index, PinnedApp::id))
    }
    val gestures = Modifier.orderGestures(drag, state, slots, { true }, { onEditing(true) }, menu, { onDragging(true); onEditing(true) },
        { source, target ->
            val index = pins.indexOfFirst { it.id == target }
            if (index >= 0) {
                state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                move(source, index)
            }
            index >= 0
        }, onFinish = { onDragging(false) }, horizontal = true, rtl = rtl)
    val up = stringResource(R.string.order_up)
    val down = stringResource(R.string.order_down)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(stringResource(R.string.order_dock), style = MaterialTheme.typography.titleMedium)
        LazyRow(Modifier.fillMaxWidth().then(gestures), state = state, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(pins, key = { _, pin -> pin.id }) { index, pin ->
                val app = available[pin.id]
                val open = { if (editing || app == null) menu(pin.id) else outcome(openDrawerApp(services, app)) }
                Column(Modifier.width(76.dp).then(if (drag.source == pin.id) Modifier else Modifier.animateItem())
                    .lifted(drag, pin.id, slots)
                    .moveSemantics({ menu(pin.id) }, up, down,
                        if (index > 0) ({ move(pin.id, index - 1) }) else null,
                        if (index < pins.lastIndex) ({ move(pin.id, index + 1) }) else null)
                    .clickable(onClick = open)) {
                    if (app != null) LauncherAppTile(services, app, Modifier.fillMaxWidth())
                    else Text(pin.packageName, Modifier.padding(4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    val pin = pins.find { it.id == selected } ?: return
    val app = available[pin.id]
    val index = pins.indexOf(pin)
    val dismiss = { selected = null }
    AlertDialog(onDismissRequest = dismiss, title = { Text(app?.label ?: pin.packageName) }, text = {
        Column {
            if (moveMenu) {
                MenuAction(up, index > 0) { move(pin.id, index - 1); dismiss() }
                MenuAction(down, index < pins.lastIndex) { move(pin.id, index + 1); dismiss() }
            } else {
                if (app != null) {
                    MenuAction(stringResource(R.string.launcher_app_info)) { dismiss(); outcome(services.launcherApps.appInfo(app)) }
                    MenuAction(stringResource(R.string.launcher_uninstall)) { dismiss(); outcome(services.launcherApps.uninstall(context, app)) }
                }
                MenuAction(stringResource(R.string.order_move)) { moveMenu = true }
                MenuAction(stringResource(R.string.unpin_from_home)) {
                    moves.change { it.copy(pinnedApps = it.pinnedApps - pin) }; dismiss()
                }
            }
        }
    }, confirmButton = { TextAction(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
}
