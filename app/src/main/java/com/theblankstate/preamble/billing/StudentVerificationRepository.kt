package com.theblankstate.preamble.billing

import android.content.Context
import androidx.annotation.StringRes
import com.google.firebase.auth.FirebaseAuth
import com.theblankstate.preamble.R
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
 * The message for a `reason` code returned by the student verification Cloud
 * Functions (functions/src/student-verification.ts), or null for a code this
 * build does not know, in which case the caller shows the server's own `error`
 * text. `cooldown` takes the wait in seconds and `domain_not_recognized` the
 * email domain as their only format argument.
 */
@StringRes
internal fun studentErrorRes(reason: String?): Int? = when (reason) {
    "auth_required" -> R.string.student_error_auth_required
    "invalid_email" -> R.string.student_error_invalid_email
    "not_configured" -> R.string.student_error_not_configured
    "age_ineligible" -> R.string.student_error_age_ineligible
    "registry_unavailable" -> R.string.student_error_registry_unavailable
    "domain_not_recognized" -> R.string.student_error_domain_not_recognized
    "email_claimed" -> R.string.student_error_email_claimed
    "email_quota" -> R.string.student_error_email_quota
    "email_unavailable" -> R.string.student_error_email_unavailable
    "email_rejected" -> R.string.student_error_email_rejected
    "cooldown" -> R.string.student_error_cooldown
    "daily_limit" -> R.string.student_error_daily_limit
    "internal" -> R.string.student_error_internal
    "invalid_code_format" -> R.string.student_error_invalid_code_format
    "no_challenge" -> R.string.student_error_no_challenge
    "expired" -> R.string.student_error_expired
    "too_many_attempts" -> R.string.student_error_too_many_attempts
    "invalid_code" -> R.string.student_error_invalid_code
    else -> null
}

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

    private const val JSON_MEDIA_TYPE = "application/json; charset=utf-8"
    private val jsonMediaType = JSON_MEDIA_TYPE.toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private const val AUTH_HEADER = "Authorization"
    private const val BEARER_PREFIX = "Bearer "
    private fun bearer(token: String) = BEARER_PREFIX + token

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

    /**
     * The user-facing message for a failed call: the localized text for the
     * server's `reason`, else the server's `error`, else [fallback].
     */
    private fun failureMessage(
        context: Context,
        json: JSONObject?,
        @StringRes fallback: Int,
        domain: String = "",
    ): String {
        val reason = json?.optString("reason")?.takeIf { it.isNotBlank() }
        val res = studentErrorRes(reason)
        return when {
            res == null -> json?.optString("error")?.takeIf { it.isNotBlank() } ?: context.getString(fallback)
            reason == "cooldown" -> context.getString(res, json?.optInt("retryAfterSeconds", 60) ?: 60)
            reason == "domain_not_recognized" -> context.getString(res, domain)
            else -> context.getString(res)
        }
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
                ?: error(context.getString(R.string.student_error_session))

            val req = Request.Builder()
                .url(BASE_URL + "/studentStatus")
                .addHeader(AUTH_HEADER, bearer(token))
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(failureMessage(context, json, R.string.student_error_load_status))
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
        context: Context,
        collegeEmail: String,
        age: Int?,
        countryCode: String,
    ): Result<StudentOtpChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val user = FirebaseAuth.getInstance().currentUser
                ?: error(context.getString(R.string.student_error_sign_in_first))
            val token = user.getIdToken(false).await().token
                ?: error(context.getString(R.string.student_error_session))

            val payload = JSONObject().apply {
                put("collegeEmail", collegeEmail.trim())
                if (age != null) put("age", age)
                put("countryCode", countryCode)
            }

            val req = Request.Builder()
                .url(BASE_URL + "/studentVerificationStart")
                .addHeader(AUTH_HEADER, bearer(token))
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(
                        failureMessage(
                            context,
                            json,
                            R.string.student_error_start_failed,
                            domain = collegeEmail.trim().substringAfter("@"),
                        )
                    )
                }
                StudentOtpChallenge(
                    institutionName = json?.optString("institutionName")?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.student_verified_college_fallback),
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
                ?: error(context.getString(R.string.student_error_sign_in_first))
            val token = user.getIdToken(false).await().token
                ?: error(context.getString(R.string.student_error_session))

            val payload = JSONObject().apply {
                put("otp", otp.trim())
            }

            val req = Request.Builder()
                .url(BASE_URL + "/studentVerificationConfirm")
                .addHeader(AUTH_HEADER, bearer(token))
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!res.isSuccessful) {
                    error(failureMessage(context, json, R.string.student_error_invalid_code))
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
