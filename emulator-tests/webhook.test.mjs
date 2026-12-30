// The RevenueCat webhook after an account deletion: writeEntitlement merges
// into users/{uid}, so without the guard a late event would recreate the
// deleted profile.
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { adminAuth, adminDb, callFn, closeAll, hosts, idTokenFor, PROJECT_ID, reset, seedUser } from "./helpers.mjs";

// The value write-secret-local.mjs puts in functions/.secret.local.
const WEBHOOK_SECRET = "emulator-webhook-secret";
const DAY_MS = 86_400_000;

async function postEvent(type, appUserId, extra = {}) {
  const now = Date.now();
  const res = await fetch(`http://${hosts.functions}/${PROJECT_ID}/us-central1/revenueCatWebhook`, {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${WEBHOOK_SECRET}` },
    body: JSON.stringify({
      event: {
        type,
        app_user_id: appUserId,
        product_id: "preamble_premium_monthly",
        period_type: "NORMAL",
        event_timestamp_ms: now,
        expiration_at_ms: now + 30 * DAY_MS,
        ...extra,
      },
    }),
  });
  return { status: res.status, body: await res.json() };
}

before(async () => {
  await reset();
  await seedUser("A", "Asha");
  const tokenA = await idTokenFor("A");
  const { result, error } = await callFn("deleteAccount", { confirm: true }, tokenA);
  assert.equal(error, undefined, JSON.stringify(error));
  assert.equal(result.ok, true);
});

after(closeAll);

test("events for a deleted account are ignored and do not recreate users/{uid}", async () => {
  for (const type of ["RENEWAL", "EXPIRATION"]) {
    const { status, body } = await postEvent(type, "A");
    assert.equal(status, 200, type);
    assert.deepEqual(body, { status: "ignored_deleted_account" }, type);
    assert.equal((await adminDb.doc("users/A").get()).exists, false, `users/A after ${type}`);
  }
  assert.equal((await adminDb.doc("deletedAccounts/A").get()).data().status, "completed");
});

test("an event for a uid that never existed is ignored", async () => {
  const { status, body } = await postEvent("INITIAL_PURCHASE", "never-existed");
  assert.equal(status, 200);
  assert.deepEqual(body, { status: "ignored_unknown_user" });
  assert.equal((await adminDb.doc("users/never-existed").get()).exists, false);
});

test("events for existing users are still applied", async () => {
  // An Auth user whose profile has not been written yet (a first purchase).
  await adminAuth.createUser({ uid: "buyer", email: "buyer@example.com" });
  const first = await postEvent("INITIAL_PURCHASE", "buyer");
  assert.equal(first.status, 200);
  assert.equal(first.body.success, true);
  const buyer = (await adminDb.doc("users/buyer").get()).data();
  assert.equal(buyer.is_premium, true);
  assert.equal(buyer.entitlement_tier, "PREMIUM");

  await seedUser("payer", "Payer");
  const renewal = await postEvent("RENEWAL", "payer");
  assert.equal(renewal.status, 200);
  assert.equal(renewal.body.success, true);
  const payer = (await adminDb.doc("users/payer").get()).data();
  assert.equal(payer.is_premium, true);
  assert.equal(payer.name, "Payer");
});
