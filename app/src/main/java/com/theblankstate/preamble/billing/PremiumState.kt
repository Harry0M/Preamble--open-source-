package com.theblankstate.preamble.billing

import androidx.annotation.StringRes
import com.google.firebase.auth.FirebaseAuth
import com.theblankstate.preamble.R
import com.theblankstate.preamble.ai.AiQuota
import com.theblankstate.preamble.ai.AiQuotaManager
import com.theblankstate.preamble.ai.CloudAiService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/**
 * One answer to "is this user on Premium, and what should we show them".
 *
 * There are two sources of truth and they disagree briefly by design:
 *
 *  - the **server** (`aiCreditsBalance` → [AiQuotaManager]) is authoritative. It
 *    already accounts for trials, cancellations and Play's grace period, and it
 *    is what actually gates the AI allowance.
 *  - the **RevenueCat SDK** ([RevenueCatManager.access]) reacts instantly on
 *    device the moment a purchase completes, seconds before the webhook has
 *    written anything.
 *
 * Taking `server OR sdk` for the boolean means a fresh subscriber sees Premium
 * immediately instead of staring at a paywall they just paid to dismiss, while
 * the server still decides the detail. Every paywall entry point reads this, so
 * the header chip, settings row and sheet can never contradict each other.
 */
object PremiumState {

    /** Lifecycle position, used to pick the right copy and call to action. */
    enum class Status {
        /** Never subscribed. Show the offer. */
        FREE,

        /** Inside the introductory free trial. */
        TRIALING,

        /** Paid and renewing. */
        ACTIVE,

        /** Auto-renew off, access runs to the end of the paid period. */
        CANCELLED,

        /** Payment failed, Play is retrying, access retained. */
        GRACE,

        /** Subscription paused in Play. */
        PAUSED,

        /** Had Premium once, does not now. Worth a softer re-offer. */
        EXPIRED,
    }

    data class Snapshot(
        val status: Status = Status.FREE,
        /** True whenever Premium features should be unlocked right now. */
        val isPro: Boolean = false,
        val messagesRemaining: Int = -1,
        val messagesPerDay: Int = -1,
        val userId: String? = null,
        val cloudBackupAllowed: Boolean = false,
        val nextExpiryMs: Long = 0L,
    ) {
        /** Premium is worth offering unless they already have it renewing. */
        val shouldOffer: Boolean
            get() = status in setOf(Status.FREE, Status.EXPIRED, Status.PAUSED)

        /** Short label for the header chip and settings row. */
        @get:StringRes
        val shortLabelRes: Int
            get() = when (status) {
                Status.FREE -> R.string.premium_chip_try_pro
                Status.TRIALING -> R.string.premium_chip_trial
                Status.ACTIVE -> R.string.premium_chip_pro
                Status.CANCELLED -> R.string.premium_chip_pro
                Status.GRACE -> R.string.premium_chip_pro
                Status.PAUSED -> R.string.premium_chip_paused
                Status.EXPIRED -> R.string.premium_chip_renew
            }
    }

    /**
     * Bumped by [invalidate] to force a recombine. A counter rather than Unit:
     * MutableStateFlow only emits when the value actually changes, so Unit would
     * never re-trigger anything.
     */
    private val revision = MutableStateFlow(0)

    /**
     * Live snapshot. Backed by [stateIn] so every collector shares one upstream
     * rather than each screen re-deriving it.
     */
    lateinit var snapshot: StateFlow<Snapshot>
        private set

    private var started = false

    /**
     * Whether [snapshot] is safe to read. Background workers can run before
     * Application.onCreate has finished wiring this up, and touching a lateinit
     * property early throws.
     */
    val isReady: Boolean get() = started && this::snapshot.isInitialized

    /** Call once from Application.onCreate. */
    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        val auth = FirebaseAuth.getInstance()
        val uid = MutableStateFlow(auth.currentUser?.uid)
        auth.addAuthStateListener {
            if (it.currentUser?.uid != uid.value) {
                AiQuotaManager.clear()
                uid.value = it.currentUser?.uid
            }
        }
        snapshot = combine(uid, AiQuotaManager.quota, RevenueCatManager.access, revision) { id, quota, sdk, _ ->
            resolveSnapshot(id, quota, sdk, System.currentTimeMillis())
        }.stateIn(scope, SharingStarted.Eagerly, Snapshot())

        // Reconcile at login, after purchase/restore, and when a grant expires.
        // Only poll briefly while waiting for a just-purchased Play webhook.
        scope.launch {
            combine(uid, RevenueCatManager.access, revision) { id, sdk, rev -> Triple(id, sdk, rev) }
                .collectLatest { (id, sdk, _) ->
                    if (id == null) return@collectLatest
                    for (waitMs in listOf(0L, 2_000L, 5_000L, 15_000L)) {
                        delay(waitMs)
                        if (auth.currentUser?.uid != id) return@collectLatest
                        val quota = CloudAiService.getQuota()
                        if (quota != null) AiQuotaManager.applyQuota(quota)
                        if (quota?.isPro == true || !sdk.isPro || sdk.userId != id) break
                    }
                }
        }
        scope.launch {
            snapshot.map { it.nextExpiryMs }.distinctUntilChanged().collectLatest { expiry ->
                if (expiry > 0L) {
                    delay((expiry - System.currentTimeMillis()).coerceAtLeast(1L))
                    invalidate()
                }
            }
        }
    }

    internal fun resolveSnapshot(
        id: String?,
        quota: AiQuota,
        sdk: RevenueCatManager.Access,
        now: Long,
    ): Snapshot {
        val server = quota.takeIf { id != null && it.userId == id } ?: AiQuota()
        val serverPro = server.isPro && (server.expiresAtMs == 0L || server.expiresAtMs > now)
        val sdkPro = id != null && sdk.userId == id && sdk.isPro && (sdk.expiresAtMs == 0L || sdk.expiresAtMs > now)
        val state = if (server.isPro && !serverPro) "expired" else server.entitlementState
        return Snapshot(
            status = resolveStatus(state, serverPro, sdkPro),
            isPro = serverPro || sdkPro,
            messagesRemaining = server.messagesRemaining,
            messagesPerDay = server.messagesPerDay,
            userId = id,
            cloudBackupAllowed = serverPro,
            nextExpiryMs = listOfNotNull(
                server.expiresAtMs.takeIf { serverPro && it > now },
                sdk.expiresAtMs.takeIf { sdkPro && it > now },
            ).minOrNull() ?: 0L,
        )
    }

    /**
     * Maps the server's entitlement state onto a display status.
     *
     * `sdkPro && !serverPro` is the just-purchased window: the SDK knows, the
     * webhook has not landed yet. Treating that as ACTIVE avoids showing a
     * paywall to someone mid-purchase.
     */
    internal fun resolveStatus(serverState: String, serverPro: Boolean, sdkPro: Boolean): Status =
        when (serverState) {
            "trialing" -> Status.TRIALING
            "active" -> Status.ACTIVE
            "cancelled" -> Status.CANCELLED
            "grace" -> Status.GRACE
            "paused" -> Status.PAUSED
            "expired" -> if (sdkPro) Status.ACTIVE else Status.EXPIRED
            else -> when {
                serverPro || sdkPro -> Status.ACTIVE
                else -> Status.FREE
            }
        }

    /** Nudges collectors to recompute, e.g. right after a purchase completes. */
    fun invalidate() {
        revision.value += 1
    }
}
