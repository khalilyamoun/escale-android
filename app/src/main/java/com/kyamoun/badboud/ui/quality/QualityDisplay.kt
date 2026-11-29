package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ProbeSeries
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.theme.LocalTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable private fun levelName(level: QualityLevel) = stringResource(when(level) {
    QualityLevel.VeryGood -> R.string.q_very_good; QualityLevel.Good -> R.string.q_good
    QualityLevel.Average -> R.string.q_average; QualityLevel.Bad -> R.string.q_bad
    QualityLevel.VeryBad -> R.string.q_very_bad; QualityLevel.Unreachable -> R.string.q_unreachable
    QualityLevel.Unknown -> R.string.unknown
})

@Composable
fun QualityIndicator(service: Service, settings: QualitySettings, series: ProbeSeries?) {
    val samples = series?.takeIf { it.url == service.url }?.samples.orEmpty()
    val level = remember(samples, settings, service.probeEnabled) { qualitySummary(samples,settings,service.probeEnabled).level }
    val colors = LocalTheme.current.colors
    val ink = when(level) {
        QualityLevel.VeryGood -> colors.qualityVeryGood; QualityLevel.Good -> colors.qualityGood
        QualityLevel.Average -> colors.qualityAverage; QualityLevel.Bad -> colors.qualityBad
        QualityLevel.VeryBad -> colors.qualityVeryBad; QualityLevel.Unreachable -> colors.unreachable
        QualityLevel.Unknown -> colors.statusUnknown
    }
    val ms = samples.lastOrNull()?.latencyMs?.takeIf { settings.enabled && service.probeEnabled }
    val description = if (ms == null) stringResource(R.string.q_desc,service.name,levelName(level))
        else stringResource(R.string.q_desc_ms,service.name,levelName(level),ms)
    Canvas(Modifier.size(if (level == QualityLevel.Unreachable) 10.dp else 8.dp)
        .semantics { contentDescription = description }) {
        val width = 1.5.dp.toPx()
        when(level) {
            QualityLevel.Unreachable -> {
                drawLine(ink,Offset(width,width),Offset(size.width-width,size.height-width),width)
                drawLine(ink,Offset(size.width-width,width),Offset(width,size.height-width),width)
            }
            QualityLevel.Unknown -> drawCircle(ink,size.minDimension/2-width/2,style = Stroke(width))
            else -> drawCircle(ink)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetails(service: Service, settings: QualitySettings, series: ProbeSeries?, check: HealthCheck?,
                   linked: HealthResult?, onDismiss: () -> Unit, onRecheck: () -> Unit, onOpen: () -> Unit,
                   onBrowser: () -> Unit, onCopy: () -> Unit, onEdit: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    val samples = series?.takeIf { it.url == service.url }?.samples.orEmpty()
    val stats = remember(samples,settings,service.probeEnabled) { qualitySummary(samples,settings,service.probeEnabled) }
    val last = samples.lastOrNull()
    val enabled = settings.enabled && service.probeEnabled
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(last) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val unknown = stringResource(R.string.q_no_value)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(service.name,style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QualityIndicator(service,settings,series)
                Text(levelName(stats.level),style = MaterialTheme.typography.titleMedium)
            }
            val status = when {
                !enabled -> stringResource(R.string.q_disabled)
                last == null -> stringResource(R.string.q_waiting)
                last.httpCode != null -> stringResource(R.string.q_reachable_http,last.httpCode)
                else -> stringResource(R.string.q_failed,stringResource(when(last.error) {
                    ProbeError.Dns -> R.string.q_dns; ProbeError.Refused -> R.string.q_refused
                    ProbeError.Tls -> R.string.q_tls; ProbeError.Timeout -> R.string.q_timeout
                    ProbeError.Route -> R.string.q_route_error; else -> R.string.q_io
                }))
            }
            Text(status)
            if (samples.isNotEmpty()) Sparkline(samples)
            fun latency(n: Number?) = n?.toDouble()?.roundToInt()?.toString()
            Metric(R.string.q_last_ms,latency(last?.latencyMs) ?: unknown)
            Metric(R.string.q_median,latency(stats.median) ?: unknown)
            Metric(R.string.q_p95,latency(stats.p95) ?: unknown)
            Metric(R.string.q_jitter,latency(stats.jitter) ?: unknown)
            Metric(R.string.q_success10, stats.success10?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: unknown)
            Metric(R.string.q_success50, stats.success50?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: unknown)
            Metric(R.string.q_last_checked,last?.let { relative(now,it.time) } ?: unknown)
            Metric(R.string.q_last_change,series?.takeIf { it.url == service.url }?.let { relative(now,it.changedAt) } ?: unknown)
            last?.run {
                val vpn = stringResource(if (route.vpn) R.string.q_via_vpn else R.string.q_direct)
                val network = stringResource(when(route.network) { LinkNetwork.Wifi -> R.string.q_wifi
                    LinkNetwork.Cellular -> R.string.q_cellular; LinkNetwork.None -> R.string.offline; LinkNetwork.Other -> R.string.q_other })
                Metric(R.string.q_route, stringResource(R.string.q_desc,vpn,network))
                Metric(R.string.q_ip,ip ?: unknown)
                certificateExpires?.let {
                    val days = Math.floorDiv(it-now,86_400_000L)
                    Metric(R.string.q_cert,stringResource(R.string.q_days,days),warning = days < 14)
                }
            }
            if (check != null) {
                val result = stringResource(when (linked?.up) { true -> R.string.up; false -> R.string.down; else -> R.string.unknown })
                Metric(R.string.health_check, stringResource(R.string.q_desc, check.name,result))
            }
            HorizontalDivider()
            val actions = listOf(R.string.q_recheck to onRecheck,R.string.q_open to onOpen,
                R.string.open_browser to onBrowser,R.string.copy_url to onCopy,R.string.edit to onEdit,
                R.string.q_move to onMove,R.string.delete to onDelete)
            actions.chunked(2).forEach { pair ->
                Row {
                    pair.forEach { (label,action) -> TextAction(onClick=action, enabled=label!=R.string.q_recheck || enabled,
                        modifier=Modifier.weight(1f)) { Text(stringResource(label)) } }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable private fun relative(now: Long, then: Long): String {
    val minutes = ((now-then)/60_000).coerceAtLeast(0)
    return when {
        minutes == 0L -> stringResource(R.string.q_now)
        minutes < 60 -> stringResource(R.string.q_minutes_ago,minutes)
        minutes < 1440 -> stringResource(R.string.q_hours_ago,minutes/60)
        else -> stringResource(R.string.q_days_ago,minutes/1440)
    }
}
@Composable private fun Metric(label: Int, value: String, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label),Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
        Text(value,style = MaterialTheme.typography.bodySmall,color = if(warning) LocalTheme.current.colors.warning
            else MaterialTheme.colorScheme.onSurface)
    }
}
@Composable private fun Sparkline(samples: List<Probe>) {
    val colors = LocalTheme.current.colors
    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
        val peak = (samples.mapNotNull { it.latencyMs }.maxOrNull() ?: 1L).coerceAtLeast(1)
        var previous: Offset? = null
        samples.forEachIndexed { i,p ->
            val x = 2.dp.toPx() + (size.width-4.dp.toPx()) * i / (samples.size-1).coerceAtLeast(1)
            if (p.latencyMs == null) {
                drawLine(colors.unreachable,Offset(x,size.height-6.dp.toPx()),Offset(x,size.height),2.dp.toPx())
                previous = null
            } else {
                val point = Offset(x,2.dp.toPx() + (size.height-4.dp.toPx()) * (1f-p.latencyMs.toFloat()/peak))
                previous?.let { drawLine(colors.accent,it,point,1.5.dp.toPx()) } ?: drawCircle(colors.accent,1.5.dp.toPx(),point)
                previous = point
            }
        }
    }
}
