import assert from "node:assert/strict";
import { afterEach, beforeEach, test } from "node:test";
import { deleteRevenueCatCustomer } from "../lib/revenuecat-client.js";

// No test may reach the network: globalThis.fetch is replaced in every test.
const ENV_KEYS = ["FUNCTIONS_EMULATOR", "REVENUECAT_SECRET_API_KEY", "REVENUECAT_PROJECT_ID"];
const realFetch = globalThis.fetch;
const realConsole = { warn: console.warn, error: console.error };
let savedEnv;
let calls;
let logged;

function respondWith(status) {
  globalThis.fetch = async (url, init) => {
    calls.push({ url: String(url), init });
    return new Response(null, { status });
  };
}

beforeEach(() => {
  savedEnv = Object.fromEntries(ENV_KEYS.map((key) => [key, process.env[key]]));
  for (const key of ENV_KEYS) delete process.env[key];
  process.env.REVENUECAT_SECRET_API_KEY = "sk_test_key";
  process.env.REVENUECAT_PROJECT_ID = "proj123";
  calls = [];
  logged = [];
  globalThis.fetch = async () => {
    throw new Error("unexpected fetch");
  };
  console.warn = (...args) => logged.push(args);
  console.error = (...args) => logged.push(args);
});

afterEach(() => {
  for (const key of ENV_KEYS) {
    if (savedEnv[key] === undefined) delete process.env[key];
    else process.env[key] = savedEnv[key];
  }
  globalThis.fetch = realFetch;
  console.warn = realConsole.warn;
  console.error = realConsole.error;
});

test("the emulator guard returns before any request", async () => {
  process.env.FUNCTIONS_EMULATOR = "true";
  respondWith(200);
  assert.equal(await deleteRevenueCatCustomer("user-1"), "skipped_emulator");
  assert.equal(calls.length, 0);
});

test("missing or blank secrets skip the request", async () => {
  respondWith(200);
  for (const [key, value] of [
    ["REVENUECAT_SECRET_API_KEY", ""],
    ["REVENUECAT_SECRET_API_KEY", " \r\n"],
    ["REVENUECAT_PROJECT_ID", ""],
    ["REVENUECAT_PROJECT_ID", "\r\n"],
  ]) {
    process.env.REVENUECAT_SECRET_API_KEY = "sk_test_key";
    process.env.REVENUECAT_PROJECT_ID = "proj123";
    process.env[key] = value;
    assert.equal(await deleteRevenueCatCustomer("user-1"), "skipped_unconfigured", `${key}=${JSON.stringify(value)}`);
  }
  delete process.env.REVENUECAT_SECRET_API_KEY;
  assert.equal(await deleteRevenueCatCustomer("user-1"), "skipped_unconfigured");
  assert.equal(calls.length, 0);
});

test("sends DELETE to the v2 customer URL with the trimmed bearer key", async () => {
  process.env.REVENUECAT_SECRET_API_KEY = " sk_test_key\r\n";
  process.env.REVENUECAT_PROJECT_ID = "proj123\r\n";
  respondWith(200);
  assert.equal(await deleteRevenueCatCustomer("user/1 x"), "deleted");
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, "https://api.revenuecat.com/v2/projects/proj123/customers/user%2F1%20x");
  assert.equal(calls[0].init.method, "DELETE");
  assert.deepEqual(calls[0].init.headers, { Authorization: "Bearer sk_test_key" });
});

test("maps 2xx to deleted, 404 to not_found and anything else to failed", async () => {
  for (const [status, expected] of [
    [200, "deleted"],
    [202, "deleted"],
    [204, "deleted"],
    [404, "not_found"],
    [401, "failed"],
    [429, "failed"],
    [500, "failed"],
  ]) {
    respondWith(status);
    assert.equal(await deleteRevenueCatCustomer("user-1"), expected, `HTTP ${status}`);
  }
});

test("a network error is a failure, and no log line carries the key", async () => {
  respondWith(500);
  assert.equal(await deleteRevenueCatCustomer("user-1"), "failed");
  globalThis.fetch = async () => {
    throw new TypeError("fetch failed");
  };
  assert.equal(await deleteRevenueCatCustomer("user-1"), "failed");
  assert.ok(logged.length >= 2);
  assert.equal(JSON.stringify(logged).includes("sk_test_key"), false);
});
