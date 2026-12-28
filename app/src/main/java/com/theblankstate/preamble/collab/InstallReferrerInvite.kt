package com.theblankstate.preamble.collab

import android.content.Context
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.theblankstate.preamble.referral.PendingReferrerStore

/**
 * Recovers a friend invite from the Play Store install referrer.
 *
 * The browser invite page (`https://preamble.theblankstate.com/invite/{ID}`)
 * sends a phone without Preamble installed to Play with
 * `&referrer=invite%3D{ID}`. Play hands that string back to the app on its
 * first launch, which is the only way the code survives an install that did
 * not come from a deep link.
 *
 * [parse] is deliberately free of Android dependencies so the extraction can be
 * exercised by JVM unit tests, following the same split as [InviteLink] and
 * [PreambleId]. The capture side feeds the two seams the deep link already
 * uses: [PendingReferrerStore] for pre-signup referral attribution, and a
 * pending `invite/{ID}` target the activity turns into `initialInviteId`.
 */
object InstallReferrerInvite {

    private const val PREFS = "preamble_prefs"

    /** Set once the referrer has been read, so Play is asked only on first launch. */
    private const val KEY_CHECKED = "install_referrer_checked"

    /** Holds the invite id until the activity picks it up. */
    private const val KEY_PENDING_INVITE = "install_referrer_invite_id"

    /** `invite=<code>` anywhere in the referrer string, whatever else Play appends. */
    private val INVITE_PARAM = Regex("(?:^|[&?])invite=([^&#]*)", RegexOption.IGNORE_CASE)

    /** A normalized Preamble_ID is one or more uppercase-alphanumeric characters. */
    private val WELL_FORMED_ID = Regex("[A-Z0-9]+")

    /**
     * Extracts the normalized Preamble_ID from an install referrer string, or
     * `null` when [raw] carries no `invite` parameter or carries one that is
     * not a well-formed id.
     */
    fun parse(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = INVITE_PARAM.find(raw)?.groupValues?.get(1) ?: return null
        val normalized = PreambleId.normalize(value)
        return if (normalized.isNotEmpty() && WELL_FORMED_ID.matches(normalized)) normalized else null
    }

    /**
     * Asks Play for the install referrer once per install and records any
     * invite it carries. Does nothing on a non-Play install, where the referrer
     * service is absent.
     */
    fun captureOnce(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_CHECKED, false)) return

        val client = InstallReferrerClient.newBuilder(appContext).build()
        client.startConnection(object : InstallReferrerStateListener {
            override fun onInstallReferrerSetupFinished(responseCode: Int) {
                runCatching {
                    when (responseCode) {
                        InstallReferrerClient.InstallReferrerResponse.OK -> {
                            prefs.edit().putBoolean(KEY_CHECKED, true).apply()
                            parse(client.installReferrer.installReferrer)?.let { inviteId ->
                                PendingReferrerStore.save(appContext, inviteId)
                                prefs.edit().putString(KEY_PENDING_INVITE, inviteId).apply()
                            }
                        }
                        // No Play Store on the device: there will never be a referrer.
                        InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED ->
                            prefs.edit().putBoolean(KEY_CHECKED, true).apply()
                        // Transient; leave the flag unset so the next launch retries.
                        else -> Unit
                    }
                }
                runCatching { client.endConnection() }
            }

            override fun onInstallReferrerServiceDisconnected() = Unit
        })
    }

    /**
     * Reads and clears the invite id captured from the referrer. Single-use, so
     * one install can only ever prefill one friend request.
     */
    fun consumePendingInvite(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val value = prefs.getString(KEY_PENDING_INVITE, null)
        if (value != null) {
            prefs.edit().remove(KEY_PENDING_INVITE).apply()
        }
        return value
    }
}
