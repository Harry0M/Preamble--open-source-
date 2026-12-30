package com.theblankstate.preamble.telemetry

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.theblankstate.preamble.BuildConfig

/**
 * Records which app version each signed-in account runs, free or Premium.
 * The Premium-only sync stamp (FirebaseTaskSyncManager.ensureUserProfile) left
 * free users without one, so nobody could tell which builds were still in use.
 * All four fields are owner-writable profile fields in the Firestore rules.
 */
object AppVersionStamp {
    private const val TAG = "AppVersionStamp"

    fun stamp() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        runCatching {
            FirebaseFirestore.getInstance("preamble")
                .collection("users").document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "lastSeenAt" to System.currentTimeMillis(),
                        "appVersionCode" to BuildConfig.VERSION_CODE,
                        "appVersionName" to BuildConfig.VERSION_NAME
                    ),
                    SetOptions.merge()
                )
                .addOnFailureListener { Log.w(TAG, "App version stamp failed", it) }
        }.onFailure { Log.w(TAG, "App version stamp failed", it) }
    }
}
