package com.theblankstate.preamble.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.theblankstate.preamble.R
import com.theblankstate.preamble.analytics.AnalyticsManager
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.data.PrimaryGoal
import com.theblankstate.preamble.data.TasksPerDay
import com.theblankstate.preamble.data.UserProfile
import com.theblankstate.preamble.data.UserProfileStore
import com.theblankstate.preamble.data.UserRole
import com.theblankstate.preamble.referral.AttributionDecision
import com.theblankstate.preamble.referral.PendingReferrerStore
import com.theblankstate.preamble.referral.ReferralAttribution
import com.theblankstate.preamble.referral.ReferralRepository
import com.theblankstate.preamble.ui.theme.ThemePreferences
import kotlinx.coroutines.launch
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import java.util.concurrent.TimeUnit
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private const val ONBOARDING_PAGES = 12
private const val PAGE_WELCOME = 0
private const val PAGE_LOGIN = 1
private const val PAGE_WELCOME_BACK = 2
private const val PAGE_NAME = 3
private const val PAGE_AGE_GENDER = 4
private const val PAGE_ROLE = 5
private const val PAGE_LANGUAGE = 6
private const val PAGE_TASKS_GOAL = 7
private const val PAGE_NOTATIONS = 8
private const val PAGE_PERMISSIONS = 9
private const val PAGE_REVEAL = 10

/**
 * Final onboarding step: the Premium offer.
 *
 * Placed last, after the reveal, so the user has already seen what the app does
 * before being shown a price — an offer up front converts worse and reads as a
 * paywall. Skipping is a first-class choice here, not a buried link.
 */
private const val PAGE_PREMIUM = 11

/**
 * Records a referral attribution for a brand-new account (Growth-loops
 * Requirements 2.2, 2.4, 2.5, 2.6, 6.3).
 *
 * Reads and consumes the single-use pending referrer, resolves it to a uid,
 * and runs the pure [ReferralAttribution.decide]. Only an [AttributionDecision.Attribute]
 * result writes a pending `/referrals` doc and fires the `referral-signup` event;
 * every [AttributionDecision.Skipped] outcome leaves account creation untouched
 * with no write. All work is wrapped so a referral failure can never block sign-up.
 */
private suspend fun recordReferralAttribution(
    context: Context,
    newAccountUid: String,
    referralRepository: ReferralRepository = ReferralRepository(),
) {
    runCatching {
        val pendingReferrerId = PendingReferrerStore.consume(context)
        if (pendingReferrerId.isNullOrBlank()) return  // Req 2.5: nothing retained.

        val resolvedReferrerUid = referralRepository.resolveReferrer(pendingReferrerId)
        val newAccountPreambleId = UserProfileStore.ensurePreambleId(context)

        val decision = ReferralAttribution.decide(
            pendingReferrerId = pendingReferrerId,
            resolvedReferrerUid = resolvedReferrerUid,
            newAccountUid = newAccountUid,
            newAccountPreambleId = newAccountPreambleId,
        )

        if (decision is AttributionDecision.Attribute) {
            referralRepository.createPendingAttribution(
                referrerUid = decision.referrerUid,
                referrerPreambleId = decision.referrerPreambleId,
            )
            AnalyticsManager.trackReferralSignup()  // Req 6.3
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { ONBOARDING_PAGES })

    // Premium offer state for the final onboarding page.
    val premiumSnapshot by com.theblankstate.preamble.billing.PremiumState.snapshot.collectAsState()
    var showOnboardingPaywall by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AnalyticsManager.trackOnboardingStarted()
    }

    val hasAudioPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val hasNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true

    var audioPermGranted by remember { mutableStateOf(hasAudioPerm) }
    var notifPermGranted by remember { mutableStateOf(hasNotifPerm) }
    var permissionBlinkSignal by remember { mutableIntStateOf(0) }
    var isExistingUser by rememberSaveable { mutableStateOf(false) }
    var loginUserName by rememberSaveable { mutableStateOf<String?>(null) }

    // Profile state threaded across pages
    var profileName by rememberSaveable { mutableStateOf("") }
    var profileAge by rememberSaveable { mutableStateOf<Int?>(null) }
    var profileGender by rememberSaveable { mutableStateOf<String?>(null) }
    var profileRole by rememberSaveable { mutableStateOf<UserRole?>(null) }
    var profileTasks by rememberSaveable { mutableStateOf<TasksPerDay?>(null) }
    var profileGoals by rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver<Set<PrimaryGoal>, String>(
            save = { goals -> goals.joinToString(",") { g -> g.key } },
            restore = { raw ->
                if (raw.isBlank()) emptySet()
                else raw.split(',').mapNotNull { PrimaryGoal.fromKey(it) }.toSet()
            }
        )
    ) { mutableStateOf(emptySet()) }
    val profileLanguages = remember { mutableStateListOf<String>() }

    fun buildProfile(): UserProfile = UserProfile(
        name = profileName.trim().ifBlank { null },
        age = profileAge,
        gender = profileGender,
        role = profileRole,
        tasksPerDay = profileTasks,
        goal = profileGoals.firstOrNull(),
        goals = profileGoals,
        preferredLanguages = profileLanguages.toList(),
    )

    // Gate advancement per-page based on required answers
    fun canAdvance(currentPage: Int): Boolean = when (currentPage) {
        PAGE_NAME -> profileName.trim().length >= 2
        PAGE_AGE_GENDER -> profileAge != null && profileGender != null
        PAGE_ROLE -> profileRole != null
        PAGE_TASKS_GOAL -> profileTasks != null && profileGoals.isNotEmpty()
        PAGE_PERMISSIONS -> notifPermGranted && audioPermGranted
        else -> true
    }

    val imageLoader = remember {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            background = Color.White,
            surface = Color.White,
            onBackground = Color.Black,
            onSurface = Color.Black,
            primary = Color.Black,
            onPrimary = Color.White
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                beyondViewportPageCount = 0,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 100.dp)
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    when (page) {
                        PAGE_WELCOME -> WelcomePage(context, imageLoader)
                        PAGE_LOGIN -> LoginPage(
                            context = context,
                            imageLoader = imageLoader,
                            onLoginResult = { signInResult ->
                                if (signInResult != null) {
                                    AnalyticsManager.trackOnboardingChoice(hasAccount = true)
                                    isExistingUser = !signInResult.isNewUser
                                    loginUserName = signInResult.user.displayName
                                    if (!signInResult.isNewUser) {
                                        // Existing user → Welcome Back celebration
                                        scope.launch { pagerState.animateScrollToPage(PAGE_WELCOME_BACK) }
                                    } else {
                                        // New user → full onboarding
                                        // Growth-loops Req 2.2/2.4/2.5/2.6/6.3: at first account
                                        // creation, attribute this account to a retained referrer
                                        // (if any). Any Skipped decision leaves sign-up unchanged
                                        // with no /referrals write.
                                        scope.launch {
                                            recordReferralAttribution(
                                                context = context,
                                                newAccountUid = signInResult.user.uid,
                                            )
                                        }
                                        scope.launch { pagerState.animateScrollToPage(PAGE_NAME) }
                                    }
                                }
                            },
                            onSkip = {
                                // Skip login → new user flow
                                AnalyticsManager.trackOnboardingChoice(hasAccount = false)
                                isExistingUser = false
                                scope.launch { pagerState.animateScrollToPage(PAGE_NAME) }
                            }
                        )
                        PAGE_WELCOME_BACK -> WelcomeBackPage(
                            userName = loginUserName,
                            onFinish = {
                                // Persist minimal profile for existing user
                                val p = UserProfile(
                                    name = loginUserName,
                                    onboardingCompletedAt = System.currentTimeMillis()
                                )
                                UserProfileStore.save(context, p)
                                onComplete()
                            }
                        )
                        PAGE_NAME -> NameQuestionPage(
                            name = profileName,
                            onNameChange = { profileName = it }
                        )
                        PAGE_AGE_GENDER -> AgeGenderQuestionPage(
                            age = profileAge,
                            gender = profileGender,
                            onAgeChange = { profileAge = it },
                            onGenderChange = { profileGender = it }
                        )
                        PAGE_ROLE -> RoleQuestionPage(
                            role = profileRole,
                            onRoleChange = { profileRole = it }
                        )
                        PAGE_LANGUAGE -> LanguageSelectionPage(
                            selectedLanguages = profileLanguages,
                            onLanguagesChange = { langs ->
                                profileLanguages.clear()
                                profileLanguages.addAll(langs)
                            }
                        )
                        PAGE_TASKS_GOAL -> TasksGoalQuestionPage(
                            tasksPerDay = profileTasks,
                            goals = profileGoals,
                            onTasksChange = { profileTasks = it },
                            onGoalsChange = { profileGoals = it }
                        )
                        PAGE_NOTATIONS -> NotationsPage()
                        PAGE_PERMISSIONS -> PermissionsPage(
                            context = context,
                            imageLoader = imageLoader,
                            notifGranted = notifPermGranted,
                            audioGranted = audioPermGranted,
                            onNotifChange = { notifPermGranted = it },
                            onAudioChange = { audioPermGranted = it },
                            blinkSignal = permissionBlinkSignal,
                        )
                        PAGE_REVEAL -> RevealPage(
                            profile = UserProfileStore.load(context),
                            // Advance to the Premium offer instead of finishing.
                            // A subscriber (restored purchase, or an existing Pro
                            // user reinstalling) skips it — showing them an offer
                            // they already bought is the fastest way to look broken.
                            onFinish = {
                                if (premiumSnapshot.isPro) {
                                    onComplete()
                                } else {
                                    scope.launch { pagerState.animateScrollToPage(PAGE_PREMIUM) }
                                }
                            }
                        )
                        PAGE_PREMIUM -> PremiumOnboardingPage(
                            onSeePlans = { showOnboardingPaywall = true },
                            onSkip = onComplete,
                        )
                    }
                }
            }

            // Bottom Navigation — hidden on Login, WelcomeBack, and Reveal (they have own CTAs)
            // Premium is excluded alongside Reveal: both carry their own CTAs, and
            // a Next button next to a price would imply the purchase is required
            // to continue.
            val showBottomNav = pagerState.currentPage != PAGE_LOGIN &&
                    pagerState.currentPage != PAGE_WELCOME_BACK &&
                    pagerState.currentPage != PAGE_REVEAL &&
                    pagerState.currentPage != PAGE_PREMIUM
            if (showBottomNav) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.White)
                        .padding(horizontal = 24.dp, vertical = 24.dp)
                ) {
                    // Progress bar
                    val visiblePages = ONBOARDING_PAGES - 2 // Exclude Login + WelcomeBack
                    val effectivePage = when {
                        pagerState.currentPage <= PAGE_WELCOME -> 0
                        pagerState.currentPage >= PAGE_NAME -> pagerState.currentPage - 2 // Offset for login/welcomeback
                        else -> 0
                    }
                    val progress = (effectivePage + 1).toFloat() / visiblePages.toFloat()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.08f))
                    ) {
                        val animProgress by animateFloatAsState(
                            targetValue = progress.coerceIn(0f, 1f),
                            animationSpec = tween(300),
                            label = "progress"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animProgress)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.Black)
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pagerState.currentPage > PAGE_NAME) {
                            TextButton(onClick = {
                                scope.launch {
                                    val prev = (pagerState.currentPage - 1).coerceAtLeast(PAGE_NAME)
                                    pagerState.animateScrollToPage(prev)
                                }
                            }) {
                                Text("Back", color = Color.Gray, fontWeight = FontWeight.Medium)
                            }
                        } else {
                            Spacer(modifier = Modifier.width(48.dp))
                        }

                        val enabled = canAdvance(pagerState.currentPage) || pagerState.currentPage == PAGE_PERMISSIONS
                        val isLastBeforeReveal = pagerState.currentPage == PAGE_PERMISSIONS
                        Button(
                            onClick = {
                                scope.launch {
                                    if (!canAdvance(pagerState.currentPage)) {
                                        if (pagerState.currentPage == PAGE_PERMISSIONS) {
                                            permissionBlinkSignal++
                                            Toast.makeText(context, "Please allow the required permissions to continue.", Toast.LENGTH_SHORT).show()
                                        }
                                        return@launch
                                    }
                                    if (isLastBeforeReveal) {
                                        // Save profile before reveal
                                        val profile = buildProfile().copy(onboardingCompletedAt = System.currentTimeMillis())
                                        UserProfileStore.save(context, profile)
                                        UserProfileStore.syncToFirestore(UserProfileStore.load(context))
                                    }
                                    val next = (pagerState.currentPage + 1).coerceAtMost(ONBOARDING_PAGES - 1)
                                    pagerState.animateScrollToPage(next)
                                }
                            },
                            enabled = enabled,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Black,
                                contentColor = Color.White,
                                disabledContainerColor = Color.Black.copy(alpha = 0.25f),
                                disabledContentColor = Color.White,
                            ),
                            modifier = Modifier.height(48.dp).widthIn(min = 120.dp)
                        ) {
                            Text(if (isLastBeforeReveal) "Finish" else "Next", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }

    // Paywall for the onboarding offer. Dismissing it leaves the user on the
    // Premium page with "Continue with the free plan" still available, so a
    // closed sheet never strands them mid-onboarding.
    if (showOnboardingPaywall) {
        com.theblankstate.preamble.ui.components.PremiumPaywallSheet(
            onDismissRequest = {
                showOnboardingPaywall = false
                // A purchase during onboarding should finish it immediately
                // rather than leaving the offer on screen.
                if (premiumSnapshot.isPro) onComplete()
            },
            triggeredBy = "Start with everything unlocked.",
        )
    }
}

@Composable
fun FeatureTag(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    SuggestionChip(
        onClick = { },
        label = { Text(text, fontWeight = FontWeight.SemiBold, color = Color.Black) },
        icon = { if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.Black) },
        shape = CircleShape,
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = Color(0xFFF5F5F5)
        ),
        border = null
    )
}

@Composable
fun WelcomePage(context: Context, imageLoader: ImageLoader) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.wildlife}")
                .crossfade(true).build(),
            contentDescription = "Wildlife Welcome",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Clear mind.\nEmpty inbox.",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                lineHeight = 40.sp,
                color = Color.Black,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Text(
                "Dump your thoughts instantly, and focus on what actually matters right now.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.Gray,
                lineHeight = 24.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeatureTag("Mental Clarity", Icons.Default.AutoAwesome)
                FeatureTag("Instant Capture", Icons.Default.Bolt)
            }
        }
    }
}

@Composable
fun LoginPage(
    context: Context,
    imageLoader: ImageLoader,
    onLoginResult: (AuthManager.SignInResult?) -> Unit,
    onSkip: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showTermsSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.doodle_logged_in}")
                .crossfade(true).build(),
            contentDescription = "Sign in",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(0.4f).fillMaxWidth().padding(16.dp)
        )

        Column(modifier = Modifier.weight(0.6f).fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
            Text(
                "One tap to sync.",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                color = Color.Black,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Text(
                "Sign in to share tasks and use AI. Premium adds cloud backup and Google Calendar and Tasks sync.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.Gray,
                lineHeight = 24.sp,
                modifier = Modifier.padding(bottom = 24.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).padding(8.dp)
            ) {
                Checkbox(
                    checked = termsAccepted,
                    onCheckedChange = { termsAccepted = it },
                    colors = CheckboxDefaults.colors(checkedColor = Color.Black, uncheckedColor = Color.Gray, checkmarkColor = Color.White)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val annotated = androidx.compose.ui.text.buildAnnotatedString {
                    append("I agree to the ")
                    pushStringAnnotation(tag = "PRIVACY", annotation = "privacy")
                    withStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        )
                    ) { append("Privacy Policy") }
                    pop()
                    append(" & ")
                    pushStringAnnotation(tag = "TERMS", annotation = "terms")
                    withStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        )
                    ) { append("Terms") }
                    pop()
                    append(".")
                }
                androidx.compose.foundation.text.ClickableText(
                    text = annotated,
                    style = MaterialTheme.typography.bodySmall.copy(color = Color.Black),
                    onClick = { offset ->
                        when {
                            annotated.getStringAnnotations("PRIVACY", offset, offset).isNotEmpty() -> showPrivacySheet = true
                            annotated.getStringAnnotations("TERMS", offset, offset).isNotEmpty() -> showTermsSheet = true
                            else -> termsAccepted = !termsAccepted
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    if (!termsAccepted) {
                        Toast.makeText(context, "Please accept terms first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isLoading = true
                    scope.launch {
                        val result = AuthManager.signInWithGoogle(context)
                        isLoading = false
                        if (result.isSuccess) {
                            onLoginResult(result.getOrNull())
                        } else {
                            val error = result.exceptionOrNull()
                            val message = if (error is androidx.credentials.exceptions.GetCredentialException) {
                                "Sign-in unavailable. Please check storage space or try again."
                            } else {
                                "Sign in failed. Please try again."
                            }
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black),
                enabled = termsAccepted && !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign in with Google", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    if (!termsAccepted) {
                        Toast.makeText(context, "Please accept terms first", Toast.LENGTH_SHORT).show()
                        return@OutlinedButton
                    }
                    onSkip()
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Black),
                border = null
            ) {
                Text("Start Offline (Skip)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }

    if (showPrivacySheet) {
        LegalDocumentSheet(
            title = "Privacy Policy",
            sections = privacyPolicySections(),
            onDismiss = { showPrivacySheet = false },
        )
    }

    if (showTermsSheet) {
        LegalDocumentSheet(
            title = "Terms and Conditions",
            sections = termsAndConditionsSections(),
            onDismiss = { showTermsSheet = false },
        )
    }
}

@Composable
fun WelcomeBackPage(userName: String?, onFinish: () -> Unit) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val greet = userName?.takeIf { it.isNotBlank() }?.let { "Welcome back, $it!" } ?: "Welcome back!"

    val party = remember {
        listOf(
            Party(
                emitter = Emitter(duration = 3, TimeUnit.SECONDS).perSecond(40),
                position = Position.Relative(0.0, 0.0).between(Position.Relative(1.0, 0.0))
            ),
            Party(
                emitter = Emitter(duration = 3, TimeUnit.SECONDS).perSecond(40),
                position = Position.Relative(0.5, 0.0)
            )
        )
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(300)
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        kotlinx.coroutines.delay(500)
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        kotlinx.coroutines.delay(400)
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
    }

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.5f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f),
        label = "wbScale"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        KonfettiView(modifier = Modifier.fillMaxSize(), parties = party)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("android.resource://${context.packageName}/${R.raw.doodle_thank_you}")
                    .crossfade(true).build(),
                contentDescription = "Thank You",
                imageLoader = imageLoader,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .scale(scale)
                    .padding(horizontal = 24.dp)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    greet,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.Black,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-0.5).sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    "Your data is still here.\nPick up right where you left off.",
                    fontSize = 16.sp,
                    color = Color.Gray,
                    textAlign = TextAlign.Center,
                    lineHeight = 24.sp,
                    modifier = Modifier.padding(bottom = 28.dp)
                )
                Button(
                    onClick = onFinish,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text("Let's go", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun NotationsPage() {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.notations}")
                .crossfade(true).build(),
            contentDescription = "Notations",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("YOUR NOTATION SYSTEM", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.Gray, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(6.dp))
            Text("A new way to plan.", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp), color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("Every task gets a visual indicator so you know how it behaves.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Spacer(Modifier.height(16.dp))
            // Compact notation rows
            NotationRow(title = "One-Day Task", desc = "Disappears if not done today.", type = "solid")
            Spacer(Modifier.height(10.dp))
            NotationRow(title = "Active Until Complete", desc = "Rolls over until finished.", type = "half_dotted")
            Spacer(Modifier.height(10.dp))
            NotationRow(title = "Recurring Task", desc = "Repeats on your schedule.", type = "fully_dotted")
        }
    }
}

@Composable
fun NotationCard(title: String, desc: String, type: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF5F5F5))
            .padding(20.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(modifier = Modifier.padding(top = 2.dp, end = 18.dp)) {
            when (type) {
                "solid" -> {
                    Canvas(modifier = Modifier.size(40.dp)) {
                        drawCircle(color = Color.Black, radius = size.width / 2)
                    }
                }
                "half_dotted" -> {
                    Canvas(modifier = Modifier.size(40.dp)) {
                        drawArc(
                            color = Color.Black,
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f))
                        )
                        drawArc(
                            color = Color.Black,
                            startAngle = 0f,
                            sweepAngle = 180f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
                "fully_dotted" -> {
                    Canvas(modifier = Modifier.size(40.dp)) {
                        drawCircle(
                            color = Color.Black,
                            radius = size.width / 2,
                            style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f))
                        )
                    }
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Color.Black)
            Spacer(modifier = Modifier.height(4.dp))
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray, lineHeight = 20.sp)
        }
    }
}

@Composable
fun NotationRow(title: String, desc: String, type: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.padding(end = 12.dp), contentAlignment = Alignment.Center) {
            when (type) {
                "solid" -> Canvas(modifier = Modifier.size(22.dp)) {
                    drawCircle(color = Color.Black, radius = size.width / 2)
                }
                "half_dotted" -> Canvas(modifier = Modifier.size(22.dp)) {
                    drawArc(color = Color.Black, startAngle = 180f, sweepAngle = 180f, useCenter = false,
                        style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)))
                    drawArc(color = Color.Black, startAngle = 0f, sweepAngle = 180f, useCenter = false,
                        style = Stroke(width = 2.5f))
                }
                "fully_dotted" -> Canvas(modifier = Modifier.size(22.dp)) {
                    drawCircle(color = Color.Black, radius = size.width / 2,
                        style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)))
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black)
            Text(desc, fontSize = 12.sp, color = Color.Gray, lineHeight = 16.sp)
        }
    }
}

@Composable
fun PermissionsPage(
    context: Context,
    imageLoader: ImageLoader,
    notifGranted: Boolean,
    audioGranted: Boolean,
    onNotifChange: (Boolean) -> Unit,
    onAudioChange: (Boolean) -> Unit,
    blinkSignal: Int = 0,
) {
    val currentThemeMode by ThemePreferences.themeMode.collectAsState()
    val materialYou by ThemePreferences.materialYou.collectAsState()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onNotifChange(granted)
        if (granted) {
            // Permission just granted — kick the service so it can post its first
            // notification immediately (was blocked during app startup when permission
            // wasn't yet active).
            com.theblankstate.preamble.notification.TaskNotificationService.start(context)
        } else {
            Toast.makeText(context, "The task bar needs notification access to stay visible.", Toast.LENGTH_SHORT).show()
        }
    }
    
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onAudioChange(granted)
        if (!granted) Toast.makeText(context, "Voice capture needs microphone access.", Toast.LENGTH_SHORT).show()
    }

    // Give the benefit copy a moment on screen before Android's native prompts.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1700)
        if (!notifGranted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onNotifChange(true)
            }
        }
        kotlinx.coroutines.delay(800)
        if (!audioGranted) {
            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.doodle_privacy}")
                .crossfade(true).build(),
            contentDescription = "Permissions",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(150.dp).fillMaxWidth().padding(horizontal = 8.dp)
        )
        
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Set up your workspace.",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                color = Color.Black,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                "Pick a clean theme, then turn on the capture tools that make Preamble feel instant.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.Gray,
                lineHeight = 24.sp,
                modifier = Modifier.padding(bottom = 18.dp)
            )

            OnboardingThemePicker(
                currentMode = currentThemeMode,
                materialYou = materialYou,
                onSelect = { choice ->
                    applyOnboardingTheme(context, choice)
                },
            )

            Spacer(modifier = Modifier.height(18.dp))

            PermissionRow(
                title = "Always-ready task bar",
                desc = "Preamble works best when your task bar stays visible. Enable it to add and view today's tasks instantly.",
                icon = Icons.Default.Notifications,
                isGranted = notifGranted,
                attentionSignal = blinkSignal,
                onRequest = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onNotifChange(true)
                    }
                }
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            PermissionRow(
                title = "Voice capture",
                desc = "Enable it to capture a task the moment you think of it, hands-free and without typing.",
                icon = Icons.Default.Mic,
                isGranted = audioGranted,
                attentionSignal = blinkSignal,
                onRequest = {
                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            )
        }
    }
}

private enum class OnboardingThemeChoice {
    MATERIAL, LIGHT, DARK, AMOLED
}

private fun applyOnboardingTheme(context: Context, choice: OnboardingThemeChoice) {
    ThemePreferences.setColor(context, null)
    when (choice) {
        OnboardingThemeChoice.MATERIAL -> {
            ThemePreferences.setThemeMode(context, ThemePreferences.ThemeMode.SYSTEM)
            ThemePreferences.setMaterialYou(context, true)
        }
        OnboardingThemeChoice.LIGHT -> {
            ThemePreferences.setMaterialYou(context, false)
            ThemePreferences.setThemeMode(context, ThemePreferences.ThemeMode.LIGHT)
        }
        OnboardingThemeChoice.DARK -> {
            ThemePreferences.setMaterialYou(context, false)
            ThemePreferences.setThemeMode(context, ThemePreferences.ThemeMode.DARK)
        }
        OnboardingThemeChoice.AMOLED -> {
            ThemePreferences.setMaterialYou(context, false)
            ThemePreferences.setThemeMode(context, ThemePreferences.ThemeMode.AMOLED)
        }
    }
}

@Composable
private fun OnboardingThemePicker(
    currentMode: ThemePreferences.ThemeMode,
    materialYou: Boolean,
    onSelect: (OnboardingThemeChoice) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Theme",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = Color.Black,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeChoiceCard(
                label = "Material",
                desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "System colors" else "System style",
                active = materialYou,
                preview = listOf(Color(0xFFE9EEF8), Color(0xFFB9C7E6), Color.White),
                onClick = { onSelect(OnboardingThemeChoice.MATERIAL) },
                modifier = Modifier.weight(1f),
            )
            ThemeChoiceCard(
                label = "Light",
                desc = "White base",
                active = !materialYou && currentMode == ThemePreferences.ThemeMode.LIGHT,
                preview = listOf(Color.White, Color(0xFFEDEDED), Color.Black),
                onClick = { onSelect(OnboardingThemeChoice.LIGHT) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeChoiceCard(
                label = "Dark",
                desc = "Soft dark",
                active = !materialYou && currentMode == ThemePreferences.ThemeMode.DARK,
                preview = listOf(Color(0xFF121212), Color(0xFF2C2C2C), Color.White),
                onClick = { onSelect(OnboardingThemeChoice.DARK) },
                modifier = Modifier.weight(1f),
            )
            ThemeChoiceCard(
                label = "AMOLED",
                desc = "Pure black",
                active = !materialYou && currentMode == ThemePreferences.ThemeMode.AMOLED,
                preview = listOf(Color.Black, Color(0xFF101010), Color.White),
                onClick = { onSelect(OnboardingThemeChoice.AMOLED) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ThemeChoiceCard(
    label: String,
    desc: String,
    active: Boolean,
    preview: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) Color.Black else Color(0xFFF5F5F5),
        animationSpec = tween(180),
        label = "themeChoiceBg",
    )
    val fg = if (active) Color.White else Color.Black
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        border = null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                preview.take(3).forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = 1.dp,
                                color = if (color == Color.White) Color.Black.copy(alpha = 0.18f) else Color.Transparent,
                                shape = CircleShape,
                            )
                    )
                }
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg, fontWeight = FontWeight.Bold)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.68f), maxLines = 1)
        }
    }
}

@Composable
fun PermissionRow(
    title: String,
    desc: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isGranted: Boolean,
    attentionSignal: Int = 0,
    onRequest: () -> Unit,
) {
    val pulse = remember { Animatable(1f) }
    val attentionColor by animateColorAsState(
        targetValue = if (!isGranted && pulse.value > 1f) Color(0xFFFFF1F1) else if (isGranted) Color(0xFFEDEDED) else Color(0xFFF5F5F5),
        animationSpec = tween(110),
        label = "permissionAttentionColor",
    )

    LaunchedEffect(attentionSignal, isGranted) {
        if (attentionSignal > 0 && !isGranted) {
            pulse.snapTo(1f)
            repeat(3) {
                pulse.animateTo(1.035f, animationSpec = tween(120, easing = FastOutSlowInEasing))
                pulse.animateTo(1f, animationSpec = tween(120, easing = FastOutSlowInEasing))
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pulse.value)
            .clickable(enabled = !isGranted, onClick = onRequest),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = attentionColor),
        border = null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(if (isGranted) Color.Black else Color.LightGray),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (isGranted) Icons.Default.Check else icon, contentDescription = null, tint = Color.White)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.ExtraBold, color = Color.Black)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
            }
        }
    }
}

/* ────────────────── Question pages (commitment-consistency) ────────────────── */

@Composable
private fun QuestionHeader(kicker: String, title: String, sub: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            kicker.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.Gray,
            letterSpacing = 1.6.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Text(
            title,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
            color = Color.Black,
            lineHeight = 40.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Text(
            sub,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.Gray,
            lineHeight = 22.sp,
        )
    }
}

@Composable
fun NameQuestionPage(name: String, onNameChange: (String) -> Unit) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.what_should_be_call_you}")
                .crossfade(true).build(),
            contentDescription = "What should we call you",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Step 1 of 5", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.Gray, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(6.dp))
            Text("What should we call you?", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp), color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("Just a first name — used to make Preamble feel like yours.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 40) onNameChange(it) },
                placeholder = { Text("Your name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun AgeGenderQuestionPage(
    age: Int?,
    gender: String?,
    onAgeChange: (Int?) -> Unit,
    onGenderChange: (String?) -> Unit,
) {
    data class GenderOpt(val key: String, val label: String, val icon: ImageVector)
    val genderOptions = listOf(
        GenderOpt("male", "Male", Icons.Filled.Person),
        GenderOpt("female", "Female", Icons.Filled.Female),
        GenderOpt("nonbinary", "Non-binary", Icons.Filled.Transgender),
        GenderOpt("na", "Skip", Icons.Filled.VisibilityOff),
    )
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var sliderAge by remember(age) { mutableStateOf((age ?: 22).coerceIn(8, 99)) }
    var lastHapticAge by remember { mutableStateOf(sliderAge) }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.a_bit_more_about_you}")
                .crossfade(true).build(),
            contentDescription = "A bit more about you",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Step 2 of 5", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.Gray, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(6.dp))
            Text("A bit about you.", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp), color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("Helps us tune reminders and perks.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Spacer(Modifier.height(14.dp))
            // Gender capsules
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                genderOptions.forEach { opt ->
                    val selected = gender == opt.key
                    val bg by animateColorAsState(if (selected) Color.Black else Color(0xFFF0F0F0), tween(200), label = "gBg")
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .clickable {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onGenderChange(if (selected) null else opt.key)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(opt.icon, contentDescription = opt.label, tint = if (selected) Color.White else Color.Black, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(opt.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.DarkGray)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // Age slider
            Row(verticalAlignment = Alignment.Bottom) {
                Text(sliderAge.toString(), fontSize = 42.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black, letterSpacing = (-2).sp)
                Spacer(Modifier.width(6.dp))
                Text("years", fontSize = 14.sp, color = Color.Gray, modifier = Modifier.padding(bottom = 6.dp))
            }
            Slider(
                value = sliderAge.toFloat(),
                onValueChange = { v ->
                    val next = v.toInt().coerceIn(8, 99)
                    if (next != sliderAge) {
                        sliderAge = next
                        onAgeChange(next)
                        if (next != lastHapticAge) {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            lastHapticAge = next
                        }
                    }
                },
                valueRange = 8f..99f,
                steps = (99 - 8 - 1),
                modifier = Modifier.fillMaxWidth()
            )
            LaunchedEffect(Unit) { onAgeChange(sliderAge) }
        }
    }
}

@Composable
fun RoleQuestionPage(role: UserRole?, onRoleChange: (UserRole?) -> Unit) {
    data class RoleOpt(val value: UserRole, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
    val opts = listOf(
        RoleOpt(UserRole.STUDENT, "Student", Icons.Filled.School),
        RoleOpt(UserRole.WORKING, "Working professional", Icons.Filled.Work),
        RoleOpt(UserRole.OTHER, "Something else", Icons.Filled.AutoAwesome),
    )
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.what_describes_you_best}")
                .crossfade(true).build(),
            contentDescription = "What describes you best",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Step 3 of 5", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.Gray, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(6.dp))
            Text("What best describes you?", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp), color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("Helps us pick sensible defaults.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                opts.forEach { opt ->
                    val selected = role == opt.value
                    val bg by animateColorAsState(if (selected) Color.Black else Color(0xFFF0F0F0), tween(200), label = "roleBg")
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .clickable { onRoleChange(if (selected) null else opt.value) }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(opt.icon, contentDescription = null, tint = if (selected) Color.White else Color.Black, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(opt.label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.Black)
                    }
                }
            }
        }
    }
}

@Composable
fun TasksGoalQuestionPage(
    tasksPerDay: TasksPerDay?,
    goals: Set<PrimaryGoal>,
    onTasksChange: (TasksPerDay?) -> Unit,
    onGoalsChange: (Set<PrimaryGoal>) -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Map slider value to TasksPerDay enum
    val initialSlider = when (tasksPerDay) {
        TasksPerDay.LIGHT -> 2
        TasksPerDay.MODERATE -> 6
        TasksPerDay.HEAVY -> 12
        null -> 5
    }
    var sliderValue by remember(tasksPerDay) { mutableStateOf(initialSlider) }
    var lastHapticVal by remember { mutableStateOf(sliderValue) }

    fun sliderToTasksPerDay(v: Int): TasksPerDay = when {
        v <= 3 -> TasksPerDay.LIGHT
        v <= 8 -> TasksPerDay.MODERATE
        else -> TasksPerDay.HEAVY
    }

    // Material icons for goals
    fun goalIcon(g: PrimaryGoal): ImageVector = when (g) {
        PrimaryGoal.STUDY -> Icons.Filled.Book
        PrimaryGoal.WORK -> Icons.Filled.BusinessCenter
        PrimaryGoal.HEALTH -> Icons.Filled.FitnessCenter
        PrimaryGoal.HABIT -> Icons.Filled.Loop
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.how_much_do_you_juggle}")
                .crossfade(true).build(),
            contentDescription = "How much do you juggle",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Step 4 of 5", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.Gray, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(6.dp))
            Text("How much do you juggle?", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp), color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("And what's the one thing you want to win at?", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Spacer(Modifier.height(12.dp))
            // Compact number + slider
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (sliderValue >= 15) "15+" else sliderValue.toString(),
                    fontSize = 38.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black, letterSpacing = (-2).sp
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.padding(bottom = 4.dp)) {
                    Text("tasks", fontSize = 13.sp, color = Color.Gray)
                    Text(sliderToTasksPerDay(sliderValue).hint, fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Medium)
                }
            }
            Slider(
                value = sliderValue.toFloat(),
                onValueChange = { v ->
                    val next = v.roundToInt().coerceIn(1, 15)
                    if (next != sliderValue) {
                        sliderValue = next
                        onTasksChange(sliderToTasksPerDay(next))
                        if (next != lastHapticVal) {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            lastHapticVal = next
                        }
                    }
                },
                valueRange = 1f..15f,
                steps = 13,
                modifier = Modifier.fillMaxWidth()
            )
            LaunchedEffect(Unit) { onTasksChange(sliderToTasksPerDay(sliderValue)) }
            // Goals as capsules
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Primary goals", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black)
                Text("Pick up to 2 · ${goals.size}/2", fontSize = 11.sp, color = Color.Gray)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryGoal.values().forEach { g ->
                    val selected = g in goals
                    val bg by animateColorAsState(if (selected) Color.Black else Color(0xFFF0F0F0), tween(200), label = "gBg")
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .clickable {
                                val next = if (selected) goals - g
                                else if (goals.size >= 2) {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    Toast.makeText(context, "Pick max 2 goals", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                } else goals + g
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onGoalsChange(next)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(goalIcon(g), contentDescription = g.label, tint = if (selected) Color.White else Color.Black, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(g.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.Black)
                    }
                }
            }
        }
    }
}

/* ────────────────── Reveal (Peak-End moment) ────────────────── */

@Composable
fun RevealPage(profile: UserProfile, onFinish: () -> Unit) {
    val greet = profile.name?.takeIf { it.isNotBlank() }?.let { "Nice to meet you, $it." } ?: "You're all set."
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "YOU'RE IN",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Gray,
                letterSpacing = 1.8.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                greet,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
                textAlign = TextAlign.Center,
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Start with one task",
                fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "Add a task and tap Start Timer. Open Focus history to see how much time you spent on it.",
                fontSize = 16.sp, color = Color.DarkGray, textAlign = TextAlign.Center, lineHeight = 23.sp,
            )
        }

        Button(
            onClick = onFinish,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text("Let's go", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LanguageSelectionPage(
    selectedLanguages: List<String>,
    onLanguagesChange: (List<String>) -> Unit,
) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(selectedLanguages) } }
    var searchQuery by remember { mutableStateOf("") }

    // Comprehensive world languages list
    val allLanguages = remember {
        listOf(
            "English", "Hindi", "Hinglish", "Spanish", "French", "German", "Portuguese", "Italian",
            "Russian", "Japanese", "Chinese (Mandarin)", "Chinese (Cantonese)", "Korean", "Arabic",
            "Turkish", "Dutch", "Polish", "Swedish", "Norwegian", "Danish", "Finnish",
            "Greek", "Czech", "Romanian", "Hungarian", "Bulgarian", "Croatian", "Serbian",
            "Slovak", "Slovenian", "Lithuanian", "Latvian", "Estonian", "Ukrainian",
            "Bengali", "Tamil", "Telugu", "Marathi", "Gujarati", "Kannada", "Malayalam",
            "Punjabi", "Urdu", "Odia", "Assamese", "Nepali", "Sinhala",
            "Thai", "Vietnamese", "Indonesian", "Malay", "Filipino", "Burmese", "Khmer", "Lao",
            "Hebrew", "Persian (Farsi)", "Pashto", "Kurdish", "Azerbaijani", "Georgian", "Armenian",
            "Swahili", "Amharic", "Hausa", "Yoruba", "Igbo", "Zulu", "Afrikaans",
            "Maori", "Samoan", "Tongan", "Hawaiian",
            "Catalan", "Basque", "Galician", "Welsh", "Irish", "Scottish Gaelic",
            "Icelandic", "Maltese", "Albanian", "Macedonian", "Bosnian", "Montenegrin",
            "Kazakh", "Uzbek", "Tajik", "Kyrgyz", "Turkmen", "Mongolian",
            "Tibetan", "Uyghur", "Javanese", "Sundanese", "Cebuano", "Tagalog",
        )
    }

    val filteredLanguages = remember(searchQuery) {
        if (searchQuery.isBlank()) allLanguages
        else allLanguages.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    // Sync back to parent whenever selection changes
    LaunchedEffect(selected.toList()) {
        onLanguagesChange(selected.toList())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text(
            "What languages do you use?",
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
            ),
            color = Color.Black,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            "Select up to 4 languages you use most. AI will auto-detect your input and respond in the same language & script.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray,
            lineHeight = 22.sp,
            modifier = Modifier.padding(bottom = 16.dp),
        )

        // Selected chips
        if (selected.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selected.forEachIndexed { index, lang ->
                    InputChip(
                        selected = true,
                        onClick = { selected.remove(lang) },
                        label = { Text("${index + 1}. $lang", fontWeight = FontWeight.SemiBold) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                        },
                        colors = InputChipDefaults.inputChipColors(
                            selectedContainerColor = Color.Black,
                            selectedLabelColor = Color.White,
                            selectedTrailingIconColor = Color.White,
                        ),
                    )
                }
            }
        }

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search languages...", color = Color.Gray) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.Gray) },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Black,
                unfocusedBorderColor = Color.Black.copy(alpha = 0.15f),
            ),
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Language list
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(filteredLanguages.size) { index ->
                val lang = filteredLanguages[index]
                val isSelected = lang in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) Color.Black.copy(alpha = 0.06f) else Color.Transparent)
                        .clickable {
                            if (isSelected) {
                                selected.remove(lang)
                            } else if (selected.size < 4) {
                                selected.add(lang)
                            } else {
                                // Max 4 — could show toast but skip for clean UX
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        lang,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = Color.Black,
                    )
                    if (isSelected) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (selected.isEmpty()) {
            Text(
                "Skip to use auto-detect",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/**
 * Final onboarding page: the Premium offer.
 *
 * Thin wrapper around the shared [com.theblankstate.preamble.ui.components.PremiumOnboardingCard]
 * so the onboarding pitch and the paywall can never drift apart on price,
 * trial length or benefits — all three come from PremiumCatalog.
 */
@Composable
private fun PremiumOnboardingPage(
    onSeePlans: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        com.theblankstate.preamble.ui.components.PremiumOnboardingCard(
            onStartTrial = onSeePlans,
            onSkip = onSkip,
        )
    }
}
