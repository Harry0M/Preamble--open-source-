package com.theblankstate.preamble.util

import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/**
 * Display formatting for dates and times in the user's locale.
 *
 * A fixed pattern such as `"h:mm a"` prints "9:30 PM" in Germany and Japan,
 * where people expect "21:30". Each display pattern maps to an ICU skeleton,
 * and [android.text.format.DateFormat.getBestDateTimePattern] turns the skeleton
 * into the locale's own order, separators and hour cycle. en-US output stays the
 * same as the fixed pattern it replaces.
 *
 * | Old display pattern              | Skeleton      |
 * |----------------------------------|---------------|
 * | `h:mm a`                         | `jmm`         |
 * | `hh:mm a`                        | `jjmm`        |
 * | `MMM d`                          | `MMMd`        |
 * | `MMM dd`                         | `MMMdd`       |
 * | `EEE, MMM d`                     | `EEEMMMd`     |
 * | `EEEE, MMMM d, yyyy`             | `yMMMMEEEEd`  |
 * | `MMMM yyyy`                      | `yMMMM`       |
 * | `d MMM yyyy`, `MMM d, yyyy`      | `yMMMd`       |
 * | `d MMMM`                         | `MMMMd`       |
 * | `EEEE`                           | `EEEE`        |
 * | a date-time pattern              | its date skeleton + `jmm` (or `jjmm`) |
 *
 * Storage and protocol formats (`yyyy-MM-dd`, `HH:mm`, `MM-dd`, offsets) are
 * not display text and must not go through this object.
 */
object LocaleFormats {

    /** Hour only: "6 PM", "18 Uhr", "18時". */
    const val HOUR = "j"
    const val TIME = "jmm"
    const val TIME_2DIGIT = "jjmm"
    const val MONTH_DAY = "MMMd"
    const val MONTH_DAY_2DIGIT = "MMMdd"
    const val WEEKDAY_MONTH_DAY = "EEEMMMd"
    const val FULL_DATE = "yMMMMEEEEd"
    const val MONTH_YEAR = "yMMMM"
    const val DATE = "yMMMd"
    const val LONG_MONTH_DAY = "MMMMd"
    const val WEEKDAY = "EEEE"

    /** The locale's best pattern for [skeleton]. */
    fun pattern(skeleton: String, locale: Locale = Locale.getDefault()): String =
        android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)

    fun format(millis: Long, skeleton: String, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(pattern(skeleton, locale), locale).format(Date(millis))

    fun format(date: Date, skeleton: String, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(pattern(skeleton, locale), locale).format(date)

    /** "Mon", "月", "월", "lun." */
    fun weekdayShort(dayOfWeek: DayOfWeek, locale: Locale = Locale.getDefault()): String =
        dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

    /** "M", "月", "월", "L" */
    fun weekdayNarrow(dayOfWeek: DayOfWeek, locale: Locale = Locale.getDefault()): String =
        dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
}
