package com.theblankstate.preamble.billing

import org.junit.Assert.assertEquals
import org.junit.Test

class StudentCatalogTest {

    @Test
    fun indiaStudentPlanShowsTwentyFiveRupeesMonthlyAndYearlyOption() {
        val plan = PremiumCatalog.studentPlanDisplayFor("IN")
        assertEquals("IN", plan.countryCode)
        assertEquals("India Student Plan", plan.countryLabel)
        assertEquals("₹25", plan.monthlyPriceLabel)
        assertEquals("₹249", plan.yearlyPriceLabel)
        assertEquals(17, plan.yearlySavingsPercent)
    }

    @Test
    fun fallsBackCleanlyForInternationalCountries() {
        val plan = PremiumCatalog.studentPlanDisplayFor("US")
        assertEquals("$1.49", plan.monthlyPriceLabel)
        assertEquals("$14.99", plan.yearlyPriceLabel)
    }
}
