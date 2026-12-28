package com.theblankstate.preamble.analytics

import android.content.Context
import java.util.Locale

/**
 * Whether usage analytics and crash reports may be collected, and the user's
 * stored answer when they were asked.
 *
 * Article 5(3) of the ePrivacy Directive requires consent before an app reads or
 * stores information on the device for anything that is not strictly necessary,
 * which covers SDK-based product analytics. So in the EEA, Switzerland and the
 * UK nothing is collected until the user opts in; everywhere else collection is
 * on as before and the same Settings toggle turns it off.
 *
 * [requiresOptIn] is a pure function so it can be JVM-tested. The country comes
 * from the detector the onboarding language page already uses
 * ([com.theblankstate.preamble.locale.LanguageCatalog.detectSuggestion]) — there
 * is deliberately no second detector.
 */
object AnalyticsConsent {

    private const val PREFS = "preamble_prefs"
    private const val KEY_CHOICE = "analytics_consent_choice"
    private const val VALUE_GRANTED = "granted"
    private const val VALUE_DENIED = "denied"

    /** The user's answer, or [Choice.Unset] when they have never been asked. */
    enum class Choice { Granted, Denied, Unset }

    /**
     * EU 27 plus Iceland, Liechtenstein and Norway (the rest of the EEA),
     * Switzerland (comparable rules under the revised FADP) and the UK (UK GDPR
     * and PECR).
     */
    private val OPT_IN_COUNTRIES: Set<String> = setOf(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR",
        "DE", "GR", "HU", "IE", "IT", "LV", "LT", "LU", "MT", "NL",
        "PL", "PT", "RO", "SK", "SI", "ES", "SE",
        "IS", "LI", "NO",
        "CH",
        "GB",
    )

    /**
     * True when the user must opt in before anything is collected.
     *
     * A blank or malformed country is treated as opt-in territory: country
     * detection failing must err towards privacy, never towards collection.
     */
    fun requiresOptIn(countryCode: String): Boolean {
        val code = countryCode.trim().uppercase(Locale.US)
        if (code.length != 2 || code.any { it !in 'A'..'Z' }) return true
        return code in OPT_IN_COUNTRIES
    }

    fun storedChoice(context: Context): Choice =
        when (prefs(context).getString(KEY_CHOICE, null)) {
            VALUE_GRANTED -> Choice.Granted
            VALUE_DENIED -> Choice.Denied
            else -> Choice.Unset
        }

    fun setChoice(context: Context, granted: Boolean) {
        prefs(context).edit()
            .putString(KEY_CHOICE, if (granted) VALUE_GRANTED else VALUE_DENIED)
            .apply()
    }

    /**
     * The effective state: the user's stored answer when they have given one,
     * otherwise collection is allowed only outside the opt-in countries.
     *
     * Existing European users are therefore never prompted and simply stay
     * uncollected until they opt in from Settings.
     */
    fun isCollectionAllowed(context: Context, countryCode: String): Boolean =
        when (storedChoice(context)) {
            Choice.Granted -> true
            Choice.Denied -> false
            Choice.Unset -> !requiresOptIn(countryCode)
        }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
