package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.*
import java.net.URI
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(services: AppServices, config: Config, results: Map<String,HealthResult>,
               hasNetwork: Boolean, internetValidated: Boolean, vpnOn: Boolean,
               refreshing: Boolean, busy: Boolean, editOrder: Boolean, banner: Banner,
               onRefresh: () -> Unit, onVpn: (Boolean) -> Unit, onTimer: (Int) -> Unit,
               onHealth: () -> Unit, onOpen: (Service) -> Unit,
               onMenu: (Service) -> Unit, onMove: (String,Int) -> Unit,
               lanRevision: Int = 0, openFailed: Boolean = false) {
    val up = config.checks.count { results[it.id]?.up == true }
    val down = config.checks.count { results[it.id]?.up == false }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val connection = when {
                !hasNetwork -> R.string.offline
                internetValidated -> R.string.internet
                else -> R.string.local_network
            }
            Dot(when { !hasNetwork -> DownColor; internetValidated -> UpColor; else -> DegradedColor })
            Text(stringResource(connection), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.clickable(onClick = onHealth).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.health), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.health_summary, up, config.checks.size),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(services.vpnRegistry.get(config.vpn.provider).displayName,
                            style = MaterialTheme.typography.titleMedium)
                        val state = when {
                            banner == Banner.TurnOnVpn && (down > 0 || openFailed) -> R.string.server_unreachable
                            banner == Banner.TurnOnVpn -> R.string.vpn_suggested
                            vpnOn -> R.string.tile_vpn_on
                            else -> R.string.tile_vpn_off
                        }
                        Text(stringResource(state), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    QuickTimers(busy, onTimer)
                    Button(onClick = { onVpn(!vpnOn) }, enabled = !busy, shape = MaterialTheme.shapes.small,
                        colors = if (vpnOn) ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface) else ButtonDefaults.buttonColors()
                    ) { Text(stringResource(if (vpnOn) R.string.disconnect else R.string.connect)) }
                }
            }
        }
        if (banner == Banner.ServicesDown || banner == Banner.VpnUnresponsive) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dot(if (banner == Banner.ServicesDown) DegradedColor else DownColor)
                Text(if (banner == Banner.ServicesDown) pluralStringResource(R.plurals.services_down, down, down)
                    else stringResource(R.string.banner_unresponsive), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = if (banner == Banner.ServicesDown) onHealth else onRefresh) {
                    Text(stringResource(if (banner == Banner.ServicesDown) R.string.health else R.string.retry))
                }
            }
        }
        HorizontalDivider()
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, enabled = !editOrder,
            modifier = Modifier.weight(1f)) {
            if (config.services.isEmpty()) Text(stringResource(R.string.no_services), Modifier.padding(20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val grid = config.appearance.layout == Layout.Grid
                val columns = if (grid) max(config.appearance.columns, (maxWidth.value / 216).toInt()).coerceIn(2,5) else 1
                val groups = if (config.appearance.showGroups) config.groups.map { it.id to it.name } +
                    (null to stringResource(R.string.ungrouped)) else listOf(null to "")
                val state = rememberLazyGridState()
                val order = rememberServiceReorder(state, config, editOrder, onMove)
                LazyVerticalGrid(columns = GridCells.Fixed(columns), state = state, modifier = Modifier.fillMaxSize().then(order.modifier),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    groups.forEach { (groupId, label) ->
                        val members = if (config.appearance.showGroups) config.services.filter { it.groupId == groupId } else config.services
                        if (members.isNotEmpty() && label.isNotEmpty()) item(key = if (groupId == null) "ungrouped" else "group:$groupId",
                            span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                Text(members.size.toString(), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(members, key = { "service:${it.id}" }) { service ->
                            val index = members.indexOf(service)
                            val before = stringResource(R.string.move_earlier)
                            val after = stringResource(R.string.move_later)
                            val accessibility = if (!editOrder) Modifier else Modifier.semantics {
                                customActions = buildList {
                                    if (index > 0) add(CustomAccessibilityAction(before) { onMove(service.id, -1); true })
                                    if (index < members.lastIndex) add(CustomAccessibilityAction(after) { onMove(service.id, 1); true })
                                }
                            }
                            Column(accessibility.background(if (order.target == service.id) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                .combinedClickable(onClick = { if (editOrder) onMenu(service) else onOpen(service) },
                                    onLongClick = if (editOrder) null else ({ onMenu(service) }))) {
                                ServiceEntry(services, service, config.appearance, results[service.checkId]?.up, editOrder, lanRevision)
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTimers(busy: Boolean, onTimer: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(enabled = !busy, onClick = { open = true }) {
            LineIcon(LineGlyph.Timer, description = stringResource(R.string.quick_timer))
        }
        DropdownMenu(open, { open = false }) {
            listOf(30 to R.string.on_thirty_minutes, 60 to R.string.on_one_hour, 120 to R.string.on_two_hours)
                .forEach { (minutes, label) ->
                    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { open = false; onTimer(minutes) })
                }
        }
    }
}

@Composable
internal fun ServiceEntry(services: AppServices, service: Service, appearance: Appearance, up: Boolean?, editing: Boolean,
                          lanRevision: Int = 0) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val status = stringResource(when(up) { true -> R.string.up; false -> R.string.down; null -> R.string.unknown })
    val indicator: @Composable () -> Unit = {
        if (editing) LineIcon(LineGlyph.Drag) else Dot(when(up) { true -> UpColor; false -> DownColor; null -> UnknownColor },
            Modifier.semantics { contentDescription = status })
    }
    if (appearance.layout == Layout.Grid) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ServiceIcon(services, service, appearance.iconStyle, lanRevision)
                Spacer(Modifier.weight(1f))
                indicator()
            }
            Text(service.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            val endpoint = remember(service.url) { URI(service.url).let { if (it.port < 0) it.host else "${it.host}:${it.port}" } }
            Text(endpoint.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = muted)
        }
    } else {
        val compact = appearance.layout == Layout.Compact
        Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 64.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compact) ServiceIcon(services, service, appearance.iconStyle, lanRevision)
            Column(Modifier.weight(1f)) {
                Text(service.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                if (!compact) Text(service.url, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = muted)
            }
            indicator()
        }
    }
}

@Composable
internal fun ServiceIcon(services: AppServices, service: Service, style: IconStyle, lanRevision: Int = 0) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, service.url, service.iconUrl, style, lanRevision) {
        value = null
        value = if (style == IconStyle.Favicon) services.faviconCache.load(service) else null
    }
    val modifier = Modifier.size(28.dp).clip(MaterialTheme.shapes.extraSmall)
    val image = bitmap
    if (style == IconStyle.Favicon && image != null) Image(image.asImageBitmap(), contentDescription = null,
        modifier = modifier, colorFilter = faviconInk)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Text(service.name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(color, CircleShape))
}

private val faviconInk = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
