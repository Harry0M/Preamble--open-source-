package com.theblankstate.preamble.ads

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * No feature is gated — theme customisation and task sharing are free for
 * everyone, and the app ships no ad SDK.
 *
 * Kept as a no-op so the Application startup sequence and the theme callers do
 * not have to change.
 */
object FeatureGateManager {

    /** Always true — theme customisation is free for everyone. */
    private val _themeUnlocked = MutableStateFlow(true)
    val themeUnlocked: StateFlow<Boolean> = _themeUnlocked

    @Suppress("UNUSED_PARAMETER")
    fun init(context: Context) {
        // Nothing to initialise.
    }

    /** Always returns true — every feature is unlocked. */
    fun isThemeUnlocked(): Boolean = true
}
