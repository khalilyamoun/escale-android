package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ProbeSeries
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.DetailGrid
import com.kyamoun.badboud.ui.components.DetailValue
import com.kyamoun.badboud.ui.theme.LocalTheme
import kotlin.math.roundToInt

@Composable
internal fun ServiceDiagnostics(
    service: Service, settings: QualitySettings, series: ProbeSeries?, now: Long,
    onCertificate: (ProbeCertificate?) -> Unit,
) {
    val samples = series?.takeIf { it.url==service.url }?.samples.orEmpty()
    val stats = remember(samples,settings,service.probeEnabled) {
        qualitySummary(samples,settings,service.probeEnabled)
    }
    val last = samples.lastOrNull()
    val enabled = settings.enabled && service.probeEnabled
    val theme = LocalTheme.current
    val dash = stringResource(R.string.q_no_value)
    fun ms(value: Number?) = value?.toDouble()?.roundToInt()?.toString() ?: dash
    val status = when {
        !enabled -> stringResource(R.string.q_disabled)
        last == null -> stringResource(R.string.q_waiting)
        else -> levelName(stats.level)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QualityIndicator(service, settings, series)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(status, style = MaterialTheme.typography.titleSmall)
            if (enabled && last != null) {
                val result = last.httpCode?.let { stringResource(R.string.q_reachable_http, it) }
                    ?: probeErrorText(last.error)
                Text(result, style = MaterialTheme.typography.bodyMedium, color = theme.colors.textMuted)
            }
        }
    }
    ProbeCertificateControl(service, last, onCertificate)
    if (last == null) return
    DetailGrid(buildList {
        add(DetailValue(R.string.q_last_ms,ms(last.latencyMs)))
        add(DetailValue(R.string.q_median,ms(stats.median)))
        add(DetailValue(R.string.q_p95,ms(stats.p95)))
        add(DetailValue(R.string.q_jitter,ms(stats.jitter)))
        add(DetailValue(R.string.q_success10,stats.success10?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: dash))
        add(DetailValue(R.string.q_success50,stats.success50?.let { stringResource(R.string.q_percent,it.roundToInt()) } ?: dash))
        add(DetailValue(R.string.q_last_checked,relative(now,last.time)))
        add(DetailValue(R.string.q_last_change,series?.takeIf { it.url==service.url }?.let { relative(now,it.changedAt) } ?: dash))
        add(DetailValue(R.string.q_route,with(last.route) {
            stringResource(R.string.q_desc,stringResource(if(vpn) R.string.q_via_vpn else R.string.q_direct),
                stringResource(when(network) {
                    LinkNetwork.Wifi -> R.string.q_wifi; LinkNetwork.Cellular -> R.string.q_cellular
                    LinkNetwork.None -> R.string.offline; LinkNetwork.Other -> R.string.q_other
                }))
        }))
        add(DetailValue(R.string.q_ip,last.ip ?: dash))
        add(DetailValue(R.string.http_code,last.httpCode?.toString() ?: dash))
        val days = last.certificateExpires?.let { Math.floorDiv(it-now,86_400_000L) }
        if (days!=null) add(DetailValue(R.string.q_cert,stringResource(R.string.q_days,days),days<14))
    })
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.latency_history), style = MaterialTheme.typography.labelMedium,
            color = theme.colors.textMuted)
        Sparkline(samples)
    }
}
