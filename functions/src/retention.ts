/**
 * retention.ts — the daily retention sweep (plan.md Contracts › Retention sweep).
 *
 *   R1 delete deletedAccounts records whose 180 days are over (purgeAtMs <= now).
 *   R2 rerun deletions left in_progress or failed for 15 min (fewer than 10 attempts).
 *   R3 re-apply a completed deletion when users/{uid} exists again (late write, backup restore).
 *   R4 retry the RevenueCat customer deletion where needsRevenueCatRetry is set.
 *   R5 process deletionRequests that onDeletionRequested missed (older than 1 h).
 *   R6 delete abuseReports whose purgeAtMs has passed.
 *   R7 delete problemReports resolved more than 365 days ago, with attachments and gate.
 *   R8 delete aiResponseReports resolved more than 365 days ago.
 *   R9 delete student_otp records sent more than 24 h ago.
 *
 * Queries filter on one field only, so no composite index is needed; the
 * remaining conditions are checked in memory. Each rule acts on at most 500
 * documents per run, and a failure in one rule does not stop the others.
 */
import { onSchedule } from "firebase-functions/v2/scheduler";
import { logger } from "firebase-functions/v2";
import { FieldPath, getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { processDeletionRequest, runAccountDeletion, type DeletionSource } from "./account-deletion";
import { deleteRevenueCatCustomer } from "./revenuecat-client";

type Db = FirebaseFirestore.Firestore;
type DocRef = FirebaseFirestore.DocumentReference;
type DocSnap = FirebaseFirestore.QueryDocumentSnapshot;
type Query = FirebaseFirestore.Query;
type Bucket = ReturnType<ReturnType<typeof getStorage>["bucket"]>;

const MINUTE_MS = 60_000;
const HOUR_MS = 60 * MINUTE_MS;
const DAY_MS = 24 * HOUR_MS;

const MAX_PER_RULE = 500;
const PAGE_SIZE = 500;
const GET_ALL_CHUNK = 100;
const RETRY_AFTER_MS = 15 * MINUTE_MS;
const MAX_ATTEMPTS = 10;
const MISSED_REQUEST_AFTER_MS = HOUR_MS;
const RESOLVED_REPORT_RETENTION_MS = 365 * DAY_MS;
const OTP_RECORD_RETENTION_MS = 24 * HOUR_MS;

/** Documents acted on per rule in one run. */
export interface RetentionCounts {
  r1: number;
  r2: number;
  r3: number;
  r4: number;
  r5: number;
  r6: number;
  r7: number;
  r8: number;
  r9: number;
}

function millis(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (value && typeof (value as { toMillis?: unknown }).toMillis === "function") {
    return (value as { toMillis: () => number }).toMillis();
  }
  return null;
}

function errorMessage(err: unknown): string {
  const message = (err as { message?: unknown } | null)?.message;
  return (typeof message === "string" && message ? message : String(err)).slice(0, 300);
}

/**
 * Pages through `query` by document id and returns up to `max` documents that
 * pass `keep`, so documents that fail the in-memory check cannot crowd out
 * later ones.
 */
async function collect(query: Query, keep: (doc: DocSnap) => boolean, max: number): Promise<DocSnap[]> {
  const found: DocSnap[] = [];
  const ordered = query.orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
  let cursor: DocSnap | undefined;
  while (found.length < max) {
    const page = await (cursor ? ordered.startAfter(cursor) : ordered).get();
    for (const doc of page.docs) {
      if (found.length < max && keep(doc)) found.push(doc);
    }
    if (page.size < PAGE_SIZE) break;
    cursor = page.docs[page.docs.length - 1];
  }
  return found;
}

/** Deletes `refs` with one BulkWriter and returns how many deletes succeeded. */
async function deleteDocs(db: Db, refs: DocRef[], rule: string): Promise<number> {
  if (refs.length === 0) return 0;
  const writer = db.bulkWriter();
  let deleted = 0;
  for (const ref of refs) {
    writer.delete(ref).then(
      () => {
        deleted++;
      },
      (err) => logger.error("retentionSweep: delete failed", { rule, path: ref.path, error: errorMessage(err) })
    );
  }
  await writer.close();
  return deleted;
}

/** Reruns the deletion of each uid in turn; returns how many runs finished (completed or failed). */
async function rerunDeletions(db: Db, uids: string[], source: DeletionSource, now: number, rule: string): Promise<number> {
  let finished = 0;
  for (const uid of uids) {
    try {
      const outcome = await runAccountDeletion(db, uid, { source, now });
      finished++;
      if (outcome.status === "failed") {
        logger.warn("retentionSweep: deletion still failing", { rule, uid, lastError: outcome.lastError });
      }
    } catch (err) {
      logger.error("retentionSweep: deletion rerun failed", { rule, uid, error: errorMessage(err) });
    }
  }
  return finished;
}

async function r1PurgeDeletionRecords(db: Db, now: number): Promise<number> {
  const due = await db.collection("deletedAccounts").where("purgeAtMs", "<=", now).limit(MAX_PER_RULE).get();
  return deleteDocs(db, due.docs.map((d) => d.ref), "R1");
}

async function r2RetryDeletions(db: Db, now: number): Promise<number> {
  const records = db.collection("deletedAccounts");
  const due: DocSnap[] = [];
  for (const status of ["in_progress", "failed"]) {
    due.push(
      ...(await collect(
        records.where("status", "==", status),
        (d) => (millis(d.get("updatedAt")) ?? 0) < now - RETRY_AFTER_MS && Number(d.get("attempts") || 0) < MAX_ATTEMPTS,
        MAX_PER_RULE - due.length
      ))
    );
  }
  return rerunDeletions(db, due.map((d) => d.id), "retry", now, "R2");
}

async function r3ReapplyDeletions(db: Db, now: number): Promise<number> {
  const completed = db.collection("deletedAccounts").where("status", "==", "completed")
    .orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
  const reappeared: string[] = [];
  let cursor: DocSnap | undefined;
  while (reappeared.length < MAX_PER_RULE) {
    const page = await (cursor ? completed.startAfter(cursor) : completed).get();
    for (let i = 0; i < page.docs.length; i += GET_ALL_CHUNK) {
      const chunk = page.docs.slice(i, i + GET_ALL_CHUNK);
      const profiles = await db.getAll(...chunk.map((record) => db.collection("users").doc(record.id)));
      profiles.forEach((profile, j) => {
        if (profile.exists && reappeared.length < MAX_PER_RULE) reappeared.push(chunk[j].id);
      });
    }
    if (page.size < PAGE_SIZE) break;
    cursor = page.docs[page.docs.length - 1];
  }
  return rerunDeletions(db, reappeared, "reapply", now, "R3");
}

async function r4RetryRevenueCat(db: Db, now: number): Promise<number> {
  const due = await db.collection("deletedAccounts").where("needsRevenueCatRetry", "==", true).limit(MAX_PER_RULE).get();
  let retried = 0;
  for (const record of due.docs) {
    try {
      const result = await deleteRevenueCatCustomer(record.id);
      // Only a confirmed deletion clears the flag; skipped and failed calls are retried tomorrow.
      const done = result === "deleted" || result === "not_found";
      await record.ref.update(
        new FieldPath("steps", "revenuecat"), result,
        "updatedAt", now,
        ...(done ? ["needsRevenueCatRetry", false] : [])
      );
      retried++;
    } catch (err) {
      logger.error("retentionSweep: RevenueCat retry failed", { rule: "R4", uid: record.id, error: errorMessage(err) });
    }
  }
  return retried;
}

async function r5ProcessMissedRequests(db: Db, now: number): Promise<number> {
  const due = await db.collection("deletionRequests")
    .where("requestedAt", "<=", now - MISSED_REQUEST_AFTER_MS).limit(MAX_PER_RULE).get();
  let processed = 0;
  for (const request of due.docs) {
    try {
      await processDeletionRequest(db, request.id, request.data(), now);
      processed++;
    } catch (err) {
      logger.error("retentionSweep: deletion request failed", { rule: "R5", uid: request.id, error: errorMessage(err) });
    }
  }
  return processed;
}

async function r6PurgeAbuseReports(db: Db, now: number): Promise<number> {
  const due = await db.collection("abuseReports").where("purgeAtMs", "<=", now).limit(MAX_PER_RULE).get();
  return deleteDocs(db, due.docs.map((d) => d.ref), "R6");
}

async function r7PurgeProblemReports(db: Db, bucket: Bucket, now: number): Promise<number> {
  const cutoff = now - RESOLVED_REPORT_RETENTION_MS;
  const due = await collect(
    db.collection("problemReports").where("status", "==", "resolved"),
    (d) => {
      const resolvedAt = millis(d.get("resolvedAt")) ?? millis(d.get("statusUpdatedAt")) ?? millis(d.get("updatedAt"));
      return resolvedAt !== null && resolvedAt <= cutoff;
    },
    MAX_PER_RULE
  );
  let purged = 0;
  for (const report of due) {
    try {
      const attachments: unknown[] = Array.isArray(report.get("attachments")) ? report.get("attachments") : [];
      for (const attachment of attachments) {
        const storagePath = (attachment as { storagePath?: unknown } | null)?.storagePath;
        if (typeof storagePath === "string" && storagePath) {
          await bucket.file(storagePath).delete({ ignoreNotFound: true });
        }
      }
      const uid = report.get("uid");
      if (typeof uid === "string" && uid && !uid.includes("/")) {
        const gate = await db.collection("problemReportGates").doc(uid).get();
        if (gate.exists && gate.get("activeReportId") === report.id) await gate.ref.delete();
      }
      // The report goes last, so a failed attachment delete is retried tomorrow.
      await report.ref.delete();
      purged++;
    } catch (err) {
      logger.error("retentionSweep: problem report purge failed", { rule: "R7", reportId: report.id, error: errorMessage(err) });
    }
  }
  return purged;
}

async function r8PurgeAiReports(db: Db, now: number): Promise<number> {
  const cutoff = now - RESOLVED_REPORT_RETENTION_MS;
  const due = await collect(
    db.collection("aiResponseReports").where("status", "==", "resolved"),
    (d) => {
      const resolvedAt = millis(d.get("resolvedAt"));
      return resolvedAt !== null && resolvedAt <= cutoff;
    },
    MAX_PER_RULE
  );
  return deleteDocs(db, due.map((d) => d.ref), "R8");
}

async function r9PurgeOtpRecords(db: Db, now: number): Promise<number> {
  const due = await db.collection("student_otp").where("sentAtMs", "<", now - OTP_RECORD_RETENTION_MS).limit(MAX_PER_RULE).get();
  return deleteDocs(db, due.docs.map((d) => d.ref), "R9");
}

/** Applies R1-R9 once and returns the number of documents each rule acted on. */
export async function runRetentionSweep({
  db,
  bucket,
  now = Date.now(),
}: {
  db: Db;
  bucket: Bucket;
  now?: number;
}): Promise<RetentionCounts> {
  const counts: RetentionCounts = { r1: 0, r2: 0, r3: 0, r4: 0, r5: 0, r6: 0, r7: 0, r8: 0, r9: 0 };
  const rules: Array<[keyof RetentionCounts, () => Promise<number>]> = [
    ["r1", () => r1PurgeDeletionRecords(db, now)],
    ["r2", () => r2RetryDeletions(db, now)],
    ["r3", () => r3ReapplyDeletions(db, now)],
    ["r4", () => r4RetryRevenueCat(db, now)],
    ["r5", () => r5ProcessMissedRequests(db, now)],
    ["r6", () => r6PurgeAbuseReports(db, now)],
    ["r7", () => r7PurgeProblemReports(db, bucket, now)],
    ["r8", () => r8PurgeAiReports(db, now)],
    ["r9", () => r9PurgeOtpRecords(db, now)],
  ];
  for (const [rule, apply] of rules) {
    try {
      counts[rule] = await apply();
    } catch (err) {
      logger.error("retentionSweep: rule failed", { rule, error: errorMessage(err) });
    }
  }
  return counts;
}

export const retentionSweep = onSchedule(
  {
    schedule: "every day 03:30",
    timeZone: "Etc/UTC",
    secrets: ["REVENUECAT_SECRET_API_KEY", "REVENUECAT_PROJECT_ID"],
    timeoutSeconds: 540,
    memory: "512MiB",
  },
  async () => {
    const counts = await runRetentionSweep({ db: getFirestore("preamble"), bucket: getStorage().bucket() });
    logger.info("retentionSweep finished", counts);
  }
);
