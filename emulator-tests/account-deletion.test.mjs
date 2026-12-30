// End-to-end proof of server-side account deletion (plan.md Contracts ›
// Deletion map). User A, with counterparts B, C and D, deletes their account
// through the deleteAccount callable. Every location the map names is then
// checked: removed, anonymised or kept as documented. The checks are printed
// and written as a "location | expected | result" table to
// $DELETION_MATRIX_OUT (default ./deletion-matrix.md, which is gitignored).
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { after, before, test } from "node:test";
import { hashEmail } from "../functions/lib/student-policy.js";
import {
  adminAuth,
  adminBucket,
  adminDb,
  callFn,
  closeAll,
  idTokenFor,
  reset,
  seedUser,
  setBackgroundTriggers,
  sleep,
  waitFor,
} from "./helpers.mjs";

const DAY_MS = 86_400_000;
const RETENTION_MS = 180 * DAY_MS;
const MATRIX_OUT =
  process.env.DELETION_MATRIX_OUT || fileURLToPath(new URL("./deletion-matrix.md", import.meta.url));
const seededAt = Date.now();

const mailbox = {
  claimed: "asha@uni.example.edu", // users/A.student_email, claimed by A
  pending: "asha.new@uni.example.edu", // student_otp/A.email
  older: "asha.old@uni.example.edu", // an older claim by A, found only by uid
  other: "bilal@uni.example.edu", // B's claim
};
const hashOf = Object.fromEntries(Object.entries(mailbox).map(([key, email]) => [key, hashEmail(email)]));

const files = {
  reportMedia: "users/A/problem_reports/r1/media/photo.jpg",
  taskMedia: "users/A/tasks/t1/media/clip.mp4",
  othersMedia: "users/B/tasks/t1/media/photo.jpg",
};

const ids = (list) => Object.fromEntries(list.map((uid) => [uid, true]));

function sharedTask(taskId, adminUid, memberUids, extra = {}) {
  return {
    schemaVersion: 2,
    taskId,
    adminUid,
    adminName: adminUid,
    memberUids,
    assigneeUids: memberUids.filter((uid) => uid !== adminUid),
    memberUidMap: ids(memberUids),
    memberStates: Object.fromEntries(
      memberUids.map((uid) => [
        uid,
        {
          uid,
          name: uid,
          role: uid === adminUid ? "admin" : "member",
          status: uid === adminUid ? "accepted" : "pending",
          isCompleted: false,
          completedTimestamp: null,
          assignedTimestamp: seededAt,
        },
      ])
    ),
    task: {
      title: `Shared ${taskId}`,
      createdDate: "2026-06-22",
      createdTimestamp: seededAt,
      updatedTimestamp: seededAt,
      subtasksJson: "[]",
    },
    createdAt: seededAt,
    updatedAt: seededAt,
    ...extra,
  };
}

function circle(circleId, adminUid, memberUids) {
  return {
    circleId,
    adminUid,
    name: `Circle ${circleId}`,
    memberUids,
    memberUidMap: ids(memberUids),
    memberStates: Object.fromEntries(memberUids.map((uid) => [uid, { uid, name: uid, status: "active" }])),
    createdAt: seededAt,
    updatedAt: seededAt,
  };
}

function circleTask(circleId, authorUid, memberUids, extra = {}) {
  return {
    circleId,
    authorUid,
    title: "Circle task",
    isCompleted: false,
    completedBy: null,
    completedAt: null,
    memberUidMap: ids(memberUids),
    createdAt: seededAt,
    updatedAt: seededAt,
    ...extra,
  };
}

const friend = (uid) => ({ uid, name: uid, preambleId: `${uid}ID`, addedAt: seededAt, productivityPoints: 0 });
const invite = (senderUid, targetUid) => ({
  id: senderUid,
  senderUid,
  targetUid,
  senderName: senderUid,
  senderPreambleId: `${senderUid}ID`,
  timestamp: seededAt,
});

function abuseReport(reporterUid, reportedUid) {
  return {
    reporterUid,
    reporterName: `${reporterUid} name`,
    reporterEmail: `${reporterUid.toLowerCase()}@example.com`,
    reporterDeleted: false,
    reportedUid,
    reportedName: reportedUid,
    reportedPreambleId: `${reportedUid}ID`,
    contextType: "friend",
    contextId: null,
    contextSnapshot: null,
    reason: "harassment",
    details: "",
    alsoBlocked: false,
    status: "open",
    resolution: null,
    adminNote: "",
    createdAt: seededAt,
    updatedAt: seededAt,
    resolvedAt: null,
    reportedAccountDeletedAt: null,
    purgeAtMs: null,
  };
}

// Every location of the Deletion map, for A, plus the counterparts' own data.
const seeds = {
  // A's profile extras (seedUser wrote uid, name, preambleId AID, createdAt) and subcollections (row 25).
  "users/A/friends/B": friend("B"),
  "users/A/invites/C": invite("C", "A"),
  "users/A/outgoingInvites/D": { targetUid: "D" },
  "users/A/timer_sessions/s1": { sessionId: "s1", startedAt: seededAt, actualDurationCompleted: 60 },
  "users/A/assignedTasks/t1": { completed: false, dismissed: false },
  "users/A/ai_chat/c1": { title: "Chat" },
  "users/A/ai_chat/c1/messages/m1": { role: "user", content: "Plan my day" },
  "users/A/ai_memory/m1": { text: "Prefers mornings" },
  "users/A/ai_credits/balance": { credits: 3 },
  "users/A/blocked/D": { uid: "D", name: "D", preambleId: "DID", blockedAt: seededAt },
  "users/A/collaborativeTasks/legacy": { title: "Old per-user copy" },
  // Row 2: the friend's side of the friendship, plus leftovers between the two.
  "users/B/friends/A": friend("A"),
  "users/B/invites/A": invite("A", "B"),
  "users/B/outgoingInvites/A": { targetUid: "A" },
  "users/B/friends/C": friend("C"),
  // Row 3: C invited A. Row 4: A invited D.
  "users/C/outgoingInvites/A": { targetUid: "A" },
  "users/D/invites/A": invite("A", "D"),
  // Row 5: C blocked A. Row 6: A and B blocked D.
  "users/C/blocked/A": { uid: "A", name: "A", preambleId: "AID", blockedAt: seededAt },
  "blockedBy/A": { uids: ["C"], updatedAt: seededAt },
  "users/B/blocked/D": { uid: "D", name: "D", preambleId: "DID", blockedAt: seededAt },
  "blockedBy/D": { uids: ["A", "B"], updatedAt: seededAt },
  // Row 7: A's own shared task (with a nudge on it) and B's task that A is in.
  "collaborativeTasks/a-admin": sharedTask("a-admin", "A", ["A", "B", "D"]),
  "nudges/a-admin_B_D": { taskId: "a-admin", senderUid: "B", targetUid: "D", lastSentAt: seededAt },
  "collaborativeTasks/b-admin": sharedTask("b-admin", "B", ["B", "A", "C"], {
    reactions: { A: { emoji: "🎉" }, C: { emoji: "👍" } },
  }),
  // Row 8: nudges A sent and received, and one between others.
  "nudges/b-admin_A_C": { taskId: "b-admin", senderUid: "A", targetUid: "C", lastSentAt: seededAt },
  "nudges/b-admin_B_A": { taskId: "b-admin", senderUid: "B", targetUid: "A", lastSentAt: seededAt },
  "nudges/b-admin_B_C": { taskId: "b-admin", senderUid: "B", targetUid: "C", lastSentAt: seededAt },
  // Row 9: A's circle (with B's task in it) and B's circle that A is in.
  "circles/circle-a": circle("circle-a", "A", ["A", "B"]),
  "circleTasks/ct-a1": circleTask("circle-a", "B", ["A", "B"]),
  "circles/circle-b": circle("circle-b", "B", ["B", "A", "C"]),
  "circleTasks/ct-b1": circleTask("circle-b", "B", ["B", "A", "C"]),
  // Row 10: A's tasks in B's circle and in a circle A has already left.
  "circleTasks/ct-b-by-a": circleTask("circle-b", "A", ["B", "A", "C"]),
  "circles/circle-x": circle("circle-x", "B", ["B"]),
  "circleTasks/ct-x-by-a": circleTask("circle-x", "A", ["B"]),
  // Row 11: B's task that A completed.
  "circleTasks/ct-b-done-by-a": circleTask("circle-b", "B", ["B", "A", "C"], {
    isCompleted: true,
    completedBy: "A",
    completedAt: seededAt - 1000,
  }),
  // Row 12: the legacy root mirror, A's and B's.
  "tasks/A-t1": { uid: "A", title: "A's task" },
  "tagOverrides/A-tag": { uid: "A", tags: "work" },
  "deletedTasks/A-old": { uid: "A", taskId: "A-gone", deletedAt: seededAt - DAY_MS },
  "timer_sessions/A-s1": { uid: "A", startedAt: seededAt },
  "tasks/B-t1": { uid: "B", title: "B's task" },
  "deletedTasks/B-old": { uid: "B", taskId: "B-gone", deletedAt: seededAt - DAY_MS },
  // Row 13.
  "leaderboard/A": { uid: "A", totalPoints: 10 },
  "leaderboard/B": { uid: "B", totalPoints: 20 },
  // Row 14: A was referred by B; A referred C.
  "referrals/A": { referredUid: "A", referrerUid: "B", referrerPreambleId: "BID", state: "rewarded", attributedAt: seededAt },
  "referrals/C": { referredUid: "C", referrerUid: "A", referrerPreambleId: "AID", state: "pending", attributedAt: seededAt },
  // Row 15.
  "problemReports/r1": {
    uid: "A",
    userEmail: "a@example.com",
    userName: "Asha",
    title: "Crash",
    description: "It crashed",
    status: "open",
    attachments: [{ name: "photo.jpg", contentType: "image/jpeg", sizeBytes: 1, storagePath: files.reportMedia }],
    createdAt: seededAt,
    updatedAt: seededAt,
  },
  "problemReportGates/A": { uid: "A", activeReportId: "r1", status: "open", createdAt: seededAt, updatedAt: seededAt },
  "problemReports/B-r1": { uid: "B", title: "Bug", description: "B's report", status: "open", attachments: [] },
  // Row 16.
  "aiResponseReports/ai-a": { reporterUid: "A", responseText: "Bad answer", reason: "false", status: "open" },
  "aiResponseReports/ai-b": { reporterUid: "B", responseText: "Other answer", reason: "harmful", status: "open" },
  // Rows 17 and 18: A reported B; C reported A.
  "abuseReports/by-a": abuseReport("A", "B"),
  "abuseReports/about-a": abuseReport("C", "A"),
  // Row 19.
  "reportCounters/A": { dayKey: "2026-06-22", abuse: 1, ai: 1 },
  "reportCounters/C": { dayKey: "2026-06-22", abuse: 1, ai: 0 },
  // Row 20: A's verified mailbox, pending code, older claim; B's claim.
  [`student_emails/${hashOf.claimed}`]: { uid: "A", email: mailbox.claimed, domain: "uni.example.edu", claimedAtMs: seededAt },
  [`student_emails/${hashOf.older}`]: { uid: "A", email: mailbox.older, domain: "uni.example.edu", claimedAtMs: seededAt - DAY_MS },
  [`student_email_sends/${hashOf.claimed}`]: { dayKey: "2026-06-22", dailyCount: 1, lastSentAtMs: seededAt },
  [`student_email_sends/${hashOf.pending}`]: { dayKey: "2026-06-22", dailyCount: 1, lastSentAtMs: seededAt },
  [`student_email_sends/${hashOf.older}`]: { dayKey: "2026-06-21", dailyCount: 1, lastSentAtMs: seededAt - DAY_MS },
  "student_otp/A": { uid: "A", email: mailbox.pending, otpHash: "x", salt: "y", attempts: 0, sentAtMs: seededAt },
  [`student_emails/${hashOf.other}`]: { uid: "B", email: mailbox.other, domain: "uni.example.edu", claimedAtMs: seededAt },
  [`student_email_sends/${hashOf.other}`]: { dayKey: "2026-06-22", dailyCount: 1, lastSentAtMs: seededAt },
  // Row 21.
  "taskPushViolations/A_t9_1": { taskId: "t9", senderUid: "A", recipientUids: ["B"], refusal: "DAILY_LIMIT", at: seededAt },
  "taskPushViolations/B_t8_2": { taskId: "t8", senderUid: "B", recipientUids: ["A", "C"], refusal: "DAILY_LIMIT", at: seededAt },
  // Row 22.
  "user_groups/g1": { name: "Testers", manualUids: ["A", "B"], createdAt: seededAt },
  "notification_log/n-a": { title: "Hi A", targetType: "single", targetUid: "A", sentAt: seededAt },
  "notification_log/n-b": { title: "Hi B", targetType: "single", targetUid: "B", sentAt: seededAt },
  // Row 23.
  "admins/A": { email: "a@example.com" },
  // Row 24: an older Preamble ID that still points at A (AID comes from seedUser).
  "preambleIds/AOLD": { uid: "A" },
};

const rows = [];
const cell = (value) => String(value).replace(/\s+/g, " ").replace(/\|/g, "\\|").slice(0, 240);
const sameSet = (actual, expected) =>
  JSON.stringify([...(Array.isArray(actual) ? actual : [])].sort()) === JSON.stringify([...expected].sort());
const sameKeys = (map, expected) => sameSet(Object.keys(map && typeof map === "object" ? map : {}), expected);

function check(row, location, expected, ok, observed) {
  rows.push({ location: `(${row}) ${location}`, expected, result: ok ? "as expected" : `UNEXPECTED: ${observed}` });
}

async function read(docPath) {
  const snap = await adminDb.doc(docPath).get();
  return snap.exists ? snap.data() : null;
}

async function removed(row, docPath, label = docPath) {
  const data = await read(docPath);
  check(row, label, "removed", data === null, `still exists: ${JSON.stringify(data)}`);
}

async function kept(row, docPath, expected, predicate = () => true) {
  const data = await read(docPath);
  let ok = false;
  try {
    ok = data !== null && predicate(data) === true;
  } catch {
    ok = false;
  }
  check(row, docPath, expected, ok, data === null ? "missing" : JSON.stringify(data));
}

async function authExists(uid) {
  try {
    await adminAuth.getUser(uid);
    return true;
  } catch (err) {
    if (err.code === "auth/user-not-found") return false;
    throw err;
  }
}

async function fileExists(name) {
  const [exists] = await adminBucket.file(name).exists();
  return exists;
}

function writeMatrix() {
  const unexpected = rows.filter((row) => row.result !== "as expected").length;
  const lines = [
    "# Deletion matrix (emulator run)",
    "",
    `Written by emulator-tests/account-deletion.test.mjs on ${new Date().toISOString()}, against the auth, firestore, functions and storage emulators (project demo-preamble).`,
    "User A, with counterparts B, C and D, called deleteAccount({confirm: true}). The number in brackets is the row of plan.md Contracts › Deletion map.",
    "",
    "| location | expected | result |",
    "|---|---|---|",
    ...rows.map((row) => `| ${cell(row.location)} | ${cell(row.expected)} | ${cell(row.result)} |`),
    "",
    `${rows.length} checks, ${unexpected} unexpected.`,
    "",
  ];
  fs.mkdirSync(path.dirname(MATRIX_OUT), { recursive: true });
  fs.writeFileSync(MATRIX_OUT, lines.join("\n"));
  console.log(lines.join("\n"));
}

let tokenA;

before(async () => {
  await reset();
  // Seeds fire no trigger (task-push audits, circle propagation, referral checks).
  await setBackgroundTriggers(false);
  try {
    for (const [uid, name] of [["A", "Asha"], ["B", "Bilal"], ["C", "Chen"], ["D", "Dara"]]) {
      await seedUser(uid, name);
    }
    await adminDb.doc("users/A").set({ email: "a@example.com", student_email: mailbox.claimed }, { merge: true });
    const batch = adminDb.batch();
    for (const [docPath, data] of Object.entries(seeds)) batch.set(adminDb.doc(docPath), data);
    await batch.commit();
    for (const name of Object.values(files)) {
      await adminBucket.file(name).save(Buffer.from("media"), { resumable: false, contentType: "application/octet-stream" });
    }
  } finally {
    await setBackgroundTriggers(true);
  }
  // Turning triggers back on restarts the function workers, and a cold worker
  // can take many seconds. Warm up onTaskCreated and onTaskDeleted, so that
  // the tombstone check after the deletion sees the trigger's actual work.
  await adminDb.doc("tasks/warmup-task").set({ uid: "warmup-user", title: "Warm-up" });
  await adminDb.doc("tasks/warmup-task").delete();
  const warm = await waitFor(async () => (await adminDb.doc("deletedTasks/warmup-task").get()).exists, 90_000);
  assert.ok(warm, "onTaskDeleted wrote no tombstone for the warm-up task within 90 s");
  await adminDb.doc("deletedTasks/warmup-task").delete();
  tokenA = await idTokenFor("A");
});

after(closeAll);

test("deleteAccount refuses an unauthenticated or unconfirmed call", async () => {
  assert.equal((await callFn("deleteAccount", { confirm: true })).error?.status, "UNAUTHENTICATED");
  assert.equal((await callFn("deleteAccount", {}, tokenA)).error?.status, "FAILED_PRECONDITION");
  assert.equal((await callFn("deleteAccount", { confirm: "yes" }, tokenA)).error?.status, "FAILED_PRECONDITION");
  assert.equal((await adminDb.doc("deletedAccounts/A").get()).exists, false);
  assert.equal((await adminDb.doc("users/A").get()).exists, true);
});

test("deleteAccount removes, anonymises or keeps every Deletion-map location", async () => {
  const startedAt = Date.now();
  const { result, error } = await callFn("deleteAccount", { confirm: true }, tokenA);
  assert.equal(error, undefined, JSON.stringify(error));
  assert.deepEqual(result, { ok: true, revenuecat: "skipped_emulator" });

  // Let the triggers the deletion set off finish (onTaskDeleted,
  // onCirclesMembershipChanged and the shared-task triggers).
  await sleep(5000);

  // Control for row 12: onTaskDeleted still writes a tombstone for a live
  // account, so finding none for A below is the deletedAccounts guard at work.
  // The probe is deleted after A's tasks, so its tombstone also marks that the
  // trigger has worked through them.
  await adminDb.doc("tasks/probe-task").set({ uid: "probe-user", title: "Probe" });
  await adminDb.doc("tasks/probe-task").delete();
  const probeTombstone = await waitFor(async () => (await adminDb.doc("deletedTasks/probe-task").get()).exists, 90_000);

  // Rows 1, 27 and 29: the deletion record.
  const record = (await read("deletedAccounts/A")) ?? {};
  const json = JSON.stringify(record);
  check(1, "deletedAccounts/A identity", "uid, email, displayName, preambleId and accountCreatedAt recorded",
    record.uid === "A" && record.email === "a@example.com" && record.displayName === "Asha" &&
      record.preambleId === "AID" && typeof record.accountCreatedAt === "number" && record.accountCreatedAt > 0,
    json);
  check(29, "deletedAccounts/A status", "completed, source in_app, attempts 1, lastError null, no request fields",
    record.status === "completed" && record.source === "in_app" && record.attempts === 1 &&
      record.lastError === null && record.requestEmail === null && record.requestedBy === null,
    json);
  check(29, "deletedAccounts/A dates", "deletedAt set; purgeAtMs = deletedAt + 180 days",
    typeof record.deletedAt === "number" && record.deletedAt >= startedAt &&
      record.purgeAtMs === record.deletedAt + RETENTION_MS && typeof record.requestedAt === "number",
    json);
  const stepEntries = Object.entries(record.steps ?? {});
  const notDone = stepEntries.filter(([name, value]) => !["revenuecat", "auth"].includes(name) && value !== "done");
  check(29, "deletedAccounts/A steps", "rows 1-26 done",
    stepEntries.length >= 27 && notDone.length === 0,
    JSON.stringify(record.steps));
  check(27, "RevenueCat customer A", "skipped_emulator (never called outside production); needsRevenueCatRetry false",
    record.steps?.revenuecat === "skipped_emulator" && record.needsRevenueCatRetry === false,
    json);

  // Row 2.
  await removed(2, "users/B/friends/A");
  await removed(2, "users/B/invites/A");
  await removed(2, "users/B/outgoingInvites/A");
  await kept(2, "users/B/friends/C", "kept (B's other friendship)", (d) => d.uid === "C");
  // Rows 3 and 4.
  await removed(3, "users/C/outgoingInvites/A");
  await removed(4, "users/D/invites/A");
  // Rows 5 and 6.
  await removed(5, "users/C/blocked/A");
  await removed(5, "blockedBy/A");
  await kept(6, "blockedBy/D", "kept; uids without A", (d) => sameSet(d.uids, ["B"]));
  await kept(6, "users/B/blocked/D", "kept (B's own block)", (d) => d.uid === "D");
  // Row 7.
  await removed(7, "collaborativeTasks/a-admin", "collaborativeTasks/a-admin (A is admin)");
  await removed(7, "nudges/a-admin_B_D", "nudges/a-admin_B_D (on A's task)");
  await kept(7, "collaborativeTasks/b-admin",
    "kept; A gone from memberUids, assigneeUids, memberUidMap, memberStates, reactions",
    (d) => sameSet(d.memberUids, ["B", "C"]) && sameSet(d.assigneeUids, ["C"]) && sameKeys(d.memberUidMap, ["B", "C"]) &&
      sameKeys(d.memberStates, ["B", "C"]) && sameKeys(d.reactions, ["C"]) && d.adminUid === "B" &&
      d.task?.title === "Shared b-admin" && d.updatedAt > seededAt);
  // Row 8.
  await removed(8, "nudges/b-admin_A_C", "nudges/b-admin_A_C (sent by A)");
  await removed(8, "nudges/b-admin_B_A", "nudges/b-admin_B_A (sent to A)");
  await kept(8, "nudges/b-admin_B_C", "kept (between B and C)", (d) => d.senderUid === "B");
  // Row 9.
  await removed(9, "circles/circle-a", "circles/circle-a (A is admin)");
  await removed(9, "circleTasks/ct-a1", "circleTasks/ct-a1 (B's task in A's circle)");
  await kept(9, "circles/circle-b", "kept; A gone from memberUids, memberUidMap, memberStates",
    (d) => sameSet(d.memberUids, ["B", "C"]) && sameKeys(d.memberUidMap, ["B", "C"]) &&
      sameKeys(d.memberStates, ["B", "C"]) && d.adminUid === "B");
  await kept(9, "circleTasks/ct-b1", "kept; memberUidMap without A",
    (d) => sameKeys(d.memberUidMap, ["B", "C"]) && d.authorUid === "B");
  // Row 10.
  await removed(10, "circleTasks/ct-b-by-a", "circleTasks/ct-b-by-a (A's task in B's circle)");
  await removed(10, "circleTasks/ct-x-by-a", "circleTasks/ct-x-by-a (A's task in a circle A had left)");
  // Row 11.
  await kept(11, "circleTasks/ct-b-done-by-a", "kept; completedBy null, isCompleted and completedAt unchanged",
    (d) => d.completedBy === null && d.isCompleted === true && d.completedAt === seededAt - 1000);
  // Row 12.
  for (const docPath of ["tasks/A-t1", "tagOverrides/A-tag", "deletedTasks/A-old", "timer_sessions/A-s1"]) {
    await removed(12, docPath);
  }
  const tombstones = await adminDb.collection("deletedTasks").where("uid", "==", "A").get();
  check(12, "deletedTasks where uid == A, 5 s after the deletion", "none (onTaskDeleted skips a deleted account)",
    tombstones.empty, tombstones.docs.map((d) => d.id).join(", "));
  check(12, "deletedTasks/probe-task (control: a live account's task deleted afterwards)",
    "tombstone written, so onTaskDeleted does run", probeTombstone === true, "no tombstone within 90 s");
  await kept(12, "tasks/B-t1", "kept (B's task)", (d) => d.uid === "B");
  await kept(12, "deletedTasks/B-old", "kept (B's tombstone)", (d) => d.uid === "B");
  // Row 13.
  await removed(13, "leaderboard/A");
  await kept(13, "leaderboard/B", "kept", (d) => d.totalPoints === 20);
  // Row 14.
  await removed(14, "referrals/A", "referrals/A (A's own attribution)");
  await kept(14, "referrals/C", "kept; referrerUid deleted-account, referrerPreambleId removed, referrerDeletedAt set",
    (d) => d.referrerUid === "deleted-account" && !("referrerPreambleId" in d) &&
      typeof d.referrerDeletedAt === "number" && d.referredUid === "C" && d.state === "pending");
  // Row 15.
  await removed(15, "problemReports/r1");
  await removed(15, "problemReportGates/A");
  await kept(15, "problemReports/B-r1", "kept (B's report)", (d) => d.uid === "B");
  // Row 16.
  await removed(16, "aiResponseReports/ai-a");
  await kept(16, "aiResponseReports/ai-b", "kept (B's report)", (d) => d.reporterUid === "B");
  // Row 17.
  await kept(17, "abuseReports/by-a", "kept; reporterUid, reporterName, reporterEmail removed; reporterDeleted true",
    (d) => !("reporterUid" in d) && !("reporterName" in d) && !("reporterEmail" in d) &&
      d.reporterDeleted === true && typeof d.reporterDeletedAt === "number" &&
      d.reportedUid === "B" && d.reason === "harassment" && d.purgeAtMs === null);
  // Row 18.
  await kept(18, "abuseReports/about-a", "kept; reportedAccountDeletedAt set; purgeAtMs 180 days later",
    (d) => d.reporterUid === "C" && d.reportedUid === "A" && typeof d.reportedAccountDeletedAt === "number" &&
      d.reportedAccountDeletedAt >= startedAt && d.purgeAtMs === d.reportedAccountDeletedAt + RETENTION_MS);
  // Row 19.
  await removed(19, "reportCounters/A");
  await kept(19, "reportCounters/C", "kept", (d) => d.abuse === 1);
  // Row 20.
  await removed(20, "student_otp/A");
  await removed(20, `student_emails/${hashOf.claimed}`, "student_emails/<hash of users.student_email>");
  await removed(20, `student_emails/${hashOf.older}`, "student_emails/<hash of an older claim, found by uid>");
  await removed(20, `student_email_sends/${hashOf.claimed}`, "student_email_sends/<hash of users.student_email>");
  await removed(20, `student_email_sends/${hashOf.pending}`, "student_email_sends/<hash of student_otp.email>");
  await removed(20, `student_email_sends/${hashOf.older}`, "student_email_sends/<hash of the older claim>");
  await kept(20, `student_emails/${hashOf.other}`, "kept (B's claim)", (d) => d.uid === "B");
  await kept(20, `student_email_sends/${hashOf.other}`, "kept (B's mailbox budget)", (d) => d.dailyCount === 1);
  // Row 21.
  await removed(21, "taskPushViolations/A_t9_1", "taskPushViolations/A_t9_1 (A was the sender)");
  await kept(21, "taskPushViolations/B_t8_2", "kept; recipientUids without A", (d) => sameSet(d.recipientUids, ["C"]));
  // Row 22.
  await kept(22, "user_groups/g1", "kept; manualUids without A", (d) => sameSet(d.manualUids, ["B"]));
  await kept(22, "notification_log/n-a", "kept; targetUid null", (d) => d.targetUid === null && d.title === "Hi A");
  await kept(22, "notification_log/n-b", "kept (B's entry)", (d) => d.targetUid === "B");
  // Row 23.
  await removed(23, "admins/A");
  // Row 24.
  await removed(24, "preambleIds/AID", "preambleIds/AID (users.preambleId)");
  await removed(24, "preambleIds/AOLD", "preambleIds/AOLD (another entry with uid A)");
  await kept(24, "preambleIds/BID", "kept", (d) => d.uid === "B");
  // Row 25.
  await removed(25, "users/A");
  for (const docPath of Object.keys(seeds).filter((key) => key.startsWith("users/A/"))) {
    await removed(25, docPath);
  }
  // Row 26.
  for (const name of [files.reportMedia, files.taskMedia]) {
    check(26, `storage ${name}`, "removed", !(await fileExists(name)), "still exists");
  }
  check(26, `storage ${files.othersMedia}`, "kept (B's file)", await fileExists(files.othersMedia), "missing");
  // Row 28.
  check(28, "Firebase Auth user A", "removed (steps.auth deleted)",
    !(await authExists("A")) && record.steps?.auth === "deleted", `steps.auth=${record.steps?.auth}`);
  for (const uid of ["B", "C", "D"]) {
    check(28, `Firebase Auth user ${uid}`, "kept", await authExists(uid), "missing");
  }
  // B's own profile is untouched.
  await kept("-", "users/B", "kept (B's profile)", (d) => d.name === "Bilal" && d.preambleId === "BID");

  writeMatrix();
  assert.deepEqual(rows.filter((row) => row.result !== "as expected"), []);
});
