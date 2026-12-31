// Friend requests end to end: the batches the shipped builds send (v12
// 8312d3d, v17 42dd8e0, HEAD WorkspaceRepository sendInvite / acceptInvite /
// removeFriend) go through the rules in firebase.json, and
// onFriendRequestAccepted notifies the inviter once per accepted invite.
//
// Seeds never set fcmToken, so no push is sent. What the tests count is the
// trigger's claim in notificationEvents, which it makes exactly once per
// friendship, right before it sends to the inviter. The claim id names the
// direction (inviteAcceptedKey(inviter, accepter, since)), so finding the
// inviter's id and not the reverse one shows who would be notified.
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { deleteDoc, doc, writeBatch } from "firebase/firestore";
import { inviteAcceptedKey } from "../functions/lib/notifications/logic.js";
import { adminDb, clientDb, closeAll, reset, seedUser, setBackgroundTriggers, sleep, waitFor } from "./helpers.mjs";

const now = Date.now();
const people = ["alice", "bob", "carol", "dave", "erin", "frank", "grace", "henry", "ivy", "judy", "kim"];
const db = {};

// Friend, WorkspaceInvite and OutgoingInvite as the Android SDK serializes them.
function friendDoc(uid) {
  return { uid, name: uid, preambleId: `${uid.toUpperCase()}ID`, addedAt: now, productivityPoints: 0, photoUrl: null, displayName: uid };
}

function sendInvite(me, targetUid) {
  const batch = writeBatch(db[me]);
  batch.set(doc(db[me], `users/${targetUid}/invites/${me}`), {
    id: me,
    senderUid: me,
    targetUid,
    senderName: me,
    senderPreambleId: `${me.toUpperCase()}ID`,
    timestamp: now,
  });
  batch.set(doc(db[me], `users/${me}/outgoingInvites/${targetUid}`), {
    targetUid,
    targetPreambleId: `${targetUid.toUpperCase()}ID`,
    timestamp: now,
  });
  return batch.commit();
}

function acceptInvite(me, senderUid) {
  const batch = writeBatch(db[me]);
  batch.set(doc(db[me], `users/${me}/friends/${senderUid}`), friendDoc(senderUid));
  batch.set(doc(db[me], `users/${senderUid}/friends/${me}`), friendDoc(me));
  batch.delete(doc(db[me], `users/${me}/invites/${senderUid}`));
  batch.delete(doc(db[me], `users/${senderUid}/outgoingInvites/${me}`));
  return batch.commit();
}

function removeFriend(me, friendUid) {
  const batch = writeBatch(db[me]);
  for (const path of [
    `users/${me}/friends/${friendUid}`,
    `users/${friendUid}/friends/${me}`,
    `users/${me}/outgoingInvites/${friendUid}`,
    `users/${friendUid}/outgoingInvites/${me}`,
    `users/${me}/invites/${friendUid}`,
    `users/${friendUid}/invites/${me}`,
  ]) {
    batch.delete(doc(db[me], path));
  }
  return batch.commit();
}

const exists = async (path) => (await adminDb.doc(path).get()).exists;

/** Every invite-acceptance claim in the ledger, sorted. */
async function acceptanceClaims() {
  const snap = await adminDb.collection("notificationEvents").get();
  return snap.docs.map((d) => d.id).filter((id) => id.startsWith("invite_accepted_")).sort();
}

/** The claim ids of the current friendship between inviter and accepter, both directions. */
async function claimIds(inviter, accepter) {
  const [a, b] = await adminDb.getAll(
    adminDb.doc(`users/${inviter}/friends/${accepter}`),
    adminDb.doc(`users/${accepter}/friends/${inviter}`)
  );
  assert.ok(a.exists && b.exists, `${inviter} and ${accepter} are not friends`);
  const since = a.createTime.valueOf() >= b.createTime.valueOf() ? a.createTime : b.createTime;
  return { inviter: inviteAcceptedKey(inviter, accepter, since), reverse: inviteAcceptedKey(accepter, inviter, since) };
}

/** Accepts a fresh invite and waits for its claim, so earlier trigger runs have had their turn. */
async function acceptAndAwaitClaim(inviter, accepter, timeoutMs = 60_000) {
  await sendInvite(inviter, accepter);
  await acceptInvite(accepter, inviter);
  const ids = await claimIds(inviter, accepter);
  const claimed = await waitFor(async () => exists(`notificationEvents/${ids.inviter}`), timeoutMs);
  assert.ok(claimed, `no acceptance claim for ${inviter} -> ${accepter} within ${timeoutMs / 1000} s`);
  await sleep(2000);
  return ids;
}

before(async () => {
  await reset();
  // A test file that ran earlier may have left the triggers off.
  await setBackgroundTriggers(true);
  for (const uid of people) {
    await seedUser(uid, uid);
    db[uid] = await clientDb(uid);
  }
});

after(closeAll);

const claimsSeen = [];

test("an accepted invite notifies the inviter exactly once", async () => {
  await sendInvite("alice", "bob");
  await acceptInvite("bob", "alice");
  // The accept batch goes through the rules whole: friendship in, invite and mirror out.
  assert.equal(await exists("users/bob/friends/alice"), true);
  assert.equal(await exists("users/alice/friends/bob"), true);
  assert.equal(await exists("users/bob/invites/alice"), false);
  assert.equal(await exists("users/alice/outgoingInvites/bob"), false);

  const ids = await claimIds("alice", "bob");
  // The first trigger run starts a cold functions worker.
  const claimed = await waitFor(async () => exists(`notificationEvents/${ids.inviter}`), 90_000);
  assert.ok(claimed, "onFriendRequestAccepted made no claim for alice within 90 s");
  // Both friend-document creations and the mirror deletion have fired by now;
  // none of them claims anything.
  await sleep(4000);
  assert.deepEqual(await acceptanceClaims(), [ids.inviter]);
  assert.equal(await exists(`notificationEvents/${ids.reverse}`), false);
  claimsSeen.push(ids.inviter);
});

test("declined and withdrawn invites notify nobody", async () => {
  await sendInvite("carol", "dave");
  await deleteDoc(doc(db.dave, "users/dave/invites/carol"));
  await sendInvite("erin", "dave");
  const withdraw = writeBatch(db.erin);
  withdraw.delete(doc(db.erin, "users/dave/invites/erin"));
  withdraw.delete(doc(db.erin, "users/erin/outgoingInvites/dave"));
  await withdraw.commit();

  const control = await acceptAndAwaitClaim("frank", "grace");
  claimsSeen.push(control.inviter);
  assert.deepEqual(await acceptanceClaims(), [...claimsSeen].sort());
});

test("crossed invites: the accepted one notifies, declining the other one later does not", async () => {
  await sendInvite("henry", "ivy");
  await sendInvite("ivy", "henry");
  await acceptInvite("ivy", "henry");
  const ids = await claimIds("henry", "ivy");
  assert.ok(await waitFor(async () => exists(`notificationEvents/${ids.inviter}`), 60_000), "no claim for henry");
  claimsSeen.push(ids.inviter);

  // ivy's own invite to henry is still pending; henry declines it.
  assert.equal(await exists("users/henry/invites/ivy"), true);
  await deleteDoc(doc(db.henry, "users/henry/invites/ivy"));

  const control = await acceptAndAwaitClaim("judy", "kim");
  claimsSeen.push(control.inviter);
  assert.equal(await exists(`notificationEvents/${ids.reverse}`), false);
  assert.deepEqual(await acceptanceClaims(), [...claimsSeen].sort());
});

test("a removed friend who is accepted again is notified again, once", async () => {
  await removeFriend("alice", "bob");
  assert.equal(await exists("users/alice/friends/bob"), false);
  assert.equal(await exists("users/bob/friends/alice"), false);

  const again = await acceptAndAwaitClaim("bob", "alice");
  claimsSeen.push(again.inviter);
  assert.equal(await exists(`notificationEvents/${again.reverse}`), false);
  assert.deepEqual(await acceptanceClaims(), [...claimsSeen].sort());
});
