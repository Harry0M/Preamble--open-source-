import assert from "node:assert/strict";
import test from "node:test";
import {
  ABUSE_REPORTS_PER_DAY,
  AI_REPORTS_PER_DAY,
  bumpCounter,
  dayKeyUtc,
  parseAbuseReportInput,
  parseAiReportInput,
  parseBlockInput,
} from "../lib/safety-policy.js";

test("dayKeyUtc uses the UTC calendar day", () => {
  assert.equal(dayKeyUtc(Date.UTC(2026, 5, 22, 23, 59, 59)), "2026-06-22");
  assert.equal(dayKeyUtc(new Date(Date.UTC(2026, 5, 23, 0, 0, 0))), "2026-06-23");
});

test("bumpCounter counts per kind, resets on a new day and stops at the limit", () => {
  assert.deepEqual(bumpCounter(undefined, "2026-06-22", "abuse", 20), { dayKey: "2026-06-22", abuse: 1, ai: 0 });
  assert.deepEqual(
    bumpCounter({ dayKey: "2026-06-22", abuse: 3, ai: 7 }, "2026-06-22", "ai", 30),
    { dayKey: "2026-06-22", abuse: 3, ai: 8 }
  );
  assert.deepEqual(
    bumpCounter({ dayKey: "2026-06-21", abuse: 20, ai: 30 }, "2026-06-22", "abuse", 20),
    { dayKey: "2026-06-22", abuse: 1, ai: 0 }
  );
  let counter;
  for (let i = 0; i < ABUSE_REPORTS_PER_DAY; i += 1) {
    counter = bumpCounter(counter, "2026-06-22", "abuse", ABUSE_REPORTS_PER_DAY);
    assert.notEqual(counter, null);
  }
  assert.equal(bumpCounter(counter, "2026-06-22", "abuse", ABUSE_REPORTS_PER_DAY), null);
  assert.equal(bumpCounter({ dayKey: "2026-06-22", ai: AI_REPORTS_PER_DAY }, "2026-06-22", "ai", AI_REPORTS_PER_DAY), null);
});

test("parseBlockInput rejects blank, self and non-boolean input", () => {
  assert.deepEqual(parseBlockInput({ targetUid: " bob ", blocked: true }, "alice"), {
    ok: true,
    value: { targetUid: "bob", blocked: true },
  });
  assert.equal(parseBlockInput({ targetUid: "  ", blocked: true }, "alice").ok, false);
  assert.equal(parseBlockInput({ targetUid: "alice", blocked: true }, "alice").ok, false);
  assert.equal(parseBlockInput({ targetUid: "bob", blocked: "yes" }, "alice").ok, false);
  assert.equal(parseBlockInput(null, "alice").ok, false);
});

test("parseAbuseReportInput validates context, reason and caps details", () => {
  const ok = parseAbuseReportInput(
    { reportedUid: "bob", contextType: "shared_task", contextId: " t1 ", reason: "spam", details: ` ${"x".repeat(1500)} `, alsoBlock: true },
    "alice"
  );
  assert.equal(ok.ok, true);
  assert.equal(ok.value.contextId, "t1");
  assert.equal(ok.value.details.length, 1000);
  assert.equal(ok.value.alsoBlock, true);

  const friend = parseAbuseReportInput({ reportedUid: "bob", contextType: "friend", reason: "other" }, "alice");
  assert.deepEqual(friend, {
    ok: true,
    value: { reportedUid: "bob", contextType: "friend", contextId: null, reason: "other", details: "", alsoBlock: false },
  });

  assert.equal(parseAbuseReportInput({ reportedUid: "bob", contextType: "circle", reason: "spam" }, "alice").ok, false);
  assert.equal(parseAbuseReportInput({ reportedUid: "bob", contextType: "chat", reason: "spam" }, "alice").ok, false);
  assert.equal(parseAbuseReportInput({ reportedUid: "bob", contextType: "friend", reason: "rude" }, "alice").ok, false);
  assert.equal(parseAbuseReportInput({ reportedUid: "alice", contextType: "friend", reason: "spam" }, "alice").ok, false);
  assert.equal(parseAbuseReportInput({ contextType: "friend", reason: "spam" }, "alice").ok, false);
});

test("parseAiReportInput requires ids, response text and a known reason", () => {
  const ok = parseAiReportInput({
    conversationId: "c1",
    messageId: "m1",
    responseText: ` ${"r".repeat(9000)} `,
    promptText: "p".repeat(3000),
    model: "gemini",
    reason: "false",
    appVersionCode: 17,
  });
  assert.equal(ok.ok, true);
  assert.equal(ok.value.responseText.length, 8000);
  assert.equal(ok.value.promptText.length, 2000);
  assert.equal(ok.value.model, "gemini");
  assert.equal(ok.value.details, "");
  assert.equal(ok.value.appVersionCode, 17);

  const minimal = parseAiReportInput({ conversationId: "c1", messageId: "m1", responseText: "hi", reason: "other" });
  assert.equal(minimal.value.promptText, null);
  assert.equal(minimal.value.model, null);
  assert.equal(minimal.value.appVersionCode, null);

  assert.equal(parseAiReportInput({ conversationId: "c1", messageId: "m1", responseText: "  ", reason: "other" }).ok, false);
  assert.equal(parseAiReportInput({ conversationId: "", messageId: "m1", responseText: "hi", reason: "other" }).ok, false);
  assert.equal(parseAiReportInput({ conversationId: "c1", messageId: "m1", responseText: "hi", reason: "spam" }).ok, false);
  assert.equal(parseAiReportInput({ conversationId: "c1", messageId: "m1", responseText: "hi", reason: "other", appVersionCode: "17" }).ok, false);
});
