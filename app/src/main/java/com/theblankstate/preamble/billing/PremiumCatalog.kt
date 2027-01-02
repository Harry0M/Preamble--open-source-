package com.theblankstate.preamble.billing

import androidx.annotation.StringRes
import com.theblankstate.preamble.R
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency

/**
 * What Premium is, and how its plans are presented.
 *
 * Pure Kotlin on purpose: the pricing arithmetic here (per-month equivalents,
 * savings percentages, which badge a plan earns) decides what a user is told
 * they will pay, so it must be verifiable without an emulator.
 */
object PremiumCatalog {

    /**
     * A single promise shown on the paywall.
     *
     * KEEP THIS HONEST. Every line here is a claim made at the point of sale,
     * and Play treats an unfulfilled one as a policy violation. Only add a
     * benefit once something in the product actually enforces it.
     */
    data class Benefit(
        @StringRes val title: Int,
        @StringRes val detail: Int,
        /** Free-tier equivalent, shown as the "before" side of the comparison. */
        @StringRes val freeValue: Int? = null,
    )

    /** The server meters AI by tokens and may change limits per model. */
    fun benefits(): List<Benefit> = listOf(
        Benefit(
            title = R.string.premium_benefit_backup_title,
            detail = R.string.premium_benefit_backup_detail,
            freeValue = R.string.premium_benefit_backup_free,
        ),
        Benefit(
            title = R.string.premium_benefit_calendar_title,
            detail = R.string.premium_benefit_calendar_detail,
            freeValue = R.string.premium_benefit_not_available,
        ),
        Benefit(
            title = R.string.premium_benefit_tasks_title,
            detail = R.string.premium_benefit_tasks_detail,
            freeValue = R.string.premium_benefit_not_available,
        ),
        Benefit(
            title = R.string.premium_benefit_ai_title,
            detail = R.string.premium_benefit_ai_detail,
            freeValue = R.string.premium_benefit_ai_free,
        ),
        // Enforced in ads/AdSlots.kt: rememberCanShowAds() is false for Pro.
        Benefit(
            title = R.string.premium_benefit_no_ads_title,
            detail = R.string.premium_benefit_no_ads_detail,
            freeValue = R.string.premium_benefit_no_ads_free,
        ),
    )

    /**
     * What the free plan keeps, stated plainly on the paywall.
     *
     * Showing this is a deliberate anti-dark-pattern choice: a user who
     * understands the free plan is still fully usable is far less likely to
     * leave an angry review, and far more likely to come back and subscribe
     * later for the right reason.
     */
    fun freeAlwaysIncludes(): List<Int> = listOf(
        R.string.premium_free_unlimited_tasks,
        R.string.premium_free_notification_capture,
        R.string.premium_free_ai_parsing,
        R.string.premium_free_reminders,
        R.string.premium_free_sharing,
        R.string.premium_free_ai_chat,
        R.string.premium_free_widgets,
    )
    // -----------------------------------------------------------------------
    // Plan presentation
    // -----------------------------------------------------------------------

    /** How long a plan bills for. Ordering is the display order on the paywall. */
    enum class Term(val months: Int, @StringRes val labelRes: Int, @StringRes val intervalRes: Int) {
        MONTHLY(1, R.string.premium_term_monthly, R.string.billing_period_month),
        QUARTERLY(3, R.string.premium_term_quarterly, R.string.billing_period_quarter),
        YEARLY(12, R.string.premium_term_yearly, R.string.billing_period_year),
    }

    /** Emphasis a plan gets. At most one plan may be [BEST_VALUE]. */
    enum class Badge { NONE, POPULAR, BEST_VALUE }

    /**
     * A plan as the paywall renders it.
     *
     * @param priceLabel store-formatted total, e.g. "₹699".
     * @param perMonthLabel store-formatted per-month equivalent, e.g. "₹58".
     * @param savingsPercent whole-number discount against the monthly plan, or null.
     */
    data class PlanOption(
        val term: Term,
        val productId: String,
        val priceLabel: String,
        val perMonthLabel: String,
        val savingsPercent: Int?,
        val badge: Badge,
    )

    /**
     * Raw plan input, decoupled from the RevenueCat types so this stays testable.
     *
     * @param priceMicros price in micro-units of the currency, as the store reports it.
     */
    data class PlanInput(
        val term: Term,
        val productId: String,
        val priceMicros: Long,
        val priceLabel: String,
        val currencyCode: String,
    )

    /**
     * Turns store plans into display options: sorts them, computes per-month
     * equivalents, and derives the savings each longer term offers against the
     * monthly price.
     *
     * Savings are computed from the real monthly price rather than hardcoded, so
     * the percentage can never drift from what the store actually charges — the
     * failure mode that gets apps pulled for misleading pricing. If no monthly
     * plan is available there is nothing honest to compare against, so savings
     * come back null rather than guessed.
     */
    fun buildOptions(inputs: List<PlanInput>): List<PlanOption> {
        if (inputs.isEmpty()) return emptyList()

        val byTerm = inputs.associateBy { it.term }
        val monthlyMicros = byTerm[Term.MONTHLY]?.priceMicros

        // The cheapest per-month plan earns BEST_VALUE; a middle term that is not
        // the best value is merely POPULAR.
        val cheapestPerMonth = inputs.minByOrNull { it.priceMicros / it.term.months }?.term

        return Term.entries
            .mapNotNull { byTerm[it] }
            .map { input ->
                val perMonthMicros = input.priceMicros / input.term.months
                val savings = if (monthlyMicros != null && monthlyMicros > 0 && input.term != Term.MONTHLY) {
                    val full = monthlyMicros * input.term.months
                    val pct = ((full - input.priceMicros).toDouble() / full * 100).toInt()
                    pct.takeIf { it > 0 }
                } else {
                    null
                }

                PlanOption(
                    term = input.term,
                    productId = input.productId,
                    priceLabel = input.priceLabel,
                    perMonthLabel = formatMoney(perMonthMicros, input.priceLabel, input.currencyCode),
                    savingsPercent = savings,
                    badge = when {
                        input.term == cheapestPerMonth -> Badge.BEST_VALUE
                        input.term == Term.QUARTERLY -> Badge.POPULAR
                        else -> Badge.NONE
                    },
                )
            }
    }

    /**
     * Renders a micro-price in the store's own formatting.
     *
     * The store gives a formatted total but not a formatted per-month figure, and
     * the per-month number is the one users actually compare. Copying the
     * affixes and separator style from the store string keeps the derived figure
     * looking native without hardcoding currency rules — so the affix is copied
     * from whichever side it sits on ("€1.42" and "1,42 €" are both correct, in
     * different markets), and a figure with no currency at all is never shown.
     *
     * Decimals appear only when the currency has a minor unit *and* the store
     * template itself shows one, so a thousands separator ("₩11,900") can never
     * be mistaken for a decimal point. Rounding is half-up, because truncating
     * understates what the user will actually pay.
     */
    internal fun formatMoney(micros: Long, templateLabel: String, currencyCode: String): String {
        val firstDigit = templateLabel.indexOfFirst { it.isDigit() }
        val lastDigit = templateLabel.indexOfLast { it.isDigit() }
        val prefix = if (firstDigit > 0) templateLabel.substring(0, firstDigit) else ""
        val suffix = if (lastDigit >= 0) templateLabel.substring(lastDigit + 1) else ""
        val numericCore = if (firstDigit >= 0) templateLabel.substring(firstDigit, lastDigit + 1) else ""

        val minorUnits = runCatching {
            Currency.getInstance(currencyCode.trim().uppercase()).defaultFractionDigits
        }.getOrDefault(0).coerceAtLeast(0)

        // Only a separator followed by exactly as many digits as the currency has
        // minor units is a decimal point. "11,900" in a zero-decimal currency, or
        // "1.234" where two decimals are expected, is grouping.
        val decimalSeparator = if (minorUnits > 0) {
            Regex("([.,])\\d{$minorUnits}$").find(numericCore)?.groupValues?.get(1)
        } else {
            null
        }

        val rendered = BigDecimal(micros)
            .divide(MICROS_PER_UNIT)
            .setScale(if (decimalSeparator == null) 0 else minorUnits, RoundingMode.HALF_UP)
            .toPlainString()
            .let { plain -> decimalSeparator?.let { plain.replace(".", it) } ?: plain }

        return prefix + rendered + suffix
    }

    private val MICROS_PER_UNIT = BigDecimal(1_000_000)

    // -----------------------------------------------------------------------
    // Country-aware Student Plan presentation (for eligible under-25 students)
    // -----------------------------------------------------------------------

    data class StudentPlanDisplay(
        val countryCode: String,
        val countryLabel: String,
        val monthlyPriceLabel: String,
        val yearlyPriceLabel: String,
        val yearlyPerMonthLabel: String,
        val yearlySavingsPercent: Int,
    )

    /**
     * What a student price surface shows, after live store prices have been
     * preferred over the hardcoded fallback.
     *
     * @param isLiveStorePrice true only when *every* figure here came from the
     *   store, so the copy may state them as the charge; false as soon as one
     *   of them fell back to [studentPlanDisplayFor], because a store price
     *   shown beside a hardcoded one must not be presented as the charge
     *   either.
     * @param yearlySavingsPercent null when there is nothing honest to compare
     *   against — never a guess.
     */
    data class StudentPriceView(
        val countryLabel: String,
        val monthlyPriceLabel: String,
        val yearlyPriceLabel: String,
        val yearlyPerMonthLabel: String,
        val yearlySavingsPercent: Int?,
        val isLiveStorePrice: Boolean,
    )

    /**
     * Country-localized student pricing labels, for the fifteen selling markets.
     *
     * These are an indicative fallback, used only until RevenueCat returns live
     * Google Play student packages — [studentPriceView] prefers those, and a
     * screen showing these figures must say they are indicative rather than
     * asserting what Play will charge.
     *
     * Monthly and yearly only: there is no quarterly student plan, so
     * [Term.QUARTERLY] never appears here. Regular-plan prices, quarterly tiers
     * included, come from the store at runtime and are never hardcoded.
     *
     * The euro is three prices, not one. Ireland is the dearest deliberately —
     * it has the highest consumer price level in the eurozone. The euro
     * countries Preamble does not sell in (NL, BE, FI, PT) stay on the Irish
     * figure, which is what they already displayed; inventing a price for a
     * market with no products in it would be worse.
     */
    fun studentPlanDisplayFor(countryCode: String): StudentPlanDisplay {
        val code = countryCode.trim().uppercase()
        return when (code) {
            "IN" -> StudentPlanDisplay(
                countryCode = "IN",
                countryLabel = "India Student Plan",
                monthlyPriceLabel = "₹25",
                yearlyPriceLabel = "₹249",
                yearlyPerMonthLabel = "₹21",
                yearlySavingsPercent = 17,
            )
            "GB" -> StudentPlanDisplay(
                countryCode = "GB",
                countryLabel = "UK Student Plan",
                monthlyPriceLabel = "£0.99",
                yearlyPriceLabel = "£9.99",
                yearlyPerMonthLabel = "£0.83",
                yearlySavingsPercent = 16,
            )
            // Euro, tier 1: Ireland, plus the euro countries with no products.
            "IE", "NL", "BE", "FI", "PT" -> StudentPlanDisplay(
                countryCode = code,
                countryLabel = "Europe Student Plan",
                monthlyPriceLabel = "€1.29",
                yearlyPriceLabel = "€12.99",
                yearlyPerMonthLabel = "€1.08",
                yearlySavingsPercent = 16,
            )
            // Euro, tier 2.
            "DE", "AT", "FR" -> StudentPlanDisplay(
                countryCode = code,
                countryLabel = "Europe Student Plan",
                monthlyPriceLabel = "€0.99",
                yearlyPriceLabel = "€9.99",
                yearlyPerMonthLabel = "€0.83",
                yearlySavingsPercent = 16,
            )
            // Euro, tier 3.
            "ES", "IT" -> StudentPlanDisplay(
                countryCode = code,
                countryLabel = "Europe Student Plan",
                monthlyPriceLabel = "€0.89",
                yearlyPriceLabel = "€8.99",
                yearlyPerMonthLabel = "€0.75",
                yearlySavingsPercent = 16,
            )
            "JP" -> StudentPlanDisplay(
                countryCode = "JP",
                countryLabel = "Japan Student Plan",
                monthlyPriceLabel = "¥180",
                yearlyPriceLabel = "¥1,800",
                yearlyPerMonthLabel = "¥150",
                yearlySavingsPercent = 17,
            )
            "KR" -> StudentPlanDisplay(
                countryCode = "KR",
                countryLabel = "South Korea Student Plan",
                monthlyPriceLabel = "₩1,200",
                yearlyPriceLabel = "₩11,900",
                yearlyPerMonthLabel = "₩992",
                yearlySavingsPercent = 17,
            )
            "AU" -> StudentPlanDisplay(
                countryCode = "AU",
                countryLabel = "Australia Student Plan",
                monthlyPriceLabel = "A$1.99",
                yearlyPriceLabel = "A$19.99",
                yearlyPerMonthLabel = "A$1.67",
                yearlySavingsPercent = 16,
            )
            "CH" -> StudentPlanDisplay(
                countryCode = "CH",
                countryLabel = "Switzerland Student Plan",
                monthlyPriceLabel = "CHF 1.40",
                yearlyPriceLabel = "CHF 13.90",
                yearlyPerMonthLabel = "CHF 1.16",
                yearlySavingsPercent = 17,
            )
            "DK" -> StudentPlanDisplay(
                countryCode = "DK",
                countryLabel = "Denmark Student Plan",
                monthlyPriceLabel = "kr 9",
                yearlyPriceLabel = "kr 89",
                yearlyPerMonthLabel = "kr 7.42",
                yearlySavingsPercent = 18,
            )
            "NO" -> StudentPlanDisplay(
                countryCode = "NO",
                countryLabel = "Norway Student Plan",
                monthlyPriceLabel = "kr 15",
                yearlyPriceLabel = "kr 149",
                yearlyPerMonthLabel = "kr 12.42",
                yearlySavingsPercent = 17,
            )
            "SE" -> StudentPlanDisplay(
                countryCode = "SE",
                countryLabel = "Sweden Student Plan",
                monthlyPriceLabel = "kr 13",
                yearlyPriceLabel = "kr 129",
                yearlyPerMonthLabel = "kr 10.75",
                yearlySavingsPercent = 17,
            )
            else -> StudentPlanDisplay(
                countryCode = code.ifBlank { "US" },
                countryLabel = "Student Plan",
                monthlyPriceLabel = "$1.49",
                yearlyPriceLabel = "$14.99",
                yearlyPerMonthLabel = "$1.25",
                yearlySavingsPercent = 16,
            )
        }
    }

    /**
     * Student pricing as a screen should show it: the live store price when one
     * has loaded, the indicative fallback otherwise.
     *
     * One source for every student price surface, so the paywall row, the
     * onboarding card and the verification sheet cannot disagree about what the
     * plan costs. [isLiveStorePrice] is true only when every figure loaded from
     * the store; a partial offering — one base plan live while the other is
     * still in review or mis-mapped — leaves it false and the copy must then
     * present the whole view as an indicative "from" price.
     *
     * Savings are derived from the real store prices whenever they are
     * available, through the same arithmetic as [buildOptions], and come back
     * null when there is no live monthly price to compare against.
     */
    fun studentPriceView(
        countryCode: String,
        livePlans: List<PlanInput> = emptyList(),
    ): StudentPriceView {
        val display = studentPlanDisplayFor(countryCode)
        // No quarterly student plan exists, so a quarterly package configured by
        // mistake must never reach a student display.
        val live = buildOptions(livePlans.filter { it.term != Term.QUARTERLY })
        val monthly = live.firstOrNull { it.term == Term.MONTHLY }
        val yearly = live.firstOrNull { it.term == Term.YEARLY }

        return StudentPriceView(
            countryLabel = display.countryLabel,
            monthlyPriceLabel = monthly?.priceLabel ?: display.monthlyPriceLabel,
            yearlyPriceLabel = yearly?.priceLabel ?: display.yearlyPriceLabel,
            yearlyPerMonthLabel = yearly?.perMonthLabel ?: display.yearlyPerMonthLabel,
            yearlySavingsPercent = if (live.isEmpty()) {
                display.yearlySavingsPercent
            } else {
                yearly?.savingsPercent
            },
            // All of them live, or none of them. An offering carrying only one
            // of the two packages would otherwise hand a caller one store price
            // beside one hardcoded price and let it state both as the charge.
            isLiveStorePrice = monthly != null && yearly != null,
        )
    }

    /** Whether each student plan tile can be picked, and which one is highlighted. */
    data class StudentTiles(
        val monthlyEnabled: Boolean,
        val monthlySelected: Boolean,
        val yearlyEnabled: Boolean,
        val yearlySelected: Boolean,
    )

    /**
     * The student plan tiles as the store allows them.
     *
     * With a partial offering (one student base plan live, the other missing or
     * still in review) the term the store cannot sell is disabled, and the
     * highlight sits on the term the purchase would charge. The selected tile and
     * the disclosure beneath it therefore always name the same period. With
     * nothing live both tiles stay open: every figure is indicative and nothing
     * can be charged yet.
     *
     * @param liveTerms terms of the student packages the store returned.
     * @param chargedTerm term of the package the purchase button would buy, if any.
     * @param requestedTerm the tile the user last picked.
     */
    fun studentTiles(liveTerms: Set<Term>, chargedTerm: Term?, requestedTerm: Term): StudentTiles {
        val monthlyEnabled = liveTerms.isEmpty() || Term.MONTHLY in liveTerms
        val yearlyEnabled = liveTerms.isEmpty() || Term.YEARLY in liveTerms
        val yearlyShown = (chargedTerm ?: requestedTerm) == Term.YEARLY
        return StudentTiles(
            monthlyEnabled = monthlyEnabled,
            monthlySelected = monthlyEnabled && !yearlyShown,
            yearlyEnabled = yearlyEnabled,
            yearlySelected = yearlyEnabled && yearlyShown,
        )
    }
}
