package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.*
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(services: AppServices, config: Config, results: Map<String,HealthResult>,
               hasNetwork: Boolean, internetValidated: Boolean, vpnOn: Boolean,
               refreshing: Boolean, busy: Boolean, editOrder: Boolean, banner: Banner,
               onRefresh: () -> Unit, onVpn: (Boolean) -> Unit, onTimer: (Int) -> Unit,
               onHealth: () -> Unit, onOpen: (Service) -> Unit,
               onMenu: (Service) -> Unit, onEditOrder: (Boolean) -> Unit,
               lanRevision: Int = 0, openFailed: Boolean = false,
               onMoveMenu: (Service) -> Unit, onUndo: (() -> Unit) -> Unit,
               qualityIndicator: @Composable (Service) -> Unit,
               suggestionsTop: @Composable () -> Unit, suggestionsAboveDock: @Composable () -> Unit) {
    // A disappearing banner would move the grid under a stationary finger.
    var heldBanner by remember { mutableStateOf<Banner?>(null) }
    val shownBanner = heldBanner ?: banner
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
                            shownBanner == Banner.TurnOnVpn && (down > 0 || openFailed) -> R.string.server_unreachable
                            shownBanner == Banner.TurnOnVpn -> R.string.vpn_suggested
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
        if (shownBanner == Banner.ServicesDown || shownBanner == Banner.VpnUnresponsive) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dot(if (shownBanner == Banner.ServicesDown) DegradedColor else DownColor)
                Text(if (shownBanner == Banner.ServicesDown) pluralStringResource(R.plurals.services_down, down, down)
                    else stringResource(R.string.banner_unresponsive), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium)
                TextAction(onClick = if (shownBanner == Banner.ServicesDown) onHealth else onRefresh) {
                    Text(stringResource(if (shownBanner == Banner.ServicesDown) R.string.health else R.string.retry))
                }
            }
        }
        HorizontalDivider()
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, enabled = !editOrder,
            modifier = Modifier.weight(1f)) {
            HomeGrid(services, config, results, editOrder, onEditOrder, onOpen, onMenu,
                onMoveMenu, onUndo, qualityIndicator, lanRevision, suggestionsTop, suggestionsAboveDock,
                onDragging = { heldBanner = if (it) banner else null })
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
                          lanRevision: Int = 0, qualityIndicator: (@Composable (Service) -> Unit)? = null, sample: Boolean = false) {
    val dense = LocalTheme.current.compact
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val inventory = serviceInventory(services, service)
    val app = inventory?.appFor(service)
    val unavailable = inventory?.status(service).unavailableLabel()
    val row = Modifier.fillMaxWidth().alpha(if (unavailable == null) 1f else .65f)
    val subtitle = unavailable ?: service.url.ifBlank { service.appPackage.orEmpty() }
    val status = stringResource(when(up) { true -> R.string.up; false -> R.string.down; null -> R.string.unknown })
    val indicator: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (qualityIndicator != null) qualityIndicator(service)
            else if (service.qualitySource != null) Dot(when (up) { true -> UpColor; false -> DownColor; null -> UnknownColor },
                Modifier.semantics { contentDescription = status })
            if (editing) LineIcon(LineGlyph.Drag)
        }
    }
    if (appearance.layout == Layout.Grid) {
        Column(row.padding(vertical = if (dense) 8.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ServiceIcon(services, service, appearance.iconStyle, lanRevision, sample = sample, app = app)
                Spacer(Modifier.weight(1f))
                indicator()
            }
            Text(service.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            val endpoint = remember(service.url) {
                if (service.url.isBlank()) null else URI(service.url).let { if (it.port < 0) it.host else "${it.host}:${it.port}" }
            }
            Text(unavailable ?: endpoint ?: subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = muted)
        }
    } else {
        val compact = appearance.layout == Layout.Compact
        Row(row.heightIn(min = if (compact) 48.dp else if (dense) 56.dp else 64.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compact || service.kind == ServiceKind.App)
                ServiceIcon(services, service, appearance.iconStyle, lanRevision, sample = sample, app = app)
            Column(Modifier.weight(1f)) {
                Text(service.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                if (!compact || unavailable != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = muted)
            }
            indicator()
        }
    }
}

@Composable
internal fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(color, CircleShape))
}
