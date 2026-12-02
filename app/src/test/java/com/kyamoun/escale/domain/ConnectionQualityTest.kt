package com.kyamoun.escale.domain

import org.junit.Assert.*
import org.junit.Test

class ConnectionQualityTest {
    private val wifi = LinkRoute(false, LinkNetwork.Wifi)
    private val vpn = LinkRoute(true, LinkNetwork.Cellular)
    private val now = 2 * 60 * 60_000L
    private val settings = QualitySettings()

    /** Probes one minute apart ending now. A null is a timeout, a negative number an HTTP 502 after that many ms. */
    private fun samples(vararg ms: Long?, route: LinkRoute = wifi, end: Long = now) = ms.mapIndexed { i, n ->
        val time = end - (ms.size - 1 - i) * 60_000L
        when {
            n == null -> Probe(time, route, error = ProbeError.Timeout)
            n < 0 -> Probe(time, route, -n, 502)
            else -> Probe(time, route, n, 200)
        }
    }
    private fun status(vararg ms: Long?) = probeStatus(samples(*ms), settings, now)

    @Test fun repliesBelowTheSlowLimitAreUp() {
        assertEquals(ServiceStatus.Up, status(120, 140, 900).status)
        assertEquals(StatusReason.Answering, status(120).reason)
        assertEquals(140.0, status(120, 140, 900).medianMs!!, 0.001)
    }

    @Test fun slowMeansAMedianAboveTheLimitOrRepeatedFailures() {
        assertEquals(ServiceStatus.Slow, status(1200, 1500, 900).status)
        assertEquals(StatusReason.SlowReplies, status(1200, 1500, 900).reason)
        val unstable = status(100, null, 100, null, 100)
        assertEquals(ServiceStatus.Slow, unstable.status)
        assertEquals(StatusReason.Unstable, unstable.reason)
        assertEquals(3, unstable.answered)
        assertEquals(5, unstable.window)
        assertEquals(ServiceStatus.Slow, probeStatus(samples(500), QualitySettings(slowMs = 400), now).status)
    }

    @Test fun oneFailureIsConfirmedBeforeDown() {
        val blip = status(100, 110, null)
        assertEquals(ServiceStatus.Up, blip.status)
        assertTrue(needsConfirmation(blip))
        val first = status(null)
        assertEquals(ServiceStatus.Unknown, first.status)
        assertTrue(needsConfirmation(first))
        val down = status(100, null, null)
        assertEquals(ServiceStatus.Down, down.status)
        assertEquals(StatusReason.NoReply, down.reason)
        assertFalse(needsConfirmation(down))
    }

    @Test fun aServerErrorIsAFailureNotAFastReply() {
        val down = status(100, -20, -20)
        assertEquals(ServiceStatus.Down, down.status)
        assertEquals(StatusReason.ServerError, down.reason)
        assertFalse(Probe(0, wifi, 20, 503).answered)
        assertTrue(Probe(0, wifi, 20, 401).answered)
    }

    @Test fun onlyProbesOnTheCurrentConnectionCount() {
        // Failures while the VPN was off must not make the service look unstable once it is on.
        val history = samples(null, null, null, end = now - 3 * 60_000L) + samples(100, 120, route = vpn)
        assertEquals(ServiceStatus.Up, probeStatus(history, settings, now).status)
        assertEquals(2, probeStatus(history, settings, now).window)
    }

    @Test fun oldResultsAreUnknownNotCurrent() {
        val old = samples(100, end = now - StatusRules.STALE_MS - 1)
        assertEquals(StatusReading(ServiceStatus.Unknown, StatusReason.Stale, old.last(), old.last().time), probeStatus(old, settings, now))
        assertEquals(StatusReason.Waiting, probeStatus(emptyList(), settings, now).reason)
        assertEquals(StatusReason.ChecksOff, probeStatus(samples(100), settings.copy(enabled = false), now).reason)
        assertEquals(StatusReason.ChecksOff, probeStatus(samples(100), settings, now, enabled = false).reason)
    }

    @Test fun servicesThatNeedTheVpnWaitForIt() {
        val service = Service("s", "NAS", "https://nas.home", needsVpn = true)
        val setup = Setup("home", "Home", VpnConfig(true, VpnProviderId.Tailscale), services = listOf(service))
        val history = samples(null, null)
        assertEquals(ServiceStatus.NeedsVpn, serviceStatus(service, setup, history, null, vpnActive = false, now)!!.status)
        assertEquals(ServiceStatus.Down, serviceStatus(service, setup, history, null, vpnActive = true, now)!!.status)
        assertEquals(ServiceStatus.Down, serviceStatus(service.copy(needsVpn = false), setup, history, null, false, now)!!.status)
        assertEquals(ServiceStatus.Down, serviceStatus(service, setup.copy(vpn = VpnConfig()), history, null, false, now)!!.status)
        assertTrue(setup.waitsForVpn(service, false))
        assertFalse(setup.waitsForVpn(service, true))
    }

    @Test fun healthChecksAreUpDownOrUnknown() {
        val up = HealthResult("c", true, 50, now - 1_000, 0)
        assertEquals(ServiceStatus.Up, checkStatus(up, now).status)
        assertEquals(ServiceStatus.Down, checkStatus(up.copy(up = false), now).status)
        assertEquals(StatusReason.ServerError, checkStatus(up.copy(up = false, statusCode = 502), now).reason)
        assertEquals(ServiceStatus.Unknown, checkStatus(null, now).status)
        assertEquals(StatusReason.Stale, checkStatus(up.copy(checkedAt = now - StatusRules.STALE_MS - 1), now).reason)
        val setup = Setup("home", "Home", VpnConfig(true, VpnProviderId.Tailscale))
        assertEquals(ServiceStatus.NeedsVpn, setup.checkReading(up.copy(up = false), false, now).status)
        assertEquals(ServiceStatus.Up, setup.checkReading(up, false, now).status)
    }

    @Test fun unlinkedLegacyServicesAreProbedByDefault() {
        val config = ConfigCodec.decode("""{"schemaVersion":1,"services":[{"id":"s","name":"NAS","url":"http://box.local"}]}""")
        assertTrue(config.connectionQuality.enabled)
        assertTrue(config.services.single().probeEnabled)
        assertNull(config.services.single().checkId)
    }

    @Test fun oldLatencyLimitsDecodeIntoTheSlowDefault() {
        val config = ConfigCodec.decode("""{"schemaVersion":1,"connectionQuality":{"enabled":false,"veryGoodMs":100,"badLoss":45},
            "services":[{"id":"s","name":"NAS","url":"http://box.local"}]}""")
        assertEquals(QualitySettings(enabled = false), config.connectionQuality)
        assertTrue(QualitySettings().valid())
        assertFalse(QualitySettings(slowMs = 50).valid())
    }

    @Test fun appIndicatorUsesReachabilityUrlThenLinkedCheck() {
        val app = Service("s", "Photos", kind = ServiceKind.App, appPackage = "app.photos")
        assertNull(app.qualitySource)
        val linked = app.copy(checkId = "health")
        assertEquals(QualitySource.LinkedCheck, linked.qualitySource)
        assertEquals(QualitySource.ServiceProbe, linked.copy(url = "https://photos.home").qualitySource)
        assertEquals(QualitySource.ServiceProbe, app.copy(url = "https://photos.home").qualitySource)
    }
}
