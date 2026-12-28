package com.theblankstate.preamble.analytics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsConsentTest {

    @Test
    fun europeanMarketsRequireOptIn() {
        assertTrue(AnalyticsConsent.requiresOptIn("DE"))
        assertTrue(AnalyticsConsent.requiresOptIn("NO"))
        assertTrue(AnalyticsConsent.requiresOptIn("CH"))
    }

    @Test
    fun unknownCountryErrsTowardsPrivacy() {
        assertTrue(AnalyticsConsent.requiresOptIn(""))
    }

    @Test
    fun otherMarketsKeepTodaysBehaviour() {
        assertFalse(AnalyticsConsent.requiresOptIn("IN"))
        assertFalse(AnalyticsConsent.requiresOptIn("US"))
        assertFalse(AnalyticsConsent.requiresOptIn("JP"))
        assertFalse(AnalyticsConsent.requiresOptIn("KR"))
    }
}
