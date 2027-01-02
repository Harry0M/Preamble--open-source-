package com.theblankstate.preamble.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import com.google.firebase.auth.FirebaseAuth
import com.theblankstate.preamble.R
import com.theblankstate.preamble.ai.AiQuotaManager
import com.theblankstate.preamble.billing.PremiumState

private const val TAG = "AdSlots"

/**
 * Whether this user may be shown an ad right now.
 *
 * Free status must be confirmed by the server first: the Premium snapshot
 * starts out as "not Pro" before the quota arrives, and a Premium user must
 * never see an ad, or a consent dialog, in that gap. Signed-out users cannot
 * hold Premium, so they qualify at once.
 */
@Composable
fun rememberCanShowAds(): Boolean {
    if (!AdsManager.isConfigured || !PremiumState.isReady) return false
    val snapshot by PremiumState.snapshot.collectAsState()
    val quota by AiQuotaManager.quota.collectAsState()
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    val eligible = !snapshot.isPro && (uid == null || quota.userId == uid) && AdsManager.remoteEnabled()
    val activity = LocalContext.current.findActivity()
    LaunchedEffect(eligible, activity) {
        if (eligible && activity != null) AdsManager.gatherConsentAndInit(activity)
    }
    val ready by AdsManager.sdkReady.collectAsState()
    return eligible && ready
}

/**
 * Loads one native ad and keeps it for as long as the caller stays composed.
 * Call it outside the LazyColumn, so scrolling the list never reloads the ad.
 */
@Composable
fun rememberNativeTaskAd(): NativeAd? {
    val canShow = rememberCanShowAds()
    val unitId = AdsManager.nativeUnitId
    if (!canShow || unitId.isBlank()) return null
    val context = LocalContext.current
    var ad by remember { mutableStateOf<NativeAd?>(null) }
    DisposableEffect(unitId) {
        var disposed = false
        AdLoader.Builder(context, unitId)
            .forNativeAd { loaded ->
                if (disposed) {
                    loaded.destroy()
                } else {
                    ad?.destroy()
                    ad = loaded
                }
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.d(TAG, "Native ad failed: ${error.code} ${error.message}")
                }
            })
            .withNativeAdOptions(
                NativeAdOptions.Builder()
                    .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                    .build()
            )
            .build()
            .loadAd(AdRequest.Builder().build())
        onDispose {
            disposed = true
            ad?.destroy()
            ad = null
        }
    }
    return ad
}

/**
 * A native ad shaped like a task card, with an "Ad" badge.
 *
 * It looks like the list on purpose, but it must never pass for a task:
 * there is no checkbox, no swipe and no long-press, the badge is always
 * shown, and the SDK adds its own AdChoices mark. Imitating task controls
 * would break AdMob's native ad policy against misleading placements.
 */
@Composable
fun NativeTaskAdCard(ad: NativeAd, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val colors = NativeAdColors(
        card = scheme.surfaceContainerLow.toArgb(),
        title = scheme.onSurface.toArgb(),
        body = scheme.onSurfaceVariant.toArgb(),
        badgeBg = scheme.tertiaryContainer.toArgb(),
        badgeFg = scheme.onTertiaryContainer.toArgb(),
        ctaBg = scheme.primary.toArgb(),
        ctaFg = scheme.onPrimary.toArgb(),
    )
    val adLabel = stringResource(R.string.ad_label)
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx -> createNativeTaskAdView(ctx) },
        update = { view -> view.bindTaskAd(ad, colors, adLabel) },
    )
}

/**
 * One banner at the end of a sheet, above its buttons.
 *
 * The caller adds space on both sides; together with the "Ad" label that keeps
 * the banner clearly apart from the buttons, because AdMob prohibits ads placed
 * where they invite accidental taps.
 */
@Composable
fun SheetBannerAd(modifier: Modifier = Modifier) {
    val canShow = rememberCanShowAds()
    val unitId = AdsManager.bannerUnitId
    if (!canShow || unitId.isBlank()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(1)
        val context = LocalContext.current
        var loaded by remember(widthDp, unitId) { mutableStateOf(false) }
        val adView = remember(widthDp, unitId) {
            AdView(context).apply {
                // Inline adaptive: the sheet scrolls, so the banner sits in content,
                // capped at 100dp tall to keep it small.
                setAdSize(AdSize.getInlineAdaptiveBannerAdSize(widthDp, 100))
                adUnitId = unitId
                adListener = object : AdListener() {
                    override fun onAdLoaded() { loaded = true }
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.d(TAG, "Banner failed: ${error.code} ${error.message}")
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(adView) { onDispose { adView.destroy() } }
        Column(Modifier.fillMaxWidth()) {
            if (loaded) {
                Text(
                    stringResource(R.string.ad_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            AndroidView(factory = { adView }, modifier = Modifier.fillMaxWidth())
        }
    }
}

// ─── Native ad view, built in code so it follows the Compose theme colours ───

private data class NativeAdColors(
    val card: Int,
    val title: Int,
    val body: Int,
    val badgeBg: Int,
    val badgeFg: Int,
    val ctaBg: Int,
    val ctaFg: Int,
)

private class NativeTaskAdHolder(
    val card: LinearLayout,
    val icon: ImageView,
    val badge: TextView,
    val headline: TextView,
    val body: TextView,
    val cta: TextView,
    val media: MediaView,
)

private fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

private fun createNativeTaskAdView(ctx: Context): NativeAdView {
    val root = NativeAdView(ctx)
    val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(14))
    }
    val row = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val icon = ImageView(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)).apply { marginEnd = ctx.dp(12) }
        scaleType = ImageView.ScaleType.CENTER_CROP
    }
    val texts = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val titleRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val badge = TextView(ctx).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(ctx.dp(6), ctx.dp(1), ctx.dp(6), ctx.dp(1))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = ctx.dp(6) }
    }
    val headline = TextView(ctx).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    val body = TextView(ctx).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val cta = TextView(ctx).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(14), ctx.dp(8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = ctx.dp(12) }
    }
    // Native video must play in a MediaView of at least 120x120dp.
    val media = MediaView(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(180))
            .apply { topMargin = ctx.dp(12) }
        visibility = View.GONE
    }
    titleRow.addView(badge)
    titleRow.addView(headline)
    texts.addView(titleRow)
    texts.addView(body)
    row.addView(icon)
    row.addView(texts)
    row.addView(cta)
    card.addView(row)
    card.addView(media)
    root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    root.tag = NativeTaskAdHolder(card, icon, badge, headline, body, cta, media)
    return root
}

private fun NativeAdView.bindTaskAd(ad: NativeAd, c: NativeAdColors, adLabel: String) {
    val h = tag as? NativeTaskAdHolder ?: return
    val ctx = context
    h.card.background = GradientDrawable().apply {
        cornerRadius = ctx.dp(20).toFloat()
        setColor(c.card)
    }
    h.badge.text = adLabel
    h.badge.setTextColor(c.badgeFg)
    h.badge.background = GradientDrawable().apply {
        cornerRadius = ctx.dp(6).toFloat()
        setColor(c.badgeBg)
    }
    h.headline.text = ad.headline
    h.headline.setTextColor(c.title)
    h.body.text = ad.body
    h.body.setTextColor(c.body)
    h.body.visibility = if (ad.body.isNullOrBlank()) View.GONE else View.VISIBLE
    h.cta.text = ad.callToAction
    h.cta.setTextColor(c.ctaFg)
    h.cta.background = GradientDrawable().apply {
        cornerRadius = ctx.dp(50).toFloat()
        setColor(c.ctaBg)
    }
    h.cta.visibility = if (ad.callToAction.isNullOrBlank()) View.GONE else View.VISIBLE
    val iconDrawable = ad.icon?.drawable
    h.icon.setImageDrawable(iconDrawable)
    h.icon.visibility = if (iconDrawable == null) View.GONE else View.VISIBLE

    headlineView = h.headline
    bodyView = h.body
    callToActionView = h.cta
    iconView = h.icon
    val hasVideo = ad.mediaContent?.hasVideoContent() == true
    if (hasVideo) {
        h.media.visibility = View.VISIBLE
        h.media.mediaContent = ad.mediaContent
        mediaView = h.media
    } else {
        h.media.visibility = View.GONE
    }
    setNativeAd(ad)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
