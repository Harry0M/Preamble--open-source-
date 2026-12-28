package com.theblankstate.preamble.collab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstallReferrerInviteTest {

    @Test
    fun wellFormedReferrerYieldsTheCode() {
        assertEquals("TESTID1", InstallReferrerInvite.parse("invite=TESTID1"))
    }

    @Test
    fun inviteIsFoundAlongsideOtherParameters() {
        assertEquals(
            "AB12CD34",
            InstallReferrerInvite.parse("utm_source=google-play&utm_medium=organic&invite=AB12CD34"),
        )
    }

    @Test
    fun lowercaseCodeIsNormalized() {
        assertEquals("AB12CD34", InstallReferrerInvite.parse("invite=ab12cd34"))
    }

    @Test
    fun malformedCodeIsRejected() {
        assertNull(InstallReferrerInvite.parse("invite=not a code!"))
    }

    @Test
    fun emptyReferrerYieldsNothing() {
        assertNull(InstallReferrerInvite.parse(""))
    }
}
