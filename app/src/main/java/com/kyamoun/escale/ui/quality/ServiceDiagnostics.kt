package com.kyamoun.escale.ui.quality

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
import com.kyamoun.escale.R
import com.kyamoun.escale.data.ProbeSeries
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.DetailGrid
import com.kyamoun.escale.ui.components.DetailValue
import com.kyamoun.escale.ui.theme.LocalTheme
import kotlin.math.roundToInt

@Composable
internal fun ServiceDiagnostics(
    service: Service, setup: Setup, series: ProbeSeries?, reading: StatusReading?, now: Long,
    onCertificate: (ProbeCertificate?) -> Unit,
) {
    val samples = series?.takeIf { it.url==service.url }?.samples.orEmpty()
    val last = samples.lastOrNull()
    val theme = LocalTheme.current
    val dash = stringResource(R.string.q_no_value)
    fun ms(value: Number?) = value?.toDouble()?.roundToInt()?.toString() ?: dash
    if (reading != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusMark(reading.status, size = 10)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(statusName(reading.status), style = MaterialTheme.typography.titleSmall)
            Text(statusDetail(reading, now), style = MaterialTheme.typography.bodyMedium, color = theme.colors.textMuted)
        }
    }
    ProbeCertificateControl(service, last, onCertificate)
    if (last == null || reading?.status == ServiceStatus.NeedsVpn || reading?.reason == StatusReason.ChecksOff) return
    val window = probeWindow(samples, now)
    val median = window.filter { it.answered }.mapNotNull { it.latencyMs }.sorted().let { sorted ->
        if (sorted.isEmpty()) null else (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0
    }
    DetailGrid(buildList {
        add(DetailValue(R.string.q_last_ms, ms(last.latencyMs?.takeIf { last.answered })))
        add(DetailValue(R.string.q_median, ms(median)))
        add(DetailValue(R.string.status_answered_label, if (window.isEmpty()) dash
            else stringResource(R.string.status_answered_value, window.count { it.answered }, window.size)))
        add(DetailValue(R.string.q_last_checked, relative(now, last.time)))
        add(DetailValue(R.string.status_since, series?.takeIf { it.url==service.url }?.let { relative(now, it.changedAt) } ?: dash))
        add(DetailValue(R.string.q_route,with(last.route) {
            stringResource(R.string.q_desc,stringResource(if(vpn) R.string.q_via_vpn else R.string.q_direct),
                stringResource(when(network) {
                    LinkNetwork.Wifi -> R.string.q_wifi; LinkNetwork.Cellular -> R.string.q_cellular
                    LinkNetwork.None -> R.string.offline; LinkNetwork.Other -> R.string.q_other
                }))
        }))
        add(DetailValue(R.string.q_ip,last.ip ?: dash))
        add(DetailValue(R.string.http_code,last.httpCode?.toString() ?: dash, (last.httpCode ?: 0) >= 500))
        val days = last.certificateExpires?.let { Math.floorDiv(it-now,86_400_000L) }
        if (days!=null) add(DetailValue(R.string.q_cert,stringResource(R.string.q_days,days),days<14))
    })
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.latency_history), style = MaterialTheme.typography.labelMedium,
            color = theme.colors.textMuted)
        Sparkline(samples)
    }
}
