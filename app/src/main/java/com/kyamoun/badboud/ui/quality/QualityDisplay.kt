package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ProbeSeries
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.theme.LocalTheme

@Composable internal fun levelName(level: QualityLevel) = stringResource(when(level) {
    QualityLevel.VeryGood -> R.string.q_very_good; QualityLevel.Good -> R.string.q_good
    QualityLevel.Average -> R.string.q_average; QualityLevel.Bad -> R.string.q_bad
    QualityLevel.VeryBad -> R.string.q_very_bad; QualityLevel.Unreachable -> R.string.q_unreachable
    QualityLevel.Unknown -> R.string.unknown
})

@Composable
fun QualityIndicator(service: Service, settings: QualitySettings, series: ProbeSeries?, linked: HealthResult? = null) {
    val source = service.qualitySource ?: return
    if (source == QualitySource.LinkedCheck) {
        val (level, label) = when (linked?.up) {
            true -> QualityLevel.Good to R.string.up
            false -> QualityLevel.Unreachable to R.string.down
            null -> QualityLevel.Unknown to R.string.unknown
        }
        QualityMark(level, stringResource(R.string.q_desc, service.name, stringResource(label)))
        return
    }
    val samples = series?.takeIf { it.url == service.url }?.samples.orEmpty()
    val level = remember(samples, settings, service.probeEnabled) { qualitySummary(samples,settings,service.probeEnabled).level }
    val ms = samples.lastOrNull()?.latencyMs?.takeIf { settings.enabled && service.probeEnabled }
    val description = if (ms == null) stringResource(R.string.q_desc,service.name,levelName(level))
        else stringResource(R.string.q_desc_ms,service.name,levelName(level),ms)
    QualityMark(level, description)
}

@Composable
internal fun QualityMark(level: QualityLevel, description: String? = null) {
    val colors = LocalTheme.current.colors
    val ink = when(level) {
        QualityLevel.VeryGood -> colors.qualityVeryGood; QualityLevel.Good -> colors.qualityGood
        QualityLevel.Average -> colors.qualityAverage; QualityLevel.Bad -> colors.qualityBad
        QualityLevel.VeryBad -> colors.qualityVeryBad; QualityLevel.Unreachable -> colors.unreachable
        QualityLevel.Unknown -> colors.statusUnknown
    }
    val semantics = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(Modifier.size(8.dp).then(semantics)) {
        val width = 1.5.dp.toPx()
        when(level) {
            QualityLevel.Unreachable -> {
                val inset = width / 2
                drawLine(ink, Offset(inset, inset), Offset(size.width - inset, size.height - inset), width)
                drawLine(ink, Offset(size.width - inset, inset), Offset(inset, size.height - inset), width)
            }
            QualityLevel.Unknown -> drawCircle(ink,size.minDimension/2-width/2,style = Stroke(width))
            else -> drawCircle(ink)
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
    val latencies = remember(samples) { samples.mapNotNull { it.latencyMs } }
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
            val latency = probe.latencyMs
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
