package com.kyamoun.escale.domain

import java.net.URI
import java.util.Locale

/**
 * Before turning the VPN on for a web service, Escale can check whether the service already answers
 * without it (at home on the LAN, for example) and open it directly.
 */
object DirectOpen {
    /** The check costs at most this long before the VPN is requested anyway. */
    const val BUDGET_MS = 1_200L
    private const val RECENT_MS = 5 * 60_000L
    private const val FRESH_MS = 60_000L

    enum class Verdict { Open, Check, UseVpn }

    /** Only automatic VPN opens of web services are skipped; an explicit "Turn on and open" never is. */
    fun eligible(vpn: VpnConfig, service: Service, explicit: Boolean): Boolean =
        vpn.openDirectly && !explicit && service.kind == ServiceKind.Link && WebUrl.isValid(service.url)

    /**
     * A recent measurement on this same route, without a VPN, decides without a new request:
     * a fresh answer opens directly, a recent failure goes straight to the VPN.
     */
    fun fromHistory(latest: Probe?, route: LinkRoute, now: Long, https: Boolean, validated: Boolean): Verdict {
        if (latest == null || route.vpn || latest.route != route) return Verdict.Check
        val age = now - latest.time
        return when {
            age < 0 || age > RECENT_MS -> Verdict.Check
            answered(latest, https, validated) -> if (age <= FRESH_MS) Verdict.Open else Verdict.Check
            latest.error != null -> Verdict.UseVpn
            else -> Verdict.Check
        }
    }

    /**
     * A response proves reachability only when the origin is authenticated by TLS, or the network is
     * validated so a captive portal cannot be answering for a plain HTTP address. Server errors count
     * as unreachable: a reverse proxy without its upstream answers 502.
     */
    fun answered(probe: Probe, https: Boolean, validated: Boolean): Boolean =
        probe.error == null && probe.httpCode != null && probe.httpCode in 100..499 && (https || validated)

    fun isHttps(url: String): Boolean =
        runCatching { URI(url).scheme?.lowercase(Locale.ROOT) == "https" }.getOrDefault(false)
}
