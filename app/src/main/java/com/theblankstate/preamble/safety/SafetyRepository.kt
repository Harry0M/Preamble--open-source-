package com.theblankstate.preamble.safety

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.theblankstate.preamble.BuildConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** Someone the signed-in user blocked (users/{uid}/blocked/{otherUid}). */
data class BlockedPerson(
    val uid: String,
    val name: String,
    val preambleId: String,
    val blockedAt: Long
)

/**
 * Blocking and reporting (Play user-generated content and AI-generated content
 * policies). Every write goes through a callable in functions/src/safety.ts:
 * the server records the block, removes the friendship and pending requests,
 * snapshots the reported content and applies the daily report limits. Clients
 * can only read their own block list.
 *
 * Firestore maps are parsed by hand here (no toObject), so R8 needs no keep rule.
 */
object SafetyRepository {
    private const val TAG = "SafetyRepository"

    suspend fun setBlocked(targetUid: String, blocked: Boolean): Result<Unit> =
        call("setUserBlocked", mapOf("targetUid" to targetUid, "blocked" to blocked))

    suspend fun reportUser(
        reportedUid: String,
        contextType: String,
        contextId: String?,
        reason: String,
        details: String,
        alsoBlock: Boolean
    ): Result<Unit> = call(
        "submitAbuseReport",
        buildMap {
            put("reportedUid", reportedUid)
            put("contextType", contextType)
            if (!contextId.isNullOrBlank()) put("contextId", contextId)
            put("reason", reason)
            if (details.isNotBlank()) put("details", details.trim())
            put("alsoBlock", alsoBlock)
        }
    )

    suspend fun reportAiResponse(
        conversationId: String,
        messageId: String,
        responseText: String,
        promptText: String?,
        model: String?,
        reason: String,
        details: String
    ): Result<Unit> = call(
        "reportAiResponse",
        buildMap {
            put("conversationId", conversationId)
            put("messageId", messageId)
            put("responseText", responseText)
            if (!promptText.isNullOrBlank()) put("promptText", promptText)
            if (!model.isNullOrBlank()) put("model", model)
            put("reason", reason)
            if (details.isNotBlank()) put("details", details.trim())
            put("appVersionCode", BuildConfig.VERSION_CODE)
        }
    )

    /** The signed-in user's block list, newest first; empty when signed out. */
    fun blockedPeople(): Flow<List<BlockedPerson>> = callbackFlow {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val registration = FirebaseFirestore.getInstance("preamble")
            .collection("users").document(uid)
            .collection("blocked")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Block list listener failed", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val people = snapshot?.documents.orEmpty().map { doc ->
                    BlockedPerson(
                        uid = doc.getString("uid") ?: doc.id,
                        name = doc.getString("name").orEmpty(),
                        preambleId = doc.getString("preambleId").orEmpty(),
                        blockedAt = doc.getLong("blockedAt") ?: 0L
                    )
                }.sortedByDescending { it.blockedAt }
                trySend(people)
            }
        awaitClose { registration.remove() }
    }

    private suspend fun call(name: String, data: Map<String, Any>): Result<Unit> = runCatching<Unit> {
        try {
            FirebaseFunctions.getInstance().getHttpsCallable(name).call(data).await()
        } catch (exception: FirebaseFunctionsException) {
            // Carry the callable's reason (resource-exhausted, permission-denied, ...).
            throw IllegalStateException(exception.message ?: "$name failed", exception)
        }
    }.onFailure { Log.e(TAG, "$name failed", it) }
}
