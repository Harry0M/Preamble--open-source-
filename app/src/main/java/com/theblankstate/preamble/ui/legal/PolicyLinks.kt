package com.theblankstate.preamble.ui.legal

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.theblankstate.preamble.R

/**
 * The published legal pages. The app opens the web versions, so what a user
 * reads in the app is the same text as the store listing and the website.
 */
object PolicyLinks {
    private const val SITE = "https://preamble.theblankstate.com"
    const val PRIVACY_URL = "https://preamble.theblankstate.com/privacy"
    const val TERMS_URL = "https://preamble.theblankstate.com/terms"

    /** App languages that have their own /<lang>/privacy and /<lang>/terms pages. */
    private val LOCALIZED_PAGE_LANGUAGES = setOf("ja", "ko", "de", "fr", "es", "it")

    /** The privacy policy in the app language where the website has it, otherwise in English. */
    fun privacyUrl(context: Context): String = localized(context, "privacy", PRIVACY_URL)

    /** The terms in the app language where the website has them, otherwise in English. */
    fun termsUrl(context: Context): String = localized(context, "terms", TERMS_URL)

    private fun localized(context: Context, page: String, english: String): String {
        val language = context.resources.configuration.locales[0].language
        return if (language in LOCALIZED_PAGE_LANGUAGES) "$SITE/$language/$page" else english
    }
    const val DELETE_ACCOUNT_URL = "https://preamble.theblankstate.com/delete-account"
    const val PLAY_SUBSCRIPTIONS_URL =
        "https://play.google.com/store/account/subscriptions?package=com.theblankstate.preamble"

    /** Opens [url] in a browser, or says where to find it when no browser can. */
    fun open(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.legal_open_in_browser_failed, url),
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
