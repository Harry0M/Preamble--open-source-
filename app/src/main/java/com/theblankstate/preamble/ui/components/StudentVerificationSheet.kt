package com.theblankstate.preamble.ui.components

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.theblankstate.preamble.R
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.billing.PremiumCatalog
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.billing.RevenueCatManager
import com.theblankstate.preamble.billing.StudentEligibility
import com.theblankstate.preamble.billing.StudentOtpChallenge
import com.theblankstate.preamble.billing.StudentVerificationRepository
import com.theblankstate.preamble.data.UserProfileStore
import com.theblankstate.preamble.data.UserRole
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Country-aware student discount plan cards + JetBrains SWOT domain & Resend OTP verification,
 * unlocking Google Play Student subscription checkout once verified.
 *
 * Reachable from every paywall, for every user, so it has to cope with someone
 * who is not a student: an unanswered age is asked for here rather than
 * dead-ending on the server's refusal, and a profile that plainly does not
 * qualify is told so before any code is emailed.
 *
 * What the user will be charged, and the terms around it, are stated once by
 * [BillingDisclosure] and sourced from [PremiumCatalog.studentPriceView]. This
 * file holds no such copy of its own, so the student sheet and the paywall
 * cannot drift apart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentVerificationSheet(
    studentAge: Int?,
    countryCode: String,
    studentRole: UserRole? = null,
    initialTerm: PremiumCatalog.Term = PremiumCatalog.Term.MONTHLY,
    onDismiss: () -> Unit,
    onSubscribed: () -> Unit,
    onExploreOtherPlans: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val user by AuthManager.currentUser.collectAsState()
    val isSignedIn = user != null && user?.isAnonymous != true
    val studentStatus by StudentVerificationRepository.status.collectAsState()
    val offerings by RevenueCatManager.currentOfferings.collectAsState()
    val studentPackages = remember(offerings) { RevenueCatManager.studentOfferingPackages(offerings) }
    val price = remember(offerings, countryCode) {
        PremiumCatalog.studentPriceView(countryCode, RevenueCatManager.studentPlanInputs(offerings))
    }

    var selectedTerm by rememberSaveable { mutableStateOf(initialTerm) }
    var collegeEmail by rememberSaveable { mutableStateOf("") }
    var otpCode by rememberSaveable { mutableStateOf("") }
    var ageAnswer by rememberSaveable { mutableStateOf("") }
    var savedAge by rememberSaveable { mutableStateOf<Int?>(null) }
    var challenge by remember { mutableStateOf<StudentOtpChallenge?>(null) }
    var resendCooldownSec by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    val effectiveAge = savedAge ?: studentAge
    val eligibility = StudentEligibility.decide(studentRole, effectiveAge)
    // A verification that is still valid outranks the age heuristic: possession
    // of an academic mailbox is the real proof, and the server already accepted
    // it. Someone who turned 25 mid-subscription must not be blocked by it.
    val offerAvailable = studentStatus.isCurrentlyValid() ||
        eligibility != StudentEligibility.Eligibility.NotEligible

    LaunchedEffect(user?.uid) {
        StudentVerificationRepository.loadCached(context)
        if (isSignedIn) {
            StudentVerificationRepository.syncStatus(context)
        }
    }

    LaunchedEffect(Unit) {
        if (studentPackages.isEmpty()) RevenueCatManager.fetchOfferings()
    }

    LaunchedEffect(resendCooldownSec) {
        if (resendCooldownSec > 0) {
            delay(1000)
            resendCooldownSec -= 1
        }
    }

    val liveMonthlyPkg = studentPackages.firstOrNull { it.packageType == PackageType.MONTHLY }
    val liveYearlyPkg = studentPackages.firstOrNull { it.packageType == PackageType.ANNUAL }
    // The store decides what can actually be bought, so the selected tile is a
    // request: with no annual package configured, picking Yearly buys the
    // monthly one. The disclosure therefore reads its period off the package
    // being charged ([chosenTerm]), never off [selectedTerm] — otherwise the
    // final confirmation states one plan's period against another's price. A
    // package whose term cannot be named is not offered at all; there is no
    // honest disclosure to put above that button.
    val chosenPackage: Package? = when (selectedTerm) {
        PremiumCatalog.Term.YEARLY -> liveYearlyPkg ?: liveMonthlyPkg
        else -> liveMonthlyPkg ?: liveYearlyPkg
    } ?: studentPackages.firstOrNull { it.billingTerm() != null }
    val chosenTerm = chosenPackage?.billingTerm()
    // The tiles follow the same package: a term the store cannot sell is
    // disabled, and the highlight sits on the term being charged.
    val tiles = PremiumCatalog.studentTiles(
        liveTerms = studentPackages.mapNotNull { it.billingTerm() }.toSet(),
        chargedTerm = chosenTerm,
        requestedTerm = selectedTerm,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        studentPlanName(countryCode),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        stringResource(
                            if (price.isLiveStorePrice) {
                                R.string.student_sheet_subtitle
                            } else {
                                R.string.student_sheet_subtitle_from
                            },
                            price.monthlyPriceLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (offerAvailable) {
                // Monthly & Yearly side-by-side plan selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StudentBillingTile(
                        title = stringResource(R.string.premium_term_monthly),
                        price = price.monthlyPriceLabel,
                        caption = stringResource(R.string.student_tile_monthly_caption),
                        badge = null,
                        selected = tiles.monthlySelected,
                        enabled = tiles.monthlyEnabled,
                        onClick = { selectedTerm = PremiumCatalog.Term.MONTHLY },
                        modifier = Modifier.weight(1f),
                    )
                    StudentBillingTile(
                        title = stringResource(R.string.student_tile_yearly),
                        price = price.yearlyPriceLabel,
                        caption = stringResource(
                            R.string.student_tile_yearly_caption,
                            price.yearlyPerMonthLabel,
                        ),
                        badge = price.yearlySavingsPercent?.let {
                            stringResource(R.string.student_tile_save_badge, it)
                        },
                        selected = tiles.yearlySelected,
                        enabled = tiles.yearlyEnabled,
                        onClick = { selectedTerm = PremiumCatalog.Term.YEARLY },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (!price.isLiveStorePrice) {
                    Text(
                        stringResource(R.string.student_price_indicative_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when {
                !isSignedIn -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.student_sign_in_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    StudentPrimaryButton(
                        label = stringResource(R.string.common_sign_in_with_google),
                        busy = busy,
                        enabled = !busy,
                        onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch {
                                val res = AuthManager.signInWithGoogle(context)
                                busy = false
                                if (res.isFailure) {
                                    errorMsg = context.getString(R.string.student_sign_in_failed)
                                }
                            }
                        },
                    )
                }

                studentStatus.isCurrentlyValid() -> {
                    VerifiedStudentRow(
                        institution = studentStatus.institutionName.ifBlank { studentStatus.studentEmail },
                    )

                    if (chosenPackage != null && chosenTerm != null) {
                        BillingDisclosure(
                            priceLabel = chosenPackage.product.price.formatted,
                            term = chosenTerm,
                            trial = chosenPackage.freeTrialOffer(),
                            studentOffer = true,
                        )
                        StudentPrimaryButton(
                            label = stringResource(R.string.student_purchase_cta),
                            busy = busy,
                            enabled = !busy,
                            onClick = {
                                val host = activity ?: return@StudentPrimaryButton
                                busy = true
                                errorMsg = null
                                RevenueCatManager.purchase(
                                    activity = host,
                                    packageToPurchase = chosenPackage,
                                    onSuccess = {
                                        busy = false
                                        PremiumState.invalidate()
                                        onSubscribed()
                                    },
                                    onError = { err, cancelled ->
                                        busy = false
                                        if (!cancelled) errorMsg = err.message
                                    },
                                )
                            },
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(R.string.student_offer_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                        OutlinedButton(
                            onClick = { RevenueCatManager.fetchOfferings() },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = CircleShape,
                        ) {
                            Text(stringResource(R.string.student_refresh_pricing), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Said up front, not after a code has been emailed and refused.
                eligibility == StudentEligibility.Eligibility.NotEligible -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                stringResource(R.string.student_not_eligible_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.student_not_eligible_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Age unanswered and the role is not STUDENT: ask here rather
                // than sending a code the server will refuse.
                eligibility == StudentEligibility.Eligibility.Unknown -> {
                    Text(
                        stringResource(R.string.student_age_prompt_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.student_age_prompt_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = ageAnswer,
                        onValueChange = { raw ->
                            ageAnswer = raw.filter { it.isDigit() }.take(2)
                            errorMsg = null
                        },
                        placeholder = { Text(stringResource(R.string.student_age_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StudentPrimaryButton(
                        label = stringResource(R.string.student_age_prompt_continue),
                        busy = busy,
                        enabled = (ageAnswer.toIntOrNull() ?: 0) >= PROFILE_AGE_MIN && !busy,
                        onClick = {
                            val value = ageAnswer.toIntOrNull() ?: return@StudentPrimaryButton
                            errorMsg = null
                            val profile = UserProfileStore.load(context).copy(age = value)
                            UserProfileStore.save(context, profile)
                            UserProfileStore.syncToFirestore(profile)
                            savedAge = value
                        },
                    )
                }

                challenge == null -> {
                    Text(
                        stringResource(R.string.student_email_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.student_email_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = collegeEmail,
                        onValueChange = { collegeEmail = it; errorMsg = null },
                        placeholder = { Text("you@college.edu") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StudentPrimaryButton(
                        label = stringResource(R.string.student_send_code),
                        busy = busy,
                        enabled = collegeEmail.contains("@") && !busy,
                        onClick = {
                            busy = true
                            errorMsg = null
                            infoMsg = null
                            scope.launch {
                                val res = StudentVerificationRepository.startVerification(
                                    context = context,
                                    collegeEmail = collegeEmail,
                                    age = effectiveAge,
                                    countryCode = countryCode,
                                )
                                busy = false
                                res.onSuccess {
                                    challenge = it
                                    resendCooldownSec = 60
                                    infoMsg = context.getString(R.string.student_code_sent, it.maskedEmail)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: context.getString(R.string.student_error_start_failed)
                                }
                            }
                        },
                    )
                }

                else -> {
                    val active = challenge!!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.MarkEmailRead, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(active.institutionName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text(stringResource(R.string.student_enter_code, active.maskedEmail), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(6)
                            otpCode = digits
                            errorMsg = null
                        },
                        placeholder = { Text(stringResource(R.string.student_code_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    StudentPrimaryButton(
                        label = stringResource(R.string.student_verify_code),
                        busy = busy,
                        enabled = otpCode.length == 6 && !busy,
                        onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch {
                                val res = StudentVerificationRepository.confirmOtp(context, otpCode)
                                busy = false
                                res.onSuccess {
                                    challenge = null
                                    infoMsg = context.getString(R.string.student_verified_toast)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: context.getString(R.string.student_error_internal)
                                }
                            }
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { challenge = null; otpCode = ""; errorMsg = null }) {
                            Text(stringResource(R.string.student_change_email))
                        }
                        TextButton(
                            enabled = resendCooldownSec == 0 && !busy,
                            onClick = {
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    val res = StudentVerificationRepository.startVerification(context, collegeEmail, effectiveAge, countryCode)
                                    busy = false
                                    res.onSuccess {
                                        challenge = it
                                        resendCooldownSec = 60
                                    }.onFailure { err ->
                                        errorMsg = err.message
                                    }
                                }
                            },
                        ) {
                            Text(
                                if (resendCooldownSec > 0) {
                                    stringResource(R.string.student_resend_in, resendCooldownSec)
                                } else {
                                    stringResource(R.string.student_resend_code)
                                }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = errorMsg != null) {
                Text(
                    errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            AnimatedVisibility(visible = infoMsg != null && errorMsg == null && !studentStatus.isCurrentlyValid()) {
                Text(
                    infoMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (onExploreOtherPlans != null) {
                TextButton(
                    onClick = onExploreOtherPlans,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(stringResource(R.string.student_explore_other_plans))
                }
            }
        }
    }
}

/** Youngest age the profile accepts, matching the onboarding slider floor. */
private const val PROFILE_AGE_MIN = 13

/**
 * The sheet's single primary action: one 64dp pill, nothing competing with it.
 */
@Composable
private fun StudentPrimaryButton(
    label: String,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        shape = CircleShape,
    ) {
        if (busy) {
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

/**
 * Verified status, in the standard Material positive green.
 *
 * Derived from the theme's own surface rather than fixed hex pairs, which
 * disappeared against Dark and AMOLED.
 */
@Composable
private fun VerifiedStudentRow(institution: String) {
    val onDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val positive = if (onDarkSurface) Color(0xFF81C784) else Color(0xFF2E7D32)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(positive.copy(alpha = if (onDarkSurface) 0.18f else 0.12f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Filled.Verified,
            contentDescription = null,
            tint = positive,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.student_verified_badge),
                fontWeight = FontWeight.Bold,
                color = positive,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                institution,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StudentBillingTile(
    title: String,
    price: String,
    caption: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        animationSpec = tween(180),
        label = "studentTileBg",
    )
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            // Material's disabled-content alpha.
            .alpha(if (enabled) 1f else 0.38f),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (selected) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                price,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (badge != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        badge,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
