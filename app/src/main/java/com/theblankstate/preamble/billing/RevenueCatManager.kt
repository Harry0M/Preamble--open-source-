package com.theblankstate.preamble.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.revenuecat.purchases.CustomerInfo
import com.revenuecat.purchases.LogLevel
import com.revenuecat.purchases.Offerings
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PurchaseParams
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesConfiguration
import com.revenuecat.purchases.PurchasesError
import com.revenuecat.purchases.interfaces.LogInCallback
import com.revenuecat.purchases.interfaces.PurchaseCallback
import com.revenuecat.purchases.interfaces.ReceiveCustomerInfoCallback
import com.revenuecat.purchases.interfaces.ReceiveOfferingsCallback
import com.revenuecat.purchases.interfaces.UpdatedCustomerInfoListener
import com.revenuecat.purchases.models.StoreTransaction
import com.theblankstate.preamble.BuildConfig
import com.theblankstate.preamble.data.Entitlement
import com.theblankstate.preamble.data.EntitlementStore
import com.theblankstate.preamble.data.EntitlementTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Singleton manager for Google Play In-App Purchases and Subscriptions via RevenueCat.
 */
object RevenueCatManager {
    private const val TAG = "RevenueCatManager"

    // Default Entitlement identifier configured in RevenueCat dashboard
    const val PRO_ENTITLEMENT_ID = "pro"
    const val STUDENT_OFFERING_ID = "student"

    /**
     * RevenueCat public SDK key, supplied via local.properties → BuildConfig.
     *
     * Add to local.properties (gitignored):
     *   REVENUECAT_API_KEY=goog_xxxxxxxxxxxxxxxx
     *
     * Use the Google key from RevenueCat → Project Settings → API Keys. Sandbox
     * and production share it; whether a transaction is a sandbox one is decided
     * by the purchasing account being a Play license tester, not by the key.
     */
    private val apiKey: String get() = BuildConfig.REVENUECAT_API_KEY.trim()

    /**
     * True when a usable Google key is present.
     *
     * Guards against the two ways this silently breaks: a missing key (billing
     * never initialises and every paywall shows nothing), and a *secret* key
     * pasted in by mistake, which would both fail and leak a server credential
     * into the APK.
     */
    private val hasValidKey: Boolean
        get() = apiKey.startsWith("goog_") && apiKey.length > 10

    data class Access(val userId: String? = null, val isPro: Boolean = false, val expiresAtMs: Long = 0)
    private val _access = MutableStateFlow(Access())
    val access: StateFlow<Access> = _access.asStateFlow()

    private val _currentOfferings = MutableStateFlow<Offerings?>(null)
    val currentOfferings: StateFlow<Offerings?> = _currentOfferings.asStateFlow()

    fun studentOfferingPackages(offerings: Offerings? = _currentOfferings.value): List<Package> {
        val explicit = offerings?.getOffering(STUDENT_OFFERING_ID)?.availablePackages.orEmpty()
        if (explicit.isNotEmpty()) return explicit
        return offerings?.all?.values
            ?.firstOrNull { it.identifier.contains("student", ignoreCase = true) }
            ?.availablePackages
            .orEmpty()
    }

    /**
     * Live student packages as pure plan inputs, for
     * [PremiumCatalog.studentPriceView].
     *
     * One adapter for every student price surface, so no screen has to decide
     * for itself how a RevenueCat package becomes a price. Only the two terms
     * the student plan sells are mapped: there is no quarterly student plan.
     */
    fun studentPlanInputs(offerings: Offerings? = _currentOfferings.value): List<PremiumCatalog.PlanInput> =
        studentOfferingPackages(offerings).mapNotNull { pkg ->
            val term = when (pkg.packageType) {
                com.revenuecat.purchases.PackageType.MONTHLY -> PremiumCatalog.Term.MONTHLY
                com.revenuecat.purchases.PackageType.ANNUAL -> PremiumCatalog.Term.YEARLY
                else -> return@mapNotNull null
            }
            val price = pkg.product.price
            PremiumCatalog.PlanInput(
                term = term,
                productId = pkg.identifier,
                priceMicros = price.amountMicros,
                priceLabel = price.formatted,
                currencyCode = price.currencyCode,
            )
        }

    /**
     * Initializes RevenueCat in Application.onCreate()
     */
    fun initialize(context: Context) {
        if (!hasValidKey) {
            // Loud, specific, and non-fatal: subscriptions are unavailable but
            // the rest of the app must still run.
            Log.e(
                TAG,
                when {
                    apiKey.isEmpty() ->
                        "REVENUECAT_API_KEY missing. Add it to local.properties — subscriptions are DISABLED."
                    apiKey.startsWith("sk_") ->
                        "REVENUECAT_API_KEY is a SECRET key. Use the public goog_ key — subscriptions are DISABLED."
                    else ->
                        "REVENUECAT_API_KEY is not a Google key (expected goog_ prefix) — subscriptions are DISABLED."
                }
            )
            return
        }

        try {
            Purchases.logLevel = if (BuildConfig.DEBUG) LogLevel.DEBUG else LogLevel.INFO

            val currentUid = FirebaseAuth.getInstance().currentUser?.uid

            val builder = PurchasesConfiguration.Builder(context, apiKey)
            if (!currentUid.isNullOrBlank()) {
                builder.appUserID(currentUid)
            }

            Purchases.configure(builder.build())

            // Listen for real-time subscription changes
            Purchases.sharedInstance.updatedCustomerInfoListener = UpdatedCustomerInfoListener { customerInfo ->
                handleCustomerInfo(context, customerInfo)
            }

            // Initial fetch
            Purchases.sharedInstance.getCustomerInfo(object : ReceiveCustomerInfoCallback {
                override fun onReceived(customerInfo: CustomerInfo) {
                    handleCustomerInfo(context, customerInfo, currentUid)
                }

                override fun onError(error: PurchasesError) {
                    Log.w(TAG, "Failed to fetch initial CustomerInfo: ${error.message}")
                }
            })

            FirebaseAuth.getInstance().addAuthStateListener { auth ->
                val user = auth.currentUser
                if (user?.uid != _access.value.userId) _access.value = Access()
                if (user != null) {
                    if (Purchases.sharedInstance.appUserID != user.uid) logIn(context, user.uid)
                } else if (!Purchases.sharedInstance.isAnonymous) {
                    logOut(context)
                }
            }

            fetchOfferings()
        } catch (e: Exception) {
            Log.e(TAG, "RevenueCat initialization failed", e)
        }
    }

    /**
     * Link RevenueCat user identity with Firebase Auth UID on sign-in
     */
    fun logIn(context: Context, uid: String) {
        if (!Purchases.isConfigured) return
        Purchases.sharedInstance.logIn(uid, object : LogInCallback {
            override fun onReceived(customerInfo: CustomerInfo, created: Boolean) {
                Log.i(TAG, "RevenueCat logIn success for $uid, isNewUser=$created")
                handleCustomerInfo(context, customerInfo, uid)
            }

            override fun onError(error: PurchasesError) {
                Log.w(TAG, "RevenueCat logIn error: ${error.message}")
            }
        })
    }

    /**
     * Reset RevenueCat identity on user logout
     */
    fun logOut(context: Context) {
        if (!Purchases.isConfigured) return
        Purchases.sharedInstance.logOut(object : ReceiveCustomerInfoCallback {
            override fun onReceived(customerInfo: CustomerInfo) {
                handleCustomerInfo(context, customerInfo)
            }

            override fun onError(error: PurchasesError) {
                Log.w(TAG, "RevenueCat logOut error: ${error.message}")
            }
        })
    }

    /**
     * Fetch available subscription and lifetime packages from Google Play
     */
    fun fetchOfferings(onComplete: ((Offerings?) -> Unit)? = null) {
        if (!Purchases.isConfigured) {
            onComplete?.invoke(null)
            return
        }

        Purchases.sharedInstance.getOfferings(object : ReceiveOfferingsCallback {
            override fun onReceived(offerings: Offerings) {
                _currentOfferings.value = offerings
                onComplete?.invoke(offerings)
            }

            override fun onError(error: PurchasesError) {
                Log.w(TAG, "Error fetching offerings: ${error.message}")
                onComplete?.invoke(null)
            }
        })
    }

    /**
     * Launch Google Play native purchase sheet for a package
     */
    fun purchase(
        activity: Activity,
        packageToPurchase: Package,
        onSuccess: (CustomerInfo) -> Unit,
        onError: (PurchasesError, Boolean) -> Unit
    ) {
        if (!Purchases.isConfigured) {
            onError(PurchasesError(com.revenuecat.purchases.PurchasesErrorCode.UnknownError, "RevenueCat is not configured"), false)
            return
        }

        val purchaseUid = FirebaseAuth.getInstance().currentUser?.uid
        val params = PurchaseParams.Builder(activity, packageToPurchase).build()
        Purchases.sharedInstance.purchase(params, object : PurchaseCallback {
            override fun onCompleted(storeTransaction: StoreTransaction, customerInfo: CustomerInfo) {
                handleCustomerInfo(activity, customerInfo, purchaseUid)
                onSuccess(customerInfo)
            }

            override fun onError(error: PurchasesError, userCancelled: Boolean) {
                onError(error, userCancelled)
            }
        })
    }

    /**
     * Restore previous purchases
     */
    fun restorePurchases(
        context: Context,
        onSuccess: (CustomerInfo) -> Unit,
        onError: (PurchasesError) -> Unit
    ) {
        if (!Purchases.isConfigured) {
            onError(PurchasesError(com.revenuecat.purchases.PurchasesErrorCode.UnknownError, "RevenueCat is not configured"))
            return
        }

        val restoreUid = FirebaseAuth.getInstance().currentUser?.uid
        Purchases.sharedInstance.restorePurchases(object : ReceiveCustomerInfoCallback {
            override fun onReceived(customerInfo: CustomerInfo) {
                handleCustomerInfo(context, customerInfo, restoreUid)
                onSuccess(customerInfo)
            }

            override fun onError(error: PurchasesError) {
                onError(error)
            }
        })
    }

    /**
     * Processes CustomerInfo and synchronizes with local EntitlementStore
     */
    private fun handleCustomerInfo(
        context: Context,
        customerInfo: CustomerInfo,
        expectedUid: String? = FirebaseAuth.getInstance().currentUser?.uid,
    ) {
        if (expectedUid != FirebaseAuth.getInstance().currentUser?.uid) return
        if (expectedUid != null && Purchases.sharedInstance.appUserID != expectedUid) return
        if (expectedUid == null && !Purchases.sharedInstance.isAnonymous) return
        val proEntitlement = customerInfo.entitlements[PRO_ENTITLEMENT_ID]
        val isPro = proEntitlement?.isActive == true
        _access.value = Access(expectedUid, isPro, proEntitlement?.expirationDate?.time ?: 0L)

        if (isPro) {
            val expDate = proEntitlement?.expirationDate?.time ?: 0L
            EntitlementStore.save(
                context,
                Entitlement(
                    tier = EntitlementTier.PREMIUM,
                    expiresAtMs = expDate,
                    activatedAtMs = System.currentTimeMillis(),
                    lastSyncedAtMs = System.currentTimeMillis()
                )
            )
        } else {
            val current = EntitlementStore.load(context)
            if (current.tier == EntitlementTier.PREMIUM) {
                EntitlementStore.save(
                    context,
                    current.copy(
                        tier = EntitlementTier.FREE_TIER,
                        lastSyncedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }
        Log.i(TAG, "CustomerInfo updated: isPro=$isPro")
    }
}
