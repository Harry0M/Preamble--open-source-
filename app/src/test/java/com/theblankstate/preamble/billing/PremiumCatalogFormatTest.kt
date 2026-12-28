package com.theblankstate.preamble.billing

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The per-month figure on every plan tile.
 *
 * It is derived, not supplied by the store, so it is the one price in the app
 * that can be wrong on its own. These cases pin the three ways it used to be:
 * a currency symbol written after the number was dropped entirely, a thousands
 * separator was read as a decimal point, and whole-unit figures truncated
 * downwards instead of rounding.
 */
class PremiumCatalogFormatTest {

    /** Runs the real path: a yearly store price through [PremiumCatalog.buildOptions]. */
    private fun perMonthOf(priceLabel: String, currencyCode: String, priceMicros: Long): String =
        PremiumCatalog.buildOptions(
            listOf(
                PremiumCatalog.PlanInput(
                    term = PremiumCatalog.Term.YEARLY,
                    productId = "\$rc_annual",
                    priceMicros = priceMicros,
                    priceLabel = priceLabel,
                    currencyCode = currencyCode,
                )
            )
        ).single().perMonthLabel

    @Test
    fun trailingEuroSymbolIsKeptWithItsSpacing() {
        assertEquals("1,42 €", perMonthOf("16,99 €", "EUR", 16_990_000))
    }

    @Test
    fun leadingEuroSymbolIsKept() {
        assertEquals("€1.42", perMonthOf("€16.99", "EUR", 16_990_000))
    }

    @Test
    fun wonGetsNoDecimalsAndItsThousandsSeparatorIsNotOne() {
        assertEquals("₩992", perMonthOf("₩11,900", "KRW", 11_900_000_000))
    }

    @Test
    fun yenGetsNoDecimals() {
        assertEquals("¥150", perMonthOf("¥1,800", "JPY", 1_800_000_000))
    }

    @Test
    fun rupeesWithoutDecimalsInTheTemplateStayWithoutThem() {
        assertEquals("₹58", perMonthOf("₹699", "INR", 699_000_000))
    }

    @Test
    fun dollarsRoundHalfUpToTheMinorUnit() {
        assertEquals("$2.00", perMonthOf("$23.99", "USD", 23_990_000))
    }
}
