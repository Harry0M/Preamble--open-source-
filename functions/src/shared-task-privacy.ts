/**
 * shared-task-privacy.ts — calendar-only task fields that must never be
 * shared with collaborators.
 *
 * Builds v12 to v17 copy the whole local task into collaborativeTasks/{id}.task,
 * including fields imported from the owner's Google Calendar (location,
 * meeting link, attendees, attachments...). The triggers in
 * social-notifications.ts delete these keys from the shared document.
 *
 * Keep this list in sync with TaskProjection.CALENDAR_ONLY_FIELDS in
 * app/src/main/java/com/theblankstate/preamble/collab/TaskProjection.kt.
 * None of these keys is in MEMBER_RELEVANT_TASK_KEYS (notifications/logic.ts),
 * so stripping them never sends a "task changed" push.
 */
export const CALENDAR_ONLY_TASK_FIELDS = [
  "location",
  "meetingLink",
  "attendeesJson",
  "organizerJson",
  "attachmentsJson",
  "conferencePhone",
  "htmlLink",
  "googleCalendarId",
  "webViewLink",
  "taskLinksJson",
] as const;

/** The calendar-only keys present on a shared task payload (even when null). */
export function calendarFieldsPresent(task: unknown): string[] {
  if (!task || typeof task !== "object" || Array.isArray(task)) return [];
  return CALENDAR_ONLY_TASK_FIELDS.filter((key) =>
    Object.prototype.hasOwnProperty.call(task, key)
  );
}
