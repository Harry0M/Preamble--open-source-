package com.theblankstate.preamble.locale

import android.content.Context
import android.telephony.TelephonyManager
import androidx.annotation.StringRes
import androidx.core.os.ConfigurationCompat
import com.theblankstate.preamble.R
import java.util.Locale

/**
 * Suggestion returned by country & device auto-detection for the first onboarding page.
 *
 * [deviceLanguage] is the readable language name matching [ALL_LANGUAGES] (used as Option 1:
 * Device default). [countryLanguage] is the country-specific language (Option 2), chosen to
 * complement [deviceLanguage] when they would otherwise be identical.
 */
data class LocaleLanguageSuggestion(
    val countryCode: String,
    val countryName: String,
    val deviceLanguage: String,
    val countryLanguage: String,
    val countryBadge: String,
)

object LanguageCatalog {

    val ALL_LANGUAGES: List<String> = listOf(
        "English", "Hindi", "Hinglish", "Spanish", "French", "German", "Portuguese", "Italian",
        "Russian", "Japanese", "Chinese (Mandarin)", "Chinese (Cantonese)", "Korean", "Arabic",
        "Turkish", "Dutch", "Polish", "Swedish", "Norwegian", "Danish", "Finnish",
        "Greek", "Czech", "Romanian", "Hungarian", "Bulgarian", "Croatian", "Serbian",
        "Slovak", "Slovenian", "Lithuanian", "Latvian", "Estonian", "Ukrainian",
        "Bengali", "Tamil", "Telugu", "Marathi", "Gujarati", "Kannada", "Malayalam",
        "Punjabi", "Urdu", "Odia", "Assamese", "Nepali", "Sinhala",
        "Thai", "Vietnamese", "Indonesian", "Malay", "Filipino", "Burmese", "Khmer", "Lao",
        "Hebrew", "Persian (Farsi)", "Pashto", "Kurdish", "Azerbaijani", "Georgian", "Armenian",
        "Swahili", "Amharic", "Hausa", "Yoruba", "Igbo", "Zulu", "Afrikaans",
        "Maori", "Samoan", "Tongan", "Hawaiian",
        "Catalan", "Basque", "Galician", "Welsh", "Irish", "Scottish Gaelic",
        "Icelandic", "Maltese", "Albanian", "Macedonian", "Bosnian", "Montenegrin",
        "Kazakh", "Uzbek", "Tajik", "Kyrgyz", "Turkmen", "Mongolian",
        "Tibetan", "Uyghur", "Javanese", "Sundanese", "Cebuano", "Tagalog",
    )

    // ISO-3166 alpha-2 country -> (Primary country language, Secondary language if device already uses primary)
    private val COUNTRY_LANGUAGES: Map<String, Pair<String, String>> = mapOf(
        "IN" to ("Hindi" to "Hinglish"),
        "PK" to ("Urdu" to "English"),
        "BD" to ("Bengali" to "English"),
        "NP" to ("Nepali" to "Hindi"),
        "LK" to ("Sinhala" to "Tamil"),
        "JP" to ("Japanese" to "English"),
        "KR" to ("Korean" to "English"),
        "CN" to ("Chinese (Mandarin)" to "English"),
        "TW" to ("Chinese (Mandarin)" to "English"),
        "HK" to ("Chinese (Cantonese)" to "English"),
        "MO" to ("Chinese (Cantonese)" to "Portuguese"),
        "SG" to ("Chinese (Mandarin)" to "Malay"),
        "ID" to ("Indonesian" to "Javanese"),
        "MY" to ("Malay" to "English"),
        "PH" to ("Filipino" to "Tagalog"),
        "TH" to ("Thai" to "English"),
        "VN" to ("Vietnamese" to "English"),
        "MM" to ("Burmese" to "English"),
        "KH" to ("Khmer" to "English"),
        "LA" to ("Lao" to "English"),
        "ES" to ("Spanish" to "Catalan"),
        "MX" to ("Spanish" to "English"),
        "AR" to ("Spanish" to "English"),
        "CO" to ("Spanish" to "English"),
        "CL" to ("Spanish" to "English"),
        "PE" to ("Spanish" to "English"),
        "VE" to ("Spanish" to "English"),
        "EC" to ("Spanish" to "English"),
        "FR" to ("French" to "English"),
        "BE" to ("French" to "Dutch"),
        "CA" to ("French" to "English"),
        "DE" to ("German" to "English"),
        "AT" to ("German" to "English"),
        "CH" to ("German" to "French"),
        "BR" to ("Portuguese" to "Spanish"),
        "PT" to ("Portuguese" to "Spanish"),
        "IT" to ("Italian" to "English"),
        "RU" to ("Russian" to "English"),
        "UA" to ("Ukrainian" to "Russian"),
        "PL" to ("Polish" to "English"),
        "NL" to ("Dutch" to "English"),
        "TR" to ("Turkish" to "English"),
        "SA" to ("Arabic" to "English"),
        "AE" to ("Arabic" to "English"),
        "EG" to ("Arabic" to "English"),
        "QA" to ("Arabic" to "English"),
        "KW" to ("Arabic" to "English"),
        "OM" to ("Arabic" to "English"),
        "JO" to ("Arabic" to "English"),
        "MA" to ("Arabic" to "French"),
        "IL" to ("Hebrew" to "English"),
        "IR" to ("Persian (Farsi)" to "English"),
        "GR" to ("Greek" to "English"),
        "SE" to ("Swedish" to "English"),
        "NO" to ("Norwegian" to "English"),
        "DK" to ("Danish" to "English"),
        "FI" to ("Finnish" to "Swedish"),
        "CZ" to ("Czech" to "English"),
        "RO" to ("Romanian" to "English"),
        "HU" to ("Hungarian" to "English"),
        "BG" to ("Bulgarian" to "English"),
        "HR" to ("Croatian" to "English"),
        "RS" to ("Serbian" to "English"),
        "SK" to ("Slovak" to "English"),
        "KE" to ("Swahili" to "English"),
        "TZ" to ("Swahili" to "English"),
        "ET" to ("Amharic" to "English"),
        "NG" to ("Yoruba" to "English"),
        "ZA" to ("Afrikaans" to "Zulu"),
        "KZ" to ("Kazakh" to "Russian"),
        "UZ" to ("Uzbek" to "Russian"),
        "US" to ("Spanish" to "English"),
        "GB" to ("Welsh" to "English"),
        "IE" to ("Irish" to "English"),
        "NZ" to ("Maori" to "English"),
        "AU" to ("English" to "Chinese (Mandarin)"),
    )

    private val ISO_LANGUAGE_TO_NAME: Map<String, String> = mapOf(
        "en" to "English",
        "hi" to "Hindi",
        "es" to "Spanish",
        "fr" to "French",
        "de" to "German",
        "pt" to "Portuguese",
        "it" to "Italian",
        "ru" to "Russian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "ar" to "Arabic",
        "tr" to "Turkish",
        "nl" to "Dutch",
        "pl" to "Polish",
        "sv" to "Swedish",
        "nb" to "Norwegian",
        "no" to "Norwegian",
        "da" to "Danish",
        "fi" to "Finnish",
        "el" to "Greek",
        "cs" to "Czech",
        "ro" to "Romanian",
        "hu" to "Hungarian",
        "bg" to "Bulgarian",
        "hr" to "Croatian",
        "sr" to "Serbian",
        "sk" to "Slovak",
        "sl" to "Slovenian",
        "lt" to "Lithuanian",
        "lv" to "Latvian",
        "et" to "Estonian",
        "uk" to "Ukrainian",
        "bn" to "Bengali",
        "ta" to "Tamil",
        "te" to "Telugu",
        "mr" to "Marathi",
        "gu" to "Gujarati",
        "kn" to "Kannada",
        "ml" to "Malayalam",
        "pa" to "Punjabi",
        "ur" to "Urdu",
        "or" to "Odia",
        "as" to "Assamese",
        "ne" to "Nepali",
        "si" to "Sinhala",
        "th" to "Thai",
        "vi" to "Vietnamese",
        "id" to "Indonesian",
        "in" to "Indonesian",
        "ms" to "Malay",
        "fil" to "Filipino",
        "tl" to "Tagalog",
        "my" to "Burmese",
        "km" to "Khmer",
        "lo" to "Lao",
        "he" to "Hebrew",
        "iw" to "Hebrew",
        "fa" to "Persian (Farsi)",
        "ps" to "Pashto",
        "ku" to "Kurdish",
        "az" to "Azerbaijani",
        "ka" to "Georgian",
        "hy" to "Armenian",
        "sw" to "Swahili",
        "am" to "Amharic",
        "ha" to "Hausa",
        "yo" to "Yoruba",
        "ig" to "Igbo",
        "zu" to "Zulu",
        "af" to "Afrikaans",
        "mi" to "Maori",
        "sm" to "Samoan",
        "to" to "Tongan",
        "ca" to "Catalan",
        "eu" to "Basque",
        "gl" to "Galician",
        "cy" to "Welsh",
        "ga" to "Irish",
        "gd" to "Scottish Gaelic",
        "is" to "Icelandic",
        "mt" to "Maltese",
        "sq" to "Albanian",
        "mk" to "Macedonian",
        "bs" to "Bosnian",
        "kk" to "Kazakh",
        "uz" to "Uzbek",
        "tg" to "Tajik",
        "ky" to "Kyrgyz",
        "tk" to "Turkmen",
        "mn" to "Mongolian",
        "bo" to "Tibetan",
        "ug" to "Uyghur",
        "jv" to "Javanese",
        "su" to "Sundanese",
        "ceb" to "Cebuano",
    )

    /** English name -> ISO 639 code, the first code listed for each name. */
    private val NAME_TO_ISO: Map<String, String> by lazy {
        val map = LinkedHashMap<String, String>()
        for ((iso, name) in ISO_LANGUAGE_TO_NAME) map.putIfAbsent(name, iso)
        map["Hawaiian"] = "haw"
        map
    }

    /**
     * Names with no single ISO code. The UI shows them from string resources;
     * [ALL_LANGUAGES] and everything sent to the server keep the English name.
     */
    @StringRes
    fun specialLanguageNameRes(name: String): Int? = when (name) {
        "Hinglish" -> R.string.onboarding_language_hinglish
        "Chinese (Mandarin)" -> R.string.onboarding_language_mandarin
        "Chinese (Cantonese)" -> R.string.onboarding_language_cantonese
        else -> null
    }

    /**
     * [name] (an English entry of [ALL_LANGUAGES]) as the UI language calls it,
     * e.g. "German" -> "Deutsch" in German, "ドイツ語" in Japanese. English UIs
     * keep the catalogue name unchanged. Unknown names come back as given.
     * The names in [specialLanguageNameRes] need resources, so callers check it first.
     */
    fun languageDisplayName(name: String, uiLocale: Locale): String {
        if (uiLocale.language == "en") return name
        val iso = NAME_TO_ISO[name] ?: return name
        val shown = Locale.forLanguageTag(iso).getDisplayLanguage(uiLocale)
        if (shown.isBlank() || shown.equals(iso, ignoreCase = true)) return name
        return shown.replaceFirstChar { it.titlecase(uiLocale) }
    }

    /** The country [code] (ISO 3166 alpha-2) as the UI language names it. */
    fun countryDisplayName(code: String, uiLocale: Locale): String =
        Locale.Builder().setRegion(code).build().getDisplayCountry(uiLocale)
            .takeIf { it.isNotBlank() } ?: code

    fun detectSuggestion(context: Context): LocaleLanguageSuggestion {
        val tm = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()
        val systemLocale = ConfigurationCompat.getLocales(context.resources.configuration)[0]
            ?: Locale.getDefault()

        val countryCode = detectCountryCode(
            networkIso = runCatching { tm?.networkCountryIso }.getOrNull(),
            simIso = runCatching { tm?.simCountryIso }.getOrNull(),
            localeCountry = systemLocale.country,
        )
        return suggestionFor(countryCode, systemLocale)
    }

    internal fun detectCountryCode(
        networkIso: String?,
        simIso: String?,
        localeCountry: String?,
    ): String {
        for (raw in listOf(networkIso, simIso, localeCountry)) {
            val normalized = raw?.trim()?.uppercase(Locale.US)
            if (normalized != null && normalized.length == 2 && normalized.all { it in 'A'..'Z' }) {
                return normalized
            }
        }
        return "US"
    }

    internal fun suggestionFor(countryCode: String, deviceLocale: Locale): LocaleLanguageSuggestion {
        val code = countryCode.trim().uppercase(Locale.US).ifBlank { "US" }
        val deviceLanguage = resolveLanguageName(deviceLocale)
        val countryName = Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)
            .takeIf { it.isNotBlank() } ?: code

        val (primary, secondary) = COUNTRY_LANGUAGES[code] ?: ("English" to "Spanish")
        val countryLanguage = if (primary.equals(deviceLanguage, ignoreCase = true)) {
            secondary
        } else {
            primary
        }
        val badge = if (primary.equals(deviceLanguage, ignoreCase = true)) {
            "Popular in $countryName"
        } else {
            "Region: $countryName"
        }

        return LocaleLanguageSuggestion(
            countryCode = code,
            countryName = countryName,
            deviceLanguage = deviceLanguage,
            countryLanguage = countryLanguage,
            countryBadge = badge,
        )
    }

    internal fun resolveLanguageName(locale: Locale): String {
        val lang = locale.language.lowercase(Locale.US)
        if (lang == "zh") {
            val region = locale.country.uppercase(Locale.US)
            val script = locale.script
            return if (region in setOf("HK", "MO") || script.equals("Hant", ignoreCase = true) && region == "HK") {
                "Chinese (Cantonese)"
            } else {
                "Chinese (Mandarin)"
            }
        }
        return ISO_LANGUAGE_TO_NAME[lang]
            ?: locale.getDisplayLanguage(Locale.ENGLISH)
                .takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.titlecase(Locale.US) }
            ?: "English"
    }
}
