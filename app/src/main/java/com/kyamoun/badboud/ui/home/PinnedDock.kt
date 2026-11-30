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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.launcher.openDrawerApp
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.launcher.LauncherAppTile
import com.kyamoun.badboud.ui.theme.TextAction

@Composable
internal fun PinnedDock(
    services: AppServices, config: Config, moves: HomeMoves, editing: Boolean,
    onEditing: (Boolean) -> Unit, onDragging: (Boolean) -> Unit,
    onOpen: (Service) -> Unit, onServiceMenu: (Service) -> Unit, qualityIndicator: @Composable (Service) -> Unit,
) {
    val inventory by services.launcherApps.inventory.collectAsStateWithLifecycle()
    val apps = inventory.apps
    val available = remember(apps) { apps.associateBy { usageKey(ItemKind.App, it.id) } }
    val directory = remember(config.services) { config.services.associateBy { usageKey(ItemKind.Service, it.id) } }
    val pins = remember(config.pinnedApps) { config.pinnedApps.associateBy { usageKey(ItemKind.App, it.id) } }
    val order = remember(config.pinnedApps, config.dockOrder) { config.dockKeys() }
    var preview by remember { mutableStateOf<List<String>?>(null) }
    val displayed = preview ?: order
    val context = LocalContext.current
    fun outcome(ok: Boolean) {
        if (!ok) Toast.makeText(context, R.string.launcher_action_unavailable, Toast.LENGTH_SHORT).show()
    }
    val state = rememberLazyListState()
    val drag = remember { OrderDrag() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var moveMenu by rememberSaveable { mutableStateOf(false) }
    val menu: (String) -> Unit = { selected = it; moveMenu = false }
    val details: (String) -> Unit = { id ->
        val service = directory[id]
        if (service != null && !editing) onServiceMenu(service) else menu(id)
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slots = { state.orderSlots(horizontal = true, rtl = rtl) }
    fun nudge(id: String, delta: Int) = moves.change { current ->
        val keys = current.dockKeys()
        current.editSetup { it.copy(dockOrder = moveItem(keys, id, keys.indexOf(id) + delta) { key -> key }) }
    }
    val gestures = Modifier.orderGestures(drag, state, slots, { true }, { onEditing(true) }, details, {
        preview = order
        onDragging(true)
        onEditing(true)
    }, { id, target ->
        val before = preview.orEmpty()
        val index = before.indexOf(target)
        val next = if (index >= 0) moveItem(before, id, index) { it } else before
        if (next != before) {
            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
            preview = next
            true
        } else false
    }, onFinish = { id, dropped ->
        val shown = preview.orEmpty()
        if (dropped && shown != order) moves.change { current ->
            val keys = current.dockKeys()
            val index = dropIndex(id, shown, keys)
            if (index == null) current else current.editSetup { it.copy(dockOrder = moveItem(keys, id, index) { key -> key }) }
        }
        preview = null
        onDragging(false)
    }, horizontal = true, rtl = rtl)
    val up = stringResource(R.string.home_dock_move_earlier)
    val down = stringResource(R.string.home_dock_move_later)
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(stringResource(R.string.order_dock))
        LazyRow(Modifier.fillMaxWidth().then(gestures), state = state, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(displayed, key = { _, id -> id }) { index, id ->
                val app = available[id]
                val service = directory[id]
                Column((if (drag.source == id) Modifier else Modifier.animateItem())
                    .lifted(drag, id, slots)
                    .moveSemantics({ details(id) }, up, down,
                        if (index > 0) ({ nudge(id, -1) }) else null,
                        if (index < displayed.lastIndex) ({ nudge(id, 1) }) else null)
                    .clickable {
                        when {
                            editing -> menu(id)
                            service != null -> onOpen(service)
                            app != null -> outcome(openDrawerApp(services, app))
                            else -> menu(id)
                        }
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        app != null -> LauncherAppTile(services, app)
                        service != null -> SmallServiceTile(services, service, config.appearance.iconStyle, Modifier) {
                            qualityIndicator(service)
                        }
                        else -> {
                            val pin = pins[id]
                            val status = when {
                                !inventory.loaded -> R.string.drawer_loading_apps
                                pin != null && pin.profileSerial in inventory.pausedSerials -> R.string.service_work_paused
                                else -> R.string.service_not_installed
                            }
                            ShortcutTile(pin?.packageName.orEmpty(), status = stringResource(status)) {
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { LineIcon(LineGlyph.App) }
                            }
                        }
                    }
                }
            }
        }
    }
    val id = selected?.takeIf { it in order } ?: return
    val app = available[id]
    val service = directory[id]
    val pin = pins[id]
    val index = order.indexOf(id)
    val dismiss = { selected = null }
    FormDialog(onDismissRequest = dismiss, title = { Text(app?.label ?: service?.name ?: pin?.packageName.orEmpty()) },
        text = { Column {
            if (moveMenu) {
                MenuAction(up, index > 0) { nudge(id, -1); dismiss() }
                MenuAction(down, index < order.lastIndex) { nudge(id, 1); dismiss() }
            } else {
                if (app != null) {
                    MenuAction(stringResource(R.string.launcher_app_info)) { dismiss(); outcome(services.launcherApps.appInfo(app)) }
                    MenuAction(stringResource(R.string.launcher_uninstall), danger = true) { dismiss(); outcome(services.launcherApps.uninstall(context, app)) }
                }
                MenuAction(stringResource(R.string.order_move)) { moveMenu = true }
                MenuAction(stringResource(R.string.unpin_from_home)) {
                    moves.change { current -> when {
                        pin != null -> current.setAppPinned(pin, false)
                        service != null -> current.setServicePinned(service.id, false)
                        else -> current
                    } }
                    dismiss()
                }
            }
        } }, confirmButton = { TextAction(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
}
