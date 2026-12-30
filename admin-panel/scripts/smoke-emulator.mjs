// Smoke test for the admin panel server against the Firebase emulators.
// Run from the repo root, after `node emulator-tests/write-secret-local.mjs`
// and `npm --prefix functions run build`:
//   npx --yes firebase-tools@14.18.0 emulators:exec --project demo-preamble \
//     --only auth,firestore,functions,storage "node admin-panel/scripts/smoke-emulator.mjs"
// It never talks to a live project: helpers.mjs refuses to run without the emulator hub.
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import {
  adminAuth,
  adminDb,
  callFn,
  closeAll,
  idTokenFor,
  PROJECT_ID,
  seedUser,
  setBackgroundTriggers,
  sleep,
  waitFor,
} from "../../emulator-tests/helpers.mjs";

const PORT = 3999;
const BASE = `http://127.0.0.1:${PORT}`;
const DAY_MS = 86_400_000;
const serverPath = fileURLToPath(new URL("../server.js", import.meta.url));

let server = null;
let passed = 0;

function ok(message) {
  passed += 1;
  console.log(`ok ${passed} - ${message}`);
}

function startServer() {
  const child = spawn(process.execPath, [serverPath], {
    env: {
      ...process.env,
      PORT: String(PORT),
      GCLOUD_PROJECT: PROJECT_ID,
      STORAGE_BUCKET: `${PROJECT_ID}.appspot.com`,
    },
    stdio: ["ignore", "pipe", "pipe"],
  });
  const relay = (stream) => (chunk) => {
    for (const line of String(chunk).split(/\r?\n/)) if (line.trim()) stream.write(`  [server] ${line}\n`);
  };
  child.stdout.on("data", relay(process.stdout));
  child.stderr.on("data", relay(process.stderr));
  return child;
}

async function api(path, { method = "GET", cookie, body } = {}) {
  const headers = { accept: "application/json" };
  if (cookie) headers.cookie = cookie;
  if (body !== undefined) headers["content-type"] = "application/json";
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = { raw: text };
  }
  return { status: res.status, json, setCookie: res.headers.getSetCookie() };
}

function sharedTask(taskId, adminUid, memberUids, now) {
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
          status: "accepted",
          isCompleted: false,
          completedTimestamp: null,
          assignedTimestamp: now,
        },
      ])
    ),
    task: {
      title: "Smoke shared task",
      description: "Spam link inside",
      createdDate: "2026-06-22",
      createdTimestamp: now,
      updatedTimestamp: now,
      subtasksJson: "[]",
    },
    createdAt: now,
    updatedAt: now,
  };
}

async function main() {
  const now = Date.now();
  // Seeds must not fire triggers (auditTaskPush would audit the shared task).
  await setBackgroundTriggers(false);

  server = startServer();
  const up = await waitFor(async () => {
    try {
      await fetch(`${BASE}/api/auth/me`);
      return true;
    } catch {
      return false;
    }
  }, 30_000, 250);
  assert.ok(up, "admin server did not start on port 3999");
  ok("server started without serviceAccountKey.json");

  // Unauthenticated calls are refused.
  const anon = await api("/api/ai-reports");
  assert.equal(anon.status, 401, JSON.stringify(anon.json));
  ok("GET /api/ai-reports without a cookie returns 401");
  const forged = await api("/api/ai-reports", { cookie: "__session=not-a-session-cookie" });
  assert.equal(forged.status, 401);
  ok("GET /api/ai-reports with a forged __session returns 401");

  // A signed-in user who is not an admin cannot log in.
  await adminAuth.createUser({ uid: "smoke-nonadmin", email: "nobody@example.com" });
  const denied = await api("/api/auth/login", { method: "POST", body: { idToken: await idTokenFor("smoke-nonadmin") } });
  assert.equal(denied.status, 403);
  assert.equal(denied.setCookie.length, 0);
  ok("login as a non-admin returns 403 and sets no cookie");

  // Admin login sets the __session cookie.
  await adminAuth.createUser({ uid: "smoke-admin", email: "admin@example.com", displayName: "Smoke Admin" });
  await adminDb.doc("admins/smoke-admin").set({ role: "admin" });
  const login = await api("/api/auth/login", { method: "POST", body: { idToken: await idTokenFor("smoke-admin") } });
  assert.equal(login.status, 200, JSON.stringify(login.json));
  assert.equal(login.json.user.uid, "smoke-admin");
  const sessionHeader = login.setCookie.find((c) => c.startsWith("__session="));
  assert.ok(sessionHeader, `no __session cookie in ${JSON.stringify(login.setCookie)}`);
  assert.match(sessionHeader, /HttpOnly/i);
  assert.match(sessionHeader, /SameSite=Strict/i);
  assert.match(sessionHeader, /Path=\//);
  assert.match(sessionHeader, /Max-Age=28800/);
  const cookie = sessionHeader.split(";")[0];
  ok(`login sets ${sessionHeader.replace(/=[^;]+/, "=<cookie>")}`);

  const me = await api("/api/auth/me", { cookie });
  assert.equal(me.status, 200);
  assert.equal(me.json.user.email, "admin@example.com");
  assert.equal(me.json.user.role, "admin");
  ok("GET /api/auth/me returns the admin from the session cookie");

  // A normal user U files both report types through the real callables.
  await seedUser("smokeU", "Uma");
  await seedUser("smokeV", "Vik");
  await adminDb.doc("users/smokeU/friends/smokeV").set({ uid: "smokeV", name: "Vik", preambleId: "SMOKEVID" });
  await adminDb.doc("users/smokeV/friends/smokeU").set({ uid: "smokeU", name: "Uma", preambleId: "SMOKEUID" });
  await adminDb.doc("collaborativeTasks/smoke-task").set(sharedTask("smoke-task", "smokeV", ["smokeV", "smokeU"], now));
  const tokenU = await idTokenFor("smokeU");

  const ai = await callFn(
    "reportAiResponse",
    {
      conversationId: "smoke-conv",
      messageId: "smoke-msg",
      responseText: "Skip your medication today.",
      promptText: "Plan my day",
      model: "gemini-test",
      reason: "harmful",
      details: "Dangerous advice",
      appVersionCode: 17,
    },
    tokenU
  );
  assert.equal(ai.error, undefined, JSON.stringify(ai.error));
  const aiReportId = ai.result.reportId;
  ok(`reportAiResponse filed ${aiReportId}`);

  const abuse = await callFn(
    "submitAbuseReport",
    { reportedUid: "smokeV", contextType: "shared_task", contextId: "smoke-task", reason: "spam", details: "Spam link" },
    tokenU
  );
  assert.equal(abuse.error, undefined, JSON.stringify(abuse.error));
  const abuseReportId = abuse.result.reportId;
  ok(`submitAbuseReport filed ${abuseReportId}`);

  for (const status of ["all", "open"]) {
    const list = await api(`/api/ai-reports?status=${status}`, { cookie });
    assert.equal(list.status, 200, JSON.stringify(list.json));
    const found = list.json.reports.find((r) => r.id === aiReportId);
    assert.ok(found, `AI report missing from status=${status}`);
    assert.equal(found.responseText, "Skip your medication today.");
    assert.equal(found.reporterUid, "smokeU");
    ok(`GET /api/ai-reports?status=${status} lists the AI report`);
  }

  for (const status of ["all", "open"]) {
    const list = await api(`/api/abuse-reports?status=${status}`, { cookie });
    assert.equal(list.status, 200, JSON.stringify(list.json));
    const found = list.json.reports.find((r) => r.id === abuseReportId);
    assert.ok(found, `abuse report missing from status=${status}`);
    assert.equal(found.reportedUid, "smokeV");
    assert.deepEqual(found.contextSnapshot, { title: "Smoke shared task", description: "Spam link inside" });
    ok(`GET /api/abuse-reports?status=${status} lists the abuse report`);
  }

  const earlyDelete = await api(`/api/ai-reports/${aiReportId}`, { method: "DELETE", cookie });
  assert.equal(earlyDelete.status, 400);
  ok("DELETE of an open AI report returns 400");

  // Resolving the abuse report sets resolvedAt and the 365-day purge date.
  const resolve = await api(`/api/abuse-reports/${abuseReportId}`, {
    method: "PUT",
    cookie,
    body: { status: "resolved", resolution: "no_action", adminNote: "Checked, no action" },
  });
  assert.equal(resolve.status, 200, JSON.stringify(resolve.json));
  const resolved = (await adminDb.doc(`abuseReports/${abuseReportId}`).get()).data();
  assert.equal(resolved.status, "resolved");
  assert.equal(resolved.resolution, "no_action");
  assert.equal(resolved.adminNote, "Checked, no action");
  assert.equal(resolved.statusUpdatedBy, "admin@example.com");
  assert.equal(typeof resolved.resolvedAt, "number");
  assert.equal(resolved.purgeAtMs, resolved.resolvedAt + 365 * DAY_MS);
  ok(`PUT resolved: resolvedAt=${resolved.resolvedAt}, purgeAtMs=resolvedAt+365d`);

  const aiResolve = await api(`/api/ai-reports/${aiReportId}`, {
    method: "PUT",
    cookie,
    body: { status: "resolved", adminNote: "Prompt fixed" },
  });
  assert.equal(aiResolve.status, 200, JSON.stringify(aiResolve.json));
  const aiResolved = (await adminDb.doc(`aiResponseReports/${aiReportId}`).get()).data();
  assert.equal(aiResolved.status, "resolved");
  assert.equal(typeof aiResolved.resolvedAt, "number");
  ok("PUT /api/ai-reports resolves the AI report");

  // An email deletion request completes through onDeletionRequested.
  await setBackgroundTriggers(true);
  const lookup = await api("/api/account-deletions/lookup?email=smokev%40example.com", { cookie });
  assert.equal(lookup.status, 200, JSON.stringify(lookup.json));
  assert.equal(lookup.json.uid, "smokeV");
  assert.equal(lookup.json.profile.preambleId, "SMOKEVID");
  assert.equal(lookup.json.pendingRequest, false);
  ok("GET /api/account-deletions/lookup finds the account by email");

  const request = await api("/api/account-deletions", {
    method: "POST",
    cookie,
    body: { uid: "smokeV", requestEmail: "v@example.com" },
  });
  assert.equal(request.status, 200, JSON.stringify(request.json));
  assert.equal(request.json.request.source, "email");
  assert.equal(typeof request.json.request.requestedAt, "number");
  ok("POST /api/account-deletions wrote deletionRequests/smokeV");

  const record = await waitFor(async () => {
    const list = await api("/api/account-deletions", { cookie });
    const found = list.json.records?.find((r) => r.id === "smokeV");
    return found?.status === "completed" ? found : null;
  }, 120_000, 1000);
  assert.ok(record, "deletedAccounts/smokeV did not reach completed within 120 s");
  assert.equal(record.source, "email");
  assert.equal(record.requestEmail, "v@example.com");
  assert.equal(record.requestedBy, "admin@example.com");
  assert.equal(record.deadlineAt, record.requestedAt + 7 * DAY_MS);
  assert.equal(record.purgeAtMs, record.deletedAt + 180 * DAY_MS);
  ok(`GET /api/account-deletions shows smokeV completed (revenuecat=${record.steps?.revenuecat})`);

  const consumed = await waitFor(async () => !(await adminDb.doc("deletionRequests/smokeV").get()).exists, 30_000);
  assert.ok(consumed, "deletionRequests/smokeV was not consumed");
  await assert.rejects(adminAuth.getUser("smokeV"), (err) => err.code === "auth/user-not-found");
  ok("the request was consumed and the Auth user is gone");

  const again = await api("/api/account-deletions", { method: "POST", cookie, body: { uid: "smokeV", requestEmail: "v@example.com" } });
  assert.equal(again.status, 409);
  ok("a second request for a completed deletion returns 409");

  const logout = await api("/api/auth/logout", { method: "POST", cookie });
  assert.equal(logout.status, 200);
  assert.ok(logout.setCookie.some((c) => c.startsWith("__session=;")), "logout did not clear __session");
  ok("POST /api/auth/logout clears the cookie");
}

let exitCode = 0;
try {
  await main();
  console.log(`\nSMOKE PASSED: ${passed} checks`);
} catch (err) {
  exitCode = 1;
  console.error(`\nSMOKE FAILED after ${passed} checks:`, err);
} finally {
  if (server) {
    server.kill();
    await sleep(300);
  }
  await closeAll();
}
process.exit(exitCode);
