package com.theblankstate.preamble.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.theblankstate.preamble.BuildConfig
import com.theblankstate.preamble.data.UserProfileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AdMob for free users: consent first, then the SDK, then ads.
 *
 * Nothing here runs for Premium users. The consent flow starts only when an
 * ad slot is about to show to a user the server has confirmed as free (see
 * AdSlots.kt), so Premium users never see a consent dialog either.
 *
 * Order matters for the EEA, the UK and Switzerland: Google's EU user consent
 * policy requires a certified consent platform (UMP) to run before any ad
 * request. UMP also shows the US state privacy message where that applies.
 */
object AdsManager {
    private const val TAG = "AdsManager"

    /** Firebase Remote Config kill switch. Missing = on. */
    private const val RC_ADS_ENABLED = "ads_enabled"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val consentStarted = AtomicBoolean(false)
    private val initStarted = AtomicBoolean(false)

    private val _sdkReady = MutableStateFlow(false)
    /** True once consent allows ad requests and MobileAds has initialized. */
    val sdkReady: StateFlow<Boolean> = _sdkReady.asStateFlow()

    private val _privacyOptionsRequired = MutableStateFlow(false)
    /** Where UMP requires it (EEA, UK, CH), Settings offers "Ad privacy choices". */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    /** Test IDs in debug builds; local.properties IDs in release (blank = no ads). */
    val bannerUnitId: String get() = BuildConfig.ADMOB_BANNER_UNIT_ID
    val nativeUnitId: String get() = BuildConfig.ADMOB_NATIVE_UNIT_ID
    val isConfigured: Boolean get() = bannerUnitId.isNotBlank() || nativeUnitId.isNotBlank()

    /** Remote off switch, so ads can be stopped without an app update. */
    fun remoteEnabled(): Boolean = runCatching {
        val value = FirebaseRemoteConfig.getInstance().getValue(RC_ADS_ENABLED)
        if (value.source == FirebaseRemoteConfig.VALUE_SOURCE_STATIC) true else value.asBoolean()
    }.getOrDefault(true)

    /**
     * Runs the consent flow once per process, then initializes the SDK if
     * consent allows ad requests. Safe to call repeatedly.
     */
    fun gatherConsentAndInit(activity: Activity) {
        if (!isConfigured) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        if (!consentStarted.compareAndSet(false, true)) {
            if (info.canRequestAds()) initSdk(activity.applicationContext)
            return
        }
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) Log.w(TAG, "Consent form: ${formError.message}")
                    _privacyOptionsRequired.value = info.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    if (info.canRequestAds()) initSdk(activity.applicationContext)
                }
            },
            { requestError ->
                Log.w(TAG, "Consent info update: ${requestError.message}")
                if (info.canRequestAds()) initSdk(activity.applicationContext)
            }
        )
        // Consent given in an earlier session lets ads load while the update runs.
        if (info.canRequestAds()) initSdk(activity.applicationContext)
    }

    /**
     * Whether Settings should offer "Ad privacy choices". UMP caches the
     * requirement from the last consent update, so this is right even before
     * an ad slot has run the consent flow in this session.
     */
    fun isPrivacyOptionsRequired(context: Context): Boolean =
        _privacyOptionsRequired.value || runCatching {
            UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        }.getOrDefault(false)

    /** Settings > Ad privacy choices. */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null) Log.w(TAG, "Privacy options form: ${formError.message}")
        }
    }

    private fun initSdk(appContext: Context) {
        if (!initStarted.compareAndSet(false, true)) return
        // Teen-appropriate ads for everyone, because the audience starts at 13.
        // Known under-18s get under-age-of-consent treatment: no ad ID and no
        // personalisation (EEA digital consent ages, India DPDP for minors).
        val age = runCatching { UserProfileStore.load(appContext).age }.getOrNull()
        val config = RequestConfiguration.Builder()
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
            .apply {
                if (age != null && age < 18) {
                    setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE)
                }
            }
            .build()
        MobileAds.setRequestConfiguration(config)
        // Off the main thread: on a slow cold start, initialization on the main
        // thread adds to the startup work that already risks an ANR.
        scope.launch {
            runCatching {
                MobileAds.initialize(appContext) { _sdkReady.value = true }
            }.onFailure {
                Log.w(TAG, "MobileAds.initialize failed", it)
                initStarted.set(false)
            }
        }
    }
}
