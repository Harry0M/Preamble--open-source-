package com.theblankstate.preamble.debug

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import com.theblankstate.preamble.BuildConfig
import org.json.JSONObject

/**
 * Points Firebase at the local emulators in the `e2e` build type only.
 *
 * [enabled] comes from BuildConfig and is false in debug and release, so every
 * method here is a no-op in the builds users get.
 */
object EmulatorBridge {
    val enabled = BuildConfig.USE_FIREBASE_EMULATORS

    private val host: String get() = BuildConfig.FIREBASE_EMULATOR_HOST

    /** Call once per process, before anything else touches Firebase. */
    fun connect() {
        if (!enabled) return
        FirebaseAuth.getInstance().useEmulator(host, 9099)
        FirebaseFirestore.getInstance("preamble").apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
            useEmulator(host, 8080)
        }
        FirebaseFunctions.getInstance().useEmulator(host, 5001)
        FirebaseStorage.getInstance().useEmulator(host, 9199)
    }

    /**
     * An unsigned Google ID token the Auth emulator accepts in place of a
     * Credential Manager sign-in, for the e2e test account. Null outside e2e.
     */
    fun fakeGoogleIdToken(): String? {
        if (!enabled) return null
        val email = BuildConfig.E2E_TEST_EMAIL
        return JSONObject()
            .put("sub", "e2e-$email")
            .put("email", email)
            .put("email_verified", true)
            .put("name", "Alice E2E")
            .toString()
    }

    /** Base URL of the HTTP functions in the emulator. Null outside e2e. */
    fun functionsBaseUrl(): String? {
        if (!enabled) return null
        return "http://$host:5001/${FirebaseApp.getInstance().options.projectId}/us-central1"
    }
}
