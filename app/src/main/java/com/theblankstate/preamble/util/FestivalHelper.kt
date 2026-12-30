package com.theblankstate.preamble.util

import android.content.Context
import com.theblankstate.preamble.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Provides Indian festival / national holiday names for any given date.
 * Uses a static map of well-known fixed-date festivals + computed dates
 * for variable festivals (like Diwali, Holi, Eid etc. — approximated for upcoming years).
 *
 * Format: "MM-dd" → festival name resource for fixed-date festivals
 * For variable festivals, we store year-specific dates.
 */
object FestivalHelper {

    private val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val monthDaySdf = SimpleDateFormat("MM-dd", Locale.US)

    /**
     * Fixed-date festivals & national holidays (every year).
     */
    private val fixedFestivals = mapOf(
        "01-01" to R.string.festival_new_year,
        "01-13" to R.string.festival_lohri,
        "01-14" to R.string.festival_makar_sankranti,
        "01-15" to R.string.festival_pongal,
        "01-26" to R.string.festival_republic_day_in,
        "02-14" to R.string.festival_valentines_day,
        "03-08" to R.string.festival_womens_day,
        "04-14" to R.string.festival_ambedkar_jayanti,
        "05-01" to R.string.festival_may_day,
        "06-21" to R.string.festival_yoga_day,
        "07-04" to R.string.festival_independence_day_us,
        "08-15" to R.string.festival_independence_day_in,
        "08-29" to R.string.festival_national_sports_day,
        "09-05" to R.string.festival_teachers_day,
        "10-02" to R.string.festival_gandhi_jayanti,
        "10-31" to R.string.festival_halloween,
        "11-14" to R.string.festival_childrens_day,
        "11-26" to R.string.festival_constitution_day,
        "12-25" to R.string.festival_christmas,
        "12-31" to R.string.festival_new_years_eve
    )

    /**
     * Get the festival name for a date string "yyyy-MM-dd", or null if none.
     */
    fun getFestival(context: Context, dateStr: String): String? {

        // Then check fixed-date festivals (MM-dd)
        return try {
            val date = sdf.parse(dateStr) ?: return null
            val mmdd = monthDaySdf.format(date)
            fixedFestivals[mmdd]?.let { context.getString(it) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Get festival for a Date object.
     */
    fun getFestival(context: Context, date: Date): String? {
        return getFestival(context, sdf.format(date))
    }

    /**
     * Format a date string "yyyy-MM-dd" into a rich display:
     * "Monday, 10 March 2026"
     */
    fun formatDateRich(context: Context, dateStr: String, externalFestival: String? = null): RichDate? {
        return try {
            val date = sdf.parse(dateStr) ?: return null
            val cal = Calendar.getInstance().apply { time = date }
            val dayName = LocaleFormats.format(date, LocaleFormats.WEEKDAY)
            val day = cal.get(Calendar.DAY_OF_MONTH).toString()
            val month = LocaleFormats.format(date, "MMMM")
            val year = cal.get(Calendar.YEAR).toString()
            val dayMonth = LocaleFormats.format(date, LocaleFormats.LONG_MONTH_DAY)
            val festival = externalFestival ?: getFestival(context, dateStr)
            RichDate(dayName, day, month, year, festival, dayMonth)
        } catch (_: Exception) {
            null
        }
    }
}

data class RichDate(
    val dayName: String,    // "Monday"
    val day: String,        // "10"
    val month: String,      // "March"
    val year: String,       // "2026"
    val festival: String?,  // "Holi 🎨" or null
    val dayMonth: String = "$day $month"  // "10 March" in the user's locale order
)
