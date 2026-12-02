package com.kyamoun.escale.ui.quality

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.kyamoun.escale.data.ProbeSeries
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.theme.LocalTheme
import kotlin.math.roundToLong

/** The VPN state and a clock that ticks, so marks age into unknown without a new probe. */
data class StatusClock(val vpnUpSetups: Set<String>?, val now: Long) {
    /** Null outside the app (previews and screenshots) treats every setup's VPN as on. */
    fun vpnUp(setupId: String) = vpnUpSetups?.contains(setupId) ?: true
}

val LocalStatusClock = compositionLocalOf { StatusClock(vpnUpSetups = null, now = System.currentTimeMillis()) }

@Composable
fun StatusClockProvider(services: AppServices, content: @Composable () -> Unit) {
    val vpnUp by services.automation.vpnUp.collectAsStateWithLifecycle(initialValue = services.automation.vpnUpSetups())
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    CompositionLocalProvider(LocalStatusClock provides StatusClock(vpnUp, now), content = content)
}

@Composable internal fun statusName(status: ServiceStatus) = stringResource(when (status) {
    ServiceStatus.Up -> R.string.status_up
    ServiceStatus.Slow -> R.string.status_slow
    ServiceStatus.Down -> R.string.status_down
    ServiceStatus.Unknown -> R.string.status_unknown
    ServiceStatus.NeedsVpn -> R.string.status_needs_vpn
})

/** One line that says why: the latency, the failure, or why there is no answer to give. */
@Composable internal fun statusDetail(reading: StatusReading, now: Long): String = when (reading.reason) {
    StatusReason.Answering -> reading.medianMs?.let { stringResource(R.string.status_answering, it.roundToLong()) }
        ?: stringResource(R.string.status_check_up)
    StatusReason.SlowReplies -> stringResource(R.string.status_slow_replies, seconds(reading.medianMs ?: 0.0))
    StatusReason.Unstable -> stringResource(R.string.status_unstable, reading.window - reading.answered, reading.window)
    StatusReason.NoReply -> reading.last?.let { stringResource(R.string.status_no_reply, probeErrorText(it.error)) }
        ?: stringResource(R.string.status_check_down)
    StatusReason.ServerError -> reading.last?.httpCode?.let { stringResource(R.string.status_server_error, it) }
        ?: stringResource(R.string.status_check_down)
    StatusReason.Waiting -> stringResource(R.string.status_waiting)
    StatusReason.Confirming -> stringResource(R.string.status_confirming)
    StatusReason.Stale -> reading.checkedAt?.let { stringResource(R.string.status_stale, relative(now, it)) }
        ?: stringResource(R.string.status_waiting)
    StatusReason.ChecksOff -> stringResource(R.string.status_checks_off)
    StatusReason.VpnOff -> stringResource(R.string.status_vpn_off)
}

private fun seconds(ms: Double) = if (ms < 10_000) "%.1f s".format(ms / 1000) else "${(ms / 1000).roundToLong()} s"

@Composable
fun rememberServiceStatus(service: Service, setup: Setup, series: ProbeSeries?, linked: HealthResult?): StatusReading? {
    val clock = LocalStatusClock.current
    val samples = series?.takeIf { it.url == service.url && it.configuredPin == service.probeCertificate }?.samples.orEmpty()
    return remember(service, setup.connectionQuality, setup.vpn, samples, linked, clock) {
        serviceStatus(service, setup, samples, linked, clock.vpnUp(setup.id), clock.now)
    }
}

@Composable
fun QualityIndicator(service: Service, setup: Setup, series: ProbeSeries?, linked: HealthResult? = null) {
    val reading = rememberServiceStatus(service, setup, series, linked) ?: return
    StatusMark(reading.status, stringResource(R.string.q_desc, service.name, statusName(reading.status)))
}

@Composable
internal fun statusColor(status: ServiceStatus): Color {
    val colors = LocalTheme.current.colors
    return when (status) {
        ServiceStatus.Up -> colors.qualityVeryGood
        ServiceStatus.Slow -> colors.qualityBad
        ServiceStatus.Down -> colors.unreachable
        ServiceStatus.Unknown, ServiceStatus.NeedsVpn -> colors.statusUnknown
    }
}

/** Shapes carry the state for color-blind readers: dot, half dot, cross, ring. */
@Composable
internal fun StatusMark(status: ServiceStatus, description: String? = null, size: Int = 8) {
    val ink = statusColor(status)
    val semantics = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(Modifier.size(size.dp).then(semantics)) {
        val width = 1.5.dp.toPx()
        val radius = this.size.minDimension / 2 - width / 2
        when (status) {
            ServiceStatus.Up -> drawCircle(ink)
            ServiceStatus.Slow -> {
                drawCircle(ink, radius, style = Stroke(width))
                drawArc(ink, 90f, 180f, true, Offset.Zero, Size(this.size.width, this.size.height))
            }
            ServiceStatus.Down -> {
                val inset = width / 2
                drawLine(ink, Offset(inset, inset), Offset(this.size.width - inset, this.size.height - inset), width)
                drawLine(ink, Offset(this.size.width - inset, inset), Offset(inset, this.size.height - inset), width)
            }
            ServiceStatus.Unknown, ServiceStatus.NeedsVpn -> drawCircle(ink, radius, style = Stroke(width))
        }
    }
}

@Composable internal fun relative(now: Long, then: Long): String {
    val minutes = ((now-then)/60_000).coerceAtLeast(0)
    return when {
        minutes == 0L -> stringResource(R.string.q_now)
        minutes < 60 -> stringResource(R.string.q_minutes_ago,minutes)
        minutes < 1440 -> stringResource(R.string.q_hours_ago,minutes/60)
        else -> stringResource(R.string.q_days_ago,minutes/1440)
    }
}

@Composable
internal fun Sparkline(samples: List<Probe>) {
    val theme = LocalTheme.current
    val latencies = remember(samples) { samples.filter { it.answered }.mapNotNull { it.latencyMs } }
    val peak = latencies.maxOrNull()
    val description = if (peak == null) stringResource(R.string.probe_chart_no_responses, samples.size)
        else stringResource(R.string.probe_chart_description, latencies.size, samples.size, peak)
    if (peak != null) Text(stringResource(R.string.probe_chart_peak, peak),
        style = MaterialTheme.typography.bodySmall, color = theme.colors.textMuted)
    Canvas(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = description }) {
        val inset = 2.dp.toPx()
        val baseline = size.height - inset
        drawLine(theme.colors.outline, Offset(inset, baseline), Offset(size.width - inset, baseline), 1.dp.toPx())
        var previous: Offset? = null
        samples.forEachIndexed { i, probe ->
            val x = inset + (size.width - 2 * inset) * i / (samples.size - 1).coerceAtLeast(1)
            val latency = probe.latencyMs?.takeIf { probe.answered }
            if (latency == null) {
                drawLine(theme.colors.unreachable, Offset(x, baseline - 4.dp.toPx()), Offset(x, baseline), 2.dp.toPx())
                previous = null
            } else {
                val fraction = latency.toFloat() / (peak ?: 1L).coerceAtLeast(1L)
                val point = Offset(x, baseline - (baseline - inset) * fraction)
                previous?.let { drawLine(theme.actionText, it, point, 1.5.dp.toPx()) }
                    ?: drawCircle(theme.actionText, 1.5.dp.toPx(), point)
                previous = point
            }
        }
    }
}
