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
    fun thirteenQualifiesUntilTheSixteenPlusFloorLands() {
        // The app's age slider floors at 13. The 16+ student-verification floor
        // is added to this object later, which flips this case to NotEligible.
        assertEquals(
            StudentEligibility.Eligibility.Eligible,
            StudentEligibility.decide(null, 13),
        )
    }
}
