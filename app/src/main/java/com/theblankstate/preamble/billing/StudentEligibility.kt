package com.theblankstate.preamble.billing

import com.theblankstate.preamble.data.UserRole

/**
 * The single rule that decides whether a profile may be offered the student plan.
 *
 * Android-free on purpose so it can be JVM-tested, and the only place the rule
 * lives: [com.theblankstate.preamble.data.UserProfile.discountEligible] delegates
 * here rather than repeating it.
 *
 * The three-way answer matters. [Eligibility.Unknown] means the user never
 * answered the age question and is not self-declared a student, so a caller can
 * ask for an age instead of dead-ending on a silent "no".
 */
object StudentEligibility {

    /**
     * Youngest age the student offer is available to.
     *
     * Mirrors STUDENT_MIN_AGE in functions/src/student-policy.ts so the app
     * never offers what the server will refuse. 16 is the highest
     * digital-consent age among the fifteen selling markets (Ireland and
     * Germany); the app itself stays usable from 13.
     */
    const val MIN_AGE = 16

    /** First age that is too old for the student offer. */
    const val MAX_AGE_EXCLUSIVE = 25

    enum class Eligibility {
        /** Offer the student plan. */
        Eligible,

        /** Do not offer it — the profile answers the question and does not qualify. */
        NotEligible,

        /** Nothing to decide on yet: age unanswered and the role is not STUDENT. */
        Unknown,
    }

    fun decide(role: UserRole?, age: Int?): Eligibility = when {
        // The floor outranks a self-declared role: the server refuses an
        // under-16 either way, so offering it would only dead-end.
        age != null && age < MIN_AGE -> Eligibility.NotEligible
        role == UserRole.STUDENT -> Eligibility.Eligible
        age == null -> Eligibility.Unknown
        age < MAX_AGE_EXCLUSIVE -> Eligibility.Eligible
        else -> Eligibility.NotEligible
    }
}
