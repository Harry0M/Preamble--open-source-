package com.theblankstate.preamble.billing

import com.google.firebase.auth.FirebaseAuth

/** Collaboration, local tasks and focus history remain available to everyone. */
object PremiumGate {
    enum class Capability { CLOUD_BACKUP, CALENDAR_SYNC, GOOGLE_TASKS_SYNC }

    fun allows(capability: Capability): Boolean {
        if (!PremiumState.isReady) return false
        val snapshot = PremiumState.snapshot.value
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return false
        if (snapshot.userId != uid) return false
        return when (capability) {
            // Firestore requires server confirmation, which can trail the SDK.
            Capability.CLOUD_BACKUP -> snapshot.cloudBackupAllowed
            Capability.CALENDAR_SYNC, Capability.GOOGLE_TASKS_SYNC -> snapshot.isPro
        }
    }

    val cloudBackupAllowed: Boolean get() = allows(Capability.CLOUD_BACKUP)
    val googleSyncAllowed: Boolean get() = allows(Capability.CALENDAR_SYNC)

    fun explain(capability: Capability): String = when (capability) {
        Capability.CLOUD_BACKUP -> "Premium backs up your tasks and focus history."
        Capability.CALENDAR_SYNC -> "Premium syncs with Google Calendar, both ways."
        Capability.GOOGLE_TASKS_SYNC -> "Premium syncs with Google Tasks, both ways."
    }
}
