package com.theblankstate.preamble.billing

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
        val title: String,
        val detail: String,
        /** Free-tier equivalent, shown as the "before" side of the comparison. */
        val freeValue: String? = null,
    )

    /** The server meters AI by tokens and may change limits per model. */
    fun benefits(): List<Benefit> = listOf(
        Benefit(
            title = "Task and focus history backup",
            detail = "Restore backed-up tasks and signed-in focus sessions on a new device. " +
                "Your local tasks remain available if your plan ends.",
            freeValue = "Local task storage",
        ),
        Benefit(
            title = "Google Calendar, both ways",
            detail = "Tasks appear in your calendar and calendar events appear in Preamble, " +
                "kept in step automatically.",
            freeValue = "Not available",
        ),
        Benefit(
            title = "Google Tasks sync",
            detail = "Stays in step with Google Tasks on every device you use.",
            freeValue = "Not available",
        ),
        Benefit(
            title = "More AI usage every day",
            detail = "Higher daily limits for chat, planning and turning text into tasks.",
            freeValue = "Standard daily limits",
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
    fun freeAlwaysIncludes(): List<String> = listOf(
        "Unlimited tasks, subtasks and habits",
        "Create tasks straight from a notification",
        "AI understands what you type and fills in the details",
        "Reminders and alarms",
        "Share tasks with friends and work in circles",
        "AI chat and day planning within daily limits",
        "Widgets, themes, Pomodoro and focus history",
    )

    // -----------------------------------------------------------------------
    // Plan presentation
    // -----------------------------------------------------------------------

    /** How long a plan bills for. Ordering is the display order on the paywall. */
    enum class Term(val months: Int, val label: String, val interval: String) {
        MONTHLY(1, "Monthly", "month"),
        QUARTERLY(3, "3 months", "3 months"),
        YEARLY(12, "12 months", "year"),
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
                    perMonthLabel = formatMoney(perMonthMicros, input.priceLabel),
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
     * Renders a micro-price using the symbol from a store-formatted price.
     *
     * The store gives a formatted total but not a formatted per-month figure, and
     * the per-month number is the one users actually compare. Reusing the symbol
     * and separator style from the store string keeps the derived figure looking
     * native without hardcoding currency rules.
     */
    internal fun formatMoney(micros: Long, templateLabel: String): String {
        val symbol = templateLabel.takeWhile { !it.isDigit() && it != ' ' }.trim()
        val units = micros / 1_000_000.0

        // Currencies the store formats without decimals (¥480, ₩5900) look wrong
        // with them, so follow the template's lead.
        val templateHasDecimals = templateLabel.contains('.') || templateLabel.contains(',')
        val rendered = if (templateHasDecimals && units < 1000) {
            String.format("%.2f", units)
        } else {
            units.toLong().toString()
        }
        return if (symbol.isEmpty()) rendered else "$symbol$rendered"
    }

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
     * Provides country-localized student pricing labels (used until live Google Play student
     * offering packages are returned by RevenueCat).
     */
    fun studentPlanDisplayFor(countryCode: String): StudentPlanDisplay {
        return when (countryCode.trim().uppercase()) {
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
            "DE", "FR", "ES", "IT", "NL", "BE", "AT", "FI", "PT", "IE" -> StudentPlanDisplay(
                countryCode = countryCode.uppercase(),
                countryLabel = "Europe Student Plan",
                monthlyPriceLabel = "€1.29",
                yearlyPriceLabel = "€12.99",
                yearlyPerMonthLabel = "€1.08",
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
            else -> StudentPlanDisplay(
                countryCode = countryCode.uppercase().ifBlank { "US" },
                countryLabel = "Student Plan",
                monthlyPriceLabel = "$1.49",
                yearlyPriceLabel = "$14.99",
                yearlyPerMonthLabel = "$1.25",
                yearlySavingsPercent = 16,
            )
        }
    }
}
