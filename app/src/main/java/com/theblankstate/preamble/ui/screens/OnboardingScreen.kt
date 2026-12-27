package com.theblankstate.preamble.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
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
import com.theblankstate.preamble.locale.LanguageCatalog
import com.theblankstate.preamble.locale.LocaleLanguageSuggestion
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

private const val ONBOARDING_PAGES = 9
private const val PAGE_LANGUAGE = 0
private const val PAGE_WELCOME = 1
private const val PAGE_LOGIN = 2
private const val PAGE_WELCOME_BACK = 3
private const val PAGE_ABOUT_YOU = 4
private const val PAGE_HOW_TASKS_WORK = 5
private const val PAGE_REVEAL = 6
private const val PAGE_PERMISSIONS = 7

/**
 * Final onboarding step: the Premium offer.
 *
 * Placed last, after the reveal, so the user has already seen what the app does
 * before being shown a price — an offer up front converts worse and reads as a
 * paywall. Skipping is a first-class choice here, not a buried link.
 */
private const val PAGE_PREMIUM = 8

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
    var showStudentVerificationSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AnalyticsManager.trackOnboardingStarted()
    }

    fun checkAudioGranted() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun checkNotifGranted() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else true

    var audioPermGranted by remember { mutableStateOf(checkAudioGranted()) }
    var notifPermGranted by remember { mutableStateOf(checkNotifGranted()) }
    var permissionsAutoPrompted by rememberSaveable { mutableStateOf(false) }
    var isExistingUser by rememberSaveable { mutableStateOf(false) }
    var loginUserName by rememberSaveable { mutableStateOf<String?>(null) }

    // Refresh permissions when returning from Android App Settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                audioPermGranted = checkAudioGranted()
                notifPermGranted = checkNotifGranted()
                if (notifPermGranted) {
                    com.theblankstate.preamble.notification.TaskNotificationService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Profile state threaded across pages
    var profileName by rememberSaveable { mutableStateOf("") }
    var profileAge by rememberSaveable { mutableStateOf<Int?>(22) }
    var profileGender by rememberSaveable { mutableStateOf<String?>(null) }
    var profileRole by rememberSaveable { mutableStateOf<UserRole?>(null) }
    val profileLanguages = remember { mutableStateListOf<String>() }
    val localeSuggestion = remember(context) { LanguageCatalog.detectSuggestion(context) }

    // Single shared Coil SVG loader + preload crisp vector doodles so Welcome & AboutYou never pop/blur.
    val svgImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
    }
    LaunchedEffect(svgImageLoader) {
        svgImageLoader.enqueue(
            ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.wildlife}")
                .build()
        )
        svgImageLoader.enqueue(
            ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.what_should_be_call_you}")
                .build()
        )
    }

    suspend fun smoothGoTo(page: Int) {
        pagerState.animateScrollToPage(
            page = page.coerceIn(0, ONBOARDING_PAGES - 1),
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        )
    }

    fun buildProfile(): UserProfile = UserProfile(
        name = profileName.trim().ifBlank { null },
        age = profileAge,
        gender = profileGender,
        role = profileRole,
        preferredLanguages = profileLanguages.toList(),
    )

    // Gate advancement per-page based on required answers
    fun canAdvance(currentPage: Int): Boolean = when (currentPage) {
        PAGE_ABOUT_YOU -> profileName.trim().length >= 2 && profileAge != null && profileGender != null && profileRole != null
        else -> true
    }

    val showBottomNav = pagerState.currentPage != PAGE_LOGIN &&
        pagerState.currentPage != PAGE_WELCOME_BACK &&
        pagerState.currentPage != PAGE_REVEAL &&
        pagerState.currentPage != PAGE_PERMISSIONS &&
        pagerState.currentPage != PAGE_PREMIUM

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars)
                .imePadding()
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                val absOffset = kotlin.math.abs(pageOffset)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val scaleVal = 1f - (0.03f * absOffset)
                            scaleX = scaleVal
                            scaleY = scaleVal
                            alpha = 1f - (0.4f * absOffset)
                        }
                ) {
                    when (page) {
                        PAGE_LANGUAGE -> LanguageOnboardingPage(
                            suggestion = localeSuggestion,
                            selectedLanguages = profileLanguages,
                            onLanguagesChange = { langs ->
                                profileLanguages.clear()
                                profileLanguages.addAll(langs)
                            },
                        )
                        PAGE_WELCOME -> WelcomePage(context, svgImageLoader)
                        PAGE_LOGIN -> LoginPage(
                            context = context,
                            onLoginResult = { signInResult ->
                                if (signInResult != null) {
                                    AnalyticsManager.trackOnboardingChoice(hasAccount = true)
                                    isExistingUser = !signInResult.isNewUser
                                    loginUserName = signInResult.user.displayName
                                    if (!signInResult.isNewUser) {
                                        scope.launch { smoothGoTo(PAGE_WELCOME_BACK) }
                                    } else {
                                        scope.launch {
                                            recordReferralAttribution(
                                                context = context,
                                                newAccountUid = signInResult.user.uid,
                                            )
                                        }
                                        scope.launch { smoothGoTo(PAGE_ABOUT_YOU) }
                                    }
                                }
                            },
                            onSkip = {
                                AnalyticsManager.trackOnboardingChoice(hasAccount = false)
                                isExistingUser = false
                                scope.launch { smoothGoTo(PAGE_ABOUT_YOU) }
                            }
                        )
                        PAGE_WELCOME_BACK -> WelcomeBackPage(
                            userName = loginUserName,
                            onFinish = {
                                val p = UserProfile(
                                    name = loginUserName,
                                    preferredLanguages = profileLanguages.toList(),
                                    onboardingCompletedAt = System.currentTimeMillis()
                                )
                                UserProfileStore.save(context, p)
                                onComplete()
                            }
                        )
                        PAGE_ABOUT_YOU -> AboutYouPage(
                            context = context,
                            imageLoader = svgImageLoader,
                            name = profileName,
                            age = profileAge,
                            gender = profileGender,
                            role = profileRole,
                            onNameChange = { profileName = it },
                            onAgeChange = { profileAge = it },
                            onGenderChange = { profileGender = it },
                            onRoleChange = { profileRole = it },
                        )
                        PAGE_HOW_TASKS_WORK -> HowTasksWorkPage(
                            isActive = pagerState.settledPage == PAGE_HOW_TASKS_WORK
                        )
                        PAGE_REVEAL -> RevealPage(
                            context = context,
                            profile = buildProfile(),
                            isActive = pagerState.settledPage == PAGE_REVEAL,
                            notifGranted = notifPermGranted,
                            audioGranted = audioPermGranted,
                            alreadyAutoPrompted = permissionsAutoPrompted,
                            onAutoPrompted = { permissionsAutoPrompted = true },
                            onNotifChange = { notifPermGranted = it },
                            onAudioChange = { audioPermGranted = it },
                            onFinish = {
                                val savedProfile = buildProfile().copy(onboardingCompletedAt = System.currentTimeMillis())
                                UserProfileStore.save(context, savedProfile)
                                UserProfileStore.syncToFirestore(UserProfileStore.load(context))
                                val missingAny = !notifPermGranted || !audioPermGranted
                                when {
                                    missingAny -> scope.launch { smoothGoTo(PAGE_PERMISSIONS) }
                                    premiumSnapshot.isPro -> onComplete()
                                    else -> scope.launch { smoothGoTo(PAGE_PREMIUM) }
                                }
                            }
                        )
                        PAGE_PERMISSIONS -> MissingPermissionsPage(
                            context = context,
                            notifGranted = notifPermGranted,
                            audioGranted = audioPermGranted,
                            onNotifChange = { notifPermGranted = it },
                            onAudioChange = { audioPermGranted = it },
                            onContinue = {
                                if (premiumSnapshot.isPro) {
                                    onComplete()
                                } else {
                                    scope.launch { smoothGoTo(PAGE_PREMIUM) }
                                }
                            },
                        )
                        PAGE_PREMIUM -> PremiumOnboardingPage(
                            userAge = profileAge,
                            countryCode = localeSuggestion.countryCode,
                            onExploreStudentPlan = { showStudentVerificationSheet = true },
                            onSeePlans = { showOnboardingPaywall = true },
                            onSkip = onComplete,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showBottomNav,
                enter = fadeIn(tween(200)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    // Progress bar (4 main setup pages before Reveal: Language, Welcome, AboutYou, HowTasksWork)
                    val visiblePages = 4
                    val effectivePage = when (pagerState.currentPage) {
                        PAGE_LANGUAGE -> 0
                        PAGE_WELCOME -> 1
                        PAGE_ABOUT_YOU -> 2
                        PAGE_HOW_TASKS_WORK -> 3
                        else -> 3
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

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pagerState.currentPage == PAGE_WELCOME || pagerState.currentPage > PAGE_ABOUT_YOU) {
                            TextButton(onClick = {
                                scope.launch {
                                    val prev = if (pagerState.currentPage == PAGE_WELCOME) {
                                        PAGE_LANGUAGE
                                    } else {
                                        (pagerState.currentPage - 1).coerceAtLeast(PAGE_ABOUT_YOU)
                                    }
                                    smoothGoTo(prev)
                                }
                            }) {
                                Text("Back", color = Color.Gray, fontWeight = FontWeight.Medium)
                            }
                        } else {
                            Spacer(modifier = Modifier.width(48.dp))
                        }

                        val enabled = canAdvance(pagerState.currentPage)
                        val isLastBeforeReveal = pagerState.currentPage == PAGE_HOW_TASKS_WORK
                        Button(
                            onClick = {
                                scope.launch {
                                    if (!canAdvance(pagerState.currentPage)) return@launch
                                    smoothGoTo(pagerState.currentPage + 1)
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
                            Text(if (isLastBeforeReveal) "Continue" else "Next", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }

    if (showStudentVerificationSheet) {
        com.theblankstate.preamble.ui.components.StudentVerificationSheet(
            studentAge = profileAge,
            countryCode = localeSuggestion.countryCode,
            onDismiss = { showStudentVerificationSheet = false },
            onSubscribed = {
                showStudentVerificationSheet = false
                onComplete()
            },
            onExploreOtherPlans = {
                showStudentVerificationSheet = false
                showOnboardingPaywall = true
            },
        )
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
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.46f).coerceIn(160.dp, 320.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("android.resource://${context.packageName}/${R.raw.wildlife}")
                    .crossfade(false)
                    .build(),
                contentDescription = "Wildlife Welcome",
                imageLoader = imageLoader,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Clear mind.",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                    lineHeight = 40.sp,
                    color = Color.Black,
                    modifier = Modifier.padding(bottom = 10.dp)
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
}

@Composable
fun LoginPage(
    context: Context,
    onLoginResult: (AuthManager.SignInResult?) -> Unit,
    onSkip: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showTermsSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.28f).coerceIn(110.dp, 210.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Image(
                painter = painterResource(R.drawable.new_beginnings),
                contentDescription = "Sign in",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth()
                    .padding(6.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "All in sync,\neverywhere.",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                    lineHeight = 36.sp,
                    color = Color.Black,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                SyncCapabilitiesStrip(modifier = Modifier.padding(bottom = 10.dp))

                Text(
                    "Sign in to share tasks and unlock AI. Upgrade anytime to sync Calendar events, Tasks, and cloud backup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { termsAccepted = !termsAccepted }
                    .padding(vertical = 4.dp)
            ) {
                Checkbox(
                    checked = termsAccepted,
                    onCheckedChange = { termsAccepted = it },
                    colors = CheckboxDefaults.colors(checkedColor = Color.Black, uncheckedColor = Color.Gray, checkmarkColor = Color.White)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val annotated = androidx.compose.ui.text.buildAnnotatedString {
                    append("I agree to the ")
                    pushLink(
                        androidx.compose.ui.text.LinkAnnotation.Clickable(
                            tag = "PRIVACY",
                            linkInteractionListener = { showPrivacySheet = true },
                        )
                    )
                    withStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        )
                    ) { append("Privacy Policy") }
                    pop()
                    append(" & ")
                    pushLink(
                        androidx.compose.ui.text.LinkAnnotation.Clickable(
                            tag = "TERMS",
                            linkInteractionListener = { showTermsSheet = true },
                        )
                    )
                    withStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        )
                    ) { append("Terms") }
                    pop()
                    append(".")
                }
                Text(
                    text = annotated,
                    style = MaterialTheme.typography.bodySmall.copy(color = Color.Black),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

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
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black),
                enabled = termsAccepted && !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign in with Google", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = {
                        if (!termsAccepted) {
                            Toast.makeText(context, "Please accept terms first", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        onSkip()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = CircleShape,
                ) {
                    Text("Continue without account", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.Black)
                }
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

/** Custom non-trademarked Preamble Calendar & Tasks sync pills that always stay on one line. */
@Composable
private fun SyncCapabilitiesStrip(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Color(0xFFF3F4F6))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        SyncCapabilityItem(
            label = "Calendar",
            icon = { PreambleCalendarBadgeIcon(modifier = Modifier.size(20.dp)) },
        )
        Icon(
            Icons.Default.SyncAlt,
            contentDescription = null,
            tint = Color.Gray,
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .size(16.dp),
        )
        SyncCapabilityItem(
            label = "Tasks",
            icon = { PreambleTasksBadgeIcon(modifier = Modifier.size(20.dp)) },
        )
    }
}

@Composable
private fun SyncCapabilityItem(
    label: String,
    icon: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PreambleCalendarBadgeIcon(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = Color(0xFF111111),
                topLeft = Offset(w * 0.08f, h * 0.14f),
                size = Size(w * 0.84f, h * 0.78f),
                cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
            )
            // Soft coral top calendar binder bar
            drawRoundRect(
                color = Color(0xFFFF6B6B),
                topLeft = Offset(w * 0.08f, h * 0.14f),
                size = Size(w * 0.84f, h * 0.26f),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            )
            // Crisp calendar inner card
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.18f, h * 0.36f),
                size = Size(w * 0.64f, h * 0.46f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            )
        }
        Text(
            "31",
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF111111),
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun PreambleTasksBadgeIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(color = Color(0xFF111111), radius = w * 0.44f)
        drawCircle(
            color = Color(0xFFD4FF70),
            radius = w * 0.11f,
            center = Offset(w * 0.76f, h * 0.26f),
        )
        val stroke = w * 0.14f
        drawLine(
            color = Color.White,
            start = Offset(w * 0.28f, h * 0.52f),
            end = Offset(w * 0.45f, h * 0.68f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White,
            start = Offset(w * 0.45f, h * 0.68f),
            end = Offset(w * 0.72f, h * 0.38f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Minimal borderless animated showcase of how tasks behave inside Preamble. */
@Composable
fun HowTasksWorkPage(isActive: Boolean) {
    val cycle = remember { Animatable(0f) }
    LaunchedEffect(isActive) {
        if (!isActive) return@LaunchedEffect
        while (true) {
            cycle.snapTo(0f)
            cycle.animateTo(1f, animationSpec = tween(durationMillis = 3600, easing = LinearEasing))
        }
    }
    val t = cycle.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "How tasks behave.",
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
            ),
            color = Color.Black,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Three subtle indicators show what each task does — no clutter.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.Gray,
            lineHeight = 23.sp,
        )

        Spacer(Modifier.height(44.dp))

        // 1. One-day task: solid dot fills with crisp check then softly fades out at day end
        val oneDayCheck = ((t - 0.15f) / 0.35f).coerceIn(0f, 1f)
        val oneDayAlpha = if (t > 0.75f) (1f - (t - 0.75f) / 0.25f).coerceIn(0.35f, 1f) else 1f
        AnimatedBehaviorRow(
            title = "One-Day Task",
            subtitle = "Focus on it today — clears automatically at midnight.",
            contentAlpha = oneDayAlpha,
            indicator = {
                Canvas(modifier = Modifier.size(34.dp)) {
                    drawCircle(color = Color.Black, radius = size.minDimension / 2f)
                    if (oneDayCheck > 0f) {
                        val s = size.minDimension
                        val p1x = s * 0.28f
                        val p1y = s * 0.52f
                        val p2x = s * 0.44f
                        val p2y = s * 0.67f
                        val p3x = s * 0.72f
                        val p3y = s * 0.36f
                        val firstLeg = (oneDayCheck * 2f).coerceIn(0f, 1f)
                        drawLine(
                            color = Color.White,
                            start = Offset(p1x, p1y),
                            end = Offset(
                                p1x + (p2x - p1x) * firstLeg,
                                p1y + (p2y - p1y) * firstLeg,
                            ),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        if (oneDayCheck > 0.5f) {
                            val secondLeg = ((oneDayCheck - 0.5f) * 2f).coerceIn(0f, 1f)
                            drawLine(
                                color = Color.White,
                                start = Offset(p2x, p2y),
                                end = Offset(
                                    p2x + (p3x - p2x) * secondLeg,
                                    p2y + (p3y - p2y) * secondLeg,
                                ),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            },
            badgeText = if (t < 0.5f) "Today" else "Done",
        )

        Spacer(Modifier.height(34.dp))

        // 2. Active Until Complete: half-dotted dot slides cleanly from Today -> Next day
        val rolloverShift = kotlin.math.sin(t * kotlin.math.PI).toFloat()
        AnimatedBehaviorRow(
            title = "Active Until Complete",
            subtitle = "Not done yet? Gently rolls forward until you check it off.",
            contentAlpha = 1f,
            indicator = {
                Canvas(
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { translationX = rolloverShift * 6.dp.toPx() }
                ) {
                    val strokeW = 2.6.dp.toPx()
                    drawArc(
                        color = Color.Black,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        style = Stroke(
                            width = strokeW,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), t * 26f),
                        ),
                    )
                    drawArc(
                        color = Color.Black,
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        style = Stroke(width = strokeW),
                    )
                }
            },
            badgeText = if (rolloverShift > 0.5f) "Tomorrow →" else "Carries over",
        )

        Spacer(Modifier.height(34.dp))

        // 3. Recurring Task: dotted circle rotates cleanly continuously
        AnimatedBehaviorRow(
            title = "Recurring Task",
            subtitle = "Daily habits and routines repeat smoothly on schedule.",
            contentAlpha = 1f,
            indicator = {
                Canvas(
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { rotationZ = t * 360f }
                ) {
                    drawCircle(
                        color = Color.Black,
                        radius = (size.minDimension / 2f) - 1.5.dp.toPx(),
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f),
                        ),
                    )
                }
            },
            badgeText = "Repeats",
        )
    }
}

@Composable
private fun AnimatedBehaviorRow(
    title: String,
    subtitle: String,
    contentAlpha: Float,
    badgeText: String,
    indicator: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentAlpha },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            indicator()
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = Color.Black,
                )
                Text(
                    badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Gray,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray,
                lineHeight = 20.sp,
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

/** Single sleek profile screen replacing separate Name, Age/Gender, Role, and Juggle pages. */
@Composable
fun AboutYouPage(
    context: Context,
    imageLoader: ImageLoader,
    name: String,
    age: Int?,
    gender: String?,
    role: UserRole?,
    onNameChange: (String) -> Unit,
    onAgeChange: (Int?) -> Unit,
    onGenderChange: (String?) -> Unit,
    onRoleChange: (UserRole?) -> Unit,
) {
    data class GenderOpt(val key: String, val label: String, val icon: ImageVector)
    val genderOptions = listOf(
        GenderOpt("male", "Male", Icons.Filled.Person),
        GenderOpt("female", "Female", Icons.Filled.Female),
        GenderOpt("nonbinary", "Non-binary", Icons.Filled.Transgender),
        GenderOpt("na", "Skip", Icons.Filled.VisibilityOff),
    )

    data class RoleOpt(val value: UserRole, val label: String, val icon: ImageVector)
    val roleOptions = listOf(
        RoleOpt(UserRole.STUDENT, "Student", Icons.Filled.School),
        RoleOpt(UserRole.WORKING, "Working", Icons.Filled.Work),
        RoleOpt(UserRole.OTHER, "Other", Icons.Filled.AutoAwesome),
    )

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var sliderAge by remember(age) { mutableStateOf((age ?: 22).coerceIn(8, 99)) }
    var lastHapticAge by remember { mutableStateOf(sliderAge) }
    LaunchedEffect(Unit) { if (age == null) onAgeChange(sliderAge) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data("android.resource://${context.packageName}/${R.raw.what_should_be_call_you}")
                .crossfade(false)
                .build(),
            contentDescription = "About you",
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .height(84.dp)
                .fillMaxWidth()
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "Tell us about you.",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.8).sp),
            color = Color.Black,
        )
        Text(
            "Personalizes reminders and unlocks student discounts.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray,
        )

        Spacer(Modifier.height(14.dp))

        Text(
            "What should we call you?",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        TextField(
            value = name,
            onValueChange = { if (it.length <= 40) onNameChange(it) },
            placeholder = { Text("Your first name", color = Color.Gray) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFFF3F4F6),
                unfocusedContainerColor = Color(0xFFF3F4F6),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = Color.Black,
                unfocusedTextColor = Color.Black,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))

        Text(
            "Gender",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            genderOptions.forEach { opt ->
                val selected = gender == opt.key
                val bg by animateColorAsState(if (selected) Color.Black else Color(0xFFF0F1F4), tween(180), label = "gBg")
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onGenderChange(if (selected) null else opt.key)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(opt.icon, contentDescription = null, tint = if (selected) Color.White else Color.Black, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(opt.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.DarkGray)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                sliderAge.toString(),
                fontSize = 36.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
                letterSpacing = (-1.5).sp,
            )
            Spacer(Modifier.width(6.dp))
            Text("years old", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(bottom = 5.dp))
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
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "What describes you best?",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            roleOptions.forEach { opt ->
                val selected = role == opt.value
                val bg by animateColorAsState(if (selected) Color.Black else Color(0xFFF0F1F4), tween(180), label = "roleBg")
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onRoleChange(if (selected) null else opt.value)
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(opt.icon, contentDescription = null, tint = if (selected) Color.White else Color.Black, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(opt.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.Black)
                }
            }
        }
    }
}

/* ────────────────── Reveal (Peak-End moment + Theme corner button + Auto-Permissions) ────────────────── */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevealPage(
    context: Context,
    profile: UserProfile,
    isActive: Boolean,
    notifGranted: Boolean,
    audioGranted: Boolean,
    alreadyAutoPrompted: Boolean,
    onAutoPrompted: () -> Unit,
    onNotifChange: (Boolean) -> Unit,
    onAudioChange: (Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val greet = profile.name?.takeIf { it.isNotBlank() }?.let { "Nice to meet you, $it." } ?: "You're all set."
    var showThemeSheet by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val doodleScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.78f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 280f),
        label = "revealDoodleScale"
    )

    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onAudioChange(granted)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onNotifChange(granted)
        if (granted) {
            com.theblankstate.preamble.notification.TaskNotificationService.start(context)
        }
        if (!audioGranted) {
            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive || alreadyAutoPrompted) return@LaunchedEffect
        onAutoPrompted()
        kotlinx.coroutines.delay(550)
        if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (!notifGranted) onNotifChange(true)
            if (!audioGranted) audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.34f).coerceIn(140.dp, 260.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top row with centered kicker and corner Theme button
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "YOU'RE IN",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Gray,
                    letterSpacing = 1.8.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
                Surface(
                    onClick = { showThemeSheet = true },
                    shape = CircleShape,
                    color = Color(0xFFF3F4F6),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = "Theme", tint = Color.Black, modifier = Modifier.size(15.dp))
                        Text("Theme", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                greet,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
                textAlign = TextAlign.Center,
            )

            Image(
                painter = painterResource(R.drawable.feliz),
                contentDescription = "Welcome celebration",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 18.dp)
                    .scale(doodleScale),
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Start with one task",
                    fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Add a task, start a Focus timer, and check your Focus stats & Procrastination score anytime.",
                    fontSize = 15.sp, color = Color.DarkGray, textAlign = TextAlign.Center, lineHeight = 22.sp,
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onFinish,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Text("Let's go", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showThemeSheet) {
        val currentThemeMode by ThemePreferences.themeMode.collectAsState()
        val materialYou by ThemePreferences.materialYou.collectAsState()
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            containerColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    "Choose your look",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = Color.Black,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                OnboardingThemePicker(
                    currentMode = currentThemeMode,
                    materialYou = materialYou,
                    onSelect = { applyOnboardingTheme(context, it) },
                )
            }
        }
    }
}

/** Shown ONLY when notifications or microphone permission was denied after Reveal. */
@Composable
private fun MissingPermissionsPage(
    context: Context,
    notifGranted: Boolean,
    audioGranted: Boolean,
    onNotifChange: (Boolean) -> Unit,
    onAudioChange: (Boolean) -> Unit,
    onContinue: () -> Unit,
) {
    val openAppSettings = {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    var notifDeclinedCount by remember { mutableIntStateOf(0) }
    var audioDeclinedCount by remember { mutableIntStateOf(0) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onNotifChange(granted)
        if (granted) {
            com.theblankstate.preamble.notification.TaskNotificationService.start(context)
        } else {
            notifDeclinedCount += 1
            if (notifDeclinedCount >= 2) openAppSettings()
        }
    }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onAudioChange(granted)
        if (!granted) {
            audioDeclinedCount += 1
            if (audioDeclinedCount >= 2) openAppSettings()
        }
    }

    LaunchedEffect(notifGranted, audioGranted) {
        if (notifGranted && audioGranted) {
            kotlinx.coroutines.delay(350)
            onContinue()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFFEFEA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFFB3261E), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Permission needed.",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                color = Color.Black,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "You haven't granted the permission below. Enable it so quick task capture works smoothly.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.Gray,
                lineHeight = 23.sp,
            )

            Spacer(Modifier.height(24.dp))

            if (!notifGranted) {
                PermissionRow(
                    title = "Notifications not granted",
                    desc = "Required to keep your always-ready task bar and reminders visible.",
                    icon = Icons.Default.Notifications,
                    isGranted = false,
                    onRequest = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onNotifChange(true)
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
            }

            if (!audioGranted) {
                PermissionRow(
                    title = "Microphone not granted",
                    desc = "Required to capture tasks quickly by voice.",
                    icon = Icons.Default.Mic,
                    isGranted = false,
                    onRequest = {
                        audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(
                onClick = {
                    if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (notifDeclinedCount >= 1) openAppSettings()
                        else notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (!audioGranted) {
                        if (audioDeclinedCount >= 1) openAppSettings()
                        else audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        onContinue()
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) {
                Text(
                    if (notifGranted && audioGranted) "Continue" else "Grant permission",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onContinue) {
                Text("Skip for now", color = Color.Gray, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private enum class LanguageChoiceMode {
    DEVICE_DEFAULT,
    COUNTRY_SPECIFIC,
    CUSTOM_BROWSED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageOnboardingPage(
    suggestion: LocaleLanguageSuggestion,
    selectedLanguages: List<String>,
    onLanguagesChange: (List<String>) -> Unit,
) {
    var mode by rememberSaveable {
        mutableStateOf(
            when {
                selectedLanguages.isEmpty() -> LanguageChoiceMode.DEVICE_DEFAULT
                selectedLanguages.size == 1 && selectedLanguages.first().equals(suggestion.countryLanguage, ignoreCase = true) ->
                    LanguageChoiceMode.COUNTRY_SPECIFIC
                else -> LanguageChoiceMode.CUSTOM_BROWSED
            }
        )
    }
    var showAllSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.32f).coerceIn(110.dp, 210.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Hero doodle + subtle country/script tags communicating Language + Country
            Box(
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.growth),
                    contentDescription = "Choose language",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                )
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFF3F4F6),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
                        Text(
                            suggestion.countryName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF111111),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 8.dp),
                ) {
                    Text(
                        "Aa · ${sampleNativeGreeting(suggestion.countryLanguage)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Choose your language.",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.8).sp,
                    ),
                    color = Color.Black,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Preamble AI understands and replies in your language.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                    modifier = Modifier.padding(bottom = 14.dp),
                )

                // Side-by-side cylindrical chips: Option 1 (Device default) & Option 2 (Country language)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LanguagePillChip(
                        label = "Device (${suggestion.deviceLanguage})",
                        selected = mode == LanguageChoiceMode.DEVICE_DEFAULT,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            mode = LanguageChoiceMode.DEVICE_DEFAULT
                            onLanguagesChange(emptyList())
                        },
                    )
                    LanguagePillChip(
                        label = suggestion.countryLanguage,
                        selected = mode == LanguageChoiceMode.COUNTRY_SPECIFIC,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            mode = LanguageChoiceMode.COUNTRY_SPECIFIC
                            onLanguagesChange(listOf(suggestion.countryLanguage))
                        },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Option 3: Compact cylindrical button to browse all languages
                val customLabel = if (mode == LanguageChoiceMode.CUSTOM_BROWSED && selectedLanguages.isNotEmpty()) {
                    selectedLanguages.joinToString(", ")
                } else {
                    "Browse all languages"
                }
                OutlinedButton(
                    onClick = { showAllSheet = true },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (mode == LanguageChoiceMode.CUSTOM_BROWSED) Color.Black else Color.Transparent,
                        contentColor = if (mode == LanguageChoiceMode.CUSTOM_BROWSED) Color.White else Color.Black,
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (mode == LanguageChoiceMode.CUSTOM_BROWSED) Color.Black else Color.Black.copy(alpha = 0.16f),
                    ),
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        customLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showAllSheet) {
        AllLanguagesSheet(
            initialSelected = if (mode == LanguageChoiceMode.COUNTRY_SPECIFIC) {
                listOf(suggestion.countryLanguage)
            } else {
                selectedLanguages
            },
            onDismiss = { showAllSheet = false },
            onConfirm = { picked ->
                if (picked.isEmpty()) {
                    mode = LanguageChoiceMode.DEVICE_DEFAULT
                    onLanguagesChange(emptyList())
                } else {
                    mode = LanguageChoiceMode.CUSTOM_BROWSED
                    onLanguagesChange(picked)
                }
                showAllSheet = false
            },
        )
    }
}

private fun sampleNativeGreeting(languageName: String): String = when (languageName) {
    "Hindi", "Hinglish", "Marathi", "Nepali" -> "नमस्ते"
    "Japanese" -> "こんにちは"
    "Korean" -> "안녕하세요"
    "Chinese (Mandarin)", "Chinese (Cantonese)" -> "你好"
    "Spanish" -> "Hola"
    "French" -> "Bonjour"
    "German" -> "Hallo"
    "Arabic", "Urdu" -> "مرحبا"
    "Bengali" -> "নমস্কার"
    "Tamil" -> "வணக்கம்"
    "Telugu" -> "నమస్తే"
    "Russian" -> "Привет"
    else -> "Hello"
}

@Composable
private fun LanguagePillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.Black else Color(0xFFF1F2F6),
        animationSpec = tween(180),
        label = "langPillBg",
    )
    val fg = if (selected) Color.White else Color.Black

    Row(
        modifier = modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllLanguagesSheet(
    initialSelected: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selected = remember { mutableStateListOf<String>().apply { addAll(initialSelected) } }
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(searchQuery) {
        if (searchQuery.isBlank()) LanguageCatalog.ALL_LANGUAGES
        else LanguageCatalog.ALL_LANGUAGES.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Browse all languages",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = Color.Black,
            )
            Text(
                "Pick up to 4 languages you write in. AI adapts automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
            )

            if (selected.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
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

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search languages...", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.Gray) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Black,
                    unfocusedBorderColor = Color.Black.copy(alpha = 0.15f),
                ),
            )

            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(filtered.size) { index ->
                    val lang = filtered[index]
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

            Button(
                onClick = { onConfirm(selected.toList()) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
            ) {
                Text(
                    if (selected.isEmpty()) "Use Device Default" else "Save (${selected.size} selected)",
                    fontWeight = FontWeight.Bold,
                )
            }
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
    userAge: Int?,
    countryCode: String,
    onExploreStudentPlan: () -> Unit,
    onSeePlans: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        com.theblankstate.preamble.ui.components.PremiumOnboardingCard(
            userAge = userAge,
            countryCode = countryCode,
            onExploreStudentPlan = onExploreStudentPlan,
            onStartTrial = onSeePlans,
            onSkip = onSkip,
        )
    }
}
