package com.kyamoun.badboud.ui.launcher

import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.kyamoun.badboud.ui.home.ShortcutTile
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.ui.components.EmptyState
import com.kyamoun.badboud.ui.components.EndpointText
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.fieldColors
import com.kyamoun.badboud.domain.DrawerApp
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.AppStatus
import com.kyamoun.badboud.domain.serviceDraft
import com.kyamoun.badboud.domain.PinnedApp
import com.kyamoun.badboud.domain.setAppPinned
import com.kyamoun.badboud.domain.searchApps
import com.kyamoun.badboud.launcher.openDrawerApp
import com.kyamoun.badboud.ui.components.LineGlyph
import com.kyamoun.badboud.ui.components.LineIcon
import kotlinx.coroutines.launch

@Composable
internal fun AppImage(services: AppServices, app: DrawerApp, iconSize: Dp = 40.dp) {
    val density = LocalConfiguration.current.densityDpi
    val size = with(LocalDensity.current) { iconSize.roundToPx() }
    val icon by key(app.id, app.iconRevision, size, density) {
        produceState<android.graphics.Bitmap?>(null) {
            value = services.launcherApps.icon(app, density, size)
        }
    }
    // Preserve the launcher silhouette and profile badge while keeping status colors distinct.
    val profile = if (app.otherProfile) stringResource(R.string.other_profile_app) else null
    Box(Modifier.size(iconSize).clearAndSetSemantics {
        if (profile != null) contentDescription = profile
    }, contentAlignment = Alignment.Center) {
        val image = icon
        if (image == null) {
            val initial = app.label.let { if (it.isEmpty()) "" else it.substring(0, it.offsetByCodePoints(0, 1)) }
            Text(initial, maxLines = 1, style = MaterialTheme.typography.titleMedium)
        } else Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun LauncherAppTile(services: AppServices, app: DrawerApp, modifier: Modifier = Modifier) {
    ShortcutTile(app.label, modifier) { AppImage(services, app) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppDrawer(services: AppServices, pinned: List<PinnedApp>, allowPin: Boolean,
                       onClose: () -> Unit, onAddService: (Service) -> Unit) {
    val inventory by services.launcherApps.inventory.collectAsStateWithLifecycle()
    val apps = inventory.apps
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val results = remember(apps, query) { if (query.isBlank()) apps else searchApps(apps, query) }
    val scroll = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalConfiguration.current.keyboard
    LaunchedEffect(keyboard) { if (keyboard == Configuration.KEYBOARD_QWERTY) focus.requestFocus() }
    val scope = rememberCoroutineScope()
    fun outcome(success: Boolean) {
        if (!success) Toast.makeText(context, R.string.launcher_action_unavailable, Toast.LENGTH_SHORT).show()
    }
    fun launchFirst() { results.firstOrNull()?.let { outcome(openDrawerApp(services, it)) } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onClose) {
                        LineIcon(LineGlyph.Back, description = stringResource(R.string.back))
                    }
                    OutlinedTextField(query, { query = it; scope.launch { scroll.scrollToItem(0) } },
                        label = { Text(stringResource(R.string.drawer_search_apps)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { launchFirst() }),
                        modifier = Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent {
                            if (it.key == Key.Enter || it.key == Key.NumPadEnter) {
                                if (it.type == KeyEventType.KeyUp) launchFirst()
                                true
                            } else false
                        },
                        colors = fieldColors())
                }
                LazyColumn(state = scroll, modifier = Modifier.fillMaxSize()) {
                    if (results.isEmpty()) item {
                        EmptyState(stringResource(when {
                            !inventory.loaded -> R.string.drawer_loading_apps
                            query.isBlank() -> R.string.drawer_no_available_apps
                            else -> R.string.no_matching_apps
                        }))
                    }
                    items(results, key = { it.id }) { app ->
                        Row(Modifier.fillMaxWidth().combinedClickable(
                            onClick = { outcome(openDrawerApp(services, app)) }, onLongClick = { selected = app.id }
                        ).heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppImage(services, app)
                            Column(Modifier.weight(1f)) {
                                Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyLarge)
                                if (query.isNotBlank()) EndpointText(app.pin.packageName)
                            }
                        }
                    }
                }
            }
        }
        apps.firstOrNull { it.id == selected }?.let { app ->
            AppDetailsSheet(services,app,allowPin,app.pin in pinned,onDismiss={ selected=null },
                onInfo={ selected=null; outcome(services.launcherApps.appInfo(app)) },
                onUninstall={ selected=null; outcome(services.launcherApps.uninstall(context,app)) },
                onAddService={
                    val draft = app.serviceDraft(java.util.UUID.randomUUID().toString())
                    scope.launch {
                        val (status, _) = services.launcherApps.resolveService(draft)
                        if (status == AppStatus.Available && selected == app.id) {
                            selected = null
                            onAddService(draft)
                        } else outcome(false)
                    }
                },
                onPin={
                    selected=null
                    services.scope.launch {
                        runCatching { services.configStore.update { current ->
                            current.setAppPinned(app.pin,app.pin !in current.pinnedApps)
                        } }.onFailure { outcome(false) }
                    }
                })
        }
    }
}
