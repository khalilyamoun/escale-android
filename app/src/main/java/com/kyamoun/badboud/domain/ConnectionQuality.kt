package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil

@Serializable
data class QualitySettings(
    val enabled: Boolean = true,
    val veryGoodMs: Int = 150,
    val goodMs: Int = 300,
    val averageMs: Int = 600,
    val badMs: Int = 1200,
    val veryGoodLoss: Int = 0,
    val goodLoss: Int = 10,
    val averageLoss: Int = 20,
    val badLoss: Int = 40,
) {
    fun valid(): Boolean {
        val latency = listOf(veryGoodMs, goodMs, averageMs, badMs)
        val loss = listOf(veryGoodLoss, goodLoss, averageLoss, badLoss)
        return latency.all { it in 1..60_000 } && latency.zipWithNext().all { (a,b) -> a < b } &&
            loss.all { it in 0..100 } && loss.zipWithNext().all { (a,b) -> a <= b }
    }
}

@Serializable enum class QualityLevel { VeryGood, Good, Average, Bad, VeryBad, Unreachable, Unknown }

enum class QualitySource { ServiceProbe, LinkedCheck }

val Service.qualitySource: QualitySource? get() = when {
    url.isNotBlank() -> QualitySource.ServiceProbe
    checkId != null -> QualitySource.LinkedCheck
    else -> null
}

@Serializable enum class LinkNetwork { Wifi, Cellular, None, Other }
@Serializable data class LinkRoute(val vpn: Boolean, val network: LinkNetwork)
@Serializable enum class ProbeError { Dns, Refused, Tls, CertificateUntrusted, CertificateChanged, CertificateValidity, HostnameMismatch, Timeout, Route, Io }
@Serializable data class Probe(
    val time: Long,
    val route: LinkRoute,
    val latencyMs: Long? = null,
    val httpCode: Int? = null,
    val error: ProbeError? = null,
    val ip: String? = null,
    val certificateExpires: Long? = null,
    val certificateCandidate: ProbeCertificate? = null,
)
data class QualitySummary(
    val level: QualityLevel, val median: Double?, val p95: Long?, val jitter: Double?,
    val success10: Double?, val success50: Double?,
)

fun qualitySummary(history: List<Probe>, settings: QualitySettings, enabled: Boolean = true): QualitySummary {
    val last = history.takeLast(10)
    val latencies = last.mapNotNull { it.latencyMs }
    val sorted = latencies.sorted()
    val n = sorted.size
    val median = if (n == 0) null else (sorted[(n - 1) / 2].toDouble() + sorted[n / 2]) / 2
    val loss = if (last.isEmpty()) 100.0 else 100.0 * (last.size - n) / last.size
    val level = when {
        !enabled || !settings.enabled || last.isEmpty() -> QualityLevel.Unknown
        last.last().latencyMs == null || median == null -> QualityLevel.Unreachable
        median < settings.veryGoodMs && loss <= settings.veryGoodLoss -> QualityLevel.VeryGood
        median < settings.goodMs && loss <= settings.goodLoss -> QualityLevel.Good
        median < settings.averageMs && loss <= settings.averageLoss -> QualityLevel.Average
        median < settings.badMs || loss <= settings.badLoss -> QualityLevel.Bad
        else -> QualityLevel.VeryBad
    }
    val delta = latencies.zipWithNext { a,b -> abs(a - b) }
    val full = history.takeLast(50)
    return QualitySummary(level, median, if (n == 0) null else sorted[ceil(.95 * n).toInt()-1],
        delta.takeIf { it.isNotEmpty() }?.average(), if (last.isEmpty()) null else 100.0-loss,
        if (full.isEmpty()) null else 100.0 * full.count { it.latencyMs != null } / full.size)
}
