package com.theblankstate.preamble.account

import android.util.Log
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * In-app account deletion. The deleteAccount callable (functions/src/account-deletion.ts)
 * removes the account server-side: Firestore, Storage, the RevenueCat customer and
 * the Firebase Auth user, and keeps the documented deletion record.
 */
object AccountDeletionRepository {
    private const val TAG = "AccountDeletion"

    /** Succeeds with the server's RevenueCat outcome ("deleted", "not_found", ...). */
    suspend fun deleteAccount(): Result<String> = runCatching {
        try {
            val result = FirebaseFunctions.getInstance()
                .getHttpsCallable("deleteAccount")
                .withTimeout(300, TimeUnit.SECONDS)
                .call(mapOf("confirm" to true))
                .await()
            (result.data as? Map<*, *>)?.get("revenuecat") as? String ?: ""
        } catch (exception: FirebaseFunctionsException) {
            // Carry the callable's reason (unauthenticated, internal, ...) up to the sheet.
            throw IllegalStateException(
                exception.message ?: "The account could not be deleted",
                exception
            )
        }
    }.onFailure { Log.e(TAG, "Account deletion failed", it) }
}
