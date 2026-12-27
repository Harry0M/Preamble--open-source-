package com.theblankstate.preamble.ui.components

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.billing.PremiumCatalog
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.billing.RevenueCatManager
import com.theblankstate.preamble.billing.StudentOtpChallenge
import com.theblankstate.preamble.billing.StudentVerificationRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Country-aware student discount plan cards + JetBrains SWOT domain & Resend OTP verification,
 * unlocking Google Play Student subscription checkout once verified.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentVerificationSheet(
    studentAge: Int?,
    countryCode: String,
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
    val display = remember(countryCode) { PremiumCatalog.studentPlanDisplayFor(countryCode) }

    var selectedTerm by rememberSaveable { mutableStateOf(initialTerm) }
    var collegeEmail by rememberSaveable { mutableStateOf("") }
    var otpCode by rememberSaveable { mutableStateOf("") }
    var challenge by remember { mutableStateOf<StudentOtpChallenge?>(null) }
    var resendCooldownSec by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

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
    val monthlyLabel = liveMonthlyPkg?.product?.price?.formatted ?: display.monthlyPriceLabel
    val yearlyLabel = liveYearlyPkg?.product?.price?.formatted ?: display.yearlyPriceLabel
    val chosenPackage: Package? = when (selectedTerm) {
        PremiumCatalog.Term.YEARLY -> liveYearlyPkg ?: liveMonthlyPkg ?: studentPackages.firstOrNull()
        else -> liveMonthlyPkg ?: liveYearlyPkg ?: studentPackages.firstOrNull()
    }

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
                        display.countryLabel,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        "Get Preamble Pro from $monthlyLabel / month",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Monthly & Yearly side-by-side plan selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StudentBillingTile(
                    title = "Monthly",
                    price = monthlyLabel,
                    caption = "Billed monthly",
                    badge = null,
                    selected = selectedTerm != PremiumCatalog.Term.YEARLY,
                    onClick = { selectedTerm = PremiumCatalog.Term.MONTHLY },
                    modifier = Modifier.weight(1f),
                )
                StudentBillingTile(
                    title = "Yearly",
                    price = yearlyLabel,
                    caption = "${display.yearlyPerMonthLabel}/mo equiv.",
                    badge = "SAVE ${display.yearlySavingsPercent}%",
                    selected = selectedTerm == PremiumCatalog.Term.YEARLY,
                    onClick = { selectedTerm = PremiumCatalog.Term.YEARLY },
                    modifier = Modifier.weight(1f),
                )
            }

            when {
                !isSignedIn -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Sign in with Google to verify your college email and keep your student plan synced.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    Button(
                        onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch {
                                val res = AuthManager.signInWithGoogle(context)
                                busy = false
                                if (res.isFailure) {
                                    errorMsg = "Google sign-in failed. Please try again."
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = CircleShape,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text("Sign in with Google", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                studentStatus.isCurrentlyValid() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFE7F7EF))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF137333), modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Verified student",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0D5626),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                studentStatus.institutionName.ifBlank { studentStatus.studentEmail },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF137333),
                            )
                        }
                    }

                    if (chosenPackage != null) {
                        val activePrice = chosenPackage.product.price.formatted
                        val interval = if (selectedTerm == PremiumCatalog.Term.YEARLY) "year" else "month"
                        Button(
                            onClick = {
                                val host = activity ?: return@Button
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
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = CircleShape,
                        ) {
                            if (busy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text("Continue to Google Play · $activePrice/$interval", fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            "$activePrice every $interval via Google Play. Cancel anytime in Play subscriptions.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "Your student status is verified! Google Play is still loading the student offer for this build — tap below to refresh Play Store offerings.",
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
                            Text("Refresh Google Play pricing", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                challenge == null -> {
                    Text(
                        "Enter your college email",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "We verify your domain using the JetBrains university registry and email a 6-digit code.",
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
                    Button(
                        onClick = {
                            busy = true
                            errorMsg = null
                            infoMsg = null
                            scope.launch {
                                val res = StudentVerificationRepository.startVerification(
                                    collegeEmail = collegeEmail,
                                    age = studentAge,
                                    countryCode = countryCode,
                                )
                                busy = false
                                res.onSuccess {
                                    challenge = it
                                    resendCooldownSec = 60
                                    infoMsg = "Code sent to ${it.maskedEmail}"
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Could not verify email."
                                }
                            }
                        },
                        enabled = collegeEmail.contains("@") && !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = CircleShape,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text("Send verification code", fontWeight = FontWeight.Bold)
                        }
                    }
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
                            Text("Enter the 6-digit OTP sent to ${active.maskedEmail}", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(6)
                            otpCode = digits
                            errorMsg = null
                        },
                        placeholder = { Text("6-digit code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch {
                                val res = StudentVerificationRepository.confirmOtp(context, otpCode)
                                busy = false
                                res.onSuccess {
                                    challenge = null
                                    infoMsg = "Student verified!"
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Verification failed."
                                }
                            }
                        },
                        enabled = otpCode.length == 6 && !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = CircleShape,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text("Verify code", fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { challenge = null; otpCode = ""; errorMsg = null }) {
                            Text("Change email")
                        }
                        TextButton(
                            enabled = resendCooldownSec == 0 && !busy,
                            onClick = {
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    val res = StudentVerificationRepository.startVerification(collegeEmail, studentAge, countryCode)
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
                            Text(if (resendCooldownSec > 0) "Resend in ${resendCooldownSec}s" else "Resend code")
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
                    Text("Explore other plans instead")
                }
            }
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
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(180),
        label = "studentTileBg",
    )
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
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
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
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
