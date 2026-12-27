package com.theblankstate.preamble.locale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Locale

class LanguageCatalogTest {

    @Test
    fun detectsNetworkBeforeSimBeforeLocale() {
        assertEquals("IN", LanguageCatalog.detectCountryCode("in", "us", "GB"))
        assertEquals("JP", LanguageCatalog.detectCountryCode("", "jp", "US"))
        assertEquals("DE", LanguageCatalog.detectCountryCode(null, "12", "de"))
        assertEquals("US", LanguageCatalog.detectCountryCode(null, "", ""))
    }

    @Test
    fun indiaWithEnglishDeviceSuggestsHindiAsCountryOption() {
        val suggestion = LanguageCatalog.suggestionFor(
            "IN",
            Locale.Builder().setLanguage("en").setRegion("IN").build(),
        )
        assertEquals("English", suggestion.deviceLanguage)
        assertEquals("Hindi", suggestion.countryLanguage)
        assertEquals("India", suggestion.countryName)
    }

    @Test
    fun indiaWithHindiDeviceAvoidsDuplicateOption() {
        val suggestion = LanguageCatalog.suggestionFor(
            "IN",
            Locale.Builder().setLanguage("hi").setRegion("IN").build(),
        )
        assertEquals("Hindi", suggestion.deviceLanguage)
        assertEquals("Hinglish", suggestion.countryLanguage)
        assertNotEquals(suggestion.deviceLanguage, suggestion.countryLanguage)
    }

    @Test
    fun japanWithEnglishDeviceSuggestsJapanese() {
        val suggestion = LanguageCatalog.suggestionFor("JP", Locale.US)
        assertEquals("English", suggestion.deviceLanguage)
        assertEquals("Japanese", suggestion.countryLanguage)
    }
}
