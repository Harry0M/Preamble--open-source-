package com.theblankstate.preamble.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.theblankstate.preamble.analytics.AnalyticsConsent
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
import androidx.compose.ui.res.pluralStringResource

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
 * Age slider bounds. 13 is the floor, so the app can never record an age it has
 * no lawful way to handle (COPPA and the Play Families policy both start there).
 */
private const val ONBOARDING_AGE_MIN = 13
private const val ONBOARDING_AGE_MAX = 99

/** Where an unanswered slider rests. Never stored until the user moves it. */
private const val ONBOARDING_AGE_DEFAULT = 18

/** Material's compact window-height breakpoint: a phone held in landscape is below it. */
private const val COMPACT_HEIGHT_DP = 480

/**
 * Steps the progress bar counts: the four pages it is drawn on (Language,
 * Welcome, About You, How tasks work) plus the Reveal they lead to. Sign-in,
 * Welcome back, Permissions and Premium never render it.
 */
private const val ONBOARDING_PROGRESS_STEPS = 5

/** Keeps the chosen AI languages across rotation and process death. */
private val LanguageListSaver: Saver<List<String>, Any> = listSaver(
    save = { it.toList() },
    restore = { it.toList() },
)

/**
 * Where Back goes from [current], or [current] itself when Back must do nothing.
 *
 * One rule shared by the in-page Back button and the system Back handler, so the
 * two can never disagree. Welcome back is inert because Back must not undo a
 * completed sign-in, and the two pages after the Reveal return to it rather than
 * to the permission page, whose auto-advance would bounce straight forward again.
 */
private fun previousOnboardingPage(current: Int): Int = when (current) {
    PAGE_WELCOME -> PAGE_LANGUAGE
    PAGE_LOGIN -> PAGE_WELCOME
    PAGE_ABOUT_YOU -> PAGE_LOGIN
    PAGE_PERMISSIONS, PAGE_PREMIUM -> PAGE_REVEAL
    PAGE_LANGUAGE, PAGE_WELCOME_BACK -> current
    else -> (current - 1).coerceAtLeast(PAGE_ABOUT_YOU)
}

/**
 * Clamped width scale from a 360dp baseline, applied to page padding and hero
 * heights so nothing clips on a small screen.
 */
@Composable
private fun rememberScaleFactor(): Float {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    return remember(screenWidthDp) { (screenWidthDp / 360f).coerceIn(0.85f, 1.15f) }
}

/**
 * Top clearance for a page whose content scrolls behind the status bar.
 *
 * Onboarding is edge-to-edge, so the root column takes no top inset and each
 * page opens with this spacer instead.
 */
@Composable
private fun StatusBarClearance(scaleFactor: Float = 1f) {
    Spacer(
        modifier = Modifier.height(
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp * scaleFactor
        )
    )
}

/** Physics-based bouncy press feedback, matching the rest of the app. */
@Composable
private fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "expressivePressScale",
    )
    return this.scale(pressScale)
}

/**
 * The single primary action a page is allowed: a ~64dp full-width pill filled
 * with `primary`, with press feedback and nothing competing beside it.
 */
@Composable
private fun OnboardingPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scaleFactor: Float = 1f,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        interactionSource = interactionSource,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier
            .height(64.dp * scaleFactor)
            .expressivePressScale(interactionSource),
        content = content,
    )
}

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
    val scaleFactor = rememberScaleFactor()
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
    // Unanswered until the user moves the slider. An untouched control must not
    // record an age, because that age is what decides the student offer.
    var profileAge by rememberSaveable { mutableStateOf<Int?>(null) }
    var profileGender by rememberSaveable { mutableStateOf<String?>(null) }
    var profileRole by rememberSaveable { mutableStateOf<UserRole?>(null) }
    // Saveable like every other field on this screen: a rotation used to leave the
    // language chip reading "selected" while the list underneath had gone empty.
    var profileLanguages by rememberSaveable(stateSaver = LanguageListSaver) {
        mutableStateOf(emptyList<String>())
    }
    val localeSuggestion = remember(context) { LanguageCatalog.detectSuggestion(context) }

    // Analytics consent is asked for only where opting in is required; everywhere
    // else nothing changes and the same toggle sits in Settings.
    val analyticsOptInRequired = remember(localeSuggestion) {
        AnalyticsConsent.requiresOptIn(localeSuggestion.countryCode)
    }
    var analyticsConsentGranted by rememberSaveable {
        mutableStateOf(AnalyticsConsent.storedChoice(context) == AnalyticsConsent.Choice.Granted)
    }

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
        preferredLanguages = profileLanguages,
    )

    // Gate advancement per-page based on required answers. Gender is optional —
    // the user should not have to answer it to get past this page.
    fun canAdvance(currentPage: Int): Boolean = when (currentPage) {
        PAGE_ABOUT_YOU -> profileName.trim().length >= 2 && profileAge != null && profileRole != null
        else -> true
    }

    val showBottomNav = pagerState.currentPage != PAGE_LOGIN &&
        pagerState.currentPage != PAGE_WELCOME_BACK &&
        pagerState.currentPage != PAGE_REVEAL &&
        pagerState.currentPage != PAGE_PERMISSIONS &&
        pagerState.currentPage != PAGE_PREMIUM

    // System Back follows exactly the same rule as the in-page Back button. It is
    // disabled on the first page so Android's default (leave the app) takes over,
    // and it is inert wherever stepping back would undo a completed sign-in.
    BackHandler(enabled = pagerState.currentPage != PAGE_LANGUAGE) {
        val target = previousOnboardingPage(pagerState.currentPage)
        if (target != pagerState.currentPage) {
            scope.launch { smoothGoTo(target) }
        }
    }

    // Edge-to-edge: no root inset, so pages scroll behind the status bar and each
    // one opens with its own clearance spacer instead.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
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
                        onLanguagesChange = { langs -> profileLanguages = langs },
                    )
                    PAGE_WELCOME -> WelcomePage(context, svgImageLoader)
                    PAGE_LOGIN -> LoginPage(
                        context = context,
                        showAnalyticsConsent = analyticsOptInRequired,
                        analyticsConsentGranted = analyticsConsentGranted,
                        onAnalyticsConsentChange = { granted ->
                            analyticsConsentGranted = granted
                            AnalyticsConsent.setChoice(context, granted)
                            AnalyticsManager.applyConsent(context, granted)
                        },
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
                        imageLoader = svgImageLoader,
                        onFinish = {
                            // Merge onto what is already stored: a returning user
                            // keeps their age, role and goals instead of having
                            // them wiped by a freshly built profile.
                            val existing = UserProfileStore.load(context)
                            val merged = existing.copy(
                                name = loginUserName?.takeIf { it.isNotBlank() } ?: existing.name,
                                preferredLanguages = profileLanguages.ifEmpty { existing.preferredLanguages },
                                onboardingCompletedAt = System.currentTimeMillis(),
                            )
                            UserProfileStore.save(context, merged)
                            UserProfileStore.syncToFirestore(UserProfileStore.load(context))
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
                        userRole = profileRole,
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
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp * scaleFactor, vertical = 16.dp)
            ) {
                // Counts the four pages this bar is shown on plus the reveal they
                // lead to, so it can never read 100% while pages are still to come.
                // Sign-in and everything after the reveal never render the bar.
                val stepIndex = when (pagerState.currentPage) {
                    PAGE_LANGUAGE -> 0
                    PAGE_WELCOME, PAGE_LOGIN, PAGE_WELCOME_BACK -> 1
                    PAGE_ABOUT_YOU -> 2
                    PAGE_HOW_TASKS_WORK -> 3
                    else -> ONBOARDING_PROGRESS_STEPS - 1
                }
                val progress = (stepIndex + 1).toFloat() / ONBOARDING_PROGRESS_STEPS.toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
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
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Shown wherever Back has somewhere to go — including About You,
                    // the first data-entry page, which used to render a dead spacer.
                    val backTarget = previousOnboardingPage(pagerState.currentPage)
                    if (backTarget != pagerState.currentPage) {
                        TextButton(onClick = { scope.launch { smoothGoTo(backTarget) } }) {
                            Text(
                                stringResource(R.string.common_back),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    val isLastBeforeReveal = pagerState.currentPage == PAGE_HOW_TASKS_WORK
                    OnboardingPrimaryButton(
                        onClick = {
                            scope.launch {
                                if (!canAdvance(pagerState.currentPage)) return@launch
                                smoothGoTo(pagerState.currentPage + 1)
                            }
                        },
                        enabled = canAdvance(pagerState.currentPage),
                        scaleFactor = scaleFactor,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (isLastBeforeReveal) stringResource(R.string.common_continue) else stringResource(R.string.common_next),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                }
            }
        }
    }

    if (showStudentVerificationSheet) {
        com.theblankstate.preamble.ui.components.StudentVerificationSheet(
            studentAge = profileAge,
            studentRole = profileRole,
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
            triggeredBy = stringResource(R.string.onboarding_paywall_reason),
        )
    }
}

@Composable
fun FeatureTag(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    SuggestionChip(
        onClick = { },
        label = { Text(text, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        icon = {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        shape = CircleShape,
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = null
    )
}

@Composable
fun WelcomePage(context: Context, imageLoader: ImageLoader) {
    val scaleFactor = rememberScaleFactor()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.46f).coerceIn(160.dp, 320.dp * scaleFactor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp * scaleFactor, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            StatusBarClearance(scaleFactor)
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("android.resource://${context.packageName}/${R.raw.wildlife}")
                    .crossfade(false)
                    .build(),
                contentDescription = stringResource(R.string.onboarding_welcome_image),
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
                    stringResource(R.string.onboarding_welcome_title),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                    lineHeight = 40.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Text(
                    stringResource(R.string.onboarding_welcome_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 24.sp,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeatureTag(stringResource(R.string.onboarding_welcome_tag_clarity), Icons.Default.AutoAwesome)
                    FeatureTag(stringResource(R.string.onboarding_welcome_tag_capture), Icons.Default.Bolt)
                }
            }
        }
    }
}

@Composable
fun LoginPage(
    context: Context,
    showAnalyticsConsent: Boolean,
    analyticsConsentGranted: Boolean,
    onAnalyticsConsentChange: (Boolean) -> Unit,
    onLoginResult: (AuthManager.SignInResult?) -> Unit,
    onSkip: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scaleFactor = rememberScaleFactor()
    var isLoading by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showTermsSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.28f).coerceIn(110.dp, 210.dp * scaleFactor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp * scaleFactor, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            StatusBarClearance(scaleFactor)

            Image(
                painter = painterResource(R.drawable.new_beginnings),
                contentDescription = stringResource(R.string.onboarding_login_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth()
                    .padding(6.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.onboarding_login_title),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                    lineHeight = 36.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                SyncCapabilitiesStrip(modifier = Modifier.padding(bottom = 10.dp))

                Text(
                    stringResource(R.string.onboarding_login_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val linkColor = MaterialTheme.colorScheme.onSurface
                    // One sentence in every language; the two links are found in
                    // the formatted text rather than glued together from pieces.
                    val privacyLabel = stringResource(R.string.onboarding_agree_privacy_link)
                    val termsLabel = stringResource(R.string.onboarding_agree_terms_link)
                    val sentence = stringResource(R.string.onboarding_agree_sentence, privacyLabel, termsLabel)
                    val annotated = androidx.compose.ui.text.buildAnnotatedString {
                        append(sentence)
                        val linkStyle = androidx.compose.ui.text.SpanStyle(
                            color = linkColor,
                            fontWeight = FontWeight.Bold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        )
                        val privacyStart = sentence.indexOf(privacyLabel)
                        val privacyEnd = privacyStart + privacyLabel.length
                        var termsStart = sentence.indexOf(termsLabel)
                        if (privacyStart >= 0 && termsStart in privacyStart until privacyEnd) {
                            termsStart = sentence.indexOf(termsLabel, privacyEnd)
                        }
                        if (privacyStart >= 0) {
                            addLink(
                                androidx.compose.ui.text.LinkAnnotation.Clickable(
                                    tag = "PRIVACY",
                                    linkInteractionListener = { com.theblankstate.preamble.ui.legal.PolicyLinks.open(context, com.theblankstate.preamble.ui.legal.PolicyLinks.PRIVACY_URL) },
                                ),
                                privacyStart,
                                privacyEnd,
                            )
                            addStyle(linkStyle, privacyStart, privacyEnd)
                        }
                        if (termsStart >= 0) {
                            addLink(
                                androidx.compose.ui.text.LinkAnnotation.Clickable(
                                    tag = "TERMS",
                                    linkInteractionListener = { com.theblankstate.preamble.ui.legal.PolicyLinks.open(context, com.theblankstate.preamble.ui.legal.PolicyLinks.TERMS_URL) },
                                ),
                                termsStart,
                                termsStart + termsLabel.length,
                            )
                            addStyle(linkStyle, termsStart, termsStart + termsLabel.length)
                        }
                    }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    )
                }

                // Analytics consent, shown only where opting in is required. It is a
                // separate choice from the Terms above, starts off, and gates nothing:
                // both sign-in paths work whichever way it is left.
                if (showAnalyticsConsent) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.analytics_consent_onboarding),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = analyticsConsentGranted,
                            onCheckedChange = onAnalyticsConsentChange,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OnboardingPrimaryButton(
                    onClick = {
                        if (!termsAccepted) {
                            Toast.makeText(context, context.getString(R.string.onboarding_accept_terms_first), Toast.LENGTH_SHORT).show()
                            return@OnboardingPrimaryButton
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
                                    context.getString(R.string.onboarding_sign_in_unavailable)
                                } else {
                                    context.getString(R.string.onboarding_sign_in_failed)
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = termsAccepted && !isLoading,
                    scaleFactor = scaleFactor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(Icons.Default.CloudSync, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.common_sign_in_with_google), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = {
                        if (!termsAccepted) {
                            Toast.makeText(context, context.getString(R.string.onboarding_accept_terms_first), Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        onSkip()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = CircleShape,
                ) {
                    Text(
                        stringResource(R.string.onboarding_continue_without_account),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showPrivacySheet) {
        LegalDocumentSheet(
            title = stringResource(R.string.legal_privacy_title),
            sections = privacyPolicySections(),
            onDismiss = { showPrivacySheet = false },
        )
    }

    if (showTermsSheet) {
        LegalDocumentSheet(
            title = stringResource(R.string.legal_terms_title),
            sections = termsAndConditionsSections(),
            onDismiss = { showTermsSheet = false },
        )
    }
}

@Composable
fun WelcomeBackPage(userName: String?, imageLoader: ImageLoader, onFinish: () -> Unit) {
    val context = LocalContext.current
    val scaleFactor = rememberScaleFactor()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val greet = userName?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.onboarding_welcome_back_named, it) }
        ?: stringResource(R.string.onboarding_welcome_back)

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
                .navigationBarsPadding()
                .padding(horizontal = 28.dp * scaleFactor, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            StatusBarClearance(scaleFactor)
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("android.resource://${context.packageName}/${R.raw.doodle_thank_you}")
                    .crossfade(true).build(),
                contentDescription = stringResource(R.string.onboarding_thank_you_image),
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
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-0.5).sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    stringResource(R.string.onboarding_welcome_back_body),
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 24.sp,
                    modifier = Modifier.padding(bottom = 28.dp)
                )
                OnboardingPrimaryButton(
                    onClick = onFinish,
                    scaleFactor = scaleFactor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.onboarding_lets_go), fontSize = 17.sp, fontWeight = FontWeight.Bold)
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
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        SyncCapabilityItem(
            label = stringResource(R.string.onboarding_sync_calendar),
            icon = { PreambleCalendarBadgeIcon(modifier = Modifier.size(20.dp)) },
        )
        Icon(
            Icons.Default.SyncAlt,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .size(16.dp),
        )
        SyncCapabilityItem(
            label = stringResource(R.string.onboarding_sync_tasks),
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
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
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
    val scaleFactor = rememberScaleFactor()
    val cycle = remember { Animatable(0f) }
    LaunchedEffect(isActive) {
        if (!isActive) return@LaunchedEffect
        while (true) {
            cycle.snapTo(0f)
            cycle.animateTo(1f, animationSpec = tween(durationMillis = 3600, easing = LinearEasing))
        }
    }
    val t = cycle.value
    // Canvas draws outside composition, so the indicator colours are read here.
    val indicatorColor = MaterialTheme.colorScheme.onSurface
    val onIndicatorColor = MaterialTheme.colorScheme.surface

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp * scaleFactor, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        StatusBarClearance(scaleFactor)
        Text(
            stringResource(R.string.onboarding_how_title),
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.onboarding_how_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 23.sp,
        )

        Spacer(Modifier.height(44.dp))

        // 1. One-day task: solid dot fills with crisp check then softly fades out at day end
        val oneDayCheck = ((t - 0.15f) / 0.35f).coerceIn(0f, 1f)
        val oneDayAlpha = if (t > 0.75f) (1f - (t - 0.75f) / 0.25f).coerceIn(0.35f, 1f) else 1f
        AnimatedBehaviorRow(
            title = stringResource(R.string.onboarding_how_one_day_title),
            subtitle = stringResource(R.string.onboarding_how_one_day_body),
            contentAlpha = oneDayAlpha,
            indicator = {
                Canvas(modifier = Modifier.size(34.dp)) {
                    drawCircle(color = indicatorColor, radius = size.minDimension / 2f)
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
                            color = onIndicatorColor,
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
                                color = onIndicatorColor,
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
            badgeText = if (t < 0.5f) stringResource(R.string.onboarding_how_badge_today) else stringResource(R.string.onboarding_how_badge_done),
        )

        Spacer(Modifier.height(34.dp))

        // 2. Active Until Complete: half-dotted dot slides cleanly from Today -> Next day
        val rolloverShift = kotlin.math.sin(t * kotlin.math.PI).toFloat()
        AnimatedBehaviorRow(
            title = stringResource(R.string.onboarding_how_rollover_title),
            subtitle = stringResource(R.string.onboarding_how_rollover_body),
            contentAlpha = 1f,
            indicator = {
                Canvas(
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { translationX = rolloverShift * 6.dp.toPx() }
                ) {
                    val strokeW = 2.6.dp.toPx()
                    drawArc(
                        color = indicatorColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        style = Stroke(
                            width = strokeW,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), t * 26f),
                        ),
                    )
                    drawArc(
                        color = indicatorColor,
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        style = Stroke(width = strokeW),
                    )
                }
            },
            badgeText = if (rolloverShift > 0.5f) {
                stringResource(R.string.onboarding_how_badge_tomorrow)
            } else {
                stringResource(R.string.onboarding_how_badge_carries_over)
            },
        )

        Spacer(Modifier.height(34.dp))

        // 3. Recurring Task: dotted circle rotates cleanly continuously
        AnimatedBehaviorRow(
            title = stringResource(R.string.onboarding_how_recurring_title),
            subtitle = stringResource(R.string.onboarding_how_recurring_body),
            contentAlpha = 1f,
            indicator = {
                Canvas(
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { rotationZ = t * 360f }
                ) {
                    drawCircle(
                        color = indicatorColor,
                        radius = (size.minDimension / 2f) - 1.5.dp.toPx(),
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f),
                        ),
                    )
                }
            },
            badgeText = stringResource(R.string.onboarding_how_badge_repeats),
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
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            stringResource(R.string.onboarding_theme),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeChoiceCard(
                label = stringResource(R.string.onboarding_theme_material),
                desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    stringResource(R.string.onboarding_theme_material_colors)
                } else {
                    stringResource(R.string.onboarding_theme_material_style)
                },
                active = materialYou,
                preview = listOf(Color(0xFFE9EEF8), Color(0xFFB9C7E6), Color.White),
                onClick = { onSelect(OnboardingThemeChoice.MATERIAL) },
                modifier = Modifier.weight(1f),
            )
            ThemeChoiceCard(
                label = stringResource(R.string.onboarding_theme_light),
                desc = stringResource(R.string.onboarding_theme_light_desc),
                active = !materialYou && currentMode == ThemePreferences.ThemeMode.LIGHT,
                preview = listOf(Color.White, Color(0xFFEDEDED), Color.Black),
                onClick = { onSelect(OnboardingThemeChoice.LIGHT) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeChoiceCard(
                label = stringResource(R.string.onboarding_theme_dark),
                desc = stringResource(R.string.onboarding_theme_dark_desc),
                active = !materialYou && currentMode == ThemePreferences.ThemeMode.DARK,
                preview = listOf(Color(0xFF121212), Color(0xFF2C2C2C), Color.White),
                onClick = { onSelect(OnboardingThemeChoice.DARK) },
                modifier = Modifier.weight(1f),
            )
            ThemeChoiceCard(
                label = "AMOLED",
                desc = stringResource(R.string.onboarding_theme_amoled_desc),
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
        targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(180),
        label = "themeChoiceBg",
    )
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val swatchOutline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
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
                                // The swatches preview the actual theme options, so they
                                // stay fixed; a white one needs an outline to be visible.
                                width = 1.dp,
                                color = if (color == Color.White) swatchOutline else Color.Transparent,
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
    // The pulse stays a standard Material warning tint; the resting states follow
    // the theme.
    val surfaceTint = MaterialTheme.colorScheme.surfaceVariant
    val attentionColor by animateColorAsState(
        targetValue = when {
            !isGranted && pulse.value > 1f -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.18f)
            else -> surfaceTint
        },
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
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isGranted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isGranted) Icons.Default.Check else icon,
                    contentDescription = null,
                    tint = if (isGranted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface,
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.6.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Text(
            title,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 40.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Text(
            sub,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        GenderOpt("male", stringResource(R.string.onboarding_gender_male), Icons.Filled.Person),
        GenderOpt("female", stringResource(R.string.onboarding_gender_female), Icons.Filled.Female),
        GenderOpt("nonbinary", stringResource(R.string.onboarding_gender_nonbinary), Icons.Filled.Transgender),
        GenderOpt("na", stringResource(R.string.onboarding_gender_skip), Icons.Filled.VisibilityOff),
    )

    data class RoleOpt(val value: UserRole, val label: String, val icon: ImageVector)
    val roleOptions = listOf(
        RoleOpt(UserRole.STUDENT, stringResource(R.string.onboarding_role_student), Icons.Filled.School),
        RoleOpt(UserRole.WORKING, stringResource(R.string.onboarding_role_working), Icons.Filled.Work),
        RoleOpt(UserRole.OTHER, stringResource(R.string.onboarding_role_other), Icons.Filled.AutoAwesome),
    )

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scaleFactor = rememberScaleFactor()
    // The age is unanswered until the user moves the slider: there is no silent
    // auto-commit, so an untouched control records nothing.
    val ageAnswered = age != null
    var sliderAge by remember(age) {
        mutableStateOf((age ?: ONBOARDING_AGE_DEFAULT).coerceIn(ONBOARDING_AGE_MIN, ONBOARDING_AGE_MAX))
    }
    var lastHapticAge by remember { mutableStateOf(sliderAge) }
    // In landscape the page gets about 260dp between the status bar and the
    // Back/Next bar, and the illustration pushed the name field to that fold:
    // only its top edge showed and the typed name was cut off. Below the
    // compact-height breakpoint the decorative illustration gives its room to
    // the form.
    val compactHeight = LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp * scaleFactor, vertical = 14.dp),
    ) {
        StatusBarClearance(scaleFactor)
        if (!compactHeight) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("android.resource://${context.packageName}/${R.raw.what_should_be_call_you}")
                    .crossfade(false)
                    .build(),
                contentDescription = stringResource(R.string.onboarding_about_image),
                imageLoader = imageLoader,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(84.dp * scaleFactor)
                    .fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))
        }

        Text(
            stringResource(R.string.onboarding_about_title),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.8).sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.onboarding_about_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))

        Text(
            stringResource(R.string.onboarding_about_name_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        TextField(
            value = name,
            onValueChange = { if (it.length <= 40) onNameChange(it) },
            placeholder = { Text(stringResource(R.string.onboarding_about_name_hint), color = MaterialTheme.colorScheme.onSurfaceVariant) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))

        Text(
            stringResource(R.string.onboarding_about_gender_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            genderOptions.forEach { opt ->
                val selected = gender == opt.key
                val selectedBg = MaterialTheme.colorScheme.primary
                val unselectedBg = MaterialTheme.colorScheme.secondaryContainer
                val bg by animateColorAsState(if (selected) selectedBg else unselectedBg, tween(180), label = "gBg")
                val fg = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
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
                    Icon(opt.icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(opt.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = fg)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                if (ageAnswered) sliderAge.toString() else "––",
                fontSize = 36.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (ageAnswered) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                letterSpacing = (-1.5).sp,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (ageAnswered) stringResource(R.string.onboarding_about_years_old) else stringResource(R.string.onboarding_age_prompt),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 5.dp),
            )
        }
        Slider(
            value = sliderAge.toFloat(),
            onValueChange = { v ->
                val next = v.toInt().coerceIn(ONBOARDING_AGE_MIN, ONBOARDING_AGE_MAX)
                // `!ageAnswered` covers a tap that lands on the resting value: the
                // first touch must still record an age.
                if (next != sliderAge || !ageAnswered) {
                    sliderAge = next
                    onAgeChange(next)
                    if (next != lastHapticAge) {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        lastHapticAge = next
                    }
                }
            },
            valueRange = ONBOARDING_AGE_MIN.toFloat()..ONBOARDING_AGE_MAX.toFloat(),
            steps = (ONBOARDING_AGE_MAX - ONBOARDING_AGE_MIN - 1),
            colors = if (ageAnswered) {
                SliderDefaults.colors()
            } else {
                // Unset: the control reads as waiting for an answer rather than
                // showing a number the user never chose.
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            stringResource(R.string.onboarding_about_role_label),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            roleOptions.forEach { opt ->
                val selected = role == opt.value
                val selectedBg = MaterialTheme.colorScheme.primary
                val unselectedBg = MaterialTheme.colorScheme.secondaryContainer
                val bg by animateColorAsState(if (selected) selectedBg else unselectedBg, tween(180), label = "roleBg")
                val fg = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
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
                    Icon(opt.icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(opt.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = fg)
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
    val greet = profile.name?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.onboarding_reveal_greet_named, it) }
        ?: stringResource(R.string.onboarding_reveal_greet)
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

    val scaleFactor = rememberScaleFactor()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.34f).coerceIn(140.dp, 260.dp * scaleFactor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp * scaleFactor, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            StatusBarClearance(scaleFactor)
            // Top row with centered kicker and corner Theme button
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.onboarding_reveal_kicker),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.8.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
                Surface(
                    onClick = { showThemeSheet = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Default.Palette,
                            contentDescription = stringResource(R.string.onboarding_theme),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            stringResource(R.string.onboarding_theme),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                greet,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Image(
                painter = painterResource(R.drawable.feliz),
                contentDescription = stringResource(R.string.onboarding_reveal_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 18.dp)
                    .scale(doodleScale),
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.onboarding_reveal_title),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.onboarding_reveal_body),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                )
                Spacer(modifier = Modifier.height(20.dp))
                OnboardingPrimaryButton(
                    onClick = onFinish,
                    scaleFactor = scaleFactor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.onboarding_lets_go), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showThemeSheet) {
        val currentThemeMode by ThemePreferences.themeMode.collectAsState()
        val materialYou by ThemePreferences.materialYou.collectAsState()
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    stringResource(R.string.onboarding_theme_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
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

    val scaleFactor = rememberScaleFactor()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp * scaleFactor, vertical = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatusBarClearance(scaleFactor)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    // Standard Material warning tint — a status indicator, not decoration.
                    .clip(CircleShape)
                    .background(Color(0xFFFFEFEA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFFB3261E), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.onboarding_permissions_title),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.onboarding_permissions_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 23.sp,
            )

            Spacer(Modifier.height(24.dp))

            if (!notifGranted) {
                PermissionRow(
                    title = stringResource(R.string.onboarding_permissions_notifications_title),
                    desc = stringResource(R.string.onboarding_permissions_notifications_body),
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
                    title = stringResource(R.string.onboarding_permissions_microphone_title),
                    desc = stringResource(R.string.onboarding_permissions_microphone_body),
                    icon = Icons.Default.Mic,
                    isGranted = false,
                    onRequest = {
                        audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            OnboardingPrimaryButton(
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
                scaleFactor = scaleFactor,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (notifGranted && audioGranted) stringResource(R.string.common_continue) else stringResource(R.string.onboarding_permissions_grant),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onContinue) {
                Text(
                    stringResource(R.string.common_skip_for_now),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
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
    val scaleFactor = rememberScaleFactor()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.32f).coerceIn(110.dp, 210.dp * scaleFactor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp * scaleFactor, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            StatusBarClearance(scaleFactor)
            // Hero doodle + subtle country/script tags communicating Language + Country
            Box(
                modifier = Modifier
                    .height(heroHeight)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.growth),
                    contentDescription = stringResource(R.string.onboarding_language_image),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Default.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            LanguageCatalog.countryDisplayName(
                                suggestion.countryCode,
                                LocalConfiguration.current.locales[0],
                            ),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 8.dp),
                ) {
                    Text(
                        stringResource(R.string.onboarding_language_sample, sampleNativeGreeting(suggestion.countryLanguage)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.onboarding_language_title),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.8).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.onboarding_language_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 14.dp),
                )

                // Side-by-side cylindrical chips: Option 1 (Device default) & Option 2 (Country language)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LanguagePillChip(
                        label = stringResource(R.string.onboarding_language_device, languageDisplayLabel(suggestion.deviceLanguage)),
                        selected = mode == LanguageChoiceMode.DEVICE_DEFAULT,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            mode = LanguageChoiceMode.DEVICE_DEFAULT
                            onLanguagesChange(emptyList())
                        },
                    )
                    LanguagePillChip(
                        label = languageDisplayLabel(suggestion.countryLanguage),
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
                val selectedLabels = selectedLanguages.map { languageDisplayLabel(it) }
                val customLabel = if (mode == LanguageChoiceMode.CUSTOM_BROWSED && selectedLanguages.isNotEmpty()) {
                    selectedLabels.joinToString(", ")
                } else {
                    stringResource(R.string.onboarding_language_browse_all)
                }
                // Borderless: a tinted fill at zero elevation rather than an outline,
                // matching every other selectable row in onboarding.
                val browseSelected = mode == LanguageChoiceMode.CUSTOM_BROWSED
                Button(
                    onClick = { showAllSheet = true },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                    ),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (browseSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (browseSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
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

/**
 * A catalogue language name as the UI language shows it. The catalogue (and
 * everything sent to the AI) keeps the English name; only the display changes.
 */
@Composable
fun languageDisplayLabel(name: String): String {
    val special = LanguageCatalog.specialLanguageNameRes(name)
    if (special != null) return stringResource(special)
    return LanguageCatalog.languageDisplayName(name, LocalConfiguration.current.locales[0])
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
    val selectedBg = MaterialTheme.colorScheme.primary
    val unselectedBg = MaterialTheme.colorScheme.secondaryContainer
    val bg by animateColorAsState(
        targetValue = if (selected) selectedBg else unselectedBg,
        animationSpec = tween(180),
        label = "langPillBg",
    )
    val fg = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Row(
        modifier = modifier
            // Grows past 46dp only when a long translated label needs a second line.
            .heightIn(min = 46.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            textAlign = TextAlign.Center,
            maxLines = 2,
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
    // Search matches the English catalogue name or the name shown in the UI language.
    val labels = LanguageCatalog.ALL_LANGUAGES.associateWith { languageDisplayLabel(it) }
    val filtered = remember(searchQuery, labels) {
        if (searchQuery.isBlank()) LanguageCatalog.ALL_LANGUAGES
        else LanguageCatalog.ALL_LANGUAGES.filter {
            it.contains(searchQuery, ignoreCase = true) ||
                labels[it].orEmpty().contains(searchQuery, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.onboarding_language_browse_all),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.onboarding_language_sheet_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            label = { Text("${index + 1}. ${labels[lang] ?: lang}", fontWeight = FontWeight.SemiBold) },
                            trailingIcon = {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                            },
                            colors = InputChipDefaults.inputChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            // Borderless pill search field on a surfaceVariant tint.
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(stringResource(R.string.onboarding_language_search), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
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
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                                else Color.Transparent
                            )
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
                            labels[lang] ?: lang,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            OnboardingPrimaryButton(
                onClick = { onConfirm(selected.toList()) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (selected.isEmpty()) {
                        stringResource(R.string.onboarding_language_use_device)
                    } else {
                        pluralStringResource(R.plurals.onboarding_language_save_selected, selected.size, selected.size)
                    },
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
    userRole: UserRole?,
    countryCode: String,
    onExploreStudentPlan: () -> Unit,
    onSeePlans: () -> Unit,
    onSkip: () -> Unit,
) {
    val scaleFactor = rememberScaleFactor()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 28.dp * scaleFactor, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusBarClearance(scaleFactor)
        com.theblankstate.preamble.ui.components.PremiumOnboardingCard(
            userAge = userAge,
            userRole = userRole,
            countryCode = countryCode,
            onExploreStudentPlan = onExploreStudentPlan,
            onStartTrial = onSeePlans,
            onSkip = onSkip,
        )
    }
}
