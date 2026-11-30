package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class ConnectionQualityTest {
    private val route = LinkRoute(false,LinkNetwork.Wifi)
    private fun samples(vararg ms: Long?) = ms.mapIndexed { i, n -> Probe(i.toLong(),route,n,
        if(n!=null) 403 else null, if(n==null) ProbeError.Timeout else null) }
    private fun level(vararg ms: Long?) = qualitySummary(samples(*ms), QualitySettings()).level

    @Test fun limitsAndHttpErrors() {
        assertEquals(QualityLevel.VeryGood,level(149))
        assertEquals(QualityLevel.Good,level(150))
        assertEquals(QualityLevel.Average,level(300))
        assertEquals(QualityLevel.Bad,level(600))
        assertEquals(QualityLevel.Bad,level(1700)) // Low loss satisfies the bad tier's alternative condition.
        assertEquals(QualityLevel.VeryBad,level(null,1600,null,1700,null,1800))
    }

    @Test fun failuresAndDisabledAreDistinct() {
        assertEquals(QualityLevel.Unknown,level())
        assertEquals(QualityLevel.Unreachable,level(null))
        assertEquals(QualityLevel.Unreachable,level(40,null))
        assertEquals(QualityLevel.Unreachable,level(40,null,null))
        assertEquals(QualityLevel.Bad,level(null,null,50))
        assertEquals(QualityLevel.Unknown,qualitySummary(samples(10),QualitySettings(enabled=false)).level)
        assertEquals(QualityLevel.Unknown,qualitySummary(samples(10),QualitySettings(),false).level)
    }

    @Test fun twoIndependentWindowsAndJitter() {
        val last = samples(null,80,100,120,140,160,180,200,220,240)
        val stats = qualitySummary(List(40) { samples(null).single() } + last,QualitySettings())
        assertEquals(160.0,stats.median!!,0.001)
        assertEquals(240L,stats.p95)
        assertEquals(20.0,stats.jitter!!,0.001)
        assertEquals(90.0,stats.success10!!,0.001)
        assertEquals(18.0,stats.success50!!,0.001)
        assertEquals(QualityLevel.Good,stats.level)
        assertEquals(15.0,qualitySummary(samples(10,20),QualitySettings()).median!!,0.001)
    }

    @Test fun unlinkedLegacyServicesAreProbedByDefault() {
        val config = ConfigCodec.decode("""{"schemaVersion":1,"services":[{"id":"s","name":"NAS","url":"http://box.local"}]}""")
        assertTrue(config.connectionQuality.enabled)
        assertTrue(config.services.single().probeEnabled)
        assertNull(config.services.single().checkId)
    }

    @Test fun appIndicatorUsesReachabilityUrlThenLinkedCheck() {
        val app = Service("s", "Photos", kind = ServiceKind.App, appPackage = "app.photos")
        assertNull(app.qualitySource)
        val linked = app.copy(checkId = "health")
        assertEquals(QualitySource.LinkedCheck, linked.qualitySource)
        assertEquals(QualitySource.ServiceProbe, linked.copy(url = "https://photos.home").qualitySource)
        assertEquals(QualitySource.ServiceProbe, app.copy(url = "https://photos.home").qualitySource)
    }

    @Test fun customThresholdsAreValidatedAndUsed() {
        assertFalse(QualitySettings(veryGoodMs=300).valid())
        assertFalse(QualitySettings(badLoss=4).valid())
        val settings=QualitySettings(veryGoodMs=250,goodMs=400)
        assertTrue(settings.valid())
        assertEquals(QualityLevel.VeryGood,qualitySummary(samples(230),settings).level)
    }
}
