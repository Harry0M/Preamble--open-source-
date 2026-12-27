package com.theblankstate.preamble.billing

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class StudentStatus(
    val uid: String? = null,
    val verified: Boolean = false,
    val institutionName: String = "",
    val studentEmail: String = "",
    val expiresAtMs: Long = 0L,
) {
    fun isCurrentlyValid(nowMs: Long = System.currentTimeMillis()): Boolean =
        verified && (expiresAtMs == 0L || expiresAtMs > nowMs)
}

data class StudentOtpChallenge(
    val institutionName: String,
    val maskedEmail: String,
    val expiresInSeconds: Int,
)

/**
 * Calls the student verification Cloud Functions (JetBrains SWOT lookup + Resend OTP) and caches
 * the server-verified status scoped by Firebase UID.
 */
object StudentVerificationRepository {
    private const val BASE_URL = "https://us-central1-preambl-fbea6.cloudfunctions.net"
    private const val PREFS = "preamble_student_status"
    private const val K_UID = "uid"
    private const val K_VERIFIED = "verified"
    private const val K_INSTITUTION = "institution"
    private const val K_EMAIL = "email"
    private const val K_EXPIRES = "expires_at"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _status = MutableStateFlow(StudentStatus())
    val status: StateFlow<StudentStatus> = _status.asStateFlow()

    fun loadCached(context: Context): StudentStatus {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedUid = sp.getString(K_UID, null)
        val loaded = if (currentUid != null && currentUid == savedUid) {
            StudentStatus(
                uid = currentUid,
                verified = sp.getBoolean(K_VERIFIED, false),
                institutionName = sp.getString(K_INSTITUTION, "").orEmpty(),
                studentEmail = sp.getString(K_EMAIL, "").orEmpty(),
                expiresAtMs = sp.getLong(K_EXPIRES, 0L),
            )
        } else {
            StudentStatus(uid = currentUid)
        }
        _status.value = loaded
        return loaded
    }

    private fun saveCached(context: Context, value: StudentStatus) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_UID, value.uid)
            .putBoolean(K_VERIFIED, value.verified)
            .putString(K_INSTITUTION, value.institutionName)
            .putString(K_EMAIL, value.studentEmail)
            .putLong(K_EXPIRES, value.expiresAtMs)
            .apply()
        _status.value = value
    }

    suspend fun syncStatus(context: Context): Result<StudentStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val user = FirebaseAuth.getInstance().currentUser
                ?: return@runCatching StudentStatus().also { _status.value = it }
            val token = user.getIdToken(false).await().token
                ?: error("Could not verify your sign-in session.")

            val req = Request.Builder()
                .url("$BASE_URL/studentStatus")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Could not load student status.")
                }
                val synced = StudentStatus(
                    uid = user.uid,
                    verified = json?.optBoolean("verified", false) == true,
                    institutionName = json?.optString("institutionName", "").orEmpty(),
                    studentEmail = json?.optString("studentEmail", "").orEmpty(),
                    expiresAtMs = json?.optLong("studentValidityExpiresAtMs", 0L) ?: 0L,
                )
                saveCached(context, synced)
                synced
            }
        }
    }

    suspend fun startVerification(
        collegeEmail: String,
        age: Int?,
        countryCode: String,
    ): Result<StudentOtpChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val user = FirebaseAuth.getInstance().currentUser
                ?: error("Sign in with Google first to verify your student status.")
            val token = user.getIdToken(false).await().token
                ?: error("Could not verify your sign-in session.")

            val payload = JSONObject().apply {
                put("collegeEmail", collegeEmail.trim())
                if (age != null) put("age", age)
                put("countryCode", countryCode)
            }

            val req = Request.Builder()
                .url("$BASE_URL/studentVerificationStart")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Could not verify college email.")
                }
                StudentOtpChallenge(
                    institutionName = json?.optString("institutionName", "Verified College").orEmpty(),
                    maskedEmail = json?.optString("maskedEmail", collegeEmail.trim()).orEmpty(),
                    expiresInSeconds = json?.optInt("expiresInSeconds", 600) ?: 600,
                )
            }
        }
    }

    suspend fun confirmOtp(
        context: Context,
        otp: String,
    ): Result<StudentStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val user = FirebaseAuth.getInstance().currentUser
                ?: error("Sign in with Google first.")
            val token = user.getIdToken(false).await().token
                ?: error("Could not verify your sign-in session.")

            val payload = JSONObject().apply {
                put("otp", otp.trim())
            }

            val req = Request.Builder()
                .url("$BASE_URL/studentVerificationConfirm")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Invalid verification code.")
                }
                val verifiedStatus = StudentStatus(
                    uid = user.uid,
                    verified = json?.optBoolean("verified", false) == true,
                    institutionName = json?.optString("institutionName", "").orEmpty(),
                    studentEmail = json?.optString("studentEmail", "").orEmpty(),
                    expiresAtMs = json?.optLong("studentValidityExpiresAtMs", 0L) ?: 0L,
                )
                saveCached(context, verifiedStatus)
                verifiedStatus
            }
        }
    }
}
