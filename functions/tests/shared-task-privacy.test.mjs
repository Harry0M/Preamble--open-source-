import assert from "node:assert/strict";
import test from "node:test";
import { CALENDAR_ONLY_TASK_FIELDS, calendarFieldsPresent } from "../lib/shared-task-privacy.js";
import { MEMBER_RELEVANT_TASK_KEYS } from "../lib/notifications/logic.js";

test("calendarFieldsPresent lists the calendar-only keys on a task, including null ones", () => {
  assert.deepEqual(
    calendarFieldsPresent({ title: "Standup", location: "Room 4", meetingLink: null, attendeesJson: "[]" }),
    ["location", "meetingLink", "attendeesJson"]
  );
  assert.deepEqual(calendarFieldsPresent({ title: "Plain", description: "No calendar data" }), []);
  assert.deepEqual(calendarFieldsPresent(null), []);
  assert.deepEqual(calendarFieldsPresent([]), []);
  const all = Object.fromEntries(CALENDAR_ONLY_TASK_FIELDS.map((key) => [key, "x"]));
  assert.deepEqual(calendarFieldsPresent(all), [...CALENDAR_ONLY_TASK_FIELDS]);
});

test("stripping calendar-only keys never counts as a member-relevant change", () => {
  for (const key of CALENDAR_ONLY_TASK_FIELDS) {
    assert.equal(MEMBER_RELEVANT_TASK_KEYS.includes(key), false, key);
  }
});
