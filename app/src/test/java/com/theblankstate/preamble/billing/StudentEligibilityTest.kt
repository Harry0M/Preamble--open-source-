package com.theblankstate.preamble.billing

import com.theblankstate.preamble.data.UserRole
import org.junit.Assert.assertEquals
import org.junit.Test

class StudentEligibilityTest {

    @Test
    fun selfDeclaredStudentQualifiesEvenWithoutAnAge() {
        assertEquals(
            StudentEligibility.Eligibility.Eligible,
            StudentEligibility.decide(UserRole.STUDENT, null),
        )
    }

    @Test
    fun twentyFourQualifies() {
        assertEquals(
            StudentEligibility.Eligibility.Eligible,
            StudentEligibility.decide(UserRole.OTHER, 24),
        )
    }

    @Test
    fun twentyFiveIsTooOld() {
        assertEquals(
            StudentEligibility.Eligibility.NotEligible,
            StudentEligibility.decide(UserRole.OTHER, 25),
        )
    }

    @Test
    fun unansweredAgeOnANonStudentIsUnknownRatherThanNo() {
        assertEquals(
            StudentEligibility.Eligibility.Unknown,
            StudentEligibility.decide(UserRole.WORKING, null),
        )
    }

    @Test
    fun thirteenIsBelowTheStudentFloor() {
        // The app's age slider floors at 13, but student verification is 16+
        // (the highest digital-consent age among the selling markets), so a
        // 13-year-old is a usable account that is not offered the student plan.
        assertEquals(
            StudentEligibility.Eligibility.NotEligible,
            StudentEligibility.decide(null, 13),
        )
    }

    @Test
    fun fifteenIsBelowTheStudentFloor() {
        assertEquals(
            StudentEligibility.Eligibility.NotEligible,
            StudentEligibility.decide(UserRole.STUDENT, 15),
        )
    }

    @Test
    fun sixteenQualifies() {
        assertEquals(
            StudentEligibility.Eligibility.Eligible,
            StudentEligibility.decide(null, 16),
        )
    }
}
