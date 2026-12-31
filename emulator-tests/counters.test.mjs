// onTaskDeleted reads deletedAccounts/{uid} before it writes a tombstone, so
// that a deleted account gets none. The read fails open: when it errors, the
// tombstone is written as it was before the check existed. A uid that is a
// reserved document id ("__x__") makes the emulator refuse that read with
// INVALID_ARGUMENT, the way a transient Firestore error would surface.
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { adminDb, closeAll, reset, setBackgroundTriggers, waitFor } from "./helpers.mjs";

before(async () => {
  await reset();
  // A test file that ran earlier may have left the triggers off.
  await setBackgroundTriggers(true);
});

after(closeAll);

test("onTaskDeleted writes the tombstone when the deletedAccounts read fails", async () => {
  // Control, which also warms up the cold functions worker.
  await adminDb.doc("tasks/control-task").set({ uid: "live-user", title: "Control" });
  await adminDb.doc("tasks/control-task").delete();
  const control = await waitFor(async () => (await adminDb.doc("deletedTasks/control-task").get()).exists, 90_000);
  assert.ok(control, "onTaskDeleted wrote no tombstone for the control task within 90 s");

  // The read the trigger makes for this uid really fails.
  await assert.rejects(adminDb.doc("deletedAccounts/__x__").get(), (err) => err.code === 3);

  await adminDb.doc("tasks/read-fails").set({ uid: "__x__", title: "Record unreadable" });
  await adminDb.doc("tasks/read-fails").delete();
  const tombstone = await waitFor(async () => (await adminDb.doc("deletedTasks/read-fails").get()).data(), 60_000);
  assert.ok(tombstone, "onTaskDeleted wrote no tombstone when the deletedAccounts read failed");
  assert.equal(tombstone.uid, "__x__");
  assert.equal(tombstone.taskId, "read-fails");
  assert.equal(typeof tombstone.deletedAt, "number");
});
