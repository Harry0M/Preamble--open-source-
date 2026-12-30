package com.theblankstate.preamble.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theblankstate.preamble.R
import com.theblankstate.preamble.billing.PremiumCatalog
import com.theblankstate.preamble.billing.RevenueCatManager
import com.theblankstate.preamble.data.UserProfile
import com.theblankstate.preamble.locale.LanguageCatalog
import com.theblankstate.preamble.ui.components.StudentVerificationSheet
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import nl.dionsegijn.konfetti.core.models.Shape as ConfettiShape
import java.util.concurrent.TimeUnit

/**
 * The student offer, shown once straight after onboarding to a profile that
 * qualifies.
 *
 * A screen rather than a sheet because it is the one moment the offer has the
 * user's full attention, and because an offer buried in a sheet behind a chip
 * is an offer nobody finds. It is a single decision with two equally weighted
 * ways out: verify now, or not now. Nothing here blocks the app.
 *
 * [onComplete] runs for both answers and for system Back, so the screen can
 * never strand someone between onboarding and the app.
 */
@Composable
fun StudentOfferScreen(
    profile: UserProfile,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val scaleFactor = (config.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)
    val haptic = LocalHapticFeedback.current

    val countryCode = remember(context) { LanguageCatalog.detectSuggestion(context).countryCode }
    val offerings by RevenueCatManager.currentOfferings.collectAsState()
    val price = remember(offerings, countryCode) {
        PremiumCatalog.studentPriceView(countryCode, RevenueCatManager.studentPlanInputs(offerings))
    }

    var showVerification by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        RevenueCatManager.fetchOfferings()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // Back is "not now": the offer is finished with either way.
    BackHandler { onComplete() }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val cardScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 320f),
        label = "studentOfferCard",
    )

    val party = rememberMilestoneParty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        KonfettiView(modifier = Modifier.fillMaxSize(), parties = party)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 28.dp * scaleFactor),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Clearance for the floating header below.
            Spacer(Modifier.height(78.dp * scaleFactor))

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Text(
                    text = stringResource(R.string.student_offer_banner),
                    modifier = Modifier.padding(horizontal = 16.dp * scaleFactor, vertical = 8.dp * scaleFactor),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.surface,
                )
            }

            Spacer(Modifier.height(26.dp * scaleFactor))

            Text(
                text = stringResource(R.string.student_offer_eyebrow),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp * scaleFactor))

            Text(
                text = stringResource(R.string.student_offer_headline),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp * scaleFactor))

            Text(
                text = stringResource(R.string.student_offer_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(24.dp * scaleFactor))

            // The "you qualify" block: a ticket, because that is what it is.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .scale(cardScale),
                shape = TicketCardShape(notchRadius = 13.dp * scaleFactor),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = 24.dp * scaleFactor,
                        vertical = 22.dp * scaleFactor,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp * scaleFactor),
                ) {
                    Text(
                        text = com.theblankstate.preamble.ui.components.studentPlanName(countryCode).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                    Text(
                        text = stringResource(
                            if (price.isLiveStorePrice) {
                                R.string.student_price_pair
                            } else {
                                R.string.student_price_pair_from
                            },
                            price.monthlyPriceLabel,
                            price.yearlyPriceLabel,
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.student_offer_ticket_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    if (!price.isLiveStorePrice) {
                        Text(
                            text = stringResource(R.string.student_price_indicative_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp * scaleFactor))

            Button(
                onClick = { showVerification = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp * scaleFactor),
                shape = CircleShape,
            ) {
                Text(
                    stringResource(R.string.student_offer_cta),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(8.dp * scaleFactor))

            TextButton(
                onClick = onComplete,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp * scaleFactor),
            ) {
                Text(
                    stringResource(R.string.student_offer_not_now),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(28.dp * scaleFactor))
        }

        // Floating subscreen header, aligned with every other subscreen.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp * scaleFactor, vertical = 6.dp * scaleFactor),
        ) {
            Surface(
                modifier = Modifier.size(48.dp * scaleFactor),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                IconButton(onClick = onComplete) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.student_offer_not_now),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 52.dp * scaleFactor),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Text(
                    text = stringResource(R.string.student_offer_title),
                    modifier = Modifier.padding(horizontal = 16.dp * scaleFactor, vertical = 9.dp * scaleFactor),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(48.dp * scaleFactor)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp * scaleFactor),
                )
            }
        }
    }

    if (showVerification) {
        StudentVerificationSheet(
            studentAge = profile.age,
            studentRole = profile.role,
            countryCode = countryCode,
            onDismiss = { showVerification = false },
            onSubscribed = {
                showVerification = false
                onComplete()
            },
        )
    }
}

/**
 * The milestone celebration tier: 28 pieces, the theme's own colours, once.
 */
@Composable
private fun rememberMilestoneParty(): List<Party> {
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val onSurface = MaterialTheme.colorScheme.onSurface.toArgb()
    // Standard Material positive green, the celebration's only fixed colour.
    val positive = 0xFF2E7D32.toInt()
    return remember(primary, onSurface) {
        listOf(
            Party(
                emitter = Emitter(duration = 1800, TimeUnit.MILLISECONDS).max(28),
                colors = listOf(primary, onSurface, positive),
                shapes = listOf(ConfettiShape.Rectangle(0.2f)),
                position = Position.Relative(0.5, 0.05),
                spread = 120,
            )
        )
    }
}

/**
 * A ticket: rounded corners with a semicircular notch bitten out of each side.
 *
 * The one genuinely new shape in this run, and it earns its place here — the
 * card is a claimable offer, which is exactly what a ticket signals.
 */
private data class TicketCardShape(
    private val notchRadius: androidx.compose.ui.unit.Dp,
    private val corner: androidx.compose.ui.unit.Dp = 26.dp,
    /** Where the notches sit, as a fraction of the card height. */
    private val notchAt: Float = 0.62f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radiusPx = with(density) { notchRadius.toPx() }
        val cornerPx = with(density) { corner.toPx() }
        val body = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                )
            )
        }
        val notches = Path().apply {
            val centreY = size.height * notchAt
            addOval(
                androidx.compose.ui.geometry.Rect(
                    center = Offset(0f, centreY),
                    radius = radiusPx,
                )
            )
            addOval(
                androidx.compose.ui.geometry.Rect(
                    center = Offset(size.width, centreY),
                    radius = radiusPx,
                )
            )
        }
        return Outline.Generic(
            Path().apply { op(body, notches, PathOperation.Difference) }
        )
    }
}
