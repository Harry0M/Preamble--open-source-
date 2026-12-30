package com.theblankstate.preamble.account

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Erases everything Preamble stored on this device after the account is deleted. */
object LocalDataWiper {
    private const val TAG = "LocalDataWiper"

    /**
     * Deletes the FCM token (best-effort, 3 s at most), then clears the app's
     * data the way Settings > Apps > Clear storage does: Room, preferences,
     * WorkManager jobs, files and caches. The system then kills the process,
     * so this does not return when it succeeds.
     */
    suspend fun wipeAndExit(context: Context) {
        runCatching {
            withTimeoutOrNull(3_000L) {
                FirebaseMessaging.getInstance().deleteToken().await()
            }
        }.onFailure { Log.w(TAG, "Could not delete the FCM token", it) }

        val cleared = context.getSystemService(ActivityManager::class.java)?.clearApplicationUserData() == true
        if (!cleared) Log.e(TAG, "The system refused to clear the app's data")
    }
}
