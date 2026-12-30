// A deletion request sent by email: the admin panel writes
// deletionRequests/{uid}, onDeletionRequested deletes the account and then
// the request itself.
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { adminAuth, adminDb, closeAll, reset, seedUser, setBackgroundTriggers, waitFor } from "./helpers.mjs";

before(async () => {
  await reset();
  // A test file that ran earlier may have left the triggers off.
  await setBackgroundTriggers(true);
  await seedUser("B", "Bilal");
  await seedUser("C", "Chen");
  await adminDb.doc("users/B/friends/C").set({ uid: "C", name: "Chen", preambleId: "CID" });
  await adminDb.doc("users/C/friends/B").set({ uid: "B", name: "Bilal", preambleId: "BID" });
});

after(closeAll);

test("a deletionRequests document deletes the account and is consumed", async () => {
  const requestedAt = Date.now();
  await adminDb.doc("deletionRequests/B").set({
    uid: "B",
    source: "email",
    requestEmail: "b@example.com",
    requestedBy: "admin@example.com",
    requestedAt,
  });

  const record = await waitFor(async () => {
    const data = (await adminDb.doc("deletedAccounts/B").get()).data();
    return data?.status === "completed" ? data : null;
  }, 60_000);
  assert.ok(record, "deletedAccounts/B did not reach status completed within 60 s");
  assert.equal(record.source, "email");
  assert.equal(record.requestEmail, "b@example.com");
  assert.equal(record.requestedBy, "admin@example.com");
  assert.equal(record.email, "b@example.com");
  assert.equal(record.displayName, "Bilal");
  assert.equal(record.preambleId, "BID");
  assert.equal(record.steps.revenuecat, "skipped_emulator");
  assert.equal(record.purgeAtMs, record.deletedAt + 180 * 86_400_000);

  const consumed = await waitFor(async () => !(await adminDb.doc("deletionRequests/B").get()).exists, 30_000);
  assert.ok(consumed, "deletionRequests/B still exists");
  assert.equal((await adminDb.doc("users/B").get()).exists, false);
  assert.equal((await adminDb.doc("preambleIds/BID").get()).exists, false);
  assert.equal((await adminDb.doc("users/C/friends/B").get()).exists, false);
  await assert.rejects(adminAuth.getUser("B"), (err) => err.code === "auth/user-not-found");
  assert.equal((await adminDb.doc("users/C").get()).exists, true);
});
