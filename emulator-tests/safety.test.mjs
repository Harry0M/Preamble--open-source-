// End-to-end proof of server-enforced blocking and the abuse/AI report
// callables, against the auth, firestore and functions emulators.
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { doc, setDoc } from "firebase/firestore";
import { adminDb, callFn, clientDb, closeAll, idTokenFor, reset, seedUser } from "./helpers.mjs";

const now = Date.now();

function invite(senderUid, targetUid) {
  return {
    id: senderUid,
    senderUid,
    targetUid,
    senderName: senderUid,
    senderPreambleId: `${senderUid.toUpperCase()}ID`,
    timestamp: now,
  };
}

function sharedTask(taskId, adminUid, memberUids, overrides = {}) {
  return {
    schemaVersion: 2,
    taskId,
    adminUid,
    adminName: adminUid,
    memberUids,
    assigneeUids: memberUids.filter((uid) => uid !== adminUid),
    memberUidMap: Object.fromEntries(memberUids.map((uid) => [uid, true])),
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
          assignedTimestamp: now,
        },
      ])
    ),
    task: {
      title: "Shared task",
      createdDate: "2026-06-22",
      createdTimestamp: now,
      updatedTimestamp: now,
      subtasksJson: "[]",
    },
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

async function expectDenied(promise) {
  await assert.rejects(promise, (err) => {
    assert.equal(err.code, "permission-denied");
    return true;
  });
}

let tokenA;
let tokenB;
let dbA;

before(async () => {
  await reset();
  await seedUser("userA", "Asha");
  await seedUser("userB", "Bilal");
  await seedUser("userC", "Chen");
  tokenA = await idTokenFor("userA");
  tokenB = await idTokenFor("userB");
  dbA = await clientDb("userA");
});

after(closeAll);

test("the emulator applies firebase.json rules to the preamble database", async () => {
  const anon = await clientDb(null);
  await expectDenied(setDoc(doc(anon, "users/anon-probe"), { uid: "anon-probe" }));
});

test("setUserBlocked records the block and removes the friendship and invites", async () => {
  await adminDb.doc("users/userA/friends/userB").set({ uid: "userB", name: "Bilal", preambleId: "USERBID" });
  await adminDb.doc("users/userB/friends/userA").set({ uid: "userA", name: "Asha", preambleId: "USERAID" });
  await adminDb.doc("users/userB/invites/userA").set(invite("userA", "userB"));
  await adminDb.doc("users/userA/outgoingInvites/userB").set({ targetUid: "userB" });

  const { result, error } = await callFn("setUserBlocked", { targetUid: "userA", blocked: true }, tokenB);
  assert.equal(error, undefined, JSON.stringify(error));
  assert.deepEqual(result, { ok: true });

  const block = (await adminDb.doc("users/userB/blocked/userA").get()).data();
  assert.equal(block.uid, "userA");
  assert.equal(block.name, "Asha");
  assert.equal(block.preambleId, "USERAID");
  assert.equal(typeof block.blockedAt, "number");
  assert.deepEqual((await adminDb.doc("blockedBy/userA").get()).data().uids, ["userB"]);
  for (const path of [
    "users/userA/friends/userB",
    "users/userB/friends/userA",
    "users/userB/invites/userA",
    "users/userA/outgoingInvites/userB",
  ]) {
    assert.equal((await adminDb.doc(path).get()).exists, false, path);
  }
});

test("setUserBlocked rejects self, blanks and unknown accounts", async () => {
  assert.equal((await callFn("setUserBlocked", { targetUid: "userB", blocked: true }, tokenB)).error.status, "INVALID_ARGUMENT");
  assert.equal((await callFn("setUserBlocked", { targetUid: " ", blocked: true }, tokenB)).error.status, "INVALID_ARGUMENT");
  assert.equal((await callFn("setUserBlocked", { targetUid: "nobody", blocked: true }, tokenB)).error.status, "NOT_FOUND");
  assert.equal((await callFn("setUserBlocked", { targetUid: "userA", blocked: true })).error.status, "UNAUTHENTICATED");
});

test("a blocked user cannot invite the blocker", async () => {
  await expectDenied(setDoc(doc(dbA, "users/userB/invites/userA"), invite("userA", "userB")));
  // Control: the same invite to someone else is allowed.
  await setDoc(doc(dbA, "users/userC/invites/userA"), invite("userA", "userC"));
});

test("a blocked user cannot assign a shared task to the blocker", async () => {
  await expectDenied(
    setDoc(doc(dbA, "collaborativeTasks/a-with-b"), sharedTask("a-with-b", "userA", ["userA", "userB"]))
  );
  // Control: the same task with someone else is allowed.
  await setDoc(doc(dbA, "collaborativeTasks/a-with-c"), sharedTask("a-with-c", "userA", ["userA", "userC"]));
});

test("sendNudge refuses a nudge to the blocker", async () => {
  await adminDb.doc("collaborativeTasks/seeded-ab").set(sharedTask("seeded-ab", "userA", ["userA", "userB"]));
  const { error } = await callFn("sendNudge", { taskId: "seeded-ab", targetUid: "userB" }, tokenA);
  assert.equal(error?.status, "FAILED_PRECONDITION");
  assert.equal(error.message, "You can't nudge this person.");
  assert.equal((await adminDb.doc("nudges/seeded-ab_userA_userB").get()).exists, false);
});

test("submitAbuseReport snapshots the shared task and also blocks", async () => {
  await seedUser("userD", "Dev");
  await seedUser("userE", "Esha");
  const tokenD = await idTokenFor("userD");
  await adminDb.doc("collaborativeTasks/spam-task").set(
    sharedTask("spam-task", "userE", ["userE", "userD"], {
      task: {
        title: "Buy followers now",
        description: "Visit a sketchy link",
        createdDate: "2026-06-22",
        createdTimestamp: now,
        updatedTimestamp: now,
        subtasksJson: "[]",
      },
    })
  );

  const { result, error } = await callFn(
    "submitAbuseReport",
    {
      reportedUid: "userE",
      contextType: "shared_task",
      contextId: "spam-task",
      reason: "spam",
      details: "  Keeps sending spam  ",
      alsoBlock: true,
    },
    tokenD
  );
  assert.equal(error, undefined, JSON.stringify(error));
  assert.equal(result.ok, true);

  const reports = await adminDb.collection("abuseReports").where("reporterUid", "==", "userD").get();
  assert.equal(reports.size, 1);
  assert.equal(reports.docs[0].id, result.reportId);
  const report = reports.docs[0].data();
  assert.deepEqual(Object.keys(report).sort(), [
    "adminNote", "alsoBlocked", "contextId", "contextSnapshot", "contextType", "createdAt", "details",
    "purgeAtMs", "reason", "reportedAccountDeletedAt", "reportedName", "reportedPreambleId", "reportedUid",
    "reporterDeleted", "reporterEmail", "reporterName", "reporterUid", "resolution", "resolvedAt", "status",
    "updatedAt",
  ]);
  assert.deepEqual(report.contextSnapshot, { title: "Buy followers now", description: "Visit a sketchy link" });
  assert.equal(report.contextType, "shared_task");
  assert.equal(report.contextId, "spam-task");
  assert.equal(report.reportedUid, "userE");
  assert.equal(report.reportedName, "Esha");
  assert.equal(report.reportedPreambleId, "USEREID");
  assert.equal(report.reporterName, "Dev");
  assert.equal(report.reason, "spam");
  assert.equal(report.details, "Keeps sending spam");
  assert.equal(report.alsoBlocked, true);
  assert.equal(report.status, "open");
  assert.equal(report.resolution, null);
  assert.equal(report.reporterDeleted, false);
  assert.equal(report.purgeAtMs, null);
  assert.equal(report.reportedAccountDeletedAt, null);
  assert.equal((await adminDb.doc("users/userD/blocked/userE").get()).exists, true);
  assert.deepEqual((await adminDb.doc("blockedBy/userE").get()).data().uids, ["userD"]);

  // Someone outside the task cannot file a shared_task report about it.
  const outsider = await callFn(
    "submitAbuseReport",
    { reportedUid: "userE", contextType: "shared_task", contextId: "spam-task", reason: "spam" },
    tokenA
  );
  assert.equal(outsider.error?.status, "PERMISSION_DENIED");
});

test("reportAiResponse stores the reported response", async () => {
  const { result, error } = await callFn(
    "reportAiResponse",
    {
      conversationId: "conv-1",
      messageId: "msg-1",
      responseText: "You should skip your medication.",
      promptText: "Plan my day",
      model: "gemini-test",
      reason: "harmful",
      details: "Dangerous advice",
      appVersionCode: 17,
    },
    tokenA
  );
  assert.equal(error, undefined, JSON.stringify(error));
  const report = (await adminDb.doc(`aiResponseReports/${result.reportId}`).get()).data();
  assert.deepEqual(Object.keys(report).sort(), [
    "adminNote", "appVersionCode", "conversationId", "createdAt", "details", "messageId", "model",
    "promptText", "reason", "reporterEmail", "reporterName", "reporterUid", "resolvedAt", "responseText",
    "status", "updatedAt",
  ]);
  assert.equal(report.reporterUid, "userA");
  assert.equal(report.responseText, "You should skip your medication.");
  assert.equal(report.reason, "harmful");
  assert.equal(report.status, "open");
  assert.equal((await adminDb.doc("reportCounters/userA").get()).data().ai, 1);
});

test("the 21st abuse report in a UTC day is refused", async () => {
  await seedUser("userF", "Farah");
  const tokenC = await idTokenFor("userC");
  const data = { reportedUid: "userF", contextType: "friend", reason: "harassment" };
  for (let i = 1; i <= 20; i += 1) {
    const { error } = await callFn("submitAbuseReport", data, tokenC);
    assert.equal(error, undefined, `report ${i}: ${JSON.stringify(error)}`);
  }
  const { error } = await callFn("submitAbuseReport", data, tokenC);
  assert.equal(error?.status, "RESOURCE_EXHAUSTED");
  const reports = await adminDb.collection("abuseReports").where("reporterUid", "==", "userC").get();
  assert.equal(reports.size, 20);
});

test("after unblocking, the other user can invite again", async () => {
  const { error } = await callFn("setUserBlocked", { targetUid: "userA", blocked: false }, tokenB);
  assert.equal(error, undefined, JSON.stringify(error));
  assert.equal((await adminDb.doc("users/userB/blocked/userA").get()).exists, false);
  assert.deepEqual((await adminDb.doc("blockedBy/userA").get()).data().uids, []);
  await setDoc(doc(dbA, "users/userB/invites/userA"), invite("userA", "userB"));
});
