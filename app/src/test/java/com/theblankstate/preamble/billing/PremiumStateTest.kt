package com.theblankstate.preamble.billing

import com.theblankstate.preamble.ai.AiQuota
import org.junit.Assert.*
import org.junit.Test

class PremiumStateTest {
    private val quota = AiQuota(userId = "alice", isPro = true, entitlementState = "active",
        messagesRemaining = 17, expiresAtMs = 200)
    private val sdk = RevenueCatManager.Access("alice", true, 150)

    @Test fun otherAccountsCannotInheritPremiumOrQuota() {
        for (uid in listOf("bob", null)) {
            val snapshot = PremiumState.resolveSnapshot(uid, quota, sdk, 100)
            assertFalse(snapshot.isPro)
            assertFalse(snapshot.cloudBackupAllowed)
            assertEquals(-1, snapshot.messagesRemaining)
        }
        assertFalse(PremiumState.resolveSnapshot(null, quota, sdk.copy(userId = null), 100).isPro)
    }

    @Test fun purchaseUnlocksImmediatelyButBackupWaitsForServer() {
        val beforeWebhook = PremiumState.resolveSnapshot("alice", AiQuota(), sdk, 100)
        assertTrue(beforeWebhook.isPro)
        assertFalse(beforeWebhook.cloudBackupAllowed)
        val confirmed = PremiumState.resolveSnapshot("alice", quota, sdk, 100)
        assertTrue(confirmed.cloudBackupAllowed)
        assertEquals(150L, confirmed.nextExpiryMs)
        assertEquals(17, confirmed.messagesRemaining)
    }

    @Test fun cancellationKeepsAccessOnlyThroughThePaidPeriod() {
        val cancelled = quota.copy(entitlementState = "cancelled")
        val current = PremiumState.resolveSnapshot("alice", cancelled, sdk, 175)
        assertEquals(PremiumState.Status.CANCELLED, current.status)
        assertTrue(current.cloudBackupAllowed)
        assertEquals(200L, current.nextExpiryMs)
        val expired = PremiumState.resolveSnapshot("alice", cancelled, sdk, 200)
        assertEquals(PremiumState.Status.EXPIRED, expired.status)
        assertFalse(expired.isPro)
        assertFalse(expired.cloudBackupAllowed)
        assertEquals(0L, expired.nextExpiryMs)
    }
}
