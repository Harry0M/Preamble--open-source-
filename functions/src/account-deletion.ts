/**
 * account-deletion.ts — server-side account deletion (Google Play account
 * deletion policy) and the 180-day deletion record.
 *
 * Entry points, all sharing runAccountDeletion:
 *   - deleteAccount({confirm: true}): the in-app "Delete account" action.
 *   - onDeletionRequested: deletionRequests/{uid}, written by the admin panel
 *     for a request that arrived by email; the request doc is deleted once the
 *     run has finished.
 *   - retentionSweep (retention.ts): retries failed runs and re-applies a
 *     deletion when the profile comes back.
 *
 * runAccountDeletion implements the Deletion map in plan.md (Contracts) row by
 * row, with the Admin SDK and the named "preamble" database. It is idempotent.
 * deletedAccounts/{uid} is written first, so late writers (the RevenueCat
 * webhook, onTaskDeleted) can tell the account is gone. Firebase Auth goes
 * last, only after every Firestore and Storage row succeeded, so a failed run
 * can always be retried with the same uid.
 */
import { onCall, HttpsError } from "firebase-functions/v2/https";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { logger } from "firebase-functions/v2";
import { getAuth, type UserRecord } from "firebase-admin/auth";
import { FieldPath, FieldValue, getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { deleteRevenueCatCustomer, type RevenueCatDeletionResult } from "./revenuecat-client";
import { hashEmail } from "./student-policy";

type Db = FirebaseFirestore.Firestore;
type DocRef = FirebaseFirestore.DocumentReference;
type DocSnap = FirebaseFirestore.QueryDocumentSnapshot;
type Query = FirebaseFirestore.Query;
type Data = Record<string, any>;

/** How long deletedAccounts/{uid}, and the abuse reports about the user, outlive the account. */
export const DELETION_RETENTION_MS = 180 * 86_400_000;

/** Query page size; the writes queued for a page are flushed before the next page. */
const PAGE_SIZE = 500;

/** referrals.referrerUid once the referrer has deleted their account. */
const DELETED_REFERRER = "deleted-account";

export type DeletionSource = "in_app" | "email" | "admin_retry" | "retry" | "reapply";
/** The sources a deletionRequests document may carry (the admin panel writes them). */
const REQUEST_SOURCES: ReadonlySet<string> = new Set(["email", "admin_retry"]);

export interface DeletionOptions {
  source: DeletionSource;
  requestEmail?: string | null;
  requestedBy?: string | null;
  /** Fixed clock, for the retention sweep and tests. */
  now?: number;
}

export interface DeletionOutcome {
  status: "completed" | "failed";
  revenuecat: RevenueCatDeletionResult;
  steps: Record<string, string>;
  lastError: string | null;
}

function textOrNull(value: unknown, max: number): string | null {
  if (typeof value !== "string") return null;
  const text = value.trim().slice(0, max);
  return text ? text : null;
}

function millisOrNull(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value) && value > 0) return Math.round(value);
  if (value && typeof (value as { toMillis?: unknown }).toMillis === "function") {
    return (value as { toMillis: () => number }).toMillis();
  }
  return null;
}

function asStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((v): v is string => typeof v === "string" && v.length > 0) : [];
}

function errorMessage(err: unknown): string {
  if (Array.isArray(err)) {
    return err.length > 0 ? `${err.length} error(s), first: ${errorMessage(err[0])}` : "unknown error";
  }
  const message = (err as { message?: unknown } | null)?.message;
  return (typeof message === "string" && message ? message : String(err)).slice(0, 300);
}

function errorCode(err: unknown): unknown {
  return (err as { code?: unknown } | null)?.code;
}

/** Firestore NOT_FOUND: an update of a document that is already gone. */
function isNotFound(err: unknown): boolean {
  const code = errorCode(err);
  return code === 5 || code === "not-found";
}

function isAuthUserNotFound(err: unknown): boolean {
  return errorCode(err) === "auth/user-not-found";
}

/** Writes queued on one BulkWriter. flush() throws when a write since the last flush failed. */
class WriteQueue {
  private pending: Promise<string | null>[] = [];

  constructor(private readonly writer: FirebaseFirestore.BulkWriter) {}

  delete(ref: DocRef): void {
    this.track(this.writer.delete(ref), false);
  }

  /** Field/value pairs, as in DocumentReference.update. A document that is already gone counts as done. */
  update(ref: DocRef, field: string | FieldPath, value: unknown, ...moreFieldsAndValues: unknown[]): void {
    this.track(this.writer.update(ref, field, value, ...moreFieldsAndValues), true);
  }

  async flush(): Promise<void> {
    if (this.pending.length === 0) return;
    const pending = this.pending.splice(0);
    await this.writer.flush();
    const failures = (await Promise.all(pending)).filter((m): m is string => m !== null);
    if (failures.length > 0) {
      throw new Error(`${failures.length} write(s) failed, first: ${failures[0]}`);
    }
  }

  // Each write settles to null or an error message, so no rejection is ever unhandled.
  private track(write: Promise<unknown>, ignoreNotFound: boolean): void {
    this.pending.push(
      write.then(
        () => null,
        (err) => (ignoreNotFound && isNotFound(err) ? null : errorMessage(err))
      )
    );
  }
}

/** One run of the Deletion map for one uid. */
class DeletionRun {
  readonly users: FirebaseFirestore.CollectionReference;
  readonly user: DocRef;
  readonly writes: WriteQueue;

  constructor(
    readonly db: Db,
    readonly uid: string,
    readonly writer: FirebaseFirestore.BulkWriter,
    private readonly clock: () => number
  ) {
    this.users = db.collection("users");
    this.user = this.users.doc(uid);
    this.writes = new WriteQueue(writer);
  }

  now(): number {
    return this.clock();
  }

  /**
   * Calls `handle` with each page of `query`, PAGE_SIZE documents ordered by
   * document id, and flushes the writes it queued before reading the next page.
   * The cursor is the last document id, so writes that move a document out of
   * the query never skip or repeat one.
   */
  async eachPage(query: Query, handle: (docs: DocSnap[]) => void | Promise<void>): Promise<void> {
    const ordered = query.orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
    let cursor: DocSnap | undefined;
    for (;;) {
      const snap = await (cursor ? ordered.startAfter(cursor) : ordered).get();
      if (snap.empty) return;
      await handle(snap.docs);
      await this.writes.flush();
      if (snap.size < PAGE_SIZE) return;
      cursor = snap.docs[snap.docs.length - 1];
    }
  }

  /** Deletes every document `query` matches. */
  async deleteMatching(query: Query): Promise<void> {
    await this.eachPage(query, (docs) => {
      for (const doc of docs) this.writes.delete(doc.ref);
    });
  }
}

/** True when the account was deleted, or is being deleted, and its record is still kept. */
export async function isDeletedAccount(db: Db, uid: string): Promise<boolean> {
  return (await db.collection("deletedAccounts").doc(uid).get()).exists;
}

/**
 * Row 1. Merges the identity kept for 180 days into deletedAccounts/{uid} and
 * marks the run in progress. A retry runs after parts of the account are gone,
 * so a value it can no longer read never replaces one an earlier run recorded.
 * Returns the users/{uid} profile as it was before this run.
 */
async function writeDeletionRecord(db: Db, uid: string, options: DeletionOptions, now: number): Promise<Data> {
  const recordRef = db.collection("deletedAccounts").doc(uid);
  const [recordSnap, profileSnap] = await db.getAll(recordRef, db.collection("users").doc(uid));
  let authUser: UserRecord | null = null;
  try {
    authUser = await getAuth().getUser(uid);
  } catch (err) {
    if (!isAuthUserNotFound(err)) throw err;
  }
  const profile: Data = profileSnap.data() ?? {};
  const previous: Data = recordSnap.data() ?? {};

  const identity: Record<string, string | number | null> = {
    email: textOrNull(authUser?.email, 320) ?? textOrNull(profile.email, 320),
    displayName:
      textOrNull(authUser?.displayName, 200) ?? textOrNull(profile.name, 200) ?? textOrNull(profile.displayName, 200),
    preambleId: textOrNull(profile.preambleId, 40),
    accountCreatedAt: millisOrNull(Date.parse(authUser?.metadata.creationTime ?? "")) ?? millisOrNull(profile.createdAt),
  };

  const record: Data = {
    uid,
    source: options.source,
    status: "in_progress",
    attempts: FieldValue.increment(1),
    lastError: null,
    // Only a completed run sets a purge date; a record mid-retry must never be purged.
    purgeAtMs: null,
    updatedAt: now,
  };
  for (const [key, value] of Object.entries(identity)) {
    if (value !== null) record[key] = value;
    else if (!(key in previous)) record[key] = null;
  }
  const requestEmail = textOrNull(options.requestEmail, 320);
  const requestedBy = textOrNull(options.requestedBy, 320);
  if (requestEmail !== null || !("requestEmail" in previous)) record.requestEmail = requestEmail;
  if (requestedBy !== null || !("requestedBy" in previous)) record.requestedBy = requestedBy;
  if (!recordSnap.exists) {
    record.requestedAt = now;
    record.deletedAt = null;
    record.steps = {};
    record.needsRevenueCatRetry = false;
  }
  await recordRef.set(record, { merge: true });
  return profile;
}

// ---- Rows 2-26 ----------------------------------------------------------

/** Row 2: the other side of each friendship, plus any invite left between the two. */
async function removeFriendships(run: DeletionRun): Promise<void> {
  await run.eachPage(run.user.collection("friends"), (docs) => {
    for (const friend of docs) {
      const other = run.users.doc(friend.id);
      run.writes.delete(other.collection("friends").doc(run.uid));
      run.writes.delete(other.collection("invites").doc(run.uid));
      run.writes.delete(other.collection("outgoingInvites").doc(run.uid));
    }
  });
}

/** Row 3: the sender's mirror of each invite the user received. */
async function removeReceivedInvites(run: DeletionRun): Promise<void> {
  await run.eachPage(run.user.collection("invites"), (docs) => {
    for (const invite of docs) {
      run.writes.delete(run.users.doc(invite.id).collection("outgoingInvites").doc(run.uid));
    }
  });
}

/** Row 4: each invite the user sent, from the recipient's inbox. */
async function removeSentInvites(run: DeletionRun): Promise<void> {
  await run.eachPage(run.user.collection("outgoingInvites"), (docs) => {
    for (const sent of docs) {
      run.writes.delete(run.users.doc(sent.id).collection("invites").doc(run.uid));
    }
  });
}

/** Row 5: other people's blocks of the user, then the list of who blocked them. */
async function removeBlocksOfUser(run: DeletionRun): Promise<void> {
  const ref = run.db.collection("blockedBy").doc(run.uid);
  for (const blocker of asStringArray((await ref.get()).get("uids"))) {
    run.writes.delete(run.users.doc(blocker).collection("blocked").doc(run.uid));
  }
  // The list goes only once every entry it names is gone, so a retry still finds them.
  await run.writes.flush();
  run.writes.delete(ref);
}

/** Row 6: the user from the blockedBy list of everyone they blocked. */
async function removeUserFromBlockLists(run: DeletionRun): Promise<void> {
  await run.eachPage(run.user.collection("blocked"), (docs) => {
    for (const blocked of docs) {
      run.writes.update(
        run.db.collection("blockedBy").doc(blocked.id),
        "uids", FieldValue.arrayRemove(run.uid),
        "updatedAt", run.now()
      );
    }
  });
}

/** Row 7: shared tasks the user administers go (with their nudges); in the rest the user is removed. */
async function leaveSharedTasks(run: DeletionRun): Promise<void> {
  const memberOf = run.db.collection("collaborativeTasks").where(new FieldPath("memberUidMap", run.uid), "==", true);
  await run.eachPage(memberOf, async (docs) => {
    for (const task of docs) {
      if (task.get("adminUid") === run.uid) {
        await run.deleteMatching(run.db.collection("nudges").where("taskId", "==", task.id));
        run.writes.delete(task.ref);
      } else {
        run.writes.update(
          task.ref,
          "memberUids", FieldValue.arrayRemove(run.uid),
          "assigneeUids", FieldValue.arrayRemove(run.uid),
          new FieldPath("memberUidMap", run.uid), FieldValue.delete(),
          new FieldPath("memberStates", run.uid), FieldValue.delete(),
          new FieldPath("reactions", run.uid), FieldValue.delete(),
          "updatedAt", run.now()
        );
      }
    }
  });
}

/** Row 8: nudges the user sent or received. */
async function removeNudges(run: DeletionRun): Promise<void> {
  const nudges = run.db.collection("nudges");
  await run.deleteMatching(nudges.where("senderUid", "==", run.uid));
  await run.deleteMatching(nudges.where("targetUid", "==", run.uid));
}

/** Row 9: circles the user administers go (tasks first); in the rest the user is removed. */
async function leaveCircles(run: DeletionRun): Promise<void> {
  const memberOf = run.db.collection("circles").where(new FieldPath("memberUidMap", run.uid), "==", true);
  await run.eachPage(memberOf, async (docs) => {
    for (const circle of docs) {
      const tasksOfCircle = run.db.collection("circleTasks").where("circleId", "==", circle.id);
      if (circle.get("adminUid") === run.uid) {
        await run.deleteMatching(tasksOfCircle);
        run.writes.delete(circle.ref);
        continue;
      }
      // onCirclesMembershipChanged copies the new memberUidMap onto the circle's
      // tasks with a merge, which keeps a removed key, so the key is deleted here.
      // The user's own tasks in the circle go now, before the circle update, so
      // that trigger cannot merge into a task that row 10 already deleted.
      await run.eachPage(tasksOfCircle, (tasks) => {
        for (const task of tasks) {
          if (task.get("authorUid") === run.uid) run.writes.delete(task.ref);
          else run.writes.update(task.ref, new FieldPath("memberUidMap", run.uid), FieldValue.delete());
        }
      });
      run.writes.update(
        circle.ref,
        "memberUids", FieldValue.arrayRemove(run.uid),
        new FieldPath("memberUidMap", run.uid), FieldValue.delete(),
        new FieldPath("memberStates", run.uid), FieldValue.delete(),
        "updatedAt", run.now()
      );
    }
  });
}

/** Row 11: the completion stays, the completer's uid does not. */
async function clearCircleTaskCompletions(run: DeletionRun): Promise<void> {
  await run.eachPage(run.db.collection("circleTasks").where("completedBy", "==", run.uid), (docs) => {
    for (const task of docs) run.writes.update(task.ref, "completedBy", null);
  });
}

/** Row 12: the legacy root mirror. onTaskDeleted skips tombstones for a deleted account. */
async function deleteLegacyMirror(run: DeletionRun): Promise<void> {
  for (const name of ["tasks", "tagOverrides", "deletedTasks", "timer_sessions"]) {
    await run.deleteMatching(run.db.collection(name).where("uid", "==", run.uid));
  }
}

/** Row 14: the user's own attribution goes; referrals they made lose the referrer's identity. */
async function removeReferrals(run: DeletionRun): Promise<void> {
  const referrals = run.db.collection("referrals");
  run.writes.delete(referrals.doc(run.uid));
  await run.eachPage(referrals.where("referrerUid", "==", run.uid), (docs) => {
    for (const referral of docs) {
      run.writes.update(
        referral.ref,
        "referrerUid", DELETED_REFERRER,
        "referrerPreambleId", FieldValue.delete(),
        "referrerDeletedAt", run.now()
      );
    }
  });
}

/** Row 15: problem reports and the gate; the attachments go with Storage in row 26. */
async function deleteProblemReports(run: DeletionRun): Promise<void> {
  await run.deleteMatching(run.db.collection("problemReports").where("uid", "==", run.uid));
  run.writes.delete(run.db.collection("problemReportGates").doc(run.uid));
}

/** Row 17: reports the user filed stay for the reported user's case, without the reporter's identity. */
async function anonymiseFiledAbuseReports(run: DeletionRun): Promise<void> {
  await run.eachPage(run.db.collection("abuseReports").where("reporterUid", "==", run.uid), (docs) => {
    for (const report of docs) {
      run.writes.update(
        report.ref,
        "reporterUid", FieldValue.delete(),
        "reporterName", FieldValue.delete(),
        "reporterEmail", FieldValue.delete(),
        "reporterDeleted", true,
        "reporterDeletedAt", run.now()
      );
    }
  });
}

/** Row 18: reports about the user are kept for 180 days after the deletion. */
async function scheduleAbuseReportsAboutUser(run: DeletionRun): Promise<void> {
  await run.eachPage(run.db.collection("abuseReports").where("reportedUid", "==", run.uid), (docs) => {
    for (const report of docs) {
      // A retry keeps the date the first run recorded.
      if (millisOrNull(report.get("reportedAccountDeletedAt")) !== null) continue;
      const now = run.now();
      run.writes.update(report.ref, "reportedAccountDeletedAt", now, "purgeAtMs", now + DELETION_RETENTION_MS);
    }
  });
}

/** Row 20: the OTP record, the user's mailbox claims, and the send budget of each mailbox involved. */
async function deleteStudentVerification(run: DeletionRun, profile: Data): Promise<void> {
  const otpRef = run.db.collection("student_otp").doc(run.uid);
  const hashes = new Set<string>();
  for (const email of [profile.student_email, (await otpRef.get()).get("email")]) {
    if (typeof email === "string" && email.trim()) hashes.add(hashEmail(email));
  }
  await run.eachPage(run.db.collection("student_emails").where("uid", "==", run.uid), (docs) => {
    for (const claim of docs) {
      hashes.add(claim.id);
      run.writes.delete(claim.ref);
    }
  });
  for (const hash of hashes) run.writes.delete(run.db.collection("student_email_sends").doc(hash));
  run.writes.delete(otpRef);
}

/** Row 21: violations the user caused go; elsewhere the user leaves the recipient list. */
async function cleanTaskPushViolations(run: DeletionRun): Promise<void> {
  const violations = run.db.collection("taskPushViolations");
  await run.deleteMatching(violations.where("senderUid", "==", run.uid));
  await run.eachPage(violations.where("recipientUids", "array-contains", run.uid), (docs) => {
    for (const violation of docs) run.writes.update(violation.ref, "recipientUids", FieldValue.arrayRemove(run.uid));
  });
}

/** Row 22: admin-panel audiences and the push log. */
async function cleanAdminAudiences(run: DeletionRun): Promise<void> {
  await run.eachPage(run.db.collection("user_groups").where("manualUids", "array-contains", run.uid), (docs) => {
    for (const group of docs) run.writes.update(group.ref, "manualUids", FieldValue.arrayRemove(run.uid));
  });
  await run.eachPage(run.db.collection("notification_log").where("targetUid", "==", run.uid), (docs) => {
    for (const entry of docs) run.writes.update(entry.ref, "targetUid", null);
  });
}

/** Row 24: the user's Preamble ID, and any other directory entry that points at them. */
async function deletePreambleIds(run: DeletionRun, profile: Data): Promise<void> {
  const ids = run.db.collection("preambleIds");
  const own = textOrNull(profile.preambleId, 40);
  if (own && !own.includes("/")) {
    const entry = await ids.doc(own).get();
    if (entry.exists && entry.get("uid") === run.uid) run.writes.delete(entry.ref);
  }
  await run.deleteMatching(ids.where("uid", "==", run.uid));
}

/** Runs rows 2-29 after row 1. Throws only when the final record write fails. */
async function deleteAccountData(db: Db, uid: string, profile: Data, clock: () => number): Promise<DeletionOutcome> {
  const steps: Record<string, string> = { record: "done" };
  const failures: string[] = [];
  const writer = db.bulkWriter();
  const run = new DeletionRun(db, uid, writer, clock);

  // Each row is wrapped: a failure is recorded and the next row still runs.
  const step = async (name: string, work: () => Promise<void>): Promise<void> => {
    let failure: unknown = null;
    try {
      await work();
    } catch (err) {
      failure = err;
    }
    try {
      await run.writes.flush();
    } catch (err) {
      failure = failure ?? err;
    }
    if (failure === null) {
      steps[name] = "done";
      return;
    }
    const message = errorMessage(failure);
    steps[name] = `failed: ${message}`;
    failures.push(`${name}: ${message}`);
    logger.error("runAccountDeletion: step failed", { uid, step: name, error: message });
  };
  const single = (ref: DocRef) => async () => run.writes.delete(ref);

  try {
    await step("friends", () => removeFriendships(run)); // 2
    await step("receivedInvites", () => removeReceivedInvites(run)); // 3
    await step("sentInvites", () => removeSentInvites(run)); // 4
    await step("blockedBy", () => removeBlocksOfUser(run)); // 5
    await step("blocked", () => removeUserFromBlockLists(run)); // 6
    await step("sharedTasks", () => leaveSharedTasks(run)); // 7
    await step("nudges", () => removeNudges(run)); // 8
    await step("circles", () => leaveCircles(run)); // 9
    await step("circleTasksAuthored", () =>
      run.deleteMatching(db.collection("circleTasks").where("authorUid", "==", uid))); // 10
    await step("circleTasksCompleted", () => clearCircleTaskCompletions(run)); // 11
    await step("legacyMirror", () => deleteLegacyMirror(run)); // 12
    await step("leaderboard", single(db.collection("leaderboard").doc(uid))); // 13
    await step("referrals", () => removeReferrals(run)); // 14
    await step("problemReports", () => deleteProblemReports(run)); // 15
    await step("aiResponseReports", () =>
      run.deleteMatching(db.collection("aiResponseReports").where("reporterUid", "==", uid))); // 16
    await step("abuseReportsFiled", () => anonymiseFiledAbuseReports(run)); // 17
    await step("abuseReportsAbout", () => scheduleAbuseReportsAboutUser(run)); // 18
    await step("reportCounters", single(db.collection("reportCounters").doc(uid))); // 19
    await step("studentVerification", () => deleteStudentVerification(run, profile)); // 20
    await step("taskPushViolations", () => cleanTaskPushViolations(run)); // 21
    await step("adminAudiences", () => cleanAdminAudiences(run)); // 22
    await step("admin", single(db.collection("admins").doc(uid))); // 23
    await step("preambleIds", () => deletePreambleIds(run, profile)); // 24
    // 25: the profile and every subcollection under it (friends, invites,
    // outgoingInvites, timer_sessions, assignedTasks, ai_chat/*/messages,
    // ai_memory, ai_credits, blocked, the legacy collaborativeTasks copy).
    await step("profile", () => db.recursiveDelete(run.user, writer));
    // 26: problem-report and task media.
    await step("storage", async () => {
      await getStorage().bucket().deleteFiles({ prefix: `users/${uid}/`, force: true });
    });
  } finally {
    await writer.close();
  }

  // 27: RevenueCat queues the customer deletion; the sweep retries a failure.
  const revenuecat = await deleteRevenueCatCustomer(uid);
  steps.revenuecat = revenuecat;

  // 28: Auth goes last, and only when everything above is gone, so that a
  // failed run can be retried and still finds the account.
  if (failures.length === 0) {
    try {
      await getAuth().deleteUser(uid);
      steps.auth = "deleted";
    } catch (err) {
      if (isAuthUserNotFound(err)) {
        steps.auth = "not_found";
      } else {
        const message = errorMessage(err);
        steps.auth = `failed: ${message}`;
        failures.push(`auth: ${message}`);
        logger.error("runAccountDeletion: auth deletion failed", { uid, error: message });
      }
    }
  } else {
    steps.auth = "skipped: an earlier step failed";
  }

  // 29
  const status = failures.length === 0 ? "completed" : "failed";
  const lastError = failures.length === 0 ? null : failures[0];
  const finishedAt = clock();
  const final: Data = { status, steps, lastError, updatedAt: finishedAt };
  if (status === "completed") {
    final.deletedAt = finishedAt;
    final.purgeAtMs = finishedAt + DELETION_RETENTION_MS;
  }
  if (revenuecat === "failed") final.needsRevenueCatRetry = true;
  else if (revenuecat === "deleted" || revenuecat === "not_found") final.needsRevenueCatRetry = false;
  await db.collection("deletedAccounts").doc(uid).update(final);

  logger.info("runAccountDeletion finished", { uid, status, revenuecat, failed: failures.length });
  return { status, revenuecat, steps, lastError };
}

/**
 * Deletes the account `uid` as the Deletion map describes. Throws when the
 * deletion record (row 1) or the final status (row 29) cannot be written;
 * otherwise returns the outcome, with status "failed" when any row failed.
 */
export async function runAccountDeletion(db: Db, uid: string, options: DeletionOptions): Promise<DeletionOutcome> {
  const clock = () => options.now ?? Date.now();
  // Row 1 comes first, outside the per-row handling: without the record
  // nothing may be deleted, because the record is what stops late writers and
  // what lets the retention sweep retry.
  const profile = await writeDeletionRecord(db, uid, options, clock());
  return deleteAccountData(db, uid, profile, clock);
}

/**
 * Runs the deletion a deletionRequests/{uid} document asks for, then deletes
 * the request, whatever the outcome: a failed run is retried from its
 * deletedAccounts record, and the admin panel's retry writes a new request.
 * When the run throws, the request stays for the sweep to pick up.
 */
export async function processDeletionRequest(db: Db, uid: string, request: Data, now?: number): Promise<DeletionOutcome> {
  const source = typeof request.source === "string" && REQUEST_SOURCES.has(request.source)
    ? (request.source as DeletionSource)
    : "email";
  const outcome = await runAccountDeletion(db, uid, {
    source,
    requestEmail: textOrNull(request.requestEmail, 320),
    requestedBy: textOrNull(request.requestedBy, 320),
    now,
  });
  await db.collection("deletionRequests").doc(uid).delete();
  return outcome;
}

export const deleteAccount = onCall(
  {
    secrets: ["REVENUECAT_SECRET_API_KEY", "REVENUECAT_PROJECT_ID"],
    timeoutSeconds: 540,
    memory: "512MiB",
  },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "You must be signed in.");
    if (request.data?.confirm !== true) {
      throw new HttpsError("failed-precondition", "Confirm the account deletion first.");
    }

    let outcome: DeletionOutcome;
    try {
      outcome = await runAccountDeletion(getFirestore("preamble"), uid, { source: "in_app" });
    } catch (err) {
      logger.error("deleteAccount failed", { uid, error: errorMessage(err) });
      throw new HttpsError("internal", "We couldn't delete your account. Please try again.");
    }
    if (outcome.status === "failed") {
      throw new HttpsError("internal", "We couldn't finish deleting your account. We'll keep trying automatically.");
    }
    return { ok: true, revenuecat: outcome.revenuecat };
  }
);

export const onDeletionRequested = onDocumentCreated(
  {
    database: "preamble",
    document: "deletionRequests/{uid}",
    secrets: ["REVENUECAT_SECRET_API_KEY", "REVENUECAT_PROJECT_ID"],
    timeoutSeconds: 540,
    memory: "512MiB",
  },
  async (event) => {
    const uid = event.params.uid;
    const request = event.data?.data();
    if (!uid || !request) return;
    try {
      await processDeletionRequest(getFirestore("preamble"), uid, request);
    } catch (err) {
      // The retention sweep picks the request up again after an hour.
      logger.error("onDeletionRequested failed", { uid, error: errorMessage(err) });
    }
  }
);
