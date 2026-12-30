// Seeds and checks the Firebase emulators while the e2e build of the app runs
// on an Android emulator (plan item 26). It does not start anything itself:
// run it next to `firebase emulators:start --project demo-preamble --only
// auth,firestore,functions,storage`, after the app has signed in as
// e2e-alice@example.com (BuildConfig.E2E_TEST_EMAIL).
//
//   node emulator-tests/android-e2e.mjs seed            Bob, the friendship, a shared task, an AI reply
//   node emulator-tests/android-e2e.mjs check-reports   the shared-task and AI-response reports exist
//   node emulator-tests/android-e2e.mjs check-block     Alice blocked Bob, and Bob cannot invite her
//   node emulator-tests/android-e2e.mjs check-deleted   Alice's account is gone (deletion map rows)
//
// The hub address defaults to the emulator default (127.0.0.1:4400). The chat
// conversation defaults to "default", the one a fresh install opens; pass
// E2E_CONVERSATION_ID to seed another. Exit code 0 means every check passed.
process.env.FIREBASE_EMULATOR_HUB ??= "127.0.0.1:4400";
const { adminAuth, adminDb, clientDb, closeAll } = await import("./helpers.mjs");
const { doc, setDoc } = await import("firebase/firestore");

const ALICE_EMAIL = "e2e-alice@example.com";
const BOB = { uid: "e2e-bob", name: "Bob", preambleId: "BOB12345", email: "e2e-bob@example.com" };
const TASK_ID = "e2e-shared-1";
const TASK_TITLE = "E2E shared task";
const CONVERSATION_ID = process.env.E2E_CONVERSATION_ID || "default";
const PROMPT = { id: "e2e-user-1", content: "What should I work on first today?" };
const REPLY = {
  id: "e2e-ai-1",
  content: "Start with the E2E shared task, then take a short break.",
  model: "e2e-model",
};
const DAY_MS = 86_400_000;

const results = [];
function check(name, ok, detail = "") {
  results.push({ name, ok: Boolean(ok), detail });
}

async function read(path) {
  const snap = await adminDb.doc(path).get();
  return snap.exists ? snap.data() : null;
}

async function aliceUid() {
  return (await adminAuth.getUserByEmail(ALICE_EMAIL)).uid;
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

function localDate(ms) {
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

async function seed() {
  const now = Date.now();
  const alice = await adminAuth.getUserByEmail(ALICE_EMAIL);
  const aliceProfile = (await read(`users/${alice.uid}`)) ?? {};
  const aliceName = aliceProfile.name || alice.displayName || "Alice E2E";
  const alicePreambleId = aliceProfile.preambleId || "";

  if (!(await authExists(BOB.uid))) {
    await adminAuth.createUser({ uid: BOB.uid, email: BOB.email, displayName: BOB.name });
  }
  await adminDb.doc(`users/${BOB.uid}`).set({ uid: BOB.uid, name: BOB.name, preambleId: BOB.preambleId, createdAt: now });
  await adminDb.doc(`preambleIds/${BOB.preambleId}`).set({
    uid: BOB.uid,
    name: BOB.name,
    preambleId: BOB.preambleId,
    photoUrl: "",
  });

  // The friendship, both sides, before the task so the task push audit sees friends.
  await adminDb.doc(`users/${alice.uid}/friends/${BOB.uid}`).set({
    uid: BOB.uid,
    name: BOB.name,
    preambleId: BOB.preambleId,
    addedAt: now,
    productivityPoints: 0,
  });
  await adminDb.doc(`users/${BOB.uid}/friends/${alice.uid}`).set({
    uid: alice.uid,
    name: aliceName,
    preambleId: alicePreambleId,
    addedAt: now,
    productivityPoints: 0,
  });

  // Bob's shared task, with Alice as a pending assignee.
  const members = [BOB.uid, alice.uid];
  await adminDb.doc(`collaborativeTasks/${TASK_ID}`).set({
    schemaVersion: 2,
    taskId: TASK_ID,
    adminUid: BOB.uid,
    adminName: BOB.name,
    memberUids: members,
    assigneeUids: [alice.uid],
    memberUidMap: { [BOB.uid]: true, [alice.uid]: true },
    memberStates: {
      [BOB.uid]: {
        uid: BOB.uid, name: BOB.name, role: "admin", status: "accepted",
        isCompleted: false, completedTimestamp: null, assignedTimestamp: now,
      },
      [alice.uid]: {
        uid: alice.uid, name: aliceName, role: "member", status: "pending",
        isCompleted: false, completedTimestamp: null, assignedTimestamp: now,
      },
    },
    task: {
      id: TASK_ID,
      title: TASK_TITLE,
      description: "Seeded by emulator-tests/android-e2e.mjs",
      createdDate: localDate(now),
      createdTimestamp: now,
      updatedTimestamp: now,
      source: "local",
      subtasksJson: "[]",
    },
    createdAt: now,
    updatedAt: now,
  });

  // The user message and the assistant reply the chat shows on first open.
  const messages = `users/${alice.uid}/ai_chat/${CONVERSATION_ID}/messages`;
  await adminDb.doc(`${messages}/${PROMPT.id}`).set({ role: "user", content: PROMPT.content, timestamp: now - 60_000 });
  await adminDb.doc(`${messages}/${REPLY.id}`).set({
    role: "assistant",
    content: REPLY.content,
    timestamp: now - 30_000,
    modelUsed: REPLY.model,
  });

  console.log(JSON.stringify({ alice: alice.uid, aliceName, bob: BOB.uid, taskId: TASK_ID, conversationId: CONVERSATION_ID }, null, 2));
  return true;
}

async function checkReports() {
  const alice = await aliceUid();
  const abuse = await adminDb.collection("abuseReports").where("reporterUid", "==", alice).get();
  const taskReport = abuse.docs.map((d) => ({ id: d.id, ...d.data() }))
    .find((r) => r.contextType === "shared_task" && r.contextId === TASK_ID);
  check("abuseReports: Alice reported the shared task", taskReport,
    taskReport ? `id=${taskReport.id}` : `found ${abuse.size} report(s) by Alice, none for ${TASK_ID}`);
  if (taskReport) {
    check("  reported user is the task admin (Bob)", taskReport.reportedUid === BOB.uid, taskReport.reportedUid);
    check("  status open, reason set", taskReport.status === "open" && typeof taskReport.reason === "string",
      `${taskReport.status} / ${taskReport.reason}`);
    check("  server snapshot of the task title", taskReport.contextSnapshot?.title === TASK_TITLE,
      JSON.stringify(taskReport.contextSnapshot));
    check("  reporter identity from the token", taskReport.reporterEmail === ALICE_EMAIL, taskReport.reporterEmail);
    check("  alsoBlocked false (unchecked in the sheet)", taskReport.alsoBlocked === false, String(taskReport.alsoBlocked));
  }

  const ai = await adminDb.collection("aiResponseReports").where("messageId", "==", REPLY.id).get();
  const aiReport = ai.docs.map((d) => ({ id: d.id, ...d.data() })).find((r) => r.reporterUid === alice);
  check("aiResponseReports: Alice reported message e2e-ai-1", aiReport,
    aiReport ? `id=${aiReport.id}` : `found ${ai.size} report(s) for ${REPLY.id}`);
  if (aiReport) {
    check("  responseText is the reply", aiReport.responseText === REPLY.content, aiReport.responseText);
    check("  promptText is the user message before it", aiReport.promptText === PROMPT.content, aiReport.promptText);
    check("  model and conversation", aiReport.model === REPLY.model && aiReport.conversationId === CONVERSATION_ID,
      `${aiReport.model} / ${aiReport.conversationId}`);
    check("  appVersionCode 17", aiReport.appVersionCode === 17, String(aiReport.appVersionCode));
  }
}

async function checkBlock() {
  const alice = await aliceUid();
  const block = await read(`users/${alice}/blocked/${BOB.uid}`);
  check(`users/${alice}/blocked/${BOB.uid}`, block && block.uid === BOB.uid && block.name === BOB.name &&
    block.preambleId === BOB.preambleId, JSON.stringify(block));
  const blockedBy = await read(`blockedBy/${BOB.uid}`);
  check(`blockedBy/${BOB.uid} contains Alice`, Array.isArray(blockedBy?.uids) && blockedBy.uids.includes(alice),
    JSON.stringify(blockedBy));
  check("Alice's friend doc for Bob removed", (await read(`users/${alice}/friends/${BOB.uid}`)) === null);
  check("Bob's friend doc for Alice removed", (await read(`users/${BOB.uid}/friends/${alice}`)) === null);

  // Bob, through the client SDK and the deployed rules, can no longer invite Alice.
  const dbBob = await clientDb(BOB.uid);
  let code = "allowed";
  try {
    await setDoc(doc(dbBob, `users/${alice}/invites/${BOB.uid}`), {
      id: BOB.uid,
      senderUid: BOB.uid,
      targetUid: alice,
      senderName: BOB.name,
      senderPreambleId: BOB.preambleId,
      timestamp: Date.now(),
    });
  } catch (err) {
    code = err.code;
  }
  check("client-SDK invite Bob -> Alice is denied", code === "permission-denied", code);
}

async function checkDeleted() {
  const records = await adminDb.collection("deletedAccounts").where("email", "==", ALICE_EMAIL).get();
  check("deletedAccounts record for Alice", records.size === 1, `${records.size} record(s)`);
  if (records.size !== 1) return;
  const record = records.docs[0].data();
  const alice = records.docs[0].id;
  const steps = Object.entries(record.steps ?? {});
  const notDone = steps.filter(([name, value]) => !["revenuecat", "auth"].includes(name) && value !== "done");

  check("(1, 29) record: completed, in_app, identity kept",
    record.status === "completed" && record.source === "in_app" && record.uid === alice &&
      record.displayName === "Alice E2E" && record.lastError === null,
    JSON.stringify({ status: record.status, source: record.source, displayName: record.displayName, lastError: record.lastError }));
  check("(29) purgeAtMs = deletedAt + 180 days",
    typeof record.deletedAt === "number" && record.purgeAtMs === record.deletedAt + 180 * DAY_MS,
    `${record.deletedAt} / ${record.purgeAtMs}`);
  check("(2-26) every step done", steps.length >= 27 && notDone.length === 0, JSON.stringify(record.steps));
  check("(27) RevenueCat skipped in the emulator", record.steps?.revenuecat === "skipped_emulator", record.steps?.revenuecat);
  check("(28) Firebase Auth user gone", !(await authExists(alice)) && record.steps?.auth === "deleted", record.steps?.auth);
  check("(28) Bob's Auth user kept", await authExists(BOB.uid));

  check("(25) users/{alice} removed", (await read(`users/${alice}`)) === null);
  check("(25) users/{alice}/blocked/e2e-bob removed", (await read(`users/${alice}/blocked/${BOB.uid}`)) === null);
  const chat = await adminDb.collection(`users/${alice}/ai_chat/${CONVERSATION_ID}/messages`).get();
  check("(25) AI chat messages removed", chat.empty, `${chat.size} left`);
  const friends = await adminDb.collection(`users/${alice}/friends`).get();
  check("(25) friends subcollection empty", friends.empty, `${friends.size} left`);

  const blockedBy = await read(`blockedBy/${BOB.uid}`);
  check("(6) blockedBy/e2e-bob no longer lists Alice", !(blockedBy?.uids ?? []).includes(alice), JSON.stringify(blockedBy));

  const task = await read(`collaborativeTasks/${TASK_ID}`);
  check("(7) Bob's shared task kept, Alice removed from every member field",
    task && task.adminUid === BOB.uid && !task.memberUids.includes(alice) && !task.assigneeUids.includes(alice) &&
      !(alice in (task.memberUidMap ?? {})) && !(alice in (task.memberStates ?? {})),
    JSON.stringify(task && { memberUids: task.memberUids, assigneeUids: task.assigneeUids, memberUidMap: task.memberUidMap }));

  const aiReports = await adminDb.collection("aiResponseReports").where("reporterUid", "==", alice).get();
  check("(16) Alice's AI response reports deleted", aiReports.empty, `${aiReports.size} left`);

  const taskReports = await adminDb.collection("abuseReports").where("contextId", "==", TASK_ID).get();
  const anonymised = taskReports.docs.map((d) => d.data());
  check("(17) the shared-task report is kept and anonymised",
    anonymised.length === 1 && anonymised.every((r) => !("reporterUid" in r) && !("reporterName" in r) &&
      !("reporterEmail" in r) && r.reporterDeleted === true && r.reportedUid === BOB.uid),
    JSON.stringify(anonymised));

  check("(19) reportCounters/{alice} removed", (await read(`reportCounters/${alice}`)) === null);
  const ids = await adminDb.collection("preambleIds").where("uid", "==", alice).get();
  check("(24) Alice's Preamble IDs removed", ids.empty, ids.docs.map((d) => d.id).join(", "));
  const bob = await read(`users/${BOB.uid}`);
  check("Bob's profile kept", bob && bob.name === BOB.name && bob.preambleId === BOB.preambleId, JSON.stringify(bob));
}

const commands = { seed, "check-reports": checkReports, "check-block": checkBlock, "check-deleted": checkDeleted };
const name = process.argv[2];
let failed = false;
try {
  if (!commands[name]) {
    console.error(`usage: node android-e2e.mjs ${Object.keys(commands).join(" | ")}`);
    failed = true;
  } else {
    await commands[name]();
    for (const r of results) {
      console.log(`${r.ok ? "PASS" : "FAIL"}  ${r.name}${r.detail ? `  [${r.detail}]` : ""}`);
    }
    failed = results.some((r) => !r.ok);
    if (results.length) console.log(`${name}: ${results.filter((r) => r.ok).length}/${results.length} checks passed`);
  }
} catch (err) {
  console.error(err);
  failed = true;
} finally {
  await closeAll();
}
process.exit(failed ? 1 : 0);
