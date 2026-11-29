package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ProbeSeries
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.home.ServiceIcon
import com.kyamoun.badboud.ui.theme.LocalTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class ServiceCommand(val label: Int, val icon: LineGlyph) {
    Open(R.string.q_open,LineGlyph.Open), Browser(R.string.open_browser,LineGlyph.Browser),
    App(R.string.open_native,LineGlyph.App), Recheck(R.string.q_recheck,LineGlyph.Refresh),
    Copy(R.string.copy_url,LineGlyph.Copy), Share(R.string.share_url,LineGlyph.Share),
    Edit(R.string.edit,LineGlyph.Edit), Duplicate(R.string.duplicate_service,LineGlyph.Copy),
    Move(R.string.q_move,LineGlyph.Move), Pin(R.string.pin_dock,LineGlyph.Pin),
    Block(R.string.usage_block,LineGlyph.Hide), Delete(R.string.delete,LineGlyph.Delete),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetails(services: AppServices, config: Config, service: Service, series: ProbeSeries?,
                   linked: HealthResult?, vpnOn: Boolean, vpnBusy: Boolean, onConnectOpen: ()->Unit,
                   onCertificate: (ProbeCertificate?)->Unit, onDismiss: ()->Unit, onAction: (ServiceCommand)->Unit) {
    val samples = series?.takeIf { it.url==service.url }?.samples.orEmpty()
    val stats = remember(samples,config.connectionQuality,service.probeEnabled) {
        qualitySummary(samples,config.connectionQuality,service.probeEnabled)
    }
    val last = samples.lastOrNull()
    val enabled = config.connectionQuality.enabled && service.probeEnabled
    val theme = LocalTheme.current
    val counts by produceState<OpenCounts?>(null,service.id) { value = services.usage.counts(ItemKind.Service,service.id,false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(last) { while(true) { now=System.currentTimeMillis(); delay(15_000) } }
    val dash = stringResource(R.string.q_no_value)
    fun ms(value: Number?) = value?.toDouble()?.roundToInt()?.toString() ?: dash
    val status = when {
        !enabled -> stringResource(R.string.q_disabled)
        last == null -> stringResource(R.string.q_waiting)
        last.httpCode != null -> stringResource(R.string.q_reachable_http,last.httpCode)
        else -> stringResource(R.string.q_failed,probeErrorText(last.error))
    }
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                ServiceIcon(services,service,theme.theme.iconStyle)
                Column(Modifier.weight(1f)) {
                    Text(service.name,style=MaterialTheme.typography.titleLarge)
                    Text(service.url,Modifier.clickable(onClickLabel=stringResource(R.string.copy_url)) { onAction(ServiceCommand.Copy) }
                        .padding(vertical=4.dp),maxLines=1,overflow=TextOverflow.MiddleEllipsis,
                        style=MaterialTheme.typography.bodySmall,color=theme.colors.textMuted)
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                QualityIndicator(service,config.connectionQuality,series)
                Text(levelName(stats.level),style=MaterialTheme.typography.titleSmall)
            }
            Text(status,style=MaterialTheme.typography.bodyMedium)
            ProbeCertificateControl(service,last,onCertificate)
            if (!vpnOn && config.vpn.required && config.vpn.provider!=VpnProviderId.None && service.needsVpn &&
                (stats.level == QualityLevel.Unreachable || linked?.up == false)) {
                SheetAction(R.string.vpn_then_open,LineGlyph.Vpn,enabled=!vpnBusy,onClick=onConnectOpen)
            }
            DetailGrid(buildList {
                add(DetailValue(R.string.q_last_ms,ms(last?.latencyMs)))
                add(DetailValue(R.string.q_median,ms(stats.median)))
                add(DetailValue(R.string.q_p95,ms(stats.p95)))
                add(DetailValue(R.string.q_jitter,ms(stats.jitter)))
                add(DetailValue(R.string.q_success10,stats.success10?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: dash))
                add(DetailValue(R.string.q_success50,stats.success50?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: dash))
                add(DetailValue(R.string.q_last_checked,last?.let { relative(now,it.time) } ?: dash))
                add(DetailValue(R.string.q_last_change,series?.takeIf { it.url==service.url }?.let { relative(now,it.changedAt) } ?: dash))
                add(DetailValue(R.string.q_route,last?.let {
                    stringResource(R.string.q_desc,stringResource(if(it.route.vpn) R.string.q_via_vpn else R.string.q_direct),
                        stringResource(when(it.route.network) {
                            LinkNetwork.Wifi -> R.string.q_wifi; LinkNetwork.Cellular -> R.string.q_cellular
                            LinkNetwork.None -> R.string.offline; LinkNetwork.Other -> R.string.q_other
                        }))
                } ?: dash))
                add(DetailValue(R.string.q_ip,last?.ip ?: dash))
                add(DetailValue(R.string.http_code,last?.httpCode?.toString() ?: dash))
                val days = last?.certificateExpires?.let { Math.floorDiv(it-now,86_400_000L) }
                if (days!=null) add(DetailValue(R.string.q_cert,stringResource(R.string.q_days,days),days<14))
            })
            if (samples.isNotEmpty()) {
                Text(stringResource(R.string.latency_history),style=MaterialTheme.typography.labelMedium,color=theme.colors.textMuted)
                Sparkline(samples)
            }
            HorizontalDivider()
            val check = config.checks.find { it.id==service.checkId }
            DetailGrid(listOf(
                DetailValue(R.string.group,config.groups.find { it.id==service.groupId }?.name ?: stringResource(R.string.ungrouped)),
                DetailValue(R.string.health_check,check?.let {
                    stringResource(R.string.q_desc,it.name,stringResource(when(linked?.up) {
                        true -> R.string.up; false -> R.string.down; null -> R.string.unknown }))
                } ?: stringResource(R.string.none)),
                DetailValue(R.string.opens_90,counts?.count?.toString() ?: dash),
                DetailValue(R.string.last_opened,counts?.last?.let { relative(now,it) } ?: dash),
                DetailValue(R.string.needs_vpn,stringResource(if(service.needsVpn) R.string.detail_yes else R.string.detail_no)),
                DetailValue(R.string.vpn_state_now,stringResource(if(vpnOn) R.string.tile_vpn_on else R.string.tile_vpn_off))
            ))
            if (service.notes.isNotBlank()) {
                Text(stringResource(R.string.service_notes),style=MaterialTheme.typography.labelMedium,color=theme.colors.textMuted)
                Text(service.notes,style=MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
            Column {
                val key=usageKey(ItemKind.Service,service.id)
                ServiceCommand.entries.filter { it!=ServiceCommand.App || !service.appPackage.isNullOrBlank() }.forEach { cmd ->
                    val label = when {
                        cmd==ServiceCommand.Pin && key in config.dockKeys() -> R.string.unpin_from_home
                        cmd==ServiceCommand.Block && key in config.privacy.blocked -> R.string.allow_suggestions
                        else -> cmd.label
                    }
                    SheetAction(label,cmd.icon,enabled=cmd!=ServiceCommand.Recheck || enabled,
                        danger=cmd==ServiceCommand.Delete) { onAction(cmd) }
                }
            }
        }
    }
}
