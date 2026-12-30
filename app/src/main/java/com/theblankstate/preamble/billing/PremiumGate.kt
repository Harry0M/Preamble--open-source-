package com.theblankstate.preamble.billing

import android.content.Context
import androidx.annotation.StringRes
import com.google.firebase.auth.FirebaseAuth
import com.theblankstate.preamble.R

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

    @StringRes
    fun explainRes(capability: Capability): Int = when (capability) {
        Capability.CLOUD_BACKUP -> R.string.premium_gate_cloud_backup
        Capability.CALENDAR_SYNC -> R.string.premium_gate_calendar_sync
        Capability.GOOGLE_TASKS_SYNC -> R.string.premium_gate_google_tasks_sync
    }

    fun explain(context: Context, capability: Capability): String =
        context.getString(explainRes(capability))
}
