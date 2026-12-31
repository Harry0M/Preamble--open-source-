/**
 * RevenueCat webhook — the single writer of subscription state.
 *
 * Configure in RevenueCat: Project → Integrations → Webhooks
 *   URL:            https://<region>-<project>.cloudfunctions.net/revenueCatWebhook
 *   Authorization:  Bearer <REVENUECAT_WEBHOOK_SECRET>
 *
 * Three things this handler gets right that are easy to get wrong:
 *
 *  1. Authorization is REQUIRED. The previous version only rejected a *wrong*
 *     header, so a request with no header at all sailed through — anyone who
 *     knew the URL could POST an INITIAL_PURCHASE for any uid and mint
 *     themselves a lifetime subscription.
 *
 *  2. A failed payment does NOT revoke access. Google Play runs a grace period
 *     (and then account hold) while it retries the card. Cutting someone off at
 *     the first failed charge loses a customer who was going to pay anyway, so
 *     access is held until the grace expiry RevenueCat sends.
 *
 *  3. Events are applied in order. Webhooks retry and can arrive out of order;
 *     without a monotonic guard a late EXPIRATION can overwrite a fresh
 *     RENEWAL and downgrade a paying user.
 */
import { onRequest } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { hasVerifiedStudent, writeEntitlement, type AccessState, type Tier } from "./entitlement";

const WEBHOOK_SECRET = process.env.REVENUECAT_WEBHOOK_SECRET || "";

/** Events that mean "user currently has access". */
const GRANTING_EVENTS = new Set([
  "INITIAL_PURCHASE",      // also fires when a free trial starts
  "RENEWAL",
  "UNCANCELLATION",        // auto-renew turned back on
  "PRODUCT_CHANGE",        // upgrade/downgrade between plans
  "NON_RENEWING_PURCHASE", // one-off / lifetime
  "SUBSCRIPTION_EXTENDED", // support-granted extension
  "TEMPORARY_ENTITLEMENT_GRANT",
]);

/** Far-future sentinel for a non-expiring purchase. */
const LIFETIME_MS = 253_402_300_799_000;

function constantTimeEquals(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function isAuthorized(header: string | undefined): boolean {
  // Fail closed: an unset secret means the endpoint is not safe to run.
  if (!WEBHOOK_SECRET) {
    console.error("revenueCatWebhook: REVENUECAT_WEBHOOK_SECRET is not set — rejecting all requests");
    return false;
  }
  if (!header) return false;
  const presented = header.startsWith("Bearer ") ? header.slice(7) : header;
  return constantTimeEquals(presented, WEBHOOK_SECRET);
}

export const revenueCatWebhook = onRequest(
  {
    cors: false,
    timeoutSeconds: 30,
    memory: "256MiB",
    maxInstances: 20,
    secrets: ["REVENUECAT_WEBHOOK_SECRET"],
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    if (!isAuthorized(req.headers.authorization)) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    try {
      const event = req.body?.event || req.body || {};
      const type: string = String(event.type || "");
      const uid: string = String(event.app_user_id || "");
      const productId: string = String(event.product_id || "");
      const periodType: string = String(event.period_type || "").toUpperCase();
      const eventAtMs = Number(event.event_timestamp_ms || Date.now());

      const expirationMs = Number(event.expiration_at_ms || event.expires_date_ms || 0);
      const graceExpirationMs = Number(event.grace_period_expiration_at_ms || 0);

      if (!uid || uid.startsWith("$RCAnonymousID")) {
        // Not an error: anonymous users have nothing to sync.
        res.status(200).json({ status: "ignored_no_firebase_uid" });
        return;
      }

      const db = getFirestore("preamble");
      const now = Date.now();

      // --- Deleted-account guard ----------------------------------------
      // writeEntitlement merges into users/{uid}, so an event for a deleted
      // account would recreate its profile. Ignore events while a deletion
      // runs or after it completed, and for a uid with neither a profile nor
      // an Auth user. A failed run is different: the Auth user is deleted
      // last, so the account may still be live, and the retention sweep
      // stops retrying after 10 attempts. Its events still apply unless the
      // Auth user is gone.
      const [profileSnap, deletionSnap] = await db.getAll(
        db.doc(`users/${uid}`),
        db.doc(`deletedAccounts/${uid}`)
      );
      const deletionFailed = deletionSnap.get("status") === "failed";
      if (deletionSnap.exists && !deletionFailed) {
        console.log("revenueCatWebhook: ignoring event for a deleted account", { uid, type });
        res.status(200).json({ status: "ignored_deleted_account" });
        return;
      }
      if (deletionFailed || !profileSnap.exists) {
        try {
          await getAuth().getUser(uid);
        } catch (err: any) {
          if (err?.code !== "auth/user-not-found") throw err; // 500, so RevenueCat retries
          if (deletionFailed) {
            console.log("revenueCatWebhook: ignoring event for a deleted account", { uid, type });
            res.status(200).json({ status: "ignored_deleted_account" });
          } else {
            console.log("revenueCatWebhook: ignoring event for an unknown uid", { uid, type });
            res.status(200).json({ status: "ignored_unknown_user" });
          }
          return;
        }
      }

      // --- Ordering guard -------------------------------------------------
      // Drop an event that is older than the one already applied. Retries of
      // the same event are harmless (the write is idempotent), but a delayed
      // EXPIRATION arriving after a RENEWAL must not win.
      const existing = profileSnap.data() || {};
      const appliedAt = Number(existing.revenuecat_event_at || 0);
      if (appliedAt > 0 && eventAtMs < appliedAt) {
        console.log("revenueCatWebhook: dropping out-of-order event", { uid, type, eventAtMs, appliedAt });
        res.status(200).json({ status: "ignored_stale_event", type });
        return;
      }

      let tier: Tier;
      let expiresAtMs: number;
      let state: AccessState;
      // Play Billing cannot restrict who buys a product, so a student-priced
      // purchase without server-side verification is possible. It is granted
      // plain PREMIUM (never the student tier) and recorded, so the residual
      // risk stays findable rather than invisible.
      //
      // Left undefined outside a granting event: an expiry or cancellation
      // knows nothing about verification, and writing a default there erased
      // the flag from the subscription it was recorded against.
      let studentProductUnverified: boolean | undefined;

      if (GRANTING_EVENTS.has(type)) {
        const isStudentProduct = productId.toLowerCase().includes("student");
        const verifiedStudent = hasVerifiedStudent(existing, now);
        studentProductUnverified = isStudentProduct && !verifiedStudent;
        if (studentProductUnverified) {
          console.warn("revenueCatWebhook: student product purchased without verification", {
            uid,
            type,
            productId,
          });
        }
        tier = isStudentProduct && verifiedStudent ? "PREMIUM_STUDENT" : "PREMIUM";
        state = periodType === "TRIAL" ? "trialing" : "active";
        expiresAtMs =
          expirationMs > 0
            ? expirationMs
            : type === "NON_RENEWING_PURCHASE"
              ? LIFETIME_MS
              // No expiry on a renewal is unexpected; give a short window so a
              // payer is never locked out, and let the next event correct it.
              : now + 2 * 86_400_000;
      } else {
        switch (type) {
          case "CANCELLATION":
            // Auto-renew off. Access continues to the end of the paid period —
            // this is NOT the moment to downgrade.
            expiresAtMs = expirationMs;
            tier = expirationMs > now ? "PREMIUM" : "UNPREMIUM";
            state = expirationMs > now ? "cancelled" : "expired";
            break;

          case "BILLING_ISSUE": {
            // Payment failed; Google retries through the grace period. Hold
            // access until grace (or the paid period) actually ends.
            const holdUntil = Math.max(graceExpirationMs, expirationMs);
            expiresAtMs = holdUntil;
            tier = holdUntil > now ? "PREMIUM" : "UNPREMIUM";
            state = holdUntil > now ? "grace" : "expired";
            break;
          }

          case "SUBSCRIPTION_PAUSED":
            // Play's pause feature: access stops for the paused window.
            expiresAtMs = 0;
            tier = "UNPREMIUM";
            state = "paused";
            break;

          case "EXPIRATION":
            expiresAtMs = 0;
            tier = "UNPREMIUM";
            state = "expired";
            break;

          case "TRANSFER":
            // The purchase moved to a different RevenueCat app user. This uid
            // is the one losing it; the gaining uid gets its own event.
            expiresAtMs = 0;
            tier = "UNPREMIUM";
            state = "expired";
            break;

          default:
            res.status(200).json({ status: "ignored_event_type", type });
            return;
        }
      }

      await writeEntitlement(db, uid, {
        tier,
        expiresAtMs,
        state,
        productId,
        lastEvent: type,
        eventAtMs,
        studentProductUnverified,
      });

      console.log("revenueCatWebhook applied", { uid, type, periodType, tier, state, expiresAtMs });
      res.status(200).json({ success: true, uid, tier, state });
    } catch (err: any) {
      console.error("revenueCatWebhook failed", { error: err?.message, stack: err?.stack });
      // 500 makes RevenueCat retry, which is what we want for a transient fault.
      res.status(500).json({ error: "Internal error" });
    }
  }
);
