package com.kyamoun.escale.ui.quality

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.data.ProbeSeries
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.*
import com.kyamoun.escale.ui.home.serviceInventory
import com.kyamoun.escale.ui.home.unavailableLabel
import com.kyamoun.escale.ui.home.ServiceIcon
import com.kyamoun.escale.ui.theme.LocalTheme
import kotlinx.coroutines.delay

enum class ServiceCommand(val label: Int, val icon: LineGlyph) {
    Open(R.string.q_open,LineGlyph.Open), Browser(R.string.open_browser,LineGlyph.Browser),
    App(R.string.open_native,LineGlyph.App), AppInfo(R.string.launcher_app_info,LineGlyph.Info), Recheck(R.string.q_recheck,LineGlyph.Refresh),
    Copy(R.string.copy_url,LineGlyph.Copy), Share(R.string.share_url,LineGlyph.Share),
    Edit(R.string.edit,LineGlyph.Edit), Duplicate(R.string.duplicate_service,LineGlyph.Copy),
    Move(R.string.q_move,LineGlyph.Move), Pin(R.string.pin_dock,LineGlyph.Pin), Shortcut(R.string.shortcut_add,LineGlyph.Add),
    Block(R.string.usage_block,LineGlyph.Hide), Delete(R.string.delete,LineGlyph.Delete),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetails(services: AppServices, config: Config, service: Service, series: ProbeSeries?,
                   linked: HealthResult?, vpnOn: Boolean, vpnBusy: Boolean, onConnectOpen: ()->Unit,
                   onCertificate: (ProbeCertificate?)->Unit, onDismiss: ()->Unit, onAction: (ServiceCommand)->Unit) {
    val isApp = service.kind == ServiceKind.App
    val inventory = serviceInventory(services, service)
    val app = inventory?.appFor(service)
    val appStatus = inventory?.status(service)
    val version by key(app) {
        produceState<String?>(null) {
            value = app?.let { services.launcherApps.details(it)?.version }
        }
    }
    val theme = LocalTheme.current
    val counts by produceState<OpenCounts?>(null,service.id) { value = services.usage.counts(config.activeSetupId, ItemKind.Service,service.id,false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(service.id) { while(true) { now=System.currentTimeMillis(); delay(15_000) } }
    val dash = stringResource(R.string.q_no_value)
    val enabled = config.connectionQuality.enabled && service.probeEnabled
    val selectedVpnConnected by services.automation.verifiedConnection.collectAsStateWithLifecycle(
        initialValue = services.automation.isSelectedVpnConnected())
    val reading = rememberServiceStatus(service, config.activeSetup, series, linked)
    // Offer the VPN when the service failed or is waiting for it.
    val unreachable = reading?.status == ServiceStatus.Down || reading?.status == ServiceStatus.NeedsVpn
    val vpnAction = if (isApp && appStatus != AppStatus.Available) VpnOpenAction.Open else
        vpnOpenAction(config.vpn, service, selectedVpnConnected, config.automation.suggestVpn && unreachable)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(
        SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                ServiceIcon(services,service,theme.theme.iconStyle, app = app)
                Column(Modifier.weight(1f)) {
                    Text(service.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (isApp) {
                        EndpointText(service.appPackage.orEmpty())
                        appStatus.unavailableLabel()?.let { Text(it,style=MaterialTheme.typography.labelMedium) }
                    } else {
                        Box(Modifier.fillMaxWidth().clickable(role = Role.Button,
                            onClickLabel = stringResource(R.string.copy_url)) { onAction(ServiceCommand.Copy) }
                            .heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                            EndpointText(service.url)
                        }
                    }
                }
            }
            val vpnDetails = listOf(
                DetailValue(R.string.needs_vpn,stringResource(if(service.needsVpn) R.string.detail_yes else R.string.detail_no)),
                DetailValue(R.string.vpn_state_now,stringResource(if(vpnOn) R.string.tile_vpn_on else R.string.tile_vpn_off))
            )
            if (isApp) {
                val otherProfile = app?.otherProfile ?: (service.appUserSerial != null && service.appUserSerial != inventory?.personalSerial)
                DetailGrid(listOf(
                    DetailValue(R.string.app_version, version ?: dash),
                    DetailValue(R.string.service_profile, stringResource(if (otherProfile) R.string.service_work_profile else R.string.service_personal_profile))
                ) + vpnDetails)
            }
            if (service.url.isNotBlank()) {
                if (isApp) EndpointText(service.url)
                ServiceDiagnostics(service,config.activeSetup,series,reading,now,onCertificate)
            }
            val check = config.checks.find { it.id==service.checkId }
            DetailGrid(listOf(
                DetailValue(R.string.group,config.groups.find { it.id==service.groupId }?.name ?: stringResource(R.string.ungrouped)),
                DetailValue(R.string.health_check,check?.let {
                    stringResource(R.string.q_desc,it.name,statusName(checkStatus(linked, now).status))
                } ?: stringResource(R.string.none)),
                DetailValue(R.string.opens_90,counts?.count?.toString() ?: dash),
                DetailValue(R.string.last_opened,counts?.last?.let { relative(now,it) } ?: dash)
            ) + if (isApp) emptyList() else vpnDetails)
            if (service.notes.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.service_notes), style = MaterialTheme.typography.labelMedium,
                        color = theme.colors.textMuted)
                    Text(service.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider()
            Column {
                val key=usageKey(ItemKind.Service,service.id)
                val shortcuts = remember { services.serviceShortcuts.supported() }
                val commands = if (isApp) listOfNotNull(ServiceCommand.Open, ServiceCommand.AppInfo, ServiceCommand.Edit,
                    ServiceCommand.Move, ServiceCommand.Pin, ServiceCommand.Shortcut.takeIf { shortcuts },
                    ServiceCommand.Block, ServiceCommand.Delete)
                else ServiceCommand.entries.filter {
                    it != ServiceCommand.AppInfo && it != ServiceCommand.App && (it != ServiceCommand.Shortcut || shortcuts)
                }
                commands.forEach { cmd ->
                    val label = when {
                        cmd == ServiceCommand.Open && vpnAction == VpnOpenAction.TurnOnAndOpen -> R.string.vpn_then_open
                        cmd==ServiceCommand.Pin && key in config.dockKeys() -> R.string.unpin_from_home
                        cmd==ServiceCommand.Block && key in config.blockedSuggestions -> R.string.allow_suggestions
                        cmd==ServiceCommand.Delete && isApp -> R.string.service_remove
                        else -> cmd.label
                    }
                    val available = when (cmd) {
                        ServiceCommand.Open -> vpnAction != VpnOpenAction.TurnOnAndOpen || !vpnBusy
                        ServiceCommand.AppInfo -> appStatus == AppStatus.Available
                        ServiceCommand.Shortcut -> if (isApp) appStatus == AppStatus.Available else WebUrl.isValid(service.url)
                        ServiceCommand.Recheck -> enabled && reading?.status != ServiceStatus.NeedsVpn
                        else -> true
                    }
                    SheetAction(label,cmd.icon,enabled=available,danger=cmd==ServiceCommand.Delete) { onAction(cmd) }
                    if (cmd == ServiceCommand.Open && vpnAction == VpnOpenAction.OfferBoth)
                        SheetAction(R.string.vpn_then_open, LineGlyph.Vpn,
                            enabled = !vpnBusy, onClick = onConnectOpen)
                }
            }
        }
    }
}
