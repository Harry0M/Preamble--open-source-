/**
 * Launch gift: one free month of Premium for users who were already on the app
 * before paid plans existed.
 *
 * Why a backfill job and not a client-side check: the grant has to be
 * unforgeable (a client could otherwise award itself a month repeatedly) and it
 * has to be decided by *account age*, which only the server can establish.
 *
 * Two entry points:
 *   grantLaunchGift  — admin-triggered backfill over existing accounts.
 *   claimLaunchGift  — a user who was missed (e.g. signed in during the
 *                      rollout) can still claim, but the server re-checks their
 *                      account age before granting.
 *
 * Both are idempotent: `grantComplimentary` records `comp_grant_<reason>` on
 * the user document, so re-running the backfill never extends anyone twice.
 */
import { onRequest } from "firebase-functions/v2/https";
import { getFirestore, type Firestore } from "firebase-admin/firestore";
import { getAuth } from "firebase-admin/auth";
import { grantComplimentary } from "./entitlement";

/**
 * Length of the launch gift. `null` means permanent.
 *
 * These users installed a free app and have tasks in it. Grandfathering them
 * forever costs roughly $0.03/user/month on the free tier — a few dollars a
 * month in total — and buys the one thing a launch cannot recover from, which
 * is a wave of one-star reviews from the only users who can already vouch for
 * the app. The arithmetic is not close.
 */
const GIFT_DAYS: number | null = null;

/** Grant key — changing this would re-gift everyone, so treat it as permanent. */
const GIFT_REASON = "launch_2026";

/**
 * Accounts that must NOT receive the gift, lower-cased.
 *
 * Developer and QA accounts: they need to see the free tier and the paywall as
 * a real user does. A permanently-Premium test account makes the entire
 * subscription flow untestable, which is exactly the bug you discover after
 * launch.
 *
 * Extendable without a redeploy via Firestore `config/launch`.`excludedEmails`.
 */
const DEFAULT_EXCLUDED_EMAILS = [
  "palhariom698@gmail.com",
  "outofthoughts01@gmail.com",
];

async function resolveExclusions(db: Firestore): Promise<Set<string>> {
  const emails = new Set(DEFAULT_EXCLUDED_EMAILS.map(e => e.toLowerCase()));
  try {
    const doc = await db.doc("config/launch").get();
    const extra = doc.data()?.excludedEmails;
    if (Array.isArray(extra)) {
      for (const e of extra) {
        if (typeof e === "string" && e.includes("@")) emails.add(e.trim().toLowerCase());
      }
    }
  } catch {
    // Compiled-in list is enough; never fail the backfill over this.
  }
  return emails;
}

/**
 * Admin token for the backfill endpoint. Set alongside the other secrets:
 *   firebase functions:secrets:set ADMIN_TASK_SECRET
 */
const ADMIN_SECRET = process.env.ADMIN_TASK_SECRET || "";

/**
 * Cutoff: only accounts created before this instant are eligible. Set it to
 * the moment paid plans go live so brand-new signups get the standard 3-day
 * trial instead of a free month.
 *
 * Override without redeploying via Firestore `config/launch`.`giftCutoffMs`.
 */
const DEFAULT_CUTOFF_MS = Date.parse("2026-10-15T00:00:00Z");

async function resolveCutoff(db: Firestore): Promise<number> {
  try {
    const doc = await db.doc("config/launch").get();
    const value = Number(doc.data()?.giftCutoffMs || 0);
    if (Number.isFinite(value) && value > 0) return value;
  } catch {
    // fall through to the compiled-in default
  }
  return DEFAULT_CUTOFF_MS;
}

/** Account creation time from Firebase Auth, which the client cannot forge. */
async function accountCreatedAtMs(uid: string): Promise<number> {
  try {
    const user = await getAuth().getUser(uid);
    const created = Date.parse(user.metadata.creationTime);
    return Number.isFinite(created) ? created : 0;
  } catch {
    return 0;
  }
}

/**
 * POST /grantLaunchGift
 * Header: Authorization: Bearer <ADMIN_TASK_SECRET>
 * Body:   { "dryRun": true, "limit": 500, "startAfter": "<uid>" }
 *
 * Pages through Auth users rather than Firestore so accounts that never wrote
 * a profile document are still included. Returns the last uid processed so the
 * caller can resume — Auth listing is cursor-based and a large project will
 * need several calls.
 */
export const grantLaunchGift = onRequest(
  { cors: false, timeoutSeconds: 540, memory: "512MiB", secrets: ["ADMIN_TASK_SECRET"] },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }
    if (!ADMIN_SECRET || req.headers.authorization !== `Bearer ${ADMIN_SECRET}`) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    const db = getFirestore("preamble");
    const cutoffMs = await resolveCutoff(db);
    const excluded = await resolveExclusions(db);
    const dryRun = req.body?.dryRun !== false; // default to a dry run
    const pageSize = Math.min(1000, Math.max(1, Number(req.body?.limit) || 500));
    const startAfter: string | undefined = req.body?.startAfter || undefined;

    let examined = 0;
    let eligible = 0;
    let granted = 0;
    let skippedTooNew = 0;
    let skippedExcluded = 0;
    let skippedAlready = 0;
    const excludedSeen: string[] = [];
    let lastUid: string | null = null;

    try {
      const page = await getAuth().listUsers(pageSize, startAfter);

      for (const user of page.users) {
        examined++;
        lastUid = user.uid;

        const email = (user.email || "").toLowerCase();
        if (email && excluded.has(email)) {
          skippedExcluded++;
          excludedSeen.push(email);
          continue;
        }

        const created = Date.parse(user.metadata.creationTime);
        if (!Number.isFinite(created) || created >= cutoffMs) {
          skippedTooNew++;
          continue;
        }
        eligible++;

        if (dryRun) continue;

        const result = await grantComplimentary(db, user.uid, GIFT_DAYS, GIFT_REASON);
        if (result.granted) granted++;
        else skippedAlready++;
      }

      res.json({
        dryRun,
        cutoffMs,
        cutoffIso: new Date(cutoffMs).toISOString(),
        giftDays: GIFT_DAYS,
        permanent: GIFT_DAYS === null,
        examined,
        eligible,
        granted,
        skippedTooNew,
        skippedExcluded,
        skippedAlready,
        excludedSeen,
        nextPageToken: page.pageToken ?? null,
        lastUid,
        hint: page.pageToken
          ? "More users remain — call again with startAfter set to nextPageToken."
          : "All users processed.",
      });
    } catch (err: any) {
      console.error("grantLaunchGift failed", { error: err?.message });
      res.status(500).json({ error: "Backfill failed", examined, granted });
    }
  }
);

/**
 * POST /claimLaunchGift   (user-authenticated)
 *
 * Safety net for an eligible user the backfill missed. The server decides
 * eligibility from the Auth creation timestamp, so a client cannot claim by
 * asserting it is old.
 */
export const claimLaunchGift = onRequest(
  { cors: true, timeoutSeconds: 30 },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const authHeader = req.headers.authorization;
    if (!authHeader?.startsWith("Bearer ")) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    let uid: string;
    try {
      uid = (await getAuth().verifyIdToken(authHeader.slice(7))).uid;
    } catch {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    const db = getFirestore("preamble");
    const cutoffMs = await resolveCutoff(db);
    const excluded = await resolveExclusions(db);

    // Same exclusion list as the backfill. Without this a test account could
    // simply claim the gift itself and become permanently Premium, which is the
    // thing the exclusion exists to prevent.
    const email = (await getAuth().getUser(uid).catch(() => null))?.email?.toLowerCase();
    if (email && excluded.has(email)) {
      res.status(403).json({
        eligible: false,
        message: "This account is not eligible for the launch offer.",
      });
      return;
    }

    const created = await accountCreatedAtMs(uid);

    if (created === 0 || created >= cutoffMs) {
      res.status(403).json({
        eligible: false,
        message: "This offer is for accounts created before paid plans launched.",
      });
      return;
    }

    const result = await grantComplimentary(db, uid, GIFT_DAYS, GIFT_REASON);
    res.json({
      eligible: true,
      granted: result.granted,
      expiresAtMs: result.expiresAtMs,
      permanent: GIFT_DAYS === null,
      message: result.granted
        ? "Premium is now active on your account, permanently, as an early user."
        : "You already have this offer, or longer access.",
    });
  }
);
