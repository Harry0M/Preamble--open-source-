package com.theblankstate.preamble.ui.screens

import com.theblankstate.preamble.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiRenderLabelsTest {

    private fun assertMaps(input: String, res: Int, vararg args: String) {
        assertEquals(input, RenderText(res, args.toList()), AiRenderLabels.map(input))
    }

    @Test
    fun fixedVocabularyMapsToItsOwnResource() {
        val expected = mapOf(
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
        for ((label, res) in expected) assertMaps(label, res)
        assertEquals(expected.size, expected.values.toSet().size)
    }

    @Test
    fun taskSubtitleGrammarKeepsItsArgumentsInOrder() {
        assertMaps("Added for 2025-03-04", R.string.ai_card_added_d, "2025-03-04")
        assertMaps("Added at 09:30", R.string.ai_card_added_t, "09:30")
        assertMaps("Added tagged Work", R.string.ai_card_added_g, "Work")
        assertMaps("Added for 2025-03-04 at 09:30", R.string.ai_card_added_dt, "2025-03-04", "09:30")
        assertMaps("Added for 2025-03-04 tagged Work", R.string.ai_card_added_dg, "2025-03-04", "Work")
        assertMaps("Added at 09:30 tagged Work|Health", R.string.ai_card_added_tg, "09:30", "Work|Health")
        assertMaps(
            "Added for 2025-03-04 at 09:30 tagged Work",
            R.string.ai_card_added_dtg, "2025-03-04", "09:30", "Work",
        )
        assertMaps("Reminder set for 2025-03-04", R.string.ai_card_reminder_d, "2025-03-04")
        assertMaps("Reminder set at 18:00", R.string.ai_card_reminder_t, "18:00")
        assertMaps("Reminder set for 2025-03-04 at 18:00", R.string.ai_card_reminder_dt, "2025-03-04", "18:00")
        assertMaps("Reminder set tagged Home", R.string.ai_card_reminder_g, "Home")
        assertMaps("Reminder set for 2025-03-04 tagged Home", R.string.ai_card_reminder_dg, "2025-03-04", "Home")
        assertMaps("Reminder set at 18:00 tagged Home", R.string.ai_card_reminder_tg, "18:00", "Home")
        assertMaps(
            "Reminder set for 2025-03-04 at 18:00 tagged Home",
            R.string.ai_card_reminder_dtg, "2025-03-04", "18:00", "Home",
        )
        assertMaps("Tasks for 2025-03-04", R.string.ai_card_tasks_for, "2025-03-04")
    }

    @Test
    fun taskToolsResultSentencesMapToResources() {
        assertMaps("Task \"Buy milk\" added successfully", R.string.ai_tool_task_added, "Buy milk")
        assertMaps(
            "Task \"Buy milk\" added successfully for 2025-03-04 [Priority 2]",
            R.string.ai_tool_task_added_details, "Buy milk", "for 2025-03-04 [Priority 2]",
        )
        assertMaps("Task \"Buy milk\" modified successfully", R.string.ai_tool_task_modified, "Buy milk")
        assertMaps("Task \"Buy milk\" deleted successfully", R.string.ai_tool_task_deleted, "Buy milk")
        assertMaps("Task \"Buy milk\" marked as completed ✓", R.string.ai_tool_task_completed, "Buy milk")
        assertMaps("No task found matching \"gym\"", R.string.ai_tool_no_task_found, "gym")
        assertMaps("Reminder set: \"Call mom\" at 18:00 today", R.string.ai_tool_reminder_today, "Call mom", "18:00")
        assertMaps(
            "Reminder set: \"Call mom\" at 18:00 on 2025-03-04",
            R.string.ai_tool_reminder_on, "Call mom", "18:00", "2025-03-04",
        )
        assertMaps("No tasks for 2025-03-04", R.string.ai_tool_no_tasks_for, "2025-03-04")
        assertMaps("Error: title is required", R.string.ai_tool_err_title_required)
        assertMaps("Error: target_title is required", R.string.ai_tool_err_title_required)
        assertMaps("Error: time is required", R.string.ai_tool_err_time_required)
        assertMaps(
            "Error: invalid date format 'tomorrow', expected YYYY-MM-DD",
            R.string.ai_tool_err_invalid_date, "tomorrow",
        )
        assertMaps("Error: invalid time format '7pm', expected HH:mm", R.string.ai_tool_err_invalid_time, "7pm")
        assertMaps("Error: tool failed", R.string.ai_tool_error, "tool failed")
    }

    @Test
    fun anythingElseIsShownAsWritten() {
        assertNull(AiRenderLabels.map(null))
        assertNull(AiRenderLabels.map(""))
        assertNull(AiRenderLabels.map("Buy milk"))
        assertNull(AiRenderLabels.map("Here is your plan for today."))
        assertNull(AiRenderLabels.map("Get tasks range"))
        assertNull(AiRenderLabels.map("Added some notes"))
    }
}
