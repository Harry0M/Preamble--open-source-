package com.theblankstate.preamble.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.revenuecat.purchases.models.Period
import com.theblankstate.preamble.R
import com.theblankstate.preamble.billing.PremiumCatalog

/**
 * A free-trial phase as the app may state it.
 *
 * Deliberately not a constant: `TRIAL_DAYS` does not exist anywhere in this
 * project, the trial is configured per market in Play, and South Korea has no
 * trial at all. The only honest source is the live offer, so this is only ever
 * built from one — and when none has loaded, the trial sentence is omitted
 * rather than guessed.
 */
data class TrialOffer(val count: Int, val period: TrialPeriod)

enum class TrialPeriod { DAYS, MONTHS }

/**
 * The term this package actually bills on, or null when [PremiumCatalog.Term]
 * cannot name it.
 *
 * A selected tile is a request, not a fact: where a surface falls back to
 * another package because the store cannot sell the selected term, the period
 * in the disclosure has to come from the package being charged, or the
 * sentence states one plan's period against another plan's price.
 */
fun Package.billingTerm(): PremiumCatalog.Term? = when (packageType) {
    PackageType.MONTHLY -> PremiumCatalog.Term.MONTHLY
    PackageType.THREE_MONTH -> PremiumCatalog.Term.QUARTERLY
    PackageType.ANNUAL -> PremiumCatalog.Term.YEARLY
    else -> null
}

/**
 * Reads the free-trial phase off a live RevenueCat package, or null when the
 * offer has no trial, uses a period we cannot state plainly, or has not loaded.
 */
fun Package.freeTrialOffer(): TrialOffer? {
    val freePeriod = product.defaultOption?.freePhase?.billingPeriod ?: return null
    if (freePeriod.value <= 0) return null
    return when (freePeriod.unit) {
        Period.Unit.DAY -> TrialOffer(freePeriod.value, TrialPeriod.DAYS)
        Period.Unit.WEEK -> TrialOffer(freePeriod.value * 7, TrialPeriod.DAYS)
        Period.Unit.MONTH -> TrialOffer(freePeriod.value, TrialPeriod.MONTHS)
        Period.Unit.YEAR -> TrialOffer(freePeriod.value * 12, TrialPeriod.MONTHS)
        else -> null
    }
}

/**
 * The one pre-purchase disclosure, shown above every purchase button.
 *
 * One component rather than one per surface: two disclosures can drift, and a
 * stale one is the kind of claim that gets an app pulled. It states the price
 * Play will charge, the billing period, the trial and what happens when it
 * ends, that the plan renews itself, and where to cancel — which is what
 * Japan's final-confirmation-screen rule, the EU Consumer Rights Directive
 * Art. 6, California's ARL and Play's own subscriptions policy each ask for.
 *
 * [studentOffer] adds the three statements Play's eligibility-based-discount
 * rule requires: who qualifies, how we verify it, and what happens afterwards.
 *
 * @param priceLabel the store-formatted total for the selected plan.
 * @param trial read from the live offer; null omits the sentence entirely.
 */
@Composable
fun BillingDisclosure(
    priceLabel: String,
    term: PremiumCatalog.Term,
    trial: TrialOffer?,
    modifier: Modifier = Modifier,
    studentOffer: Boolean = false,
) {
    val period = stringResource(
        when (term) {
            PremiumCatalog.Term.MONTHLY -> R.string.billing_period_month
            PremiumCatalog.Term.QUARTERLY -> R.string.billing_period_quarter
            PremiumCatalog.Term.YEARLY -> R.string.billing_period_year
        }
    )

    val sentences = buildList {
        add(stringResource(R.string.billing_disclosure_price, priceLabel, period))
        if (trial != null) {
            val length = when (trial.period) {
                TrialPeriod.DAYS ->
                    pluralStringResource(R.plurals.billing_trial_days, trial.count, trial.count)
                TrialPeriod.MONTHS ->
                    pluralStringResource(R.plurals.billing_trial_months, trial.count, trial.count)
            }
            add(stringResource(R.string.billing_disclosure_trial, length, priceLabel))
        }
        add(stringResource(R.string.billing_disclosure_renewal))
        if (studentOffer) {
            add(stringResource(R.string.billing_disclosure_student_eligibility))
            add(stringResource(R.string.billing_disclosure_student_verification))
            add(stringResource(R.string.billing_disclosure_student_after_eligibility))
        }
    }

    Text(
        text = sentences.joinToString(" "),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
    )
}
