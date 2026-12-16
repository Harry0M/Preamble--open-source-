package com.theblankstate.preamble.ai

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds the user's AI allowance for today.
 *
 * The server is the only authority: how many messages remain, what the daily
 * allowance is, and whether the user is on Premium all come from
 * `aiCreditsBalance`. Nothing is computed or cached client-side, so limits can
 * be retuned from Firestore `config/limits` without an app release.
 *
 * Replaces the former AiCreditsManager, which also owned rewarded ads. Preamble
 * is subscription-funded now and ships no ad SDK, so the only recovery path
 * from an exhausted limit is Premium or waiting for the daily reset.
 */
object AiQuotaManager {

    private val _quota = MutableStateFlow(AiQuota())
    val quota: StateFlow<AiQuota> = _quota.asStateFlow()

    /** Pulls the authoritative quota from the server. */
    fun refreshQuota(scope: CoroutineScope) {
        scope.launch {
            CloudAiService.getQuota()?.let(::applyQuota)
        }
    }

    /** Publishes a quota a caller has already fetched. */
    fun applyQuota(quota: AiQuota) {
        if (quota.userId == FirebaseAuth.getInstance().currentUser?.uid) _quota.value = quota
    }

    fun clear() {
        _quota.value = AiQuota()
    }
}
