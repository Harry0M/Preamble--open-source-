package com.theblankstate.preamble.billing

import com.theblankstate.preamble.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StudentErrorReasonTest {

    @Test
    fun everyServerReasonHasItsOwnMessage() {
        val expected = mapOf(
            "auth_required" to R.string.student_error_auth_required,
            "invalid_email" to R.string.student_error_invalid_email,
            "not_configured" to R.string.student_error_not_configured,
            "age_ineligible" to R.string.student_error_age_ineligible,
            "registry_unavailable" to R.string.student_error_registry_unavailable,
            "domain_not_recognized" to R.string.student_error_domain_not_recognized,
            "email_claimed" to R.string.student_error_email_claimed,
            "email_quota" to R.string.student_error_email_quota,
            "email_unavailable" to R.string.student_error_email_unavailable,
            "email_rejected" to R.string.student_error_email_rejected,
            "cooldown" to R.string.student_error_cooldown,
            "daily_limit" to R.string.student_error_daily_limit,
            "internal" to R.string.student_error_internal,
            "invalid_code_format" to R.string.student_error_invalid_code_format,
            "no_challenge" to R.string.student_error_no_challenge,
            "expired" to R.string.student_error_expired,
            "too_many_attempts" to R.string.student_error_too_many_attempts,
            "invalid_code" to R.string.student_error_invalid_code,
        )
        for ((reason, res) in expected) {
            assertEquals(reason, res, studentErrorRes(reason))
        }
        assertEquals(expected.size, expected.values.toSet().size)
    }

    @Test
    fun unknownOrMissingReasonFallsBackToTheServerText() {
        assertNull(studentErrorRes(null))
        assertNull(studentErrorRes(""))
        assertNull(studentErrorRes("something_new"))
    }
}
