// Shared helpers for the emulator suites. Run only under
// `firebase emulators:exec --project demo-preamble` (see package.json): the
// emulator hub tells us where auth, firestore, functions and storage listen.
//
// firebase-admin is loaded from functions/node_modules so these tests and the
// compiled functions share one copy (FieldValue sentinels are checked by
// instance). Seeds never set fcmToken, so no trigger tries to push.
import { createRequire } from "node:module";
import { deleteApp as deleteClientApp, initializeApp as initializeClientApp } from "firebase/app";
import { connectAuthEmulator, getAuth as getClientAuth, signInWithCustomToken } from "firebase/auth";
import { connectFirestoreEmulator, getFirestore as getClientFirestore } from "firebase/firestore";

export const PROJECT_ID = "demo-preamble";
export const DATABASE_ID = "preamble";

const hub = process.env.FIREBASE_EMULATOR_HUB;
if (!hub) {
  throw new Error("FIREBASE_EMULATOR_HUB is not set. Run these tests with `npm test` (firebase emulators:exec).");
}
const hostPort = ({ host, port }) => `${host.includes(":") ? `[${host}]` : host}:${port}`;
const emulators = await (await fetch(`http://${hub}/emulators`)).json();
for (const name of ["auth", "firestore", "functions"]) {
  if (!emulators[name]) throw new Error(`The ${name} emulator is not running.`);
}
export const hosts = {
  auth: hostPort(emulators.auth),
  firestore: hostPort(emulators.firestore),
  functions: hostPort(emulators.functions),
  storage: emulators.storage ? hostPort(emulators.storage) : null,
};
process.env.FIRESTORE_EMULATOR_HOST ??= hosts.firestore;
process.env.FIREBASE_AUTH_EMULATOR_HOST ??= hosts.auth;
if (hosts.storage) process.env.FIREBASE_STORAGE_EMULATOR_HOST ??= hosts.storage;

const requireFromFunctions = createRequire(new URL("../functions/package.json", import.meta.url));
const { initializeApp, deleteApp } = requireFromFunctions("firebase-admin/app");
const { getAuth } = requireFromFunctions("firebase-admin/auth");
const { getFirestore, FieldValue } = requireFromFunctions("firebase-admin/firestore");
const { getStorage } = requireFromFunctions("firebase-admin/storage");

const adminApp = initializeApp(
  { projectId: PROJECT_ID, storageBucket: `${PROJECT_ID}.appspot.com` },
  "emulator-tests-admin"
);
export const adminAuth = getAuth(adminApp);
export const adminDb = getFirestore(adminApp, DATABASE_ID);
/** The default bucket, which the functions see as getStorage().bucket(). */
export const adminBucket = getStorage(adminApp).bucket();
export { FieldValue };

export const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/** Polls `probe` until it returns a truthy value (returned) or `timeoutMs` passes (null). */
export async function waitFor(probe, timeoutMs, intervalMs = 500) {
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    const value = await probe();
    if (value) return value;
    if (Date.now() >= deadline) return null;
    await sleep(intervalMs);
  }
}

/**
 * Turns the functions emulator's background (Firestore) triggers off or on,
 * through the emulator hub. Seeds written while they are off fire nothing.
 * Turning them on reloads the functions and returns once they are registered.
 */
export async function setBackgroundTriggers(enabled) {
  const action = enabled ? "enableBackgroundTriggers" : "disableBackgroundTriggers";
  const res = await fetch(`http://${hub}/functions/${action}`, { method: "PUT" });
  if (!res.ok) throw new Error(`${action} failed: HTTP ${res.status} ${await res.text()}`);
}

const clientApps = [];

/** An ID token for `uid` from the Auth emulator (creates the account on first use). */
export async function idTokenFor(uid) {
  const token = await adminAuth.createCustomToken(uid);
  const res = await fetch(
    `http://${hosts.auth}/identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken?key=fake-api-key`,
    {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ token, returnSecureToken: true }),
    }
  );
  const body = await res.json();
  if (!body.idToken) throw new Error(`signInWithCustomToken failed: ${JSON.stringify(body)}`);
  return body.idToken;
}

/**
 * Call an onCall function the way the Android SDK does. Resolves to
 * {result} on success or {error: {status, message}} on an HttpsError.
 */
export async function callFn(name, data, idToken) {
  const headers = { "content-type": "application/json" };
  if (idToken) headers.authorization = `Bearer ${idToken}`;
  const res = await fetch(`http://${hosts.functions}/${PROJECT_ID}/us-central1/${name}`, {
    method: "POST",
    headers,
    body: JSON.stringify({ data }),
  });
  const text = await res.text();
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    throw new Error(`${name} returned HTTP ${res.status}: ${text}`);
  }
  if (body.error) return { error: body.error };
  return { result: body.result };
}

/** A web-SDK Firestore client on the preamble database, signed in as `uid` (or unauthenticated). */
export async function clientDb(uid) {
  const app = initializeClientApp(
    { projectId: PROJECT_ID, apiKey: "fake-api-key" },
    `client-${uid ?? "anon"}-${clientApps.length}`
  );
  clientApps.push(app);
  if (uid) {
    const auth = getClientAuth(app);
    connectAuthEmulator(auth, `http://${hosts.auth}`, { disableWarnings: true });
    await signInWithCustomToken(auth, await adminAuth.createCustomToken(uid));
  }
  const db = getClientFirestore(app, DATABASE_ID);
  const [host, port] = splitHostPort(hosts.firestore);
  connectFirestoreEmulator(db, host, port);
  return db;
}

function splitHostPort(value) {
  const i = value.lastIndexOf(":");
  return [value.slice(0, i).replace(/^\[|\]$/g, ""), Number(value.slice(i + 1))];
}

/** Create an Auth account and its users/{uid} profile and Preamble ID (no fcmToken). */
export async function seedUser(uid, name) {
  const preambleId = `${uid.toUpperCase()}ID`;
  await adminAuth.createUser({ uid, displayName: name, email: `${uid.toLowerCase()}@example.com` });
  await adminDb.doc(`users/${uid}`).set({ uid, name, preambleId, createdAt: Date.now() });
  await adminDb.doc(`preambleIds/${preambleId}`).set({ uid });
  return { uid, name, preambleId };
}

/** Wipe the preamble database and every Auth account in the emulators. */
export async function reset() {
  const auth = { authorization: "Bearer owner" };
  const fs = await fetch(
    `http://${hosts.firestore}/emulator/v1/projects/${PROJECT_ID}/databases/${DATABASE_ID}/documents`,
    { method: "DELETE", headers: auth }
  );
  if (!fs.ok) throw new Error(`Firestore reset failed: HTTP ${fs.status}`);
  const au = await fetch(`http://${hosts.auth}/emulator/v1/projects/${PROJECT_ID}/accounts`, {
    method: "DELETE",
    headers: auth,
  });
  if (!au.ok) throw new Error(`Auth reset failed: HTTP ${au.status}`);
}

/** Close every client and the admin app so the test process can exit. */
export async function closeAll() {
  await Promise.all(clientApps.splice(0).map((app) => deleteClientApp(app)));
  await deleteApp(adminApp);
}
