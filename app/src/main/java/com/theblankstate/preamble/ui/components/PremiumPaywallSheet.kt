package com.theblankstate.preamble.ui.components

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.theblankstate.preamble.R
import com.theblankstate.preamble.billing.PremiumCatalog
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.billing.RevenueCatManager
import com.theblankstate.preamble.ui.screens.LegalDocumentSheet
import com.theblankstate.preamble.ui.screens.termsAndConditionsSections

/**
 * The paywall.
 *
 * One sheet serves every entry point — header chip, settings row, onboarding,
 * and the AI limit card — because a second paywall is a second place for the
 * price to go stale. It adapts rather than duplicating:
 *
 *  - a subscriber sees their status and a link to manage it in Play, not an offer
 *  - a non-subscriber sees available plans and benefits
 *  - [triggeredBy] only tunes the opening line; the offer itself never changes
 *
 * Prices come entirely from the store via RevenueCat. Nothing is hardcoded, so
 * what a user is shown is always what Play will actually charge them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumPaywallSheet(
    onDismissRequest: () -> Unit,
    /** Short reason the sheet opened, e.g. "You're out of messages for today". */
    triggeredBy: String? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val premium by PremiumState.snapshot.collectAsState()
    val offerings by RevenueCatManager.currentOfferings.collectAsState()
    val userProfile = remember(context) { com.theblankstate.preamble.data.UserProfileStore.load(context) }
    val countryCode = remember(context) {
        com.theblankstate.preamble.locale.LanguageCatalog.detectSuggestion(context).countryCode
    }
    var showStudentSheet by remember { mutableStateOf(false) }
    var showTerms by remember { mutableStateOf(false) }

    var isPurchasing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val packages = offerings?.current?.availablePackages.orEmpty()
    val options = remember(packages) { PremiumCatalog.buildOptions(packages.toPlanInputs()) }

    // The live student offering wins over the hardcoded fallback here too; the
    // row below the purchase button used to print the hardcoded figure
    // unconditionally, which is the price-accuracy exposure.
    val studentPrice = remember(offerings, countryCode) {
        PremiumCatalog.studentPriceView(countryCode, RevenueCatManager.studentPlanInputs(offerings))
    }

    // Default to the best-value plan rather than the cheapest: the longer term is
    // the one worth defaulting to, and it is also the honest "best deal" here.
    var selectedTerm by remember(options) {
        mutableStateOf(
            options.firstOrNull { it.badge == PremiumCatalog.Badge.BEST_VALUE }?.term
                ?: options.lastOrNull()?.term
        )
    }

    // Offerings can arrive after the sheet opens; ask for them if they are absent.
    LaunchedEffect(Unit) {
        if (packages.isEmpty()) RevenueCatManager.fetchOfferings()
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PaywallHeader(triggeredBy = triggeredBy, status = premium.status)

            Spacer(Modifier.height(20.dp))

            if (premium.isPro) {
                SubscriberPanel(
                    status = premium.status,
                    onManage = { openPlaySubscriptions(context) },
                )
            } else {
                BenefitList()

                Spacer(Modifier.height(18.dp))

                FreePlanNote()

                Spacer(Modifier.height(20.dp))

                when {
                    options.isNotEmpty() -> {
                        options.forEach { option ->
                            PlanRow(
                                option = option,
                                selected = option.term == selectedTerm,
                                onSelect = { selectedTerm = option.term },
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    // No products means a misconfigured store or a debug build
                    // that Play cannot serve. Say so instead of showing an empty
                    // sheet with a dead button.
                    else -> PlansUnavailableNote()
                }

                Spacer(Modifier.height(16.dp))

                val chosen = options.firstOrNull { it.term == selectedTerm }
                val chosenPackage = packages.firstOrNull { it.identifierMatches(chosen?.productId) }

                // Above the button, not below it: the disclosure is what the
                // user is agreeing to, so it has to be read before the tap.
                chosen?.let {
                    BillingDisclosure(
                        priceLabel = it.priceLabel,
                        term = it.term,
                        trial = chosenPackage?.freeTrialOffer(),
                    )
                }

                SubscribeButton(
                    enabled = chosen != null && !isPurchasing,
                    isPurchasing = isPurchasing,
                    label = chosen?.let { stringResource(R.string.paywall_continue_to_play) }
                        ?: stringResource(R.string.paywall_plans_unavailable),
                    onClick = {
                        val host = activity ?: return@SubscribeButton
                        val pkg = chosenPackage ?: return@SubscribeButton
                        isPurchasing = true
                        statusMessage = null
                        RevenueCatManager.purchase(
                            activity = host,
                            packageToPurchase = pkg,
                            onSuccess = {
                                isPurchasing = false
                                PremiumState.invalidate()
                                onDismissRequest()
                            },
                            onError = { error, userCancelled ->
                                isPurchasing = false
                                if (!userCancelled) statusMessage = error.message
                            },
                        )
                    },
                )

                Spacer(Modifier.height(10.dp))

                // Directly beneath the purchase option, for everyone. The age
                // heuristic used to hide it, which meant a student whose age was
                // unanswered could never find the discount; the sheet it opens
                // now handles an unknown or ineligible age itself.
                StudentVerifyRow(
                    view = studentPrice,
                    countryCode = countryCode,
                    onClick = { showStudentSheet = true },
                )

                Spacer(Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        statusMessage = null
                        RevenueCatManager.restorePurchases(
                            context = context,
                            onSuccess = {
                                PremiumState.invalidate()
                                statusMessage = context.getString(R.string.paywall_restore_done)
                            },
                            onError = { statusMessage = context.getString(R.string.paywall_restore_nothing) },
                        )
                    }) {
                        Text(stringResource(R.string.paywall_restore), style = MaterialTheme.typography.labelLarge)
                    }
                    TextButton(onClick = { showTerms = true }) {
                        Text(
                            stringResource(R.string.billing_terms_link),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = statusMessage != null) {
                Text(
                    text = statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    if (showStudentSheet) {
        StudentVerificationSheet(
            studentAge = userProfile.age,
            studentRole = userProfile.role,
            countryCode = countryCode,
            onDismiss = { showStudentSheet = false },
            onSubscribed = {
                showStudentSheet = false
                onDismissRequest()
            },
        )
    }

    if (showTerms) {
        LegalDocumentSheet(
            title = stringResource(R.string.legal_terms_title),
            sections = termsAndConditionsSections(),
            onDismiss = { showTerms = false },
        )
    }
}

/**
 * "Verify as student", directly beneath the purchase option.
 *
 * Rendered for every user at every entry point: the discount is worth nothing
 * if only a profile that already answered the age question can see it. It is a
 * flat tinted row rather than a bordered one, and it never pre-empts the
 * purchase button above it.
 */
@Composable
private fun StudentVerifyRow(
    view: PremiumCatalog.StudentPriceView,
    countryCode: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.School,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.paywall_student_row_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        if (view.isLiveStorePrice) {
                            R.string.paywall_student_row_price
                        } else {
                            R.string.paywall_student_row_price_from
                        },
                        studentPlanName(countryCode),
                        view.monthlyPriceLabel,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.paywall_student_row_action),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PaywallHeader(triggeredBy: String?, status: PremiumState.Status) {
    Box(
        modifier = Modifier
            .size(60.dp)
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
            imageVector = Icons.Filled.WorkspacePremium,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(32.dp),
        )
    }

    Spacer(Modifier.height(14.dp))

    Text(
        text = when (status) {
            PremiumState.Status.TRIALING -> stringResource(R.string.paywall_header_trialing)
            PremiumState.Status.ACTIVE -> stringResource(R.string.premium_product_name)
            PremiumState.Status.CANCELLED -> stringResource(R.string.paywall_header_cancelled)
            PremiumState.Status.GRACE -> stringResource(R.string.paywall_header_grace)
            PremiumState.Status.PAUSED -> stringResource(R.string.paywall_header_paused)
            PremiumState.Status.EXPIRED -> stringResource(R.string.paywall_header_expired)
            PremiumState.Status.FREE -> stringResource(R.string.premium_product_name)
        },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
    )

    triggeredBy?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BenefitList() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PremiumCatalog.benefits().forEach { benefit ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(benefit.title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(benefit.detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    benefit.freeValue?.let {
                        Text(
                            text = stringResource(R.string.paywall_free_plan_value, stringResource(it)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * What the free plan keeps.
 *
 * Shown on purpose, right under the Premium list. A paywall that implies the
 * app is useless without paying earns refunds and one-star reviews; this one
 * says plainly that the app keeps working, and that Premium buys the parts that
 * run on our servers. It also makes the trial feel like a trial rather than a
 * countdown to being locked out.
 */
@Composable
private fun FreePlanNote() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.paywall_free_forever_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            PremiumCatalog.freeAlwaysIncludes().forEach { line ->
                Text(
                    text = stringResource(R.string.paywall_free_forever_item, stringResource(line)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlanRow(
    option: PremiumCatalog.PlanOption,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val border = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(option.term.labelRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (option.badge != PremiumCatalog.Badge.NONE) {
                        Spacer(Modifier.width(8.dp))
                        PlanBadge(option.badge)
                    }
                }
                Spacer(Modifier.height(2.dp))
                // The per-month figure is what users compare across terms, so it
                // sits directly under the term rather than beside the total.
                Text(
                    text = stringResource(R.string.paywall_per_month, option.perMonthLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = option.priceLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                option.savingsPercent?.let {
                    Text(
                        text = stringResource(R.string.paywall_save_percent, it),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanBadge(badge: PremiumCatalog.Badge) {
    val (label, container) = when (badge) {
        PremiumCatalog.Badge.BEST_VALUE -> stringResource(R.string.paywall_badge_best_value) to MaterialTheme.colorScheme.primary
        PremiumCatalog.Badge.POPULAR -> stringResource(R.string.paywall_badge_popular) to MaterialTheme.colorScheme.tertiary
        PremiumCatalog.Badge.NONE -> return
    }
    Surface(shape = RoundedCornerShape(6.dp), color = container) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun SubscribeButton(
    enabled: Boolean,
    isPurchasing: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        if (isPurchasing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text(label, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SubscriberPanel(status: PremiumState.Status, onManage: () -> Unit) {
    Text(
        text = when (status) {
            PremiumState.Status.TRIALING -> stringResource(R.string.paywall_subscriber_trialing)
            PremiumState.Status.CANCELLED -> stringResource(R.string.paywall_subscriber_cancelled)
            PremiumState.Status.GRACE -> stringResource(R.string.paywall_subscriber_grace)
            else -> stringResource(R.string.paywall_subscriber_active)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )

    Spacer(Modifier.height(18.dp))

    Button(
        onClick = onManage,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(25.dp),
    ) {
        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.paywall_manage_subscription), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PlansUnavailableNote() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Text(
            text = stringResource(R.string.paywall_plans_unavailable_note),
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Deep link to the user's Play subscription page, falling back to the list. */
private fun openPlaySubscriptions(context: android.content.Context) {
    val uri = "https://play.google.com/store/account/subscriptions?package=${context.packageName}"
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
    }
}

// ---------------------------------------------------------------------------
// RevenueCat ↔ PremiumCatalog adapters
// ---------------------------------------------------------------------------

/**
 * Maps RevenueCat packages onto the pure [PremiumCatalog.PlanInput] model.
 *
 * Only the three terms we sell are kept; anything else configured in the
 * dashboard is ignored rather than rendered as a mystery fourth option.
 */
private fun List<Package>.toPlanInputs(): List<PremiumCatalog.PlanInput> = mapNotNull { pkg ->
    val term = when (pkg.packageType) {
        PackageType.MONTHLY -> PremiumCatalog.Term.MONTHLY
        PackageType.THREE_MONTH -> PremiumCatalog.Term.QUARTERLY
        PackageType.ANNUAL -> PremiumCatalog.Term.YEARLY
        else -> null
    } ?: return@mapNotNull null

    val price = pkg.product.price
    PremiumCatalog.PlanInput(
        term = term,
        productId = pkg.identifier,
        priceMicros = price.amountMicros,
        priceLabel = price.formatted,
        currencyCode = price.currencyCode,
    )
}

private fun Package.identifierMatches(productId: String?): Boolean =
    productId != null && identifier == productId
