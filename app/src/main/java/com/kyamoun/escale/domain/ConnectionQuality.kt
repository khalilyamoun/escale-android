package com.kyamoun.escale.domain

import kotlinx.serialization.Serializable

/** Older configs carried eight latency and loss limits. They decode into the defaults here. */
@Serializable
data class QualitySettings(
    val enabled: Boolean = true,
    val slowMs: Int = 1_000,
) {
    fun valid(): Boolean = slowMs in StatusRules.SLOW_RANGE
}

/**
 * What a status mark says about one service.
 * Up: it answers on this connection. Slow: it answers, but slowly or not every time.
 * Down: it failed twice in a row on a connection that should reach it.
 * Unknown: not checked, not yet confirmed, or checked too long ago to trust.
 * NeedsVpn: it needs the VPN, which is off, so it is not checked.
 */
@Serializable enum class ServiceStatus { Up, Slow, Down, Unknown, NeedsVpn }

/** Why a service has its status. Each one maps to a short explanation in the service details. */
enum class StatusReason { Answering, SlowReplies, Unstable, NoReply, ServerError, Waiting, Confirming, Stale, ChecksOff, VpnOff }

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

/** A reply counts when the server itself answered. A 5xx is a reverse proxy saying the service behind it is down. */
val Probe.answered: Boolean get() = latencyMs != null && error == null && (httpCode ?: 0) < 500

object StatusRules {
    /** Probes judged together: the latest ten on the current connection, within the last half hour. */
    const val WINDOW = 10
    const val WINDOW_MS = 30 * 60_000L
    /** A result older than this shows as unknown rather than as a current state. */
    const val STALE_MS = 30 * 60_000L
    /** While Home is open, services and health checks are checked this often. */
    const val RECHECK_MS = 60_000L
    /** A single failure is checked again this soon before a service is called down. */
    const val CONFIRM_MS = 10_000L
    /** After the VPN turns on or off, routes settle for this long before the next check. */
    const val SETTLE_MS = 3_000L
    /** Two or more failures among recent replies make a service slow (unstable) rather than up. */
    const val UNSTABLE_FAILURES = 2
    val SLOW_RANGE = 100..60_000
}

data class StatusReading(
    val status: ServiceStatus,
    val reason: StatusReason,
    /** The probe that decided the status, for its HTTP code, error or latency. */
    val last: Probe? = null,
    val checkedAt: Long? = null,
    val medianMs: Double? = null,
    val answered: Int = 0,
    val window: Int = 0,
)

/** The probes that describe the service now: same VPN and network as the latest one, recent, at most ten. */
fun probeWindow(history: List<Probe>, now: Long): List<Probe> {
    val route = history.lastOrNull()?.route ?: return emptyList()
    return history.takeLastWhile { it.route == route }.filter { now - it.time <= StatusRules.WINDOW_MS }
        .takeLast(StatusRules.WINDOW)
}

fun probeStatus(history: List<Probe>, settings: QualitySettings, now: Long, enabled: Boolean = true): StatusReading {
    if (!enabled || !settings.enabled) return StatusReading(ServiceStatus.Unknown, StatusReason.ChecksOff)
    val last = history.lastOrNull() ?: return StatusReading(ServiceStatus.Unknown, StatusReason.Waiting)
    if (now - last.time > StatusRules.STALE_MS) return StatusReading(ServiceStatus.Unknown, StatusReason.Stale, last, last.time)
    val window = probeWindow(history, now)
    if (!last.answered) {
        val earlier = window.dropLast(1)
        val previous = earlier.lastOrNull()
        val reason = if (last.httpCode != null) StatusReason.ServerError else StatusReason.NoReply
        if (previous != null && !previous.answered) return measured(ServiceStatus.Down, reason, last, window)
        if (previous == null) return measured(ServiceStatus.Unknown, StatusReason.Confirming, last, window)
        // One failure after good replies keeps the earlier state until the quick recheck confirms it.
        return replies(earlier, settings).copy(reason = StatusReason.Confirming, last = last, checkedAt = last.time,
            answered = window.count { it.answered }, window = window.size)
    }
    return replies(window, settings).copy(last = last, checkedAt = last.time)
}

private fun replies(window: List<Probe>, settings: QualitySettings): StatusReading {
    val latencies = window.filter { it.answered }.mapNotNull { it.latencyMs }.sorted()
    val n = latencies.size
    val median = if (n == 0) null else (latencies[(n - 1) / 2] + latencies[n / 2]) / 2.0
    val failures = window.size - n
    val (status, reason) = when {
        median != null && median >= settings.slowMs -> ServiceStatus.Slow to StatusReason.SlowReplies
        failures >= StatusRules.UNSTABLE_FAILURES -> ServiceStatus.Slow to StatusReason.Unstable
        else -> ServiceStatus.Up to StatusReason.Answering
    }
    return StatusReading(status, reason, medianMs = median, answered = n, window = window.size)
}

private fun measured(status: ServiceStatus, reason: StatusReason, last: Probe, window: List<Probe>) =
    StatusReading(status, reason, last, last.time, answered = window.count { it.answered }, window = window.size)

/** A health check has no latency scale: it is up, down, or not known right now. */
fun checkStatus(result: HealthResult?, now: Long): StatusReading = when {
    result == null || result.checkedAt <= 0 -> StatusReading(ServiceStatus.Unknown, StatusReason.Waiting)
    now - result.checkedAt > StatusRules.STALE_MS -> StatusReading(ServiceStatus.Unknown, StatusReason.Stale, checkedAt = result.checkedAt)
    result.up == true -> StatusReading(ServiceStatus.Up, StatusReason.Answering, checkedAt = result.checkedAt)
    result.up == false -> StatusReading(ServiceStatus.Down,
        if (result.statusCode != null) StatusReason.ServerError else StatusReason.NoReply, checkedAt = result.checkedAt)
    else -> StatusReading(ServiceStatus.Unknown, StatusReason.Waiting, checkedAt = result.checkedAt)
}

/**
 * A service that needs the VPN is not probed while this setup's VPN is off: a failure there says nothing
 * about the service. [vpnUp] is this setup's own VPN, not any VPN on the phone.
 */
fun Setup.waitsForVpn(service: Service, vpnUp: Boolean): Boolean =
    !vpnUp && service.needsVpn && vpn.required && vpn.provider != VpnProviderId.None

/** One rule for every status mark: Home, search, suggestions, the service sheet and widgets. */
fun serviceStatus(service: Service, setup: Setup, samples: List<Probe>, linked: HealthResult?,
                  vpnUp: Boolean, now: Long): StatusReading? {
    val source = service.qualitySource ?: return null
    val offVpn = setup.waitsForVpn(service, vpnUp)
    return when (source) {
        QualitySource.ServiceProbe -> when {
            !setup.connectionQuality.enabled || !service.probeEnabled -> StatusReading(ServiceStatus.Unknown, StatusReason.ChecksOff)
            offVpn -> StatusReading(ServiceStatus.NeedsVpn, StatusReason.VpnOff)
            else -> probeStatus(samples, setup.connectionQuality, now)
        }
        QualitySource.LinkedCheck -> checkStatus(linked, now).let {
            if (offVpn && it.status != ServiceStatus.Up) StatusReading(ServiceStatus.NeedsVpn, StatusReason.VpnOff) else it
        }
    }
}

/** A single failure is checked again now rather than at the next minute. */
fun needsConfirmation(reading: StatusReading?): Boolean = reading?.reason == StatusReason.Confirming

/** A failing health check while this setup's VPN is off reads as waiting for the VPN, like the services it covers. */
fun Setup.checkReading(result: HealthResult?, vpnUp: Boolean, now: Long): StatusReading = checkStatus(result, now).let {
    if (it.status == ServiceStatus.Down && !vpnUp && vpn.required && vpn.provider != VpnProviderId.None)
        StatusReading(ServiceStatus.NeedsVpn, StatusReason.VpnOff, checkedAt = it.checkedAt) else it
}
