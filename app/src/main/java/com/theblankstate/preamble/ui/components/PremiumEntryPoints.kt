package com.theblankstate.preamble.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theblankstate.preamble.R
import com.theblankstate.preamble.billing.PremiumCatalog
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.billing.RevenueCatManager
import com.theblankstate.preamble.billing.StudentEligibility
import com.theblankstate.preamble.data.UserRole

/**
 * The discoverable ways into the paywall.
 *
 * These exist because the paywall previously had exactly one entry point — the
 * AI chat limit card — which meant a user who wanted to pay had to first
 * exhaust their daily messages to find out how. Both components below read
 * [PremiumState] so they can never disagree with the sheet about whether the
 * user is already a subscriber.
 */

/**
 * Compact chip for the home top bar.
 *
 * Reads "PRO" for a subscriber and "Try Pro" otherwise, and renders nothing at
 * all in the states where an offer would be wrong or confusing. Deliberately
 * small: a persistent upsell in a top bar is easy to overdo, and this one has to
 * live next to the alarm action without shouting over it.
 */
@Composable
fun ProChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val premium by PremiumState.snapshot.collectAsState()
    val isSubscriber = premium.isPro

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (isSubscriber) Color.Transparent else MaterialTheme.colorScheme.primaryContainer,
        border = if (isSubscriber) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        } else {
            null
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.WorkspacePremium,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = premium.shortLabel,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Full-width settings row — the primary, always-findable entry point.
 *
 * Shows live status rather than a static "Upgrade" label, so it doubles as the
 * place a subscriber checks what they are on and when it renews. That is also
 * why it never hides: a paying user needs somewhere to reach "manage
 * subscription", and Play requires that to be reachable in-app.
 */
@Composable
fun PremiumSettingsRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val premium by PremiumState.snapshot.collectAsState()

    val headline: String
    val support: String
    when (premium.status) {
        PremiumState.Status.FREE ->
            headline = "Preamble Premium"
        PremiumState.Status.TRIALING ->
            headline = "Premium · Free trial"
        PremiumState.Status.ACTIVE ->
            headline = "Premium · Active"
        PremiumState.Status.CANCELLED ->
            headline = "Premium · Ending soon"
        PremiumState.Status.GRACE ->
            headline = "Premium · Payment issue"
        PremiumState.Status.PAUSED ->
            headline = "Premium · Paused"
        PremiumState.Status.EXPIRED ->
            headline = "Premium · Expired"
    }
    support = when (premium.status) {
        PremiumState.Status.FREE ->
            "Cloud backup, Google sync and higher AI limits"
        PremiumState.Status.TRIALING ->
            "Billing starts when the trial ends"
        PremiumState.Status.ACTIVE ->
            "Tap to manage or cancel"
        PremiumState.Status.CANCELLED ->
            "Auto-renew is off · tap to resubscribe"
        PremiumState.Status.GRACE ->
            "Update your payment method to keep Premium"
        PremiumState.Status.PAUSED ->
            "Resume from Play Store"
        PremiumState.Status.EXPIRED ->
            "Tap to start again"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary,
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = support,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Onboarding card shown to a brand-new, non-subscribed user.
 *
 * Taller and more explicit than the settings row because at this point the user
 * has no idea Premium exists. "Maybe later" is given equal visual weight to the
 * trial button on purpose — an onboarding paywall that traps people fails Play
 * review and earns one-star reviews.
 */
@Composable
fun PremiumOnboardingCard(
    onStartTrial: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    userAge: Int? = null,
    userRole: UserRole? = null,
    countryCode: String = "US",
    onExploreStudentPlan: (() -> Unit)? = null,
) {
    // One rule for who qualifies, shared with the post-onboarding student
    // screen and the server, so the two can never disagree.
    val qualifies = StudentEligibility.decide(userRole, userAge) ==
        StudentEligibility.Eligibility.Eligible && onExploreStudentPlan != null
    val offerings by RevenueCatManager.currentOfferings.collectAsState()
    // The live store price wins; the catalogue figure is only indicative, and
    // the copy below says so rather than asserting a charge.
    val studentPrice = remember(offerings, countryCode) {
        PremiumCatalog.studentPriceView(countryCode, RevenueCatManager.studentPlanInputs(offerings))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary,
                        )
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.WorkspacePremium,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp),
            )
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "Explore Premium",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = "Back up tasks, sync Calendar & Tasks, and unlock higher daily AI limits.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )

        Spacer(Modifier.height(22.dp))

        if (qualifies) {
            // Primary Student Plan card / button for an eligible student
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onExploreStudentPlan),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primary,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = studentPrice.countryLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Explore Student Plan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            if (studentPrice.isLiveStorePrice) {
                                R.string.student_price_pair
                            } else {
                                R.string.student_price_pair_from
                            },
                            studentPrice.monthlyPriceLabel,
                            studentPrice.yearlyPriceLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .clickable(onClick = onStartTrial),
                shape = RoundedCornerShape(25.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Explore Other Plans",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(onClick = onStartTrial),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "See plans",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onSkip),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Continue with the free plan",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = "You can view available plans anytime in Settings.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

/** Arrangement helper kept here so all three entry points share one spacing scale. */
internal val PremiumEntrySpacing = Arrangement.spacedBy(10.dp)
