package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.*
import kotlin.math.abs
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(services: AppServices, config: Config, results: Map<String,HealthResult>,
               hasNetwork: Boolean, internetValidated: Boolean, vpnOn: Boolean,
               refreshing: Boolean, busy: Boolean, editOrder: Boolean, banner: Banner,
               onRefresh: () -> Unit, onVpn: (Boolean) -> Unit, onTimer: (Int) -> Unit,
               onHealth: () -> Unit, onOpen: (Service) -> Unit,
               onMenu: (Service) -> Unit, onMove: (String,Int) -> Unit) {
    var timerMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp,vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusDot(if (!hasNetwork) false else if (internetValidated) true else null)
            Text(stringResource(if (!hasNetwork) R.string.offline else if (internetValidated)
                R.string.internet else R.string.local_network),Modifier.weight(1f),style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.health_summary,config.checks.count { results[it.id]?.up == true },config.checks.size),
                style = MaterialTheme.typography.bodySmall,modifier = Modifier.clickable(onClick = onHealth))
        }
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(services.vpnRegistry.selected().displayName,Modifier.weight(1f),style = MaterialTheme.typography.titleSmall)
                Box {
                    TextButton(enabled = !busy,onClick = { timerMenu = true }) { Text(stringResource(R.string.quick_timer)) }
                    DropdownMenu(timerMenu,{ timerMenu = false }) {
                        listOf(30,60,120).forEach { minutes ->
                            DropdownMenuItem(text = { Text(stringResource(when(minutes) {
                                60 -> R.string.on_one_hour; 120 -> R.string.on_two_hours; else -> R.string.on_thirty_minutes
                            })) },onClick = { timerMenu = false; onTimer(minutes) })
                        }
                    }
                }
                Text(stringResource(if (vpnOn) R.string.on else R.string.off),style = MaterialTheme.typography.labelMedium)
                Switch(vpnOn,{ onVpn(it) },enabled = !busy)
            }
        }
        if (banner != Banner.None) {
            val down = config.checks.count { results[it.id]?.up == false }
            Surface(color = if (banner == Banner.Offline) MaterialTheme.colorScheme.surfaceVariant
                else DegradedColor.copy(alpha = .12f),modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp,vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text(when(banner) {
                        Banner.Offline -> stringResource(R.string.offline)
                        Banner.TurnOnVpn -> stringResource(R.string.banner_vpn,services.vpnRegistry.selected().displayName)
                        Banner.VpnUnresponsive -> stringResource(R.string.banner_unresponsive)
                        Banner.ServicesDown -> stringResource(R.string.banner_services_down,down)
                        Banner.None -> ""
                    },Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
                    when(banner) {
                        Banner.TurnOnVpn -> TextButton(enabled = !busy,onClick = { onVpn(true) }) { Text(stringResource(R.string.turn_on)) }
                        Banner.VpnUnresponsive -> TextButton(onClick = onRefresh) { Text(stringResource(R.string.retry)) }
                        Banner.ServicesDown -> TextButton(onClick = onHealth) { Text(stringResource(R.string.health)) }
                        else -> Unit
                    }
                }
            }
        }
        HorizontalDivider()
        PullToRefreshBox(isRefreshing = refreshing,onRefresh = onRefresh,modifier = Modifier.weight(1f)) {
            if (config.services.isEmpty()) {
                Text(stringResource(R.string.no_services),Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val grid = config.appearance.layout == Layout.Grid
                val columns = if (grid) max(config.appearance.columns,(maxWidth.value / 240).toInt()).coerceIn(2,5) else 1
                val grouped = if (config.appearance.showGroups) {
                    val named = config.groups.map { it.name to config.services.filter { s -> s.groupId == it.id } }
                    named + listOf(stringResource(R.string.ungrouped) to config.services.filter { s ->
                        config.groups.none { it.id == s.groupId }
                    })
                } else listOf("" to config.services)
                LazyVerticalGrid(columns = GridCells.Fixed(columns),contentPadding = PaddingValues(16.dp,12.dp,16.dp,88.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()) {
                    grouped.filter { it.second.isNotEmpty() }.forEachIndexed { groupIndex, (group,items) ->
                        if (group.isNotEmpty()) item(key = "group:$groupIndex",span = { GridItemSpan(maxLineSpan) }) {
                            Text(group,Modifier.padding(top = 8.dp,bottom = 4.dp),style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(items,key = { it.id }) { service ->
                            ServiceCard(services,service,config.appearance,results[service.checkId]?.up,editOrder,columns,
                                { onOpen(service) },{ onMenu(service) },{ onMove(service.id,it) })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServiceCard(services: AppServices, service: Service, appearance: Appearance, up: Boolean?,
                        editing: Boolean, columns: Int, onOpen: () -> Unit, onMenu: () -> Unit,
                        onMove: (Int) -> Unit) {
    val grid = appearance.layout == Layout.Grid
    val compact = appearance.layout == Layout.Compact
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    val currentMove by rememberUpdatedState(onMove)
    val drag = if (editing) Modifier.pointerInput(service.id,columns) {
        detectDragGesturesAfterLongPress(onDragStart = { dx = 0f; dy = 0f },onDrag = { change,amount ->
            change.consume(); dx += amount.x; dy += amount.y
            if (abs(dy) > threshold) { currentMove(if (dy > 0) columns else -columns); dy = 0f }
            else if (grid && abs(dx) > threshold) { currentMove(if (dx > 0) 1 else -1); dx = 0f }
        })
    } else Modifier
    Surface(shape = MaterialTheme.shapes.medium,color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp,if (editing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = .4f)),
        modifier = Modifier.fillMaxWidth().then(drag).combinedClickable(onClick = if (editing) onMenu else onOpen,
            onLongClick = if (editing) null else onMenu)) {
        if (grid) Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                ServiceIcon(services,service,appearance.iconStyle)
                Spacer(Modifier.weight(1f))
                if (editing) LineIcon(LineGlyph.Drag) else StatusDot(up)
            }
            Text(service.name,maxLines = 2,overflow = TextOverflow.Ellipsis,style = MaterialTheme.typography.titleSmall)
        } else Row(Modifier.padding(if (compact) 12.dp else 16.dp),verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compact) ServiceIcon(services,service,appearance.iconStyle)
            Column(Modifier.weight(1f)) {
                Text(service.name,maxLines = 1,overflow = TextOverflow.Ellipsis,style = MaterialTheme.typography.titleSmall)
                if (!compact) Text(service.url,maxLines = 1,overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (editing) LineIcon(LineGlyph.Drag) else StatusDot(up)
        }
    }
}

@Composable
private fun ServiceIcon(services: AppServices, service: Service, style: IconStyle) {
    var bitmap by remember(service.id,service.iconUrl,service.url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(service.url,service.iconUrl,style) {
        if (style == IconStyle.Favicon) bitmap = runCatching { services.faviconCache.load(service) }.getOrNull()
    }
    val modifier = Modifier.size(36.dp).clip(MaterialTheme.shapes.small)
    if (style == IconStyle.Favicon && bitmap != null) Image(bitmap!!.asImageBitmap(),contentDescription = null,modifier = modifier)
    else Box(modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)),contentAlignment = Alignment.Center) {
        Text(service.name.take(1).uppercase(),style = MaterialTheme.typography.titleMedium,color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun StatusDot(up: Boolean?) {
    val description = stringResource(when(up) { true -> R.string.up; false -> R.string.down; null -> R.string.unknown })
    Box(Modifier.size(8.dp).semantics { contentDescription = description }.background(when(up) { true -> UpColor; false -> DownColor; null -> UnknownColor },
        androidx.compose.foundation.shape.CircleShape))
}
