package com.theblankstate.preamble.ai

import com.theblankstate.preamble.data.Task

/**
 * Which tasks may be sent to the AI providers.
 *
 * Items imported from Google Calendar or Google Tasks stay out of every AI
 * request (chat, task parsing, tool results, task context and Plan my day's
 * schedulable list). Plan my day still sends the start and end times of fixed
 * items, with no titles, so it can plan around meetings.
 */
object AiContextPolicy {
    fun eligible(task: Task): Boolean = !task.isCalendarEvent && !task.isGoogleTask

    fun filter(tasks: List<Task>): List<Task> = tasks.filter(::eligible)
}
