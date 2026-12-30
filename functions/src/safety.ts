/**
 * safety.ts — user blocking, abuse reports and AI-response reports (Play UGC
 * and AI-generated content policies).
 *
 * Callables (onCall, Admin SDK, named "preamble" database):
 *   - setUserBlocked({targetUid, blocked})
 *   - submitAbuseReport({reportedUid, contextType, contextId?, reason, details?, alsoBlock?})
 *   - reportAiResponse({conversationId, messageId, responseText, promptText?, model?, reason, details?, appVersionCode?})
 *
 * Collections written here: users/{a}/blocked/{b}, blockedBy/{b},
 * reportCounters/{uid}, abuseReports, aiResponseReports. The Security Rules
 * deny every client write to them (owners may read their own block list).
 *
 * Helpers hasBlocked / recipientsNotBlocking let nudge, kudos and the social
 * notification triggers drop pushes between blocked users.
 */
import { onCall, HttpsError, CallableRequest } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import {
  ABUSE_REPORTS_PER_DAY,
  AI_REPORTS_PER_DAY,
  bumpCounter,
  cleanText,
  dayKeyUtc,
  parseAbuseReportInput,
  parseAiReportInput,
  parseBlockInput,
} from "./safety-policy";

type Db = FirebaseFirestore.Firestore;

const SNAPSHOT_TITLE_MAX = 500;
const SNAPSHOT_DESCRIPTION_MAX = 2000;
const SNAPSHOT_NAME_MAX = 200;

function asStringMap(value: unknown): Record<string, any> {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, any>)
    : {};
}

function asStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((v): v is string => typeof v === "string") : [];
}

function requireUid(request: CallableRequest<unknown>): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "You must be signed in.");
  return uid;
}

/** True when `blockerUid` has blocked `otherUid`. */
export async function hasBlocked(db: Db, blockerUid: string, otherUid: string): Promise<boolean> {
  const snap = await db.collection("users").doc(blockerUid).collection("blocked").doc(otherUid).get();
  return snap.exists;
}

/** The recipients who have NOT blocked `actorUid`, in their original order. */
export async function recipientsNotBlocking(
  db: Db,
  recipientUids: string[],
  actorUid: string | null | undefined
): Promise<string[]> {
  if (!actorUid || recipientUids.length === 0) return recipientUids;
  const refs = recipientUids.map((uid) =>
    db.collection("users").doc(uid).collection("blocked").doc(actorUid)
  );
  const snaps = await db.getAll(...refs);
  const blocking = new Set<string>();
  snaps.forEach((snap, i) => {
    if (snap.exists) blocking.add(recipientUids[i]);
  });
  return recipientUids.filter((uid) => !blocking.has(uid));
}

interface PublicIdentity {
  name: string;
  preambleId: string;
}

/** Display name and Preamble ID of `uid`, read on the server. */
async function readIdentity(db: Db, uid: string): Promise<PublicIdentity> {
  const data = (await db.collection("users").doc(uid).get()).data() || {};
  const name =
    cleanText(data.name, SNAPSHOT_NAME_MAX) || cleanText(data.displayName, SNAPSHOT_NAME_MAX);
  let preambleId = cleanText(data.preambleId, 40);
  if (!preambleId) {
    const ids = await db.collection("preambleIds").where("uid", "==", uid).limit(1).get();
    if (!ids.empty) preambleId = ids.docs[0].id;
  }
  return { name, preambleId };
}

/** Queue the block of `targetUid` by `callerUid`, and drop every friendship and invite between them. */
function addBlockOps(
  db: Db,
  batch: FirebaseFirestore.WriteBatch,
  callerUid: string,
  targetUid: string,
  target: PublicIdentity,
  now: number
): void {
  const users = db.collection("users");
  batch.set(users.doc(callerUid).collection("blocked").doc(targetUid), {
    uid: targetUid,
    name: target.name,
    preambleId: target.preambleId,
    blockedAt: now,
  });
  batch.set(
    db.collection("blockedBy").doc(targetUid),
    { uids: FieldValue.arrayUnion(callerUid), updatedAt: now },
    { merge: true }
  );
  for (const sub of ["friends", "invites", "outgoingInvites"]) {
    batch.delete(users.doc(callerUid).collection(sub).doc(targetUid));
    batch.delete(users.doc(targetUid).collection(sub).doc(callerUid));
  }
}

async function userExists(db: Db, uid: string): Promise<boolean> {
  try {
    await getAuth().getUser(uid);
    return true;
  } catch (err: any) {
    if (err?.code !== "auth/user-not-found") throw err;
  }
  return (await db.collection("users").doc(uid).get()).exists;
}

async function reporterIdentity(
  db: Db,
  request: CallableRequest<unknown>,
  uid: string
): Promise<{ reporterName: string | null; reporterEmail: string | null }> {
  const token = (request.auth?.token || {}) as Record<string, unknown>;
  let reporterName = cleanText(token.name, SNAPSHOT_NAME_MAX);
  if (!reporterName) reporterName = (await readIdentity(db, uid)).name;
  const reporterEmail = cleanText(token.email, 320);
  return { reporterName: reporterName || null, reporterEmail: reporterEmail || null };
}

export const setUserBlocked = onCall(async (request) => {
  const callerUid = requireUid(request);
  const parsed = parseBlockInput(request.data, callerUid);
  if (!parsed.ok) throw new HttpsError("invalid-argument", parsed.reason);
  const { targetUid, blocked } = parsed.value;

  const db = getFirestore("preamble");
  const now = Date.now();
  if (blocked) {
    if (!(await userExists(db, targetUid))) {
      throw new HttpsError("not-found", "That account no longer exists.");
    }
    const target = await readIdentity(db, targetUid);
    const batch = db.batch();
    addBlockOps(db, batch, callerUid, targetUid, target, now);
    await batch.commit();
  } else {
    const batch = db.batch();
    batch.delete(db.collection("users").doc(callerUid).collection("blocked").doc(targetUid));
    batch.set(
      db.collection("blockedBy").doc(targetUid),
      { uids: FieldValue.arrayRemove(callerUid), updatedAt: now },
      { merge: true }
    );
    await batch.commit();
  }
  return { ok: true };
});

export const submitAbuseReport = onCall(async (request) => {
  const reporterUid = requireUid(request);
  const parsed = parseAbuseReportInput(request.data, reporterUid);
  if (!parsed.ok) throw new HttpsError("invalid-argument", parsed.reason);
  const input = parsed.value;

  const db = getFirestore("preamble");
  const reported = await readIdentity(db, input.reportedUid);

  // The context snapshot is read here, never taken from the client, so the
  // report preserves what the reported user actually wrote.
  let contextSnapshot: Record<string, string> | null = null;
  if (input.contextType === "shared_task" || input.contextType === "circle") {
    const collection = input.contextType === "shared_task" ? "collaborativeTasks" : "circles";
    const snap = await db.collection(collection).doc(input.contextId as string).get();
    const data = snap.data() || {};
    const members = asStringArray(data.memberUids);
    if (!snap.exists || !members.includes(reporterUid) || !members.includes(input.reportedUid)) {
      throw new HttpsError(
        "permission-denied",
        input.contextType === "shared_task"
          ? "You can only report people in a shared task you are both in."
          : "You can only report people in a circle you are both in."
      );
    }
    if (input.contextType === "shared_task") {
      const task = asStringMap(data.task);
      contextSnapshot = {
        title: cleanText(task.title, SNAPSHOT_TITLE_MAX),
        description: cleanText(task.description, SNAPSHOT_DESCRIPTION_MAX),
      };
      if (!reported.name) {
        reported.name = cleanText(asStringMap(asStringMap(data.memberStates)[input.reportedUid]).name, SNAPSHOT_NAME_MAX);
      }
    } else {
      contextSnapshot = { name: cleanText(data.name, SNAPSHOT_NAME_MAX) };
    }
  }

  const { reporterName, reporterEmail } = await reporterIdentity(db, request, reporterUid);
  const now = Date.now();
  const reportRef = db.collection("abuseReports").doc();
  const counterRef = db.collection("reportCounters").doc(reporterUid);

  await db.runTransaction(async (tx) => {
    const counter = bumpCounter(
      (await tx.get(counterRef)).data(),
      dayKeyUtc(now),
      "abuse",
      ABUSE_REPORTS_PER_DAY
    );
    if (!counter) {
      throw new HttpsError("resource-exhausted", "You have sent too many reports today. Try again tomorrow.");
    }
    tx.set(counterRef, counter);
    tx.set(reportRef, {
      reporterUid,
      reporterName,
      reporterEmail,
      reporterDeleted: false,
      reportedUid: input.reportedUid,
      reportedName: reported.name || null,
      reportedPreambleId: reported.preambleId || null,
      contextType: input.contextType,
      contextId: input.contextId,
      contextSnapshot,
      reason: input.reason,
      details: input.details,
      alsoBlocked: input.alsoBlock,
      status: "open",
      resolution: null,
      adminNote: "",
      createdAt: now,
      updatedAt: now,
      resolvedAt: null,
      reportedAccountDeletedAt: null,
      purgeAtMs: null,
    });
  });

  if (input.alsoBlock) {
    const batch = db.batch();
    addBlockOps(db, batch, reporterUid, input.reportedUid, reported, now);
    await batch.commit();
  }
  return { ok: true, reportId: reportRef.id };
});

export const reportAiResponse = onCall(async (request) => {
  const reporterUid = requireUid(request);
  const parsed = parseAiReportInput(request.data);
  if (!parsed.ok) throw new HttpsError("invalid-argument", parsed.reason);
  const input = parsed.value;

  const db = getFirestore("preamble");
  const { reporterName, reporterEmail } = await reporterIdentity(db, request, reporterUid);
  const now = Date.now();
  const reportRef = db.collection("aiResponseReports").doc();
  const counterRef = db.collection("reportCounters").doc(reporterUid);

  await db.runTransaction(async (tx) => {
    const counter = bumpCounter(
      (await tx.get(counterRef)).data(),
      dayKeyUtc(now),
      "ai",
      AI_REPORTS_PER_DAY
    );
    if (!counter) {
      throw new HttpsError("resource-exhausted", "You have sent too many reports today. Try again tomorrow.");
    }
    tx.set(counterRef, counter);
    tx.set(reportRef, {
      reporterUid,
      reporterName,
      reporterEmail,
      conversationId: input.conversationId,
      messageId: input.messageId,
      responseText: input.responseText,
      promptText: input.promptText,
      model: input.model,
      reason: input.reason,
      details: input.details,
      appVersionCode: input.appVersionCode,
      status: "open",
      adminNote: "",
      createdAt: now,
      updatedAt: now,
      resolvedAt: null,
    });
  });
  return { ok: true, reportId: reportRef.id };
});
