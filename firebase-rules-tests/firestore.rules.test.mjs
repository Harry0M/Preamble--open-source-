import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
} from "firebase/firestore";

// 2026-12-30: compat rules. firebase-firestore-rules.rules leaves the legacy
// task mirror (tasks, tagOverrides) open to its owner without a Premium check
// and accepts the PROMOTIONAL first-run seed that builds 14 and 15 send, until
// no build <= 15 is in use. When the strict rules ship (isCallerPremium() back
// on the mirror, no seed exception on users/{uid}), restore the assertions of
// commit 7209853 and flip the compat ones:
// - bob without Premium is denied his own mirror: assertFails on getDoc
//   tasks/bob-task, setDoc tasks/bob-new and setDoc tagOverrides/bob-new, in
//   place of the four assertSucceeds under "the mirror stays open to its owner";
// - the grant loop checks getDoc tasks/bob-task and setDoc tagOverrides/bob-tag
//   again, next to its tombstone and focus-backup checks;
// - the promoSeed assertSucceeds on users/bob and users/seeded, and matrix rows
//   T1, T2, T5, T6, U7 and U8 at the end, become assertFails.
// Against the 7209853 rules exactly these assertions fail.

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rules = fs.readFileSync(path.join(__dirname, "..", "firebase-firestore-rules.rules"), "utf8");

const testEnv = await initializeTestEnvironment({
  projectId: "demo-preamble",
  firestore: {
    rules,
  },
});

const now = 1_782_044_800_000; // 2026-06-22T00:00:00Z

function authed(uid) {
  return testEnv.authenticatedContext(uid).firestore();
}

function legacyTask(uid, title = "Task") {
  return {
    uid,
    title,
    createdDate: "2026-06-22",
    createdTimestamp: now,
    updatedTimestamp: now,
  };
}

function friend(uid, name) {
  return {
    uid,
    name,
    preambleId: name.toUpperCase(),
    addedAt: now,
    productivityPoints: 0,
  };
}

function collaborativeTask(overrides = {}) {
  return {
    schemaVersion: 2,
    taskId: "shared-1",
    adminUid: "alice",
    adminName: "Alice",
    memberUids: ["alice", "bob"],
    assigneeUids: ["bob"],
    memberUidMap: {
      alice: true,
      bob: true,
    },
    memberStates: {
      alice: {
        uid: "alice",
        name: "Alice",
        role: "admin",
        status: "accepted",
        isCompleted: false,
        completedTimestamp: null,
        assignedTimestamp: now,
      },
      bob: {
        uid: "bob",
        name: "Bob",
        role: "member",
        status: "pending",
        isCompleted: false,
        completedTimestamp: null,
        assignedTimestamp: now,
      },
    },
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

// Friend requests exactly as the shipped builds write them. sendInvite,
// acceptInvite and removeFriend are the same batches in v12 (8312d3d
// repository/WorkspaceRepository.kt:173-188, 191-242, 275-307), v17 (42dd8e0
// :193-208, 211-262, 295-327) and HEAD (:193-208, 211-262, 295-327). The
// documents are Friend, WorkspaceInvite and OutgoingInvite as the Android SDK
// serializes them (every getter, so Friend carries displayName too).
function shippedFriend(uid, name) {
  return {
    uid,
    name,
    preambleId: name.toUpperCase(),
    addedAt: now,
    productivityPoints: 0,
    photoUrl: null,
    displayName: name,
  };
}

function shippedInvite(senderUid, targetUid) {
  return {
    id: senderUid,
    senderUid,
    targetUid,
    senderName: senderUid,
    senderPreambleId: senderUid.toUpperCase(),
    timestamp: now,
  };
}

function sendInviteAsShipped(db, me, targetUid) {
  const batch = writeBatch(db);
  batch.set(doc(db, `users/${targetUid}/invites/${me}`), shippedInvite(me, targetUid));
  batch.set(doc(db, `users/${me}/outgoingInvites/${targetUid}`), {
    targetUid,
    targetPreambleId: targetUid.toUpperCase(),
    timestamp: now,
  });
  return batch.commit();
}

// Two friend documents, then the accepter's invite and the sender's mirror.
function acceptInviteAsShipped(db, me, senderUid) {
  const batch = writeBatch(db);
  batch.set(doc(db, `users/${me}/friends/${senderUid}`), shippedFriend(senderUid, senderUid));
  batch.set(doc(db, `users/${senderUid}/friends/${me}`), shippedFriend(me, me));
  batch.delete(doc(db, `users/${me}/invites/${senderUid}`));
  batch.delete(doc(db, `users/${senderUid}/outgoingInvites/${me}`));
  return batch.commit();
}

// Both friend documents, both mirrors and both invites, whether or not they exist.
function removeFriendAsShipped(db, me, friendUid) {
  const batch = writeBatch(db);
  for (const path of [
    `users/${me}/friends/${friendUid}`,
    `users/${friendUid}/friends/${me}`,
    `users/${me}/outgoingInvites/${friendUid}`,
    `users/${friendUid}/outgoingInvites/${me}`,
    `users/${me}/invites/${friendUid}`,
    `users/${friendUid}/invites/${me}`,
  ]) {
    batch.delete(doc(db, path));
  }
  return batch.commit();
}

async function clear() {
  await testEnv.clearFirestore();
}

try {
  await clear();

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "users/alice"), {is_premium: true, expires_at: Date.now() + 86_400_000});
    await setDoc(doc(db, "tasks/alice-task"), legacyTask("alice", "Alice task"));
    await setDoc(doc(db, "tasks/bob-task"), legacyTask("bob", "Bob task"));
    await setDoc(doc(db, "tagOverrides/alice-tag"), { uid: "alice", tags: "work" });
    await setDoc(doc(db, "tagOverrides/bob-tag"), { uid: "bob", tags: "private" });
  });

  const aliceDb = authed("alice");
  const bobDb = authed("bob");
  const charlieDb = authed("charlie");

  await assertSucceeds(getDoc(doc(aliceDb, "tasks/alice-task")));
  await assertFails(getDoc(doc(aliceDb, "tasks/bob-task")));
  await assertFails(deleteDoc(doc(aliceDb, "tasks/bob-task")));
  await assertSucceeds(setDoc(doc(aliceDb, "tasks/alice-new"), legacyTask("alice", "New task")));
  await assertFails(setDoc(doc(aliceDb, "tasks/alice-for-bob"), legacyTask("bob", "Bad task")));

  const aliceTasksQuery = query(collection(aliceDb, "tasks"), where("uid", "==", "alice"));
  const aliceTasks = await assertSucceeds(getDocs(aliceTasksQuery));
  assert(aliceTasks.docs.length >= 1);

  await assertSucceeds(getDoc(doc(aliceDb, "tagOverrides/alice-tag")));
  await assertFails(getDoc(doc(aliceDb, "tagOverrides/bob-tag")));
  await assertFails(setDoc(doc(aliceDb, "tagOverrides/bad"), { uid: "bob", tags: "x" }));

  // A subscription grants access only to the owner's private mirror.
  await assertFails(setDoc(doc(aliceDb, "tasks/bob-task"), legacyTask("alice")));
  await assertFails(setDoc(doc(aliceDb, "tagOverrides/bob-tag"), { uid: "alice", tags: "x" }));
  // Builds up to versionCode 12 sync every signed-in user's own mirror with no
  // Premium check, and v11 deletes local tasks a snapshot does not contain, so
  // the mirror stays open to its owner until those builds are gone.
  await assertSucceeds(getDoc(doc(bobDb, "tasks/bob-task")));
  await assertSucceeds(getDocs(query(collection(bobDb, "tasks"), where("uid", "==", "bob"))));
  await assertSucceeds(setDoc(doc(bobDb, "tasks/bob-new"), legacyTask("bob")));
  await assertSucceeds(setDoc(doc(bobDb, "tagOverrides/bob-new"), { uid: "bob", tags: "x" }));
  await assertFails(setDoc(doc(bobDb, "users/bob"), { is_premium: true }));
  await assertFails(setDoc(doc(bobDb, "users/bob"), { entitlement_tier: "PRO" }));
  await assertSucceeds(setDoc(doc(bobDb, "users/bob"), { uid: "bob", appVersionCode: 1 }));
  await assertFails(updateDoc(doc(bobDb, "users/bob"), { entitlement_tier: "PROMOTIONAL" }));
  await assertFails(updateDoc(doc(bobDb, "users/bob"), { expires_at: Date.now() + 86_400_000 }));
  await assertSucceeds(updateDoc(doc(bobDb, "users/bob"), { fcmToken: "example", updatedTimestamp: now }));
  for (const [grant, allowed] of [
    [{ is_premium: true, expires_at: 1 }, false],
    [{ entitlement_tier: "PROMOTIONAL", entitlement_expires_at: 0 }, false],
    [{ entitlement_tier: "PRO", expires_at: Date.now() + 86_400_000 }, true],
    [{ is_premium: true, entitlement_tier: "PROMOTIONAL", expires_at: 0 }, true],
    [{ is_premium: false, entitlement_tier: "PRO", expires_at: Date.now() + 86_400_000 }, false],
  ]) {
    await testEnv.withSecurityRulesDisabled(async ctx => {
      await setDoc(doc(ctx.firestore(), "users/bob"), grant);
    });
    const check = allowed ? assertSucceeds : assertFails;
    // isCallerPremium() now guards the tombstones and the focus backup only.
    await check(getDocs(query(collection(bobDb, "deletedTasks"), where("uid", "==", "bob"))));
    await check(setDoc(doc(bobDb, "users/bob/timer_sessions/grant-check"), {
      sessionId: "grant-check", startedAt: now, actualDurationCompleted: 60, updatedAt: serverTimestamp(),
    }));
  }
  await assertFails(getDocs(query(collection(aliceDb, "deletedTasks"), where("uid", "==", "bob"))));

  // The stamp FirebaseTaskSyncManager.ensureUserProfile writes on every sync,
  // onto a profile that already carries server-owned fields.
  await assertSucceeds(setDoc(doc(bobDb, "users/bob"), {
    uid: "bob", lastSeenAt: now, updatedTimestamp: now,
    appVersionCode: 18, appVersionName: "1.8", email: "bob@example.com",
  }, { merge: true }));

  // Builds up to versionCode 15 seed their own PROMOTIONAL label on first run.
  // Accept exactly that shape on a profile without a tier; never a tier the
  // server trusts, and never over a tier the server wrote.
  const promoSeed = { entitlement_tier: "PROMOTIONAL", entitlement_activated_at: now, entitlement_expires_at: 0 };
  await assertFails(setDoc(doc(bobDb, "users/bob"), promoSeed, { merge: true }));
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await setDoc(doc(ctx.firestore(), "users/bob"), { uid: "bob" });
  });
  await assertFails(setDoc(doc(bobDb, "users/bob"), { ...promoSeed, entitlement_tier: "PRO" }, { merge: true }));
  await assertFails(setDoc(doc(bobDb, "users/bob"), { ...promoSeed, entitlement_expires_at: now + 86_400_000 }, { merge: true }));
  await assertFails(setDoc(doc(bobDb, "users/bob"), { ...promoSeed, is_premium: true }, { merge: true }));
  await assertSucceeds(setDoc(doc(bobDb, "users/bob"), promoSeed, { merge: true }));
  await assertFails(setDoc(doc(bobDb, "users/bob"), { ...promoSeed, entitlement_activated_at: now + 1 }, { merge: true }));
  await assertSucceeds(setDoc(doc(authed("seeded"), "users/seeded"), promoSeed, { merge: true }));
  await assertFails(setDoc(doc(authed("seeded-pro"), "users/seeded-pro"), { ...promoSeed, entitlement_tier: "PRO" }));
  // The label grants nothing: the tombstones stay closed to bob.
  await assertFails(getDocs(query(collection(bobDb, "deletedTasks"), where("uid", "==", "bob"))));
  await assertSucceeds(deleteDoc(doc(bobDb, "tasks/bob-task")));
  await assertSucceeds(deleteDoc(doc(bobDb, "tagOverrides/bob-tag")));

  await clear();

  await assertSucceeds(setDoc(doc(aliceDb, "users/bob/invites/alice"), {
    id: "alice",
    senderUid: "alice",
    targetUid: "bob",
    senderName: "Alice",
    senderPreambleId: "ALICE",
    timestamp: now,
  }));

  await assertFails(setDoc(doc(charlieDb, "users/alice/friends/charlie"), friend("charlie", "Charlie")));

  const acceptBatch = writeBatch(bobDb);
  acceptBatch.set(doc(bobDb, "users/bob/friends/alice"), friend("alice", "Alice"));
  acceptBatch.set(doc(bobDb, "users/alice/friends/bob"), friend("bob", "Bob"));
  acceptBatch.delete(doc(bobDb, "users/bob/invites/alice"));
  await assertSucceeds(acceptBatch.commit());

  // Friend requests end to end, with the batches the shipped builds send. The
  // invite's target may delete the one mirror that names them, and only once
  // their invite from the sender is gone, which is what accept and remove do.
  await clear();
  {
    const exists = async (path) => {
      let found;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        found = (await getDoc(doc(context.firestore(), path))).exists();
      });
      return found;
    };
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await setDoc(doc(context.firestore(), "users/alice/outgoingInvites/carol"), {
        targetUid: "carol", targetPreambleId: "CAROL", timestamp: now,
      });
    });

    await assertSucceeds(sendInviteAsShipped(aliceDb, "alice", "bob"));

    // Nobody but the sender touches a pending invite's mirror.
    await assertFails(deleteDoc(doc(charlieDb, "users/alice/outgoingInvites/bob")));
    await assertFails(deleteDoc(doc(bobDb, "users/alice/outgoingInvites/bob")));
    await assertFails(deleteDoc(doc(bobDb, "users/alice/outgoingInvites/carol")));
    await assertFails(getDoc(doc(bobDb, "users/alice/outgoingInvites/bob")));
    await assertFails(updateDoc(doc(bobDb, "users/alice/outgoingInvites/bob"), { timestamp: now + 1 }));
    await assertFails(setDoc(doc(bobDb, "users/alice/outgoingInvites/bob"), { targetUid: "bob" }));
    await assertFails(setDoc(doc(bobDb, "users/alice/outgoingInvites/dave"), { targetUid: "dave" }));

    await assertSucceeds(acceptInviteAsShipped(bobDb, "bob", "alice"));
    assert.equal(await exists("users/bob/friends/alice"), true);
    assert.equal(await exists("users/alice/friends/bob"), true);
    assert.equal(await exists("users/bob/invites/alice"), false);
    assert.equal(await exists("users/alice/outgoingInvites/bob"), false);
    assert.equal(await exists("users/alice/outgoingInvites/carol"), true);

    // Once resolved, a mirror that no longer exists may be deleted again.
    await assertSucceeds(deleteDoc(doc(bobDb, "users/alice/outgoingInvites/bob")));
    await assertFails(deleteDoc(doc(charlieDb, "users/alice/outgoingInvites/bob")));

    // removeFriend from either side, with none of the mirrors and invites left.
    await assertSucceeds(removeFriendAsShipped(aliceDb, "alice", "bob"));
    assert.equal(await exists("users/bob/friends/alice"), false);
    assert.equal(await exists("users/alice/friends/bob"), false);
    await assertSucceeds(sendInviteAsShipped(bobDb, "bob", "alice"));
    await assertSucceeds(acceptInviteAsShipped(aliceDb, "alice", "bob"));
    await assertSucceeds(removeFriendAsShipped(bobDb, "bob", "alice"));

    // removeFriend with invites and mirrors left in both directions.
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "users/alice/friends/bob"), shippedFriend("bob", "bob"));
      await setDoc(doc(db, "users/bob/friends/alice"), shippedFriend("alice", "alice"));
      await setDoc(doc(db, "users/bob/invites/alice"), shippedInvite("alice", "bob"));
      await setDoc(doc(db, "users/alice/invites/bob"), shippedInvite("bob", "alice"));
      await setDoc(doc(db, "users/alice/outgoingInvites/bob"), { targetUid: "bob", targetPreambleId: "BOB", timestamp: now });
      await setDoc(doc(db, "users/bob/outgoingInvites/alice"), { targetUid: "alice", targetPreambleId: "ALICE", timestamp: now });
    });
    await assertFails(deleteDoc(doc(charlieDb, "users/alice/outgoingInvites/bob")));
    await assertSucceeds(removeFriendAsShipped(bobDb, "bob", "alice"));
    for (const path of [
      "users/alice/friends/bob", "users/bob/friends/alice", "users/bob/invites/alice",
      "users/alice/invites/bob", "users/alice/outgoingInvites/bob", "users/bob/outgoingInvites/alice",
    ]) {
      assert.equal(await exists(path), false, path);
    }

    // Decline and withdraw are unchanged.
    await assertSucceeds(sendInviteAsShipped(aliceDb, "alice", "bob"));
    await assertSucceeds(deleteDoc(doc(bobDb, "users/bob/invites/alice")));
    await assertSucceeds(sendInviteAsShipped(charlieDb, "charlie", "bob"));
    const withdraw = writeBatch(charlieDb);
    withdraw.delete(doc(charlieDb, "users/bob/invites/charlie"));
    withdraw.delete(doc(charlieDb, "users/charlie/outgoingInvites/bob"));
    await assertSucceeds(withdraw.commit());
  }

  await clear();

  await assertSucceeds(setDoc(doc(aliceDb, "collaborativeTasks/shared-1"), collaborativeTask()));
  await assertSucceeds(getDoc(doc(bobDb, "collaborativeTasks/shared-1")));
  await assertFails(getDoc(doc(charlieDb, "collaborativeTasks/shared-1")));

  const bobCollaborativeTasksQuery = query(
    collection(bobDb, "collaborativeTasks"),
    where("memberUidMap.bob", "==", true),
  );
  const bobCollaborativeTasks = await assertSucceeds(getDocs(bobCollaborativeTasksQuery));
  assert.equal(bobCollaborativeTasks.docs.length, 1);

  const unsafeCollaborativeTasksQuery = query(
    collection(charlieDb, "collaborativeTasks"),
    where("memberUidMap.bob", "==", true),
  );
  await assertFails(getDocs(unsafeCollaborativeTasksQuery));

  const charlieCollaborativeTasksQuery = query(
    collection(charlieDb, "collaborativeTasks"),
    where("memberUidMap.charlie", "==", true),
  );
  const charlieCollaborativeTasks = await assertSucceeds(getDocs(charlieCollaborativeTasksQuery));
  assert.equal(charlieCollaborativeTasks.docs.length, 0);

  await assertSucceeds(updateDoc(doc(bobDb, "collaborativeTasks/shared-1"), {
    "memberStates.bob.status": "accepted",
    "memberStates.bob.isCompleted": false,
    "memberStates.bob.completedTimestamp": null,
    updatedAt: now + 1,
  }));

  await assertFails(updateDoc(doc(bobDb, "collaborativeTasks/shared-1"), {
    "task.title": "Bob should not edit title",
    updatedAt: now + 2,
  }));

  await assertSucceeds(updateDoc(doc(aliceDb, "collaborativeTasks/shared-1"), {
    task: {
      title: "Fix with AI",
      createdDate: "2026-06-22",
      createdTimestamp: now,
      updatedTimestamp: now + 2,
      subtasksJson: "[]",
      isCompleted: false,
      completedTimestamp: null,
      completedDate: null,
      isSyncing: false,
      syncFailed: false,
    },
    updatedAt: now + 2,
  }));

  await assertSucceeds(updateDoc(doc(bobDb, "collaborativeTasks/shared-1"), {
    "task.subtasksJson": "[{\"id\":\"s1\",\"title\":\"One\",\"isCompleted\":true}]",
    "task.updatedTimestamp": now + 3,
    "memberStates.bob.status": "completed",
    "memberStates.bob.isCompleted": true,
    "memberStates.bob.completedTimestamp": now + 3,
    updatedAt: now + 3,
  }));

  await assertSucceeds(updateDoc(doc(aliceDb, "collaborativeTasks/shared-1"), {
    adminUid: "bob",
    adminName: "Bob",
    memberUids: ["alice", "bob"],
    assigneeUids: ["alice"],
    memberUidMap: {
      alice: true,
      bob: true,
    },
    "memberStates.bob.role": "admin",
    "memberStates.bob.status": "accepted",
    "memberStates.alice.role": "member",
    updatedAt: now + 4,
  }));

  await assertFails(deleteDoc(doc(aliceDb, "collaborativeTasks/shared-1")));
  await assertSucceeds(deleteDoc(doc(bobDb, "collaborativeTasks/shared-1")));

  // Focus backup is scoped to a verified account. A former subscriber may
  // still erase their own archive without restoring it.
  {
    const owner = authed("timer-owner");
    const stranger = authed("timer-stranger");
    const guest = testEnv.unauthenticatedContext().firestore();
    const timerPath = "users/timer-owner/timer_sessions/session-1";
    const timer = doc(owner, timerPath);
    const session = {
      sessionId: "session-1", startedAt: now,
      actualDurationCompleted: 180, updatedAt: serverTimestamp(),
    };
    const setAccess = (uid, granted, expiry) =>
      testEnv.withSecurityRulesDisabled(async ctx => {
        await setDoc(doc(ctx.firestore(), "users", uid), {
          is_premium: granted, expires_at: expiry,
        });
      });
    await setAccess("timer-owner", false, 0);
    await assertFails(setDoc(timer, session));
    await assertFails(getDoc(timer));
    await setAccess("timer-owner", true, Date.now() + 86_400_000);
    await setAccess("timer-stranger", true, Date.now() + 86_400_000);
    await assertSucceeds(setDoc(timer, session));
    await assertSucceeds(getDoc(timer));
    await assertSucceeds(getDocs(collection(owner, "users/timer-owner/timer_sessions")));
    await assertSucceeds(setDoc(timer, session));
    await assertFails(setDoc(timer, { ...session, sessionId: "wrong" }));
    await assertFails(setDoc(timer, { ...session, actualDurationCompleted: 0 }));
    await assertFails(setDoc(timer, { ...session, updatedAt: now }));
    await assertFails(getDoc(doc(guest, timerPath)));
    await assertFails(getDoc(doc(stranger, timerPath)));
    await assertFails(setDoc(doc(stranger, timerPath), session));
    await assertFails(deleteDoc(doc(stranger, timerPath)));
    await setAccess("timer-owner", true, 1);
    // A fresh client forces server re-evaluation after the entitlement changes.
    await assertFails(getDoc(doc(authed("timer-owner"), timerPath)));
    await assertFails(setDoc(timer, session));
    await assertSucceeds(deleteDoc(timer));
  }

  // Student verification is server-only. The OTP challenge, the
  // one-mailbox-one-account claim and the per-mailbox send budget are written
  // by the Admin SDK; a client may not even read its own challenge.
  {
    const student = authed("student");
    const emailHash = "a".repeat(64);
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "student_otp/student"), {
        uid: "student", email: "someone@iitb.ac.in", domain: "iitb.ac.in",
        otpHash: "deadbeef", salt: "cafe", attempts: 0, sentAtMs: now,
        expiresAtMs: now + 600_000, dayKey: "2026-06-22", dailyCount: 1,
      });
      await setDoc(doc(db, `student_emails/${emailHash}`), {
        uid: "someone-else", email: "someone@iitb.ac.in",
        domain: "iitb.ac.in", claimedAtMs: now,
      });
      await setDoc(doc(db, `student_email_sends/${emailHash}`), {
        dayKey: "2026-06-22", dailyCount: 1, lastSentAtMs: now,
      });
    });

    await assertFails(getDoc(doc(student, "student_otp/student")));
    await assertFails(setDoc(doc(student, "student_otp/student"), { attempts: 0 }));
    await assertFails(getDoc(doc(student, `student_emails/${emailHash}`)));
    await assertFails(setDoc(doc(student, `student_emails/${emailHash}`), { uid: "student" }));
    await assertFails(getDoc(doc(student, `student_email_sends/${emailHash}`)));
    await assertFails(setDoc(doc(student, `student_email_sends/${emailHash}`), { dailyCount: 0 }));

    // The student_* stamp on the profile is server-owned too: it decides a
    // price, so a client that could write it could mint its own discount.
    await assertFails(setDoc(doc(student, "users/student"), { student_verified: true }));
    await assertFails(setDoc(doc(student, "users/student"), {
      entitlement_student_expires_at: Date.now() + 86_400_000,
    }));
    await assertSucceeds(setDoc(doc(student, "users/student"), { uid: "student", appVersionCode: 1 }));
  }

  // The rules-compat matrix (2026-12-30), COMPAT column: every profile, mirror,
  // tombstone and focus-backup request a shipped build (v9 to v18) makes, and
  // the attacks the compat rules close. Row ids follow the matrix; profile
  // shapes follow the census of users/{uid} on the preamble database.
  {
    const lifetimeExpiry = 253_402_300_799_000;
    const profile = uid => ({
      uid, email: `${uid}@example.com`, name: "N", lastSeenAt: now - 9e9, updatedTimestamp: now - 9e9,
      appVersionCode: 11, appVersionName: "1.6", baselineScore: 70, percentile: 30,
    });
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      // One of the 245 lifetime users the server granted.
      await setDoc(doc(db, "users/lifetime"), {
        ...profile("lifetime"),
        entitlement_tier: "PROMOTIONAL", entitlement_expires_at: lifetimeExpiry,
        entitlement_activated_at: now - 6e9, entitlement_state: "active",
        is_premium: true, expires_at: lifetimeExpiry,
        plan_id: "complimentary_launch_2026", comp_grant_launch_2026: now - 6e9,
      });
      // A v11 sign-up after the launch-gift cutoff: free, no entitlement fields.
      await setDoc(doc(db, "users/free"), {
        ...profile("free"), discountEligible: false, onboardingCompletedAt: now - 9e9,
      });
      // The v15 profile that carries its own client-written PROMOTIONAL label.
      await setDoc(doc(db, "users/client-promo"), {
        ...profile("client-promo"), appVersionCode: 15, appVersionName: "1.7",
        discountEligible: false, onboardingCompletedAt: now - 9e9,
        entitlement_tier: "PROMOTIONAL", entitlement_expires_at: 0, entitlement_activated_at: now - 9e9,
      });
      for (const uid of ["lifetime", "free", "client-promo"]) {
        await setDoc(doc(db, `tasks/${uid}::t1`), legacyTask(uid));
        await setDoc(doc(db, `deletedTasks/${uid}-t9`), { uid, taskId: "t9", deletedAt: now - 1000 });
      }
    });
    const lifetime = authed("lifetime");
    const free = authed("free");
    const clientPromo = authed("client-promo");
    const seed = { entitlement_tier: "PROMOTIONAL", entitlement_activated_at: now, entitlement_expires_at: 0 };
    // FirebaseTaskSyncManager.ensureUserProfile, the same keys in every build.
    const stamp = (uid, appVersionCode = 11, appVersionName = "1.6") => ({
      uid, lastSeenAt: now, updatedTimestamp: now, appVersionCode, appVersionName, email: `${uid}@example.com`,
    });
    const tasksOf = (db, uid) => getDocs(query(collection(db, "tasks"), where("uid", "==", uid)));
    const tombstonesOf = (db, uid) => getDocs(query(
      collection(db, "deletedTasks"), where("uid", "==", uid), where("deletedAt", ">", 0),
    ));
    // TimerSessionRepository: v17/v18 back up a batch stamped with the server
    // time; v12 pushed a single session with a numeric updatedAt.
    const focusSession = (id, updatedAt) => ({
      sessionId: id, taskId: "t1", taskName: "Read", durationSelected: 1500, actualDurationCompleted: 1500,
      startedAt: now - 2e6, endedAt: now - 5e5, completionStatus: "COMPLETED", createdTimestamp: now - 2e6,
      date: "2026-06-22", updatedAt,
    });
    const focusBackup = (db, uid) => {
      const batch = writeBatch(db);
      batch.set(doc(db, `users/${uid}/timer_sessions/s1`), focusSession("s1", serverTimestamp()));
      return batch.commit();
    };

    await assertSucceeds(setDoc(doc(lifetime, "users/lifetime"), stamp("lifetime"), { merge: true })); // U1
    await assertSucceeds(setDoc(doc(free, "users/free"), stamp("free"), { merge: true })); // U1
    await assertSucceeds(setDoc(doc(lifetime, "users/lifetime"), stamp("lifetime", 18, "1.8"), { merge: true })); // U2
    await assertSucceeds(setDoc(doc(authed("fresh-stamp"), "users/fresh-stamp"), stamp("fresh-stamp"), { merge: true })); // U3
    await assertSucceeds(setDoc(doc(authed("fresh-onboarding"), "users/fresh-onboarding"), {
      name: "N", age: 21, gender: "f", role: "student", tasksPerDay: "moderate", goals: ["study"], goal: "study",
      baselineScore: 70, percentile: 30, discountEligible: true, onboardingCompletedAt: now,
    }, { merge: true })); // U4
    await assertSucceeds(setDoc(doc(free, "users/free"), {
      name: "F2", role: "working", discountEligible: false, onboardingCompletedAt: now,
      preambleId: "ABCD1234", photoUrl: "https://example.com/p.png", preferredLanguages: ["en", "hi"],
    }, { merge: true })); // U5
    await assertSucceeds(updateDoc(doc(free, "users/free"), { fcmToken: "token", fcmTokenUpdatedAt: now })); // U6
    await assertSucceeds(setDoc(doc(authed("fresh-seed"), "users/fresh-seed"), seed, { merge: true })); // U8
    await assertFails(setDoc(doc(free, "users/free"), { entitlement_tier: "PRO" }, { merge: true })); // U9
    await assertFails(setDoc(doc(authed("fresh-pro"), "users/fresh-pro"), { ...seed, entitlement_tier: "PRO" })); // U10
    await assertFails(setDoc(doc(lifetime, "users/lifetime"), seed, { merge: true })); // U11
    await assertFails(setDoc(doc(free, "users/free"), { is_premium: true }, { merge: true })); // U12
    await assertFails(setDoc(doc(authed("fresh-ai"), "users/fresh-ai"), { uid: "fresh-ai", ai_credits: 9999 })); // U13
    await assertFails(setDoc(doc(authed("fresh-tp"), "users/fresh-tp"), { uid: "fresh-tp", tp_blocked_until: 0 })); // U13
    await assertSucceeds(setDoc(doc(free, "tasks/free::t2"), legacyTask("free"))); // T1
    await assertSucceeds(tasksOf(free, "free")); // T2
    await assertSucceeds(setDoc(doc(lifetime, "tasks/lifetime::t2"), legacyTask("lifetime"))); // T3
    await assertSucceeds(tasksOf(lifetime, "lifetime")); // T3
    await assertFails(setDoc(doc(free, "tasks/lifetime::t1"), legacyTask("free"))); // T4
    await assertSucceeds(setDoc(doc(free, "tagOverrides/free::g1"), {
      uid: "free", googleId: "g1", tags: "work", updatedTimestamp: now,
    })); // T5
    await assertSucceeds(tasksOf(clientPromo, "client-promo")); // T6
    await assertSucceeds(tombstonesOf(lifetime, "lifetime")); // D1
    await assertFails(tombstonesOf(free, "free")); // D2
    await assertFails(tombstonesOf(clientPromo, "client-promo")); // D3
    await assertSucceeds(focusBackup(lifetime, "lifetime")); // S1
    await assertFails(setDoc(doc(lifetime, "users/lifetime/timer_sessions/s2"), focusSession("s2", now))); // S2
    await assertSucceeds(getDocs(collection(lifetime, "users/lifetime/timer_sessions"))); // S3
    await assertFails(focusBackup(free, "free")); // S4
    // Last, because it leaves a client-written label on free's profile.
    await assertSucceeds(setDoc(doc(free, "users/free"), seed, { merge: true })); // U7
  }

  // Blocking (Play UGC policy). alice has blocked bob. setUserBlocked writes
  // users/alice/blocked/bob and blockedBy/bob with the Admin SDK; the rules
  // then refuse new invites, friendships, shared tasks and circles between
  // them, in either direction.
  await clear();
  {
    const members = list => Object.fromEntries(list.map(uid => [uid, true]));
    const taskOf = (taskId, list) => collaborativeTask({
      taskId,
      adminUid: "bob",
      adminName: "Bob",
      memberUids: list,
      assigneeUids: list.filter(uid => uid !== "bob"),
      memberUidMap: members(list),
      memberStates: Object.fromEntries(list.map(uid => [uid, {
        uid, name: uid, role: uid === "bob" ? "admin" : "member",
        status: uid === "bob" ? "accepted" : "pending", isCompleted: false,
        completedTimestamp: null, assignedTimestamp: now,
      }])),
    });
    const circleOf = (circleId, list) => ({
      circleId,
      adminUid: "bob",
      name: "Circle",
      memberUids: list,
      memberUidMap: members(list),
      memberStates: Object.fromEntries(list.map(uid => [uid, { uid, name: uid, status: "active" }])),
      createdAt: now,
      updatedAt: now,
    });
    const invite = (senderUid, targetUid) => ({
      id: senderUid,
      senderUid,
      targetUid,
      senderName: senderUid,
      senderPreambleId: senderUid.toUpperCase(),
      timestamp: now,
    });
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "users/alice/blocked/bob"), { uid: "bob", name: "Bob", preambleId: "BOB", blockedAt: now });
      await setDoc(doc(db, "blockedBy/bob"), { uids: ["alice"], updatedAt: now });
      await setDoc(doc(db, "collaborativeTasks/bob-with-alice"), taskOf("bob-with-alice", ["bob", "alice"]));
      await setDoc(doc(db, "collaborativeTasks/bob-with-carol"), taskOf("bob-with-carol", ["bob", "carol"]));
      await setDoc(doc(db, "circles/circle-with-alice"), circleOf("circle-with-alice", ["bob", "alice"]));
      await setDoc(doc(db, "circles/circle-with-carol"), circleOf("circle-with-carol", ["bob", "carol"]));
    });
    const alice = authed("alice");
    const bob = authed("bob");
    const carol = authed("carol");

    // The block list is the owner's to read, and nobody's to write.
    await assertSucceeds(getDoc(doc(alice, "users/alice/blocked/bob")));
    await assertSucceeds(getDocs(collection(alice, "users/alice/blocked")));
    await assertFails(getDoc(doc(bob, "users/alice/blocked/bob")));
    await assertFails(setDoc(doc(alice, "users/alice/blocked/carol"), { uid: "carol", name: "Carol", preambleId: "CAROL", blockedAt: now }));
    await assertFails(deleteDoc(doc(alice, "users/alice/blocked/bob")));
    await assertFails(setDoc(doc(bob, "users/bob/blocked/alice"), { uid: "alice", name: "Alice", preambleId: "ALICE", blockedAt: now }));
    await assertFails(getDoc(doc(bob, "blockedBy/bob")));
    await assertFails(setDoc(doc(bob, "blockedBy/bob"), { uids: [] }));
    await assertFails(setDoc(doc(carol, "blockedBy/carol"), { uids: ["bob"] }));

    // Invites: refused in both directions, open to everyone else.
    await assertFails(setDoc(doc(bob, "users/alice/invites/bob"), invite("bob", "alice")));
    await assertFails(setDoc(doc(alice, "users/bob/invites/alice"), invite("alice", "bob")));
    await assertSucceeds(setDoc(doc(carol, "users/alice/invites/carol"), invite("carol", "alice")));

    // An invite sent before the block can no longer be accepted.
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await setDoc(doc(context.firestore(), "users/bob/invites/alice"), invite("alice", "bob"));
    });
    const blockedAccept = writeBatch(bob);
    blockedAccept.set(doc(bob, "users/bob/friends/alice"), friend("alice", "Alice"));
    blockedAccept.set(doc(bob, "users/alice/friends/bob"), friend("bob", "Bob"));
    blockedAccept.delete(doc(bob, "users/bob/invites/alice"));
    await assertFails(blockedAccept.commit());
    await assertFails(setDoc(doc(bob, "users/bob/friends/alice"), friend("alice", "Alice")));
    // The batch the shipped builds send, which may now delete the sender's
    // mirror, is refused as a whole, in either direction.
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "users/alice/outgoingInvites/bob"), { targetUid: "bob", targetPreambleId: "BOB", timestamp: now });
      await setDoc(doc(db, "users/alice/invites/bob"), invite("bob", "alice"));
      await setDoc(doc(db, "users/bob/outgoingInvites/alice"), { targetUid: "alice", targetPreambleId: "ALICE", timestamp: now });
    });
    await assertFails(acceptInviteAsShipped(bob, "bob", "alice"));
    await assertFails(acceptInviteAsShipped(alice, "alice", "bob"));
    // Nor can a friendship be brought back from a side that was left behind.
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await setDoc(doc(context.firestore(), "users/bob/friends/alice"), shippedFriend("alice", "alice"));
    });
    await assertFails(setDoc(doc(bob, "users/alice/friends/bob"), shippedFriend("bob", "bob")));

    // Shared tasks: bob cannot add alice; existing tasks stay editable.
    await assertFails(setDoc(doc(bob, "collaborativeTasks/new-with-alice"), taskOf("new-with-alice", ["bob", "alice"])));
    await assertSucceeds(setDoc(doc(bob, "collaborativeTasks/new-with-carol"), taskOf("new-with-carol", ["bob", "carol"])));
    await assertSucceeds(updateDoc(doc(bob, "collaborativeTasks/bob-with-alice"), {
      "task.title": "Renamed by bob",
      updatedAt: now + 1,
    }));
    const addAlice = taskOf("bob-with-carol", ["bob", "carol", "alice"]);
    await assertFails(updateDoc(doc(bob, "collaborativeTasks/bob-with-carol"), {
      memberUids: addAlice.memberUids,
      assigneeUids: addAlice.assigneeUids,
      memberUidMap: addAlice.memberUidMap,
      "memberStates.alice": addAlice.memberStates.alice,
      updatedAt: now + 1,
    }));
    const addDave = taskOf("bob-with-carol", ["bob", "carol", "dave"]);
    await assertSucceeds(updateDoc(doc(bob, "collaborativeTasks/bob-with-carol"), {
      memberUids: addDave.memberUids,
      assigneeUids: addDave.assigneeUids,
      memberUidMap: addDave.memberUidMap,
      "memberStates.dave": addDave.memberStates.dave,
      updatedAt: now + 2,
    }));

    // Circles: the same pairs.
    await assertFails(setDoc(doc(bob, "circles/new-circle-alice"), circleOf("new-circle-alice", ["bob", "alice"])));
    await assertSucceeds(setDoc(doc(bob, "circles/new-circle-carol"), circleOf("new-circle-carol", ["bob", "carol"])));
    await assertSucceeds(updateDoc(doc(bob, "circles/circle-with-alice"), { name: "Renamed", updatedAt: now + 1 }));
    const circleAddAlice = circleOf("circle-with-carol", ["bob", "carol", "alice"]);
    await assertFails(updateDoc(doc(bob, "circles/circle-with-carol"), {
      memberUids: circleAddAlice.memberUids,
      memberUidMap: circleAddAlice.memberUidMap,
      "memberStates.alice": circleAddAlice.memberStates.alice,
      updatedAt: now + 1,
    }));
    const circleAddDave = circleOf("circle-with-carol", ["bob", "carol", "dave"]);
    await assertSucceeds(updateDoc(doc(bob, "circles/circle-with-carol"), {
      memberUids: circleAddDave.memberUids,
      memberUidMap: circleAddDave.memberUidMap,
      "memberStates.dave": circleAddDave.memberStates.dave,
      updatedAt: now + 2,
    }));

    // Server-only safety and deletion collections: no client reads or writes.
    for (const path of [
      "abuseReports/x", "aiResponseReports/x", "reportCounters/alice",
      "blockedBy/x", "deletedAccounts/x", "deletionRequests/x",
    ]) {
      await assertFails(getDoc(doc(alice, path)));
      await assertFails(setDoc(doc(alice, path), { uid: "alice" }));
    }
  }

  // Account deletion runs on the server (deleteAccount, Admin SDK). No build
  // deletes its own users/{uid} document, so a client delete is refused, and
  // the Preamble ID directory answers lookups by id but cannot be listed.
  await clear();
  {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "users/bob"), { uid: "bob", name: "Bob", preambleId: "BOB" });
      await setDoc(doc(db, "users/bob/ai_memory/m1"), { text: "Likes mornings" });
      await setDoc(doc(db, "users/bob/ai_chat/c1/messages/m1"), { role: "user", content: "Hi" });
      await setDoc(doc(db, "preambleIds/ALICE"), { uid: "alice" });
      await setDoc(doc(db, "preambleIds/BOB"), { uid: "bob" });
      await setDoc(doc(db, "deletedAccounts/bob"), { uid: "bob", status: "completed" });
      await setDoc(doc(db, "deletionRequests/bob"), { uid: "bob", source: "email" });
    });
    const alice = authed("alice");
    const bob = authed("bob");
    const anon = testEnv.unauthenticatedContext().firestore();

    await assertFails(deleteDoc(doc(bob, "users/bob")));
    await assertFails(deleteDoc(doc(alice, "users/bob")));
    // The owner still reads and updates the profile, and deletes in its subcollections.
    await assertSucceeds(getDoc(doc(bob, "users/bob")));
    await assertSucceeds(updateDoc(doc(bob, "users/bob"), { name: "Bobby", updatedTimestamp: now }));
    await assertSucceeds(deleteDoc(doc(bob, "users/bob/ai_memory/m1")));
    await assertSucceeds(deleteDoc(doc(bob, "users/bob/ai_chat/c1/messages/m1")));

    await assertSucceeds(getDoc(doc(bob, "preambleIds/ALICE")));
    await assertFails(getDoc(doc(anon, "preambleIds/ALICE")));
    await assertFails(getDocs(collection(bob, "preambleIds")));
    await assertFails(getDocs(query(collection(bob, "preambleIds"), where("uid", "==", "alice"))));

    // The owner cannot read their deletion record, nor request or cancel a deletion.
    for (const path of ["deletedAccounts/bob", "deletionRequests/bob"]) {
      await assertFails(getDoc(doc(bob, path)));
      await assertFails(setDoc(doc(bob, path), { uid: "bob", source: "in_app" }));
      await assertFails(deleteDoc(doc(bob, path)));
    }
    await assertFails(setDoc(doc(alice, "deletionRequests/alice"), { uid: "alice", source: "email" }));
  }

  console.log("Firestore rules tests passed");
} finally {
  await testEnv.cleanup();
}
