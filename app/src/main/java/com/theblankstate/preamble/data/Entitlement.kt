package com.theblankstate.preamble.data

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Server-driven entitlement. Source of truth = Firestore users/{uid}.entitlement.*
 * Client caches locally for offline use only. Admin panel mutates Firestore
 * directly; client reads on every app start and overwrites local cache.
 */
enum class EntitlementTier {
    FREE_TIER,          // default — locked premium features, upsell shown
    UNPREMIUM,          // previously premium but lapsed — locked + card shown
    PROMOTIONAL,        // launch cohort; everything unlocked, no card
    PREMIUM,            // paid premium — card shown
    PREMIUM_STUDENT,    // paid premium + student discount — special card
    PREMIUM_YOUNGSTER,  // paid premium + under-25 — special card
}

data class Entitlement(
    val tier: EntitlementTier = EntitlementTier.FREE_TIER,
    val expiresAtMs: Long = 0L,                   // 0 = never expires (lifetime)
    val studentValidityExpiresAtMs: Long = 0L,    // when student status re-verification needed
    val youngsterValidityExpiresAtMs: Long = 0L,  // when youngster status expires (user ages out)
    val activatedAtMs: Long = 0L,
    val lastSyncedAtMs: Long = 0L,
)

object EntitlementStore {
    private const val TAG = "EntitlementStore"
    private const val PREFS = "preamble_entitlement"
    private const val K_TIER = "tier"
    private const val K_EXPIRES = "expires_at"
    private const val K_STUDENT_EXPIRES = "student_expires_at"
    private const val K_YOUNGSTER_EXPIRES = "youngster_expires_at"
    private const val K_ACTIVATED = "activated_at"
    private const val K_LAST_SYNCED = "last_synced_at"

    fun load(ctx: Context): Entitlement {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val tier = runCatching {
            EntitlementTier.valueOf(sp.getString(K_TIER, null) ?: EntitlementTier.FREE_TIER.name)
        }.getOrElse { EntitlementTier.FREE_TIER }
        return Entitlement(
            tier = tier,
            expiresAtMs = sp.getLong(K_EXPIRES, 0L),
            studentValidityExpiresAtMs = sp.getLong(K_STUDENT_EXPIRES, 0L),
            youngsterValidityExpiresAtMs = sp.getLong(K_YOUNGSTER_EXPIRES, 0L),
            activatedAtMs = sp.getLong(K_ACTIVATED, 0L),
            lastSyncedAtMs = sp.getLong(K_LAST_SYNCED, 0L),
        )
    }

    fun save(ctx: Context, e: Entitlement) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_TIER, e.tier.name)
            .putLong(K_EXPIRES, e.expiresAtMs)
            .putLong(K_STUDENT_EXPIRES, e.studentValidityExpiresAtMs)
            .putLong(K_YOUNGSTER_EXPIRES, e.youngsterValidityExpiresAtMs)
            .putLong(K_ACTIVATED, e.activatedAtMs)
            .putLong(K_LAST_SYNCED, e.lastSyncedAtMs)
            .apply()
    }

    /** Effective tier, applying expiries. If premium expired, downgrades to UNPREMIUM. */
    fun effectiveTier(e: Entitlement): EntitlementTier {
        val now = System.currentTimeMillis()
        val premium = e.tier in setOf(
            EntitlementTier.PREMIUM,
            EntitlementTier.PREMIUM_STUDENT,
            EntitlementTier.PREMIUM_YOUNGSTER,
        )
        if (premium && e.expiresAtMs != 0L && e.expiresAtMs <= now) {
            return EntitlementTier.UNPREMIUM
        }
        // Youngster validity expiry → downgrade to plain PREMIUM (paid) but lose youngster discount
        if (e.tier == EntitlementTier.PREMIUM_YOUNGSTER
            && e.youngsterValidityExpiresAtMs != 0L
            && e.youngsterValidityExpiresAtMs <= now) {
            return EntitlementTier.PREMIUM
        }
        // Student validity expiry → same
        if (e.tier == EntitlementTier.PREMIUM_STUDENT
            && e.studentValidityExpiresAtMs != 0L
            && e.studentValidityExpiresAtMs <= now) {
            return EntitlementTier.PREMIUM
        }
        return e.tier
    }

    fun effectiveTier(ctx: Context): EntitlementTier = effectiveTier(load(ctx))

    /**
     * Maps the server's `entitlement_tier` string onto the local enum.
     *
     * The server has historically written "PRO" and "FREE", which are not enum
     * members. A bare `valueOf` threw and fell back to FREE_TIER, so a paying
     * user lost Premium on the next entitlement sync. Unknown values still fall
     * back to FREE_TIER, but the known server aliases are translated first.
     */
    internal fun parseServerTier(raw: String?): EntitlementTier {
        val value = raw?.trim()?.uppercase().orEmpty()
        if (value.isEmpty()) return EntitlementTier.FREE_TIER
        return when (value) {
            "PRO", "PREMIUM" -> EntitlementTier.PREMIUM
            "FREE", "FREE_TIER" -> EntitlementTier.FREE_TIER
            else -> runCatching { EntitlementTier.valueOf(value) }
                .getOrElse { EntitlementTier.FREE_TIER }
        }
    }

    fun unlocks(tier: EntitlementTier): Boolean = when (tier) {
        EntitlementTier.FREE_TIER,
        EntitlementTier.UNPREMIUM -> false
        EntitlementTier.PROMOTIONAL,
        EntitlementTier.PREMIUM,
        EntitlementTier.PREMIUM_STUDENT,
        EntitlementTier.PREMIUM_YOUNGSTER -> true
    }

    /** Fetch entitlement from Firestore users/{uid}. Call after sign-in + on app start. */
    suspend fun syncFromFirestore(ctx: Context): Entitlement? {
        // TTL guard: skip if synced within last 24 hours
        val cached = load(ctx)
        val hoursSinceSync = (System.currentTimeMillis() - cached.lastSyncedAtMs) / 3_600_000L
        if (cached.lastSyncedAtMs > 0L && hoursSinceSync < 24L) {
            Log.i("COST_OPT", "[CACHE_HIT] entitlement TTL: skipping Firestore read (${hoursSinceSync}h old, TTL=24h) — cached tier=${cached.tier} — 0 docs read")
            return cached
        }
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return null
        return try {
            // Must be the named "preamble" database — the webhook and every
            // Cloud Function write there. Reading the unnamed default instance
            // finds no document at all, which silently reported paying users
            // as FREE_TIER.
            val snap = FirebaseFirestore.getInstance("preamble")
                .collection("users").document(uid).get().await()
            val tier = parseServerTier(snap.getString("entitlement_tier"))
            val fetched = Entitlement(
                tier = tier,
                expiresAtMs = snap.getLong("entitlement_expires_at")
                    ?: snap.getLong("expires_at")
                    ?: 0L,
                studentValidityExpiresAtMs = snap.getLong("entitlement_student_expires_at") ?: 0L,
                youngsterValidityExpiresAtMs = snap.getLong("entitlement_youngster_expires_at") ?: 0L,
                activatedAtMs = snap.getLong("entitlement_activated_at") ?: 0L,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            save(ctx, fetched)
            fetched
        } catch (e: Exception) {
            Log.w(TAG, "syncFromFirestore failed", e)
            null
        }
    }
}
