package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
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
private fun QualityMark(level: QualityLevel, description: String) {
    val colors = LocalTheme.current.colors
    val ink = when(level) {
        QualityLevel.VeryGood -> colors.qualityVeryGood; QualityLevel.Good -> colors.qualityGood
        QualityLevel.Average -> colors.qualityAverage; QualityLevel.Bad -> colors.qualityBad
        QualityLevel.VeryBad -> colors.qualityVeryBad; QualityLevel.Unreachable -> colors.unreachable
        QualityLevel.Unknown -> colors.statusUnknown
    }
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

@Composable internal fun relative(now: Long, then: Long): String {
    val minutes = ((now-then)/60_000).coerceAtLeast(0)
    return when {
        minutes == 0L -> stringResource(R.string.q_now)
        minutes < 60 -> stringResource(R.string.q_minutes_ago,minutes)
        minutes < 1440 -> stringResource(R.string.q_hours_ago,minutes/60)
        else -> stringResource(R.string.q_days_ago,minutes/1440)
    }
}
@Composable internal fun Sparkline(samples: List<Probe>) {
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
