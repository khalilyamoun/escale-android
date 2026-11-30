package com.kyamoun.badboud.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BannerSelectorTest {
    private fun result(up: Boolean?) = HealthResult("check", up, 10, 100, 100)
    private fun input(vararg up: Boolean?) = BannerInput(true, vpnRequired = true, vpnOn = false, checks = up.map(::result))

    @Test fun offlineTakesPriorityOverVpnSuggestionAndHealth() {
        assertEquals(Banner.Offline, BannerSelector.select(input(false).copy(networkAvailable = false)))
    }

    @Test fun waitsForEvidenceBeforeSuggestingVpn() {
        assertEquals(Banner.None, BannerSelector.select(input(null)))
        assertEquals(Banner.None, BannerSelector.select(input()))
        assertEquals(Banner.None, BannerSelector.select(input(null).copy(suggestVpn = false)))
    }

    @Test fun turningOffSuggestionsKeepsFailedChecksVisible() {
        assertEquals(Banner.TurnOnVpn, BannerSelector.select(input(false)))
        assertEquals(Banner.ServicesDown, BannerSelector.select(input(false).copy(suggestVpn = false)))
    }

    @Test fun failedServiceOpenRespectsSuggestionsEvenWithAnUnrelatedPassingCheck() {
        for (checks in listOf(input(), input(true))) {
            assertEquals(Banner.TurnOnVpn, BannerSelector.select(checks.copy(serviceOpenFailed = true)))
            assertEquals(Banner.None, BannerSelector.select(checks.copy(serviceOpenFailed = true, suggestVpn = false)))
        }
    }

    @Test fun distinguishesTotalAndPartialFailureWhileVpnIsOn() {
        assertEquals(Banner.VpnUnresponsive, BannerSelector.select(input(false, false).copy(vpnOn = true)))
        assertEquals(Banner.ServicesDown, BannerSelector.select(input(false, true).copy(vpnOn = true)))
        assertEquals(Banner.ServicesDown, BannerSelector.select(input(false, null).copy(vpnOn = true)))
    }

    @Test fun successfulLocalChecksDoNotNeedValidatedInternetOrABanner() {
        assertEquals(Banner.None, BannerSelector.select(input(true).copy(internetValidated = false)))
    }

    @Test fun publicServicesDoNotSuggestVpn() {
        assertEquals(Banner.ServicesDown, BannerSelector.select(input(false).copy(vpnRequired = false)))
    }
}
