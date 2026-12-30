// The daily retention sweep (plan.md Contracts › Retention sweep), run in this
// process against the emulators with a fixed clock. The functions' own
// firebase-admin (loaded through functions/package.json) gets a default app,
// which is what runRetentionSweep and runAccountDeletion use for Auth and
// Storage. Background triggers stay off, so only the sweep acts on the seeds.
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { after, before, test } from "node:test";
import { adminAuth, adminDb, closeAll, PROJECT_ID, reset, setBackgroundTriggers } from "./helpers.mjs";

// deleteRevenueCatCustomer must answer skipped_emulator here and never reach
// RevenueCat; any request to it is counted and refused.
process.env.FUNCTIONS_EMULATOR = "true";
const realFetch = globalThis.fetch;
let revenueCatRequests = 0;
globalThis.fetch = (input, init) => {
  if (String(input?.url ?? input).includes("api.revenuecat.com")) {
    revenueCatRequests++;
    return Promise.reject(new Error("RevenueCat must not be called from tests"));
  }
  return realFetch(input, init);
};

const requireFromFunctions = createRequire(new URL("../functions/package.json", import.meta.url));
const { initializeApp, deleteApp } = requireFromFunctions("firebase-admin/app");
const { getFirestore } = requireFromFunctions("firebase-admin/firestore");
const { getStorage } = requireFromFunctions("firebase-admin/storage");
const defaultApp = initializeApp({ projectId: PROJECT_ID, storageBucket: `${PROJECT_ID}.appspot.com` });
const { runRetentionSweep } = await import("../functions/lib/retention.js");

const db = getFirestore(defaultApp, "preamble");
const bucket = getStorage(defaultApp).bucket();

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;
const RETENTION_MS = 180 * DAY;
const now = Date.UTC(2027, 5, 1, 3, 30); // the fake "now" of this sweep

function deletionRecord(uid, overrides = {}) {
  return {
    uid,
    email: `${uid}@example.com`,
    displayName: `Name ${uid}`,
    preambleId: `${uid.toUpperCase()}ID`,
    accountCreatedAt: now - 400 * DAY,
    requestedAt: now - 30 * DAY,
    deletedAt: now - 30 * DAY,
    source: "in_app",
    requestEmail: null,
    requestedBy: null,
    status: "completed",
    steps: { revenuecat: "deleted", auth: "deleted" },
    attempts: 1,
    lastError: null,
    needsRevenueCatRetry: false,
    purgeAtMs: now + 150 * DAY,
    updatedAt: now - 30 * DAY,
    ...overrides,
  };
}

const failedRun = { status: "failed", deletedAt: null, purgeAtMs: null, lastError: "sharedTasks: boom" };

const oldAttachment = "users/p7/problem_reports/r7-old/media/a.jpg";
const recentAttachment = "users/p7/problem_reports/r7-recent/media/b.jpg";

const seeds = {
  // R1
  "deletedAccounts/r1-expired": deletionRecord("r1-expired", { purgeAtMs: now - 1000 }),
  "deletedAccounts/r1-live": deletionRecord("r1-live", { purgeAtMs: now + 10 * DAY }),
  // R2: a failed run with data left; a run that died after Auth was deleted;
  // a failure too recent to retry; one out of attempts.
  "deletedAccounts/r2-failed": deletionRecord("r2-failed", { ...failedRun, updatedAt: now - 20 * MINUTE }),
  "users/r2-failed": { uid: "r2-failed", name: "Name r2-failed" },
  "tasks/r2-task": { uid: "r2-failed", title: "Left behind" },
  "deletedAccounts/r2-crashed": deletionRecord("r2-crashed", {
    ...failedRun,
    status: "in_progress",
    lastError: null,
    updatedAt: now - HOUR,
  }),
  "deletedAccounts/r2-recent": deletionRecord("r2-recent", { ...failedRun, updatedAt: now - 5 * MINUTE }),
  "deletedAccounts/r2-exhausted": deletionRecord("r2-exhausted", { ...failedRun, attempts: 10, updatedAt: now - 2 * HOUR }),
  // R3: a profile written again after the deletion, and a clean record.
  "deletedAccounts/r3-back": deletionRecord("r3-back"),
  "users/r3-back": { is_premium: false, revenuecat_event_at: now - DAY },
  "deletedAccounts/r3-clean": deletionRecord("r3-clean"),
  // R4
  "deletedAccounts/r4-rc": deletionRecord("r4-rc", { needsRevenueCatRetry: true, steps: { revenuecat: "failed", auth: "deleted" } }),
  // R5: a request the trigger missed, and a fresh one.
  "deletionRequests/r5-stale": {
    uid: "r5-stale",
    source: "email",
    requestEmail: "r5@example.com",
    requestedBy: "admin@example.com",
    requestedAt: now - 2 * HOUR,
  },
  "users/r5-stale": { uid: "r5-stale", name: "Stale request", preambleId: "R5ID" },
  "deletionRequests/r5-fresh": {
    uid: "r5-fresh",
    source: "email",
    requestEmail: "fresh@example.com",
    requestedBy: "admin@example.com",
    requestedAt: now - 10 * MINUTE,
  },
  "users/r5-fresh": { uid: "r5-fresh", name: "Fresh request" },
  // R6
  "abuseReports/r6-due": { reportedUid: "x", status: "open", purgeAtMs: now - 1 },
  "abuseReports/r6-later": { reportedUid: "x", status: "open", purgeAtMs: now + DAY },
  "abuseReports/r6-open": { reportedUid: "x", status: "open", purgeAtMs: null },
  // R7
  "problemReports/r7-old": {
    uid: "p7",
    status: "resolved",
    resolvedAt: now - 366 * DAY,
    updatedAt: now - 366 * DAY,
    attachments: [{ name: "a.jpg", contentType: "image/jpeg", sizeBytes: 5, storagePath: oldAttachment }],
  },
  "problemReportGates/p7": { uid: "p7", activeReportId: "r7-old", status: "resolved" },
  "problemReports/r7-legacy": { uid: "p8", status: "resolved", statusUpdatedAt: now - 400 * DAY, updatedAt: now - 400 * DAY },
  "problemReports/r7-recent": {
    uid: "p7",
    status: "resolved",
    resolvedAt: now - 10 * DAY,
    attachments: [{ name: "b.jpg", contentType: "image/jpeg", sizeBytes: 5, storagePath: recentAttachment }],
  },
  "problemReports/r7-open": { uid: "p9", status: "open", updatedAt: now - 500 * DAY },
  // R8
  "aiResponseReports/r8-old": { reporterUid: "x", status: "resolved", resolvedAt: now - 366 * DAY },
  "aiResponseReports/r8-recent": { reporterUid: "x", status: "resolved", resolvedAt: now - 10 * DAY },
  "aiResponseReports/r8-open": { reporterUid: "x", status: "open", resolvedAt: null, createdAt: now - 500 * DAY },
  // R9
  "student_otp/r9-old": { uid: "r9-old", email: "old@uni.example.edu", sentAtMs: now - 25 * HOUR },
  "student_otp/r9-new": { uid: "r9-new", email: "new@uni.example.edu", sentAtMs: now - HOUR },
};

const read = async (docPath) => (await adminDb.doc(docPath).get()).data() ?? null;
const exists = async (docPath) => (await adminDb.doc(docPath).get()).exists;

async function authExists(uid) {
  try {
    await adminAuth.getUser(uid);
    return true;
  } catch (err) {
    if (err.code === "auth/user-not-found") return false;
    throw err;
  }
}

let counts;

before(async () => {
  await reset();
  await setBackgroundTriggers(false);
  const batch = adminDb.batch();
  for (const [docPath, data] of Object.entries(seeds)) batch.set(adminDb.doc(docPath), data);
  await batch.commit();
  await adminAuth.createUser({ uid: "r2-failed", email: "r2-failed@example.com", displayName: "Name r2-failed" });
  await adminAuth.createUser({ uid: "r5-stale", email: "r5-stale@example.com", displayName: "Stale request" });
  await adminAuth.createUser({ uid: "r5-fresh", email: "r5-fresh@example.com" });
  for (const name of [oldAttachment, recentAttachment]) {
    await bucket.file(name).save(Buffer.from("media"), { resumable: false, contentType: "image/jpeg" });
  }
  counts = await runRetentionSweep({ db, bucket, now });
});

after(async () => {
  globalThis.fetch = realFetch;
  await setBackgroundTriggers(true);
  await deleteApp(defaultApp);
  await closeAll();
});

test("each rule acted on exactly the due documents, without calling RevenueCat", () => {
  assert.deepEqual(counts, { r1: 1, r2: 2, r3: 1, r4: 1, r5: 1, r6: 1, r7: 2, r8: 1, r9: 1 });
  assert.equal(revenueCatRequests, 0);
});

test("R1 purges expired deletion records and keeps the rest", async () => {
  assert.equal(await exists("deletedAccounts/r1-expired"), false);
  assert.equal((await read("deletedAccounts/r1-live")).status, "completed");
});

test("R2 reruns stale in-progress and failed deletions, keeping the recorded identity", async () => {
  const failed = await read("deletedAccounts/r2-failed");
  assert.equal(failed.status, "completed");
  assert.equal(failed.source, "retry");
  assert.equal(failed.attempts, 2);
  assert.equal(failed.lastError, null);
  assert.equal(failed.deletedAt, now);
  assert.equal(failed.purgeAtMs, now + RETENTION_MS);
  assert.equal(failed.steps.auth, "deleted");
  assert.equal(failed.email, "r2-failed@example.com"); // re-read from Auth
  assert.equal(await exists("users/r2-failed"), false);
  assert.equal(await exists("tasks/r2-task"), false);
  assert.equal(await authExists("r2-failed"), false);

  // No Auth user and no profile any more: the identity recorded earlier stays.
  const crashed = await read("deletedAccounts/r2-crashed");
  assert.equal(crashed.status, "completed");
  assert.equal(crashed.attempts, 2);
  assert.equal(crashed.steps.auth, "not_found");
  assert.equal(crashed.email, "r2-crashed@example.com");
  assert.equal(crashed.displayName, "Name r2-crashed");
  assert.equal(crashed.preambleId, "R2-CRASHEDID");
  assert.equal(crashed.accountCreatedAt, now - 400 * DAY);

  for (const uid of ["r2-recent", "r2-exhausted"]) {
    const untouched = await read(`deletedAccounts/${uid}`);
    assert.equal(untouched.status, "failed", uid);
    assert.equal(untouched.attempts, seeds[`deletedAccounts/${uid}`].attempts, uid);
    assert.equal(untouched.source, "in_app", uid);
  }
});

test("R3 re-applies a completed deletion whose profile came back", async () => {
  assert.equal(await exists("users/r3-back"), false);
  const back = await read("deletedAccounts/r3-back");
  assert.equal(back.status, "completed");
  assert.equal(back.source, "reapply");
  assert.equal(back.attempts, 2);
  assert.equal(back.email, "r3-back@example.com");
  assert.equal(back.purgeAtMs, now + RETENTION_MS);

  const clean = await read("deletedAccounts/r3-clean");
  assert.equal(clean.attempts, 1);
  assert.equal(clean.source, "in_app");
});

test("R4 retries RevenueCat and keeps the flag unless the customer is confirmed gone", async () => {
  const record = await read("deletedAccounts/r4-rc");
  assert.equal(record.steps.revenuecat, "skipped_emulator");
  assert.equal(record.needsRevenueCatRetry, true);
  assert.equal(record.updatedAt, now);
});

test("R5 processes a deletion request the trigger missed", async () => {
  assert.equal(await exists("deletionRequests/r5-stale"), false);
  const record = await read("deletedAccounts/r5-stale");
  assert.equal(record.status, "completed");
  assert.equal(record.source, "email");
  assert.equal(record.requestEmail, "r5@example.com");
  assert.equal(record.requestedBy, "admin@example.com");
  assert.equal(await exists("users/r5-stale"), false);
  assert.equal(await authExists("r5-stale"), false);

  assert.equal(await exists("deletionRequests/r5-fresh"), true);
  assert.equal(await exists("deletedAccounts/r5-fresh"), false);
  assert.equal(await exists("users/r5-fresh"), true);
  assert.equal(await authExists("r5-fresh"), true);
});

test("R6 purges abuse reports whose purge date has passed", async () => {
  assert.equal(await exists("abuseReports/r6-due"), false);
  assert.equal(await exists("abuseReports/r6-later"), true);
  assert.equal(await exists("abuseReports/r6-open"), true);
});

test("R7 purges problem reports resolved over 365 days ago, with attachments and gate", async () => {
  assert.equal(await exists("problemReports/r7-old"), false);
  assert.equal(await exists("problemReportGates/p7"), false);
  assert.equal((await bucket.file(oldAttachment).exists())[0], false);
  assert.equal(await exists("problemReports/r7-legacy"), false);

  assert.equal(await exists("problemReports/r7-recent"), true);
  assert.equal((await bucket.file(recentAttachment).exists())[0], true);
  assert.equal(await exists("problemReports/r7-open"), true);
});

test("R8 purges AI-response reports resolved over 365 days ago", async () => {
  assert.equal(await exists("aiResponseReports/r8-old"), false);
  assert.equal(await exists("aiResponseReports/r8-recent"), true);
  assert.equal(await exists("aiResponseReports/r8-open"), true);
});

test("R9 purges OTP records sent more than 24 h ago", async () => {
  assert.equal(await exists("student_otp/r9-old"), false);
  assert.equal(await exists("student_otp/r9-new"), true);
});
