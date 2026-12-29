package com.theblankstate.preamble.billing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    // The three euro tiers are the split most likely to be got wrong, so each is
    // asserted on its own: Ireland is dearest on purpose.
    @Test
    fun irelandKeepsTheDearestEuroTier() {
        val plan = PremiumCatalog.studentPlanDisplayFor("IE")
        assertEquals("Europe Student Plan", plan.countryLabel)
        assertEquals("€1.29", plan.monthlyPriceLabel)
        assertEquals("€12.99", plan.yearlyPriceLabel)
    }
    @Test
    fun germanyAustriaAndFranceShareTheMiddleEuroTier() {
        listOf("DE", "AT", "FR").forEach { country ->
            val plan = PremiumCatalog.studentPlanDisplayFor(country)
            assertEquals("Europe Student Plan", plan.countryLabel)
            assertEquals("€0.99", plan.monthlyPriceLabel)
            assertEquals("€9.99", plan.yearlyPriceLabel)
        }
    }
    @Test
    fun spainAndItalyShareTheCheapestEuroTier() {
        listOf("ES", "IT").forEach { country ->
            val plan = PremiumCatalog.studentPlanDisplayFor(country)
            assertEquals("Europe Student Plan", plan.countryLabel)
            assertEquals("€0.89", plan.monthlyPriceLabel)
            assertEquals("€8.99", plan.yearlyPriceLabel)
        }
    }
    @Test
    fun nonSellingEuroCountriesStayOnTodaysFigure() {
        listOf("NL", "BE", "FI", "PT").forEach { country ->
            val plan = PremiumCatalog.studentPlanDisplayFor(country)
            assertEquals("€1.29", plan.monthlyPriceLabel)
            assertEquals("€12.99", plan.yearlyPriceLabel)
        }
    }
    @Test
    fun australiaHasItsOwnBranch() {
        val plan = PremiumCatalog.studentPlanDisplayFor("AU")
        assertEquals("Australia Student Plan", plan.countryLabel)
        assertEquals("A$1.99", plan.monthlyPriceLabel)
        assertEquals("A$19.99", plan.yearlyPriceLabel)
    }
    @Test
    fun denmarkHasItsOwnBranch() {
        val plan = PremiumCatalog.studentPlanDisplayFor("DK")
        assertEquals("Denmark Student Plan", plan.countryLabel)
        assertEquals("kr 9", plan.monthlyPriceLabel)
        assertEquals("kr 89", plan.yearlyPriceLabel)
    }
    @Test
    fun southKoreaHasItsOwnBranch() {
        val plan = PremiumCatalog.studentPlanDisplayFor("KR")
        assertEquals("South Korea Student Plan", plan.countryLabel)
        assertEquals("₩1,200", plan.monthlyPriceLabel)
        assertEquals("₩11,900", plan.yearlyPriceLabel)
    }

    @Test
    fun aQuarterlyPackageNeverReachesAStudentDisplay() {
        val quarterly = PremiumCatalog.PlanInput(
            term = PremiumCatalog.Term.QUARTERLY,
            productId = "\$rc_three_month",
            priceMicros = 5_990_000,
            priceLabel = "€5.99",
            currencyCode = "EUR",
        )
        val view = PremiumCatalog.studentPriceView("DE", listOf(quarterly))
        assertFalse(view.isLiveStorePrice)
        assertEquals("€0.99", view.monthlyPriceLabel)
        assertEquals("€9.99", view.yearlyPriceLabel)
        assertEquals("€0.83", view.yearlyPerMonthLabel)
    }

    @Test
    fun liveStorePricesWinOverTheIndicativeFallback() {
        val live = listOf(
            PremiumCatalog.PlanInput(
                term = PremiumCatalog.Term.MONTHLY,
                productId = "\$rc_monthly",
                priceMicros = 1_190_000,
                priceLabel = "€1.19",
                currencyCode = "EUR",
            ),
            PremiumCatalog.PlanInput(
                term = PremiumCatalog.Term.YEARLY,
                productId = "\$rc_annual",
                priceMicros = 11_990_000,
                priceLabel = "€11.99",
                currencyCode = "EUR",
            ),
        )
        val view = PremiumCatalog.studentPriceView("DE", live)
        assertEquals("€1.19", view.monthlyPriceLabel)
        assertEquals("€11.99", view.yearlyPriceLabel)
        assertEquals("€1.00", view.yearlyPerMonthLabel)
        // 12 × €1.19 = €14.28 against €11.99 — derived, never the hardcoded 16.
        assertEquals(16, view.yearlySavingsPercent)
        // Both packages loaded, so the copy may state these as the charge.
        assertTrue(view.isLiveStorePrice)
    }

    // A partial offering — one base plan live, the other still in review or
    // mis-mapped — is the state in which a store price and a hardcoded price
    // appear side by side. The whole view has to read as indicative then, or
    // the "from" wording drops off a figure Play will not charge.
    @Test
    fun savingsAreNullWhenThereIsNoLiveMonthlyPriceToCompareAgainst() {
        val yearlyOnly = listOf(
            PremiumCatalog.PlanInput(
                term = PremiumCatalog.Term.YEARLY,
                productId = "\$rc_annual",
                priceMicros = 11_990_000,
                priceLabel = "€11.99",
                currencyCode = "EUR",
            ),
        )
        val view = PremiumCatalog.studentPriceView("ES", yearlyOnly)
        assertEquals("€11.99", view.yearlyPriceLabel)
        assertNull(view.yearlySavingsPercent)
        assertEquals("€0.89", view.monthlyPriceLabel)
        assertFalse(view.isLiveStorePrice)
    }

    @Test
    fun aLiveMonthlyPriceAloneIsStillIndicative() {
        val monthlyOnly = listOf(
            PremiumCatalog.PlanInput(
                term = PremiumCatalog.Term.MONTHLY,
                productId = "\$rc_monthly",
                priceMicros = 1_190_000,
                priceLabel = "€1.19",
                currencyCode = "EUR",
            ),
        )
        val view = PremiumCatalog.studentPriceView("ES", monthlyOnly)
        assertEquals("€1.19", view.monthlyPriceLabel)
        assertEquals("€8.99", view.yearlyPriceLabel)
        assertFalse(view.isLiveStorePrice)
    }

    // The review case: a monthly-only offering with Yearly picked. The purchase
    // charges the monthly package, so Monthly is the highlighted tile and Yearly
    // cannot be picked at all.
    @Test
    fun aTermTheStoreCannotSellIsDisabledAndTheHighlightFollowsTheCharge() {
        val tiles = PremiumCatalog.studentTiles(
            liveTerms = setOf(PremiumCatalog.Term.MONTHLY),
            chargedTerm = PremiumCatalog.Term.MONTHLY,
            requestedTerm = PremiumCatalog.Term.YEARLY,
        )
        assertTrue(tiles.monthlyEnabled)
        assertTrue(tiles.monthlySelected)
        assertFalse(tiles.yearlyEnabled)
        assertFalse(tiles.yearlySelected)
    }

    @Test
    fun aYearlyOnlyOfferingHighlightsYearlyEvenWhenMonthlyWasPicked() {
        val tiles = PremiumCatalog.studentTiles(
            liveTerms = setOf(PremiumCatalog.Term.YEARLY),
            chargedTerm = PremiumCatalog.Term.YEARLY,
            requestedTerm = PremiumCatalog.Term.MONTHLY,
        )
        assertFalse(tiles.monthlyEnabled)
        assertFalse(tiles.monthlySelected)
        assertTrue(tiles.yearlyEnabled)
        assertTrue(tiles.yearlySelected)
    }

    @Test
    fun withBothTermsLiveTheHighlightFollowsThePick() {
        val both = setOf(PremiumCatalog.Term.MONTHLY, PremiumCatalog.Term.YEARLY)
        val yearly = PremiumCatalog.studentTiles(both, PremiumCatalog.Term.YEARLY, PremiumCatalog.Term.YEARLY)
        assertTrue(yearly.monthlyEnabled && yearly.yearlyEnabled)
        assertTrue(yearly.yearlySelected)
        assertFalse(yearly.monthlySelected)
        val monthly = PremiumCatalog.studentTiles(both, PremiumCatalog.Term.MONTHLY, PremiumCatalog.Term.MONTHLY)
        assertTrue(monthly.monthlySelected)
        assertFalse(monthly.yearlySelected)
    }

    // No live package: the tiles are indicative and nothing can be charged, so
    // both stay open and the highlight is simply the pick.
    @Test
    fun withNothingLiveBothTilesStayOpen() {
        val tiles = PremiumCatalog.studentTiles(emptySet(), null, PremiumCatalog.Term.YEARLY)
        assertTrue(tiles.monthlyEnabled && tiles.yearlyEnabled)
        assertTrue(tiles.yearlySelected)
        assertFalse(tiles.monthlySelected)
    }
}
