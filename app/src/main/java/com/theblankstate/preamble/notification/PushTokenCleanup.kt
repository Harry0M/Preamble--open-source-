package com.theblankstate.preamble.notification

import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stops pushes for an account that signs out on this device: the stored
 * token goes from users/{uid}, and the device's FCM token is deleted, so the
 * next account on this phone gets a fresh one. Both steps are best-effort and
 * bounded, so sign-out never waits long on the network.
 */
object PushTokenCleanup {
    private const val TAG = "PushTokenCleanup"
    private const val TIMEOUT_MS = 3_000L

    /** Call while still signed in as [uid]; the profile update needs its auth. */
    suspend fun clearForSignOut(uid: String) {
        runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                FirebaseFirestore.getInstance("preamble")
                    .collection("users").document(uid)
                    .update(
                        mapOf(
                            "fcmToken" to FieldValue.delete(),
                            "fcmTokenUpdatedAt" to FieldValue.delete()
                        )
                    )
                    .await()
            }
        }.onFailure { Log.w(TAG, "Could not remove the stored push token", it) }

        runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                FirebaseMessaging.getInstance().deleteToken().await()
            }
        }.onFailure { Log.w(TAG, "Could not delete the FCM token", it) }
    }
}
