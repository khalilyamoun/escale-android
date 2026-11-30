package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
               suggestionsTop: @Composable () -> Unit, suggestionsAboveDock: @Composable () -> Unit,
               highlightId: String? = null, onHighlightShown: () -> Unit = {}) {
    // A disappearing banner would move the grid under a stationary finger.
    var heldBanner by remember { mutableStateOf<Banner?>(null) }
    val shownBanner = heldBanner ?: banner
    val up = config.checks.count { results[it.id]?.up == true }
    val down = config.checks.count { results[it.id]?.up == false }
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val connection = when {
                    !hasNetwork -> R.string.offline
                    internetValidated -> R.string.internet
                    else -> R.string.local_network
                }
                Dot(when { !hasNetwork -> DownColor; internetValidated -> UpColor; else -> DegradedColor })
                Text(stringResource(connection), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.clickable(role = Role.Button, onClick = onHealth).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.health), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.health_summary, up, config.checks.size), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
                val state = when {
                    shownBanner == Banner.TurnOnVpn && (down > 0 || openFailed) -> R.string.server_unreachable
                    shownBanner == Banner.TurnOnVpn -> R.string.vpn_suggested
                    vpnOn -> R.string.tile_vpn_on
                    else -> R.string.tile_vpn_off
                }
                VpnControl(services.vpnRegistry.get(config.vpn.provider).displayName, stringResource(state),
                    vpnOn, busy, { onVpn(!vpnOn) }, onTimer)
            }
            if (shownBanner == Banner.ServicesDown || shownBanner == Banner.VpnUnresponsive) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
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
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Keep the directory reachable even if the VPN panel grows taller than a landscape window.
        val scrollHeader = maxHeight < 360.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize()) {
            if (!scrollHeader) Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { header() }
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, enabled = !editOrder,
                modifier = Modifier.weight(1f)) {
                HomeGrid(services, config, editOrder, onEditOrder, onOpen, onMenu,
                    onMoveMenu, onUndo, qualityIndicator, lanRevision, suggestionsTop, suggestionsAboveDock,
                    statusHeader = if (scrollHeader) header else null, highlightId = highlightId, onHighlightShown = onHighlightShown,
                    onDragging = { heldBanner = if (it) banner else null })
            }
        }
    }
}

@Composable
private fun VpnControl(provider: String, state: String, vpnOn: Boolean, busy: Boolean,
                       onToggle: () -> Unit, onTimer: (Int) -> Unit) {
    val label: @Composable () -> Unit = {
        Text(provider, style = MaterialTheme.typography.titleMedium)
        Text(state, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val controls: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            QuickTimers(busy, onTimer)
            Button(onClick = onToggle, enabled = !busy, shape = MaterialTheme.shapes.small,
                colors = if (vpnOn) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface) else ButtonDefaults.buttonColors()
            ) { Text(stringResource(if (vpnOn) R.string.disconnect else R.string.connect)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (maxWidth < 288.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column { label() }
                controls()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { label() }
                controls()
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
internal fun ServiceEntry(services: AppServices, service: Service, appearance: Appearance, editing: Boolean,
                          lanRevision: Int = 0, qualityIndicator: @Composable (Service) -> Unit, sample: Boolean = false) {
    val dense = LocalTheme.current.compact
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val inventory = serviceInventory(services, service)
    val app = inventory?.appFor(service)
    val unavailable = inventory?.status(service).unavailableLabel()
    val row = Modifier.fillMaxWidth()
    val nameColor = if (unavailable != null) muted else MaterialTheme.colorScheme.onSurface
    val endpointOrPackage = service.url.ifBlank { service.appPackage.orEmpty() }
    val showAddress = appearance.showAddresses && service.showAddress
    val indicator: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            qualityIndicator(service)
            if (editing) LineIcon(LineGlyph.Drag)
        }
    }
    if (appearance.layout == Layout.Grid) {
        Column(row.padding(vertical = if (dense) 8.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ServiceIcon(services, service, appearance.iconStyle, lanRevision, sample = sample, app = app, unavailable = unavailable != null)
                Spacer(Modifier.weight(1f))
                indicator()
            }
            Text(service.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = nameColor)
            val endpoint = remember(service.url) {
                if (service.url.isBlank()) null else URI(service.url).let { if (it.port < 0) it.host else "${it.host}:${it.port}" }
            }
            if (unavailable == null) { if (showAddress) EndpointText(endpoint ?: endpointOrPackage) }
            else Text(unavailable, style = MaterialTheme.typography.labelMedium, color = muted)
        }
    } else {
        val compact = appearance.layout == Layout.Compact
        Row(row.heightIn(min = if (compact) 48.dp else if (dense) 56.dp else 64.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compact || service.kind == ServiceKind.App)
                ServiceIcon(services, service, appearance.iconStyle, lanRevision, sample = sample, app = app, unavailable = unavailable != null)
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(service.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = nameColor)
                if (unavailable != null) Text(unavailable, style = MaterialTheme.typography.labelMedium, color = muted)
                else if (!compact && showAddress) EndpointText(endpointOrPackage)
            }
            indicator()
        }
    }
}

@Composable
internal fun Dot(color: Color, modifier: Modifier = Modifier) {
    val theme = LocalTheme.current
    val edge = if (color == theme.colors.accent && color != theme.actionText)
        Modifier.border(1.dp, theme.actionText, CircleShape)
    else Modifier
    Box(modifier.size(8.dp).background(color, CircleShape).then(edge))
}
