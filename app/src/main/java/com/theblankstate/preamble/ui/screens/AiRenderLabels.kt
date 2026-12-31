package com.theblankstate.preamble.ui.screens

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.data.PredefinedTags
import com.theblankstate.preamble.util.LocaleFormats
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A display string: a resource id and the arguments to format it with. */
data class RenderText(@StringRes val res: Int, val args: List<String> = emptyList())

/**
 * Localizes chat-card text at display time.
 *
 * [com.theblankstate.preamble.ai.AiRenderBlockFactory], `functions/src/render-blocks.ts`
 * and [com.theblankstate.preamble.ai.TaskTools] keep producing English: the labels
 * and result sentences are tool protocol, parsed by prefix and fed back to the
 * model. This maps the fixed vocabulary, the task-subtitle grammar
 * (`<Added|Reminder set>[ for <date>][ at <time>][ tagged <tags>]`, `Tasks for <date>`)
 * and the fixed TaskTools sentences to resources. [map] returns null for anything
 * else, which is shown as written (AI-generated text, task titles).
 */
object AiRenderLabels {

    private val LABELS = mapOf(
        "Added" to R.string.ai_card_added,
        "Reminder set" to R.string.ai_card_reminder_set,
        "Task updated" to R.string.ai_card_task_updated,
        "Marked complete" to R.string.ai_card_marked_complete,
        "Task deleted" to R.string.ai_card_task_deleted,
        "Task created" to R.string.ai_card_task_created,
        "Task completed" to R.string.ai_card_task_completed,
        "Memory saved" to R.string.ai_card_memory_saved,
        "Memory updated" to R.string.ai_card_memory_updated,
        "Result" to R.string.ai_card_result,
        "Tasks" to R.string.ai_card_tasks,
        "Pending" to R.string.ai_card_pending,
        "Done" to R.string.ai_card_done,
        "Steps" to R.string.ai_card_steps,
        "Checklist" to R.string.ai_card_checklist,
        "Code" to R.string.ai_card_code,
        "Date" to R.string.ai_card_date,
        "Time" to R.string.ai_card_time,
        "Priority" to R.string.ai_card_priority,
        "Tags" to R.string.ai_card_tags,
        "Repeats" to R.string.ai_card_repeats,
        "Rollover" to R.string.ai_card_rollover,
        "Subtasks" to R.string.ai_card_subtasks,
    )

    // Index: bit 0 = date, bit 1 = time, bit 2 = tags (0 is the bare label).
    private val ADDED_SUBTITLES = intArrayOf(
        R.string.ai_card_added,
        R.string.ai_card_added_d,
        R.string.ai_card_added_t,
        R.string.ai_card_added_dt,
        R.string.ai_card_added_g,
        R.string.ai_card_added_dg,
        R.string.ai_card_added_tg,
        R.string.ai_card_added_dtg,
    )
    private val REMINDER_SUBTITLES = intArrayOf(
        R.string.ai_card_reminder_set,
        R.string.ai_card_reminder_d,
        R.string.ai_card_reminder_t,
        R.string.ai_card_reminder_dt,
        R.string.ai_card_reminder_g,
        R.string.ai_card_reminder_dg,
        R.string.ai_card_reminder_tg,
        R.string.ai_card_reminder_dtg,
    )

    private val SUBTITLE = Regex("""^(Added|Reminder set)(?: for (\S+))?(?: at (\S+))?(?: tagged (.+))?$""")
    private val TASKS_FOR = Regex("""^Tasks for (\S+)$""")
    private val ADDED = Regex("""^Task "(.+)" added successfully(.*)$""")
    private val MODIFIED = Regex("""^Task "(.+)" modified successfully$""")
    private val DELETED = Regex("""^Task "(.+)" deleted successfully$""")
    private val COMPLETED = Regex("""^Task "(.+)" marked as completed ✓$""")
    private val NOT_FOUND = Regex("""^No task found matching "(.+)"$""")
    private val REMINDER_TODAY = Regex("""^Reminder set: "(.+)" at (\S+) today$""")
    private val REMINDER_ON = Regex("""^Reminder set: "(.+)" at (\S+) on (\S+)$""")
    private val NO_TASKS_FOR = Regex("""^No tasks for (\S+)$""")
    private val ERR_TITLE = Regex("""^Error: (?:target_)?title is required$""")
    private val ERR_TIME = Regex("""^Error: time is required$""")
    private val ERR_DATE_FORMAT = Regex("""^Error: invalid date format '(.*)', expected YYYY-MM-DD$""")
    private val ERR_TIME_FORMAT = Regex("""^Error: invalid time format '(.*)', expected HH:mm$""")
    private val ERR_ANY = Regex("""^Error: (.+)$""")

    fun map(text: String?): RenderText? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        LABELS[t]?.let { return RenderText(it) }

        SUBTITLE.matchEntire(t)?.let { m ->
            val (prefix, date, time, tags) = m.destructured
            val mask = (if (date.isNotEmpty()) 1 else 0) or
                (if (time.isNotEmpty()) 2 else 0) or
                (if (tags.isNotEmpty()) 4 else 0)
            val table = if (prefix == "Added") ADDED_SUBTITLES else REMINDER_SUBTITLES
            return RenderText(table[mask], listOf(date, time, tags).filter { it.isNotEmpty() })
        }
        TASKS_FOR.matchEntire(t)?.let { return RenderText(R.string.ai_card_tasks_for, listOf(it.groupValues[1])) }

        ADDED.matchEntire(t)?.let { m ->
            val details = m.groupValues[2].trim()
            return if (details.isEmpty()) RenderText(R.string.ai_tool_task_added, listOf(m.groupValues[1]))
            else RenderText(R.string.ai_tool_task_added_details, listOf(m.groupValues[1], details))
        }
        MODIFIED.matchEntire(t)?.let { return RenderText(R.string.ai_tool_task_modified, listOf(it.groupValues[1])) }
        DELETED.matchEntire(t)?.let { return RenderText(R.string.ai_tool_task_deleted, listOf(it.groupValues[1])) }
        COMPLETED.matchEntire(t)?.let { return RenderText(R.string.ai_tool_task_completed, listOf(it.groupValues[1])) }
        NOT_FOUND.matchEntire(t)?.let { return RenderText(R.string.ai_tool_no_task_found, listOf(it.groupValues[1])) }
        REMINDER_TODAY.matchEntire(t)?.let {
            return RenderText(R.string.ai_tool_reminder_today, listOf(it.groupValues[1], it.groupValues[2]))
        }
        REMINDER_ON.matchEntire(t)?.let {
            return RenderText(R.string.ai_tool_reminder_on, listOf(it.groupValues[1], it.groupValues[2], it.groupValues[3]))
        }
        NO_TASKS_FOR.matchEntire(t)?.let { return RenderText(R.string.ai_tool_no_tasks_for, listOf(it.groupValues[1])) }

        if (ERR_TITLE.matches(t)) return RenderText(R.string.ai_tool_err_title_required)
        if (ERR_TIME.matches(t)) return RenderText(R.string.ai_tool_err_time_required)
        ERR_DATE_FORMAT.matchEntire(t)?.let { return RenderText(R.string.ai_tool_err_invalid_date, listOf(it.groupValues[1])) }
        ERR_TIME_FORMAT.matchEntire(t)?.let { return RenderText(R.string.ai_tool_err_invalid_time, listOf(it.groupValues[1])) }
        ERR_ANY.matchEntire(t)?.let { return RenderText(R.string.ai_tool_error, listOf(it.groupValues[1])) }
        return null
    }
}

/**
 * Shows the protocol values inside chat-card text in the UI locale: `yyyy-MM-dd` dates and
 * `HH:mm` times through [LocaleFormats], predefined tag names through [PredefinedTags], and the
 * English details suffix of "Task "X" added successfully …" as localized label/value pairs.
 * A value that does not parse is shown as written.
 */
private object RenderValues {
    private enum class Kind { TEXT, DATE, TIME, TAGS, DETAILS }

    private val D = Kind.DATE
    private val T = Kind.TIME
    private val G = Kind.TAGS
    private val X = Kind.TEXT

    private fun kinds(res: Int): List<Kind> = when (res) {
        R.string.ai_card_added_d, R.string.ai_card_reminder_d,
        R.string.ai_card_tasks_for, R.string.ai_tool_no_tasks_for -> listOf(D)
        R.string.ai_card_added_t, R.string.ai_card_reminder_t -> listOf(T)
        R.string.ai_card_added_dt, R.string.ai_card_reminder_dt -> listOf(D, T)
        R.string.ai_card_added_g, R.string.ai_card_reminder_g -> listOf(G)
        R.string.ai_card_added_dg, R.string.ai_card_reminder_dg -> listOf(D, G)
        R.string.ai_card_added_tg, R.string.ai_card_reminder_tg -> listOf(T, G)
        R.string.ai_card_added_dtg, R.string.ai_card_reminder_dtg -> listOf(D, T, G)
        R.string.ai_tool_reminder_today -> listOf(X, T)
        R.string.ai_tool_reminder_on -> listOf(X, T, D)
        R.string.ai_tool_task_added_details -> listOf(X, Kind.DETAILS)
        else -> emptyList()
    }

    fun args(context: Context, m: RenderText): Array<String> {
        val kinds = kinds(m.res)
        return m.args.mapIndexed { i, value ->
            when (kinds.getOrElse(i) { X }) {
                Kind.TEXT -> value
                Kind.DATE -> date(value)
                Kind.TIME -> time(value)
                Kind.TAGS -> tags(context, value)
                Kind.DETAILS -> details(context, value)
            }
        }.toTypedArray()
    }

    /** A metadata chip value, keyed by the chip's English protocol label. */
    fun metadataValue(context: Context, label: String, value: String): String = when (label.trim()) {
        "Date" -> date(value)
        "Time" -> time(value)
        "Tags" -> tags(context, value)
        else -> value
    }

    private fun parseExact(value: String, pattern: String): Date? {
        val pos = ParsePosition(0)
        val parsed = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(value, pos)
        return if (parsed != null && pos.index == value.length) parsed else null
    }

    private fun date(value: String): String =
        parseExact(value.trim(), "yyyy-MM-dd")?.let { LocaleFormats.format(it, LocaleFormats.DATE) } ?: value

    private fun time(value: String): String =
        parseExact(value.trim(), "HH:mm")?.let { LocaleFormats.format(it, LocaleFormats.TIME) } ?: value

    private val TAG_NAME = Regex("""[^,|]+""")

    private fun tags(context: Context, value: String): String = TAG_NAME.replace(value) { m ->
        val name = m.value.trim()
        if (name.isEmpty()) m.value else m.value.replace(name, PredefinedTags.displayName(context, name))
    }

    // TaskTools: " for D", " with deadline at T", " [Priority P]", " [Tag: X]", " [Rollover]",
    // " [Recurring: R]", " with N subtasks", in this order, each optional.
    private val DETAILS = Regex(
        """^(?:for (\S+))?\s*(?:with deadline at (\S+))?\s*(?:\[Priority (\d+)])?\s*""" +
            """(?:\[Tag: ([^\]]*)])?\s*(\[Rollover])?\s*(?:\[Recurring: ([^\]]*)])?\s*(?:with (\d+) subtasks)?$""",
    )

    private fun details(context: Context, value: String): String {
        val m = DETAILS.matchEntire(value.trim()) ?: return value
        val (d, t, priority, tag, rollover, recurring, subtasks) = m.destructured
        fun pair(@StringRes label: Int, v: String) =
            context.getString(R.string.ai_card_metadata, context.getString(label), v)
        val parts = listOfNotNull(
            d.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_date, date(it)) },
            t.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_time, time(it)) },
            priority.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_priority, it) },
            tag.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_tags, tags(context, it)) },
            rollover.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.ai_card_rollover) },
            recurring.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_repeats, it) },
            subtasks.takeIf { it.isNotEmpty() }?.let { pair(R.string.ai_card_subtasks, it) },
        )
        if (parts.isEmpty()) return value
        return parts.reduce { acc, part -> context.getString(R.string.ai_tool_details_join, acc, part) }
    }
}

/** Non-composable form of [localizedRenderText], for toasts and view-model callbacks. */
fun localizedRenderText(context: Context, text: String): String {
    val m = AiRenderLabels.map(text) ?: return text
    return context.getString(m.res, *RenderValues.args(context, m))
}

/** [text] in the UI language when [AiRenderLabels] knows it, otherwise unchanged. */
@Composable
fun localizedRenderText(text: String): String {
    val m = AiRenderLabels.map(text) ?: return text
    return stringResource(m.res, *RenderValues.args(LocalContext.current, m))
}

/** A metadata chip value ([label] is the English protocol label) in the UI locale. */
@Composable
fun localizedMetadataValue(label: String, value: String): String =
    RenderValues.metadataValue(LocalContext.current, label, value)
