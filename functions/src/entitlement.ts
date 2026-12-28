/**
 * One vocabulary for "is this user paid", shared by every server surface.
 *
 * Before this module there were two: the webhook wrote `entitlement_tier:"PRO"`
 * and `expires_at`, while the Android app read `entitlement_tier` through a
 * Kotlin enum that has no PRO member and read `entitlement_expires_at`. The
 * enum parse failed silently and fell back to FREE_TIER, so a paying user's
 * entitlement sync reported them as free. Writing both field sets from one
 * place is what stops that class of bug coming back.
 *
 * Tier values are the Kotlin `EntitlementTier` names so the app can parse them
 * directly. We also read the legacy PRO alias when it has a valid expiry.
 */
import { FieldValue, type Firestore, type Transaction } from "firebase-admin/firestore";

/** Mirrors app-side EntitlementTier. */
export type Tier =
  | "FREE_TIER"
  | "UNPREMIUM"
  | "PROMOTIONAL"
  | "PREMIUM"
  | "PREMIUM_STUDENT";

/** Why the user currently holds (or lost) access. Drives in-app messaging. */
export type AccessState =
  | "none"          // never subscribed
  | "trialing"      // inside the free trial
  | "active"        // paid and renewing
  | "cancelled"     // auto-renew off, still inside the paid period
  | "grace"         // payment failed, Google is retrying, access retained
  | "paused"        // user paused the subscription in Play
  | "expired";      // access ended

export interface EntitlementWrite {
  tier: Tier;
  /** Access expiry in ms. Zero is unbounded only for an unlocked tier. */
  expiresAtMs: number;
  state: AccessState;
  productId?: string | null;
  /** RevenueCat event type that produced this write, for debugging. */
  lastEvent?: string;
  /** Monotonic guard: events older than the stored value are ignored. */
  eventAtMs?: number;
  /**
   * True when a student-priced product was granted without server-side student
   * verification. Play Billing cannot restrict who buys a product, so such a
   * purchase is granted plain PREMIUM (never PREMIUM_STUDENT) — this flag only
   * makes the mismatch findable instead of invisible.
   *
   * Leave it undefined on any event that does not grant: only a grant knows
   * whether the purchase was verified, and writing the default would erase what
   * the grant recorded on the first expiry or cancellation afterwards.
   */
  studentProductUnverified?: boolean;
}

/**
 * The student-verification vocabulary, spelled once.
 *
 * Four modules used to spell these keys independently, which is how the
 * entitlement mismatch this file exists to prevent happened in the first place.
 * `studentVerificationConfirm` writes them, `studentStatus` and the RevenueCat
 * webhook read them, and the Firestore rules keep clients out of all of them
 * (none appear in `writesOnlyOwnProfileFields`).
 */
export const STUDENT_FIELDS = {
  verified: "student_verified",
  email: "student_email",
  domain: "student_domain",
  institution: "student_institution",
  verifiedAt: "student_verified_at",
  updatedAt: "student_updated_at",
  expiresAt: "entitlement_student_expires_at",
} as const;

/** What `studentVerificationConfirm` proved about a mailbox. */
export interface StudentVerificationStamp {
  /** Normalized (lowercase, trimmed) academic email address. */
  email: string;
  /** Domain of that address, as matched against the SWOT registry. */
  domain: string;
  /** Institution name resolved from SWOT, or the domain as a fallback. */
  institutionName: string;
  /** When the OTP was confirmed, in ms. */
  verifiedAtMs: number;
  /** When the verification lapses, in ms (STUDENT_VALIDITY_DAYS later). */
  expiresAtMs: number;
}

/**
 * Stamps a confirmed student verification onto `users/{uid}`.
 *
 * Transactional because the confirm path claims the mailbox in the same
 * transaction: both must land together or neither does. The Firestore
 * `Transaction` gives no access to its own `Firestore` instance, so the
 * database handle is passed in rather than the caller passing a reference —
 * the `users/{uid}` path stays spelled in exactly one place.
 */
export function writeStudentVerification(
  tx: Transaction,
  db: Firestore,
  uid: string,
  stamp: StudentVerificationStamp,
): void {
  tx.set(
    db.doc(`users/${uid}`),
    {
      [STUDENT_FIELDS.verified]: true,
      [STUDENT_FIELDS.email]: stamp.email,
      [STUDENT_FIELDS.domain]: stamp.domain,
      [STUDENT_FIELDS.institution]: stamp.institutionName,
      [STUDENT_FIELDS.verifiedAt]: stamp.verifiedAtMs,
      [STUDENT_FIELDS.expiresAt]: stamp.expiresAtMs,
      [STUDENT_FIELDS.updatedAt]: FieldValue.serverTimestamp(),
    },
    { merge: true },
  );
}

/**
 * True when the profile holds a student verification that has not lapsed.
 *
 * An expiry of zero means unbounded, matching `hasPremiumAccess`. Only the
 * server-written flag is trusted; `discountEligible` is client-writable and is
 * informational only.
 */
export function hasVerifiedStudent(data: Record<string, unknown>, now = Date.now()): boolean {
  if (data[STUDENT_FIELDS.verified] !== true) return false;
  const expiresAtMs = Number(data[STUDENT_FIELDS.expiresAt] || 0);
  return expiresAtMs === 0 || expiresAtMs > now;
}

/** Mirrors isCallerPremium in Firestore rules. Old clients could seed a
 * PROMOTIONAL label, so only trust the server flag or an expiring legacy PRO.
 * A missed webhook must never extend a finite grant past its expiry. */
export function hasPremiumAccess(data: Record<string, unknown>, now = Date.now()): boolean {
  const expiry = data.expires_at === undefined ? 0 : data.expires_at;
  if (typeof expiry !== "number" || !Number.isFinite(expiry)) return false;
  if (data.is_premium === true) return expiry === 0 || expiry > now;
  return data.is_premium === undefined && data.entitlement_tier === "PRO" && expiry > now;
}

/** True when a tier grants premium features. */
export function tierUnlocks(tier: Tier): boolean {
  return tier === "PROMOTIONAL" || tier === "PREMIUM" || tier === "PREMIUM_STUDENT";
}

/**
 * Writes an entitlement in every shape the system reads.
 *
 * Field map:
 *   entitlement_tier / entitlement_expires_at / entitlement_activated_at
 *     → read by the Android app (data/Entitlement.kt)
 *   is_premium / expires_at / entitlement_state
 *     → read by Firestore rules (isCallerPremium) and the AI quota functions
 *
 * `is_premium` is deliberately a plain boolean that already accounts for grace
 * periods, so every consumer can trust it without re-deriving the policy.
 */
export async function writeEntitlement(
  db: Firestore,
  uid: string,
  w: EntitlementWrite,
): Promise<void> {
  const unlocked = tierUnlocks(w.tier) && (w.expiresAtMs === 0 || w.expiresAtMs > Date.now());

  await db.doc(`users/${uid}`).set(
    {
      // App-facing (Kotlin enum names + the field names Entitlement.kt reads)
      entitlement_tier: w.tier,
      entitlement_expires_at: w.expiresAtMs,
      entitlement_activated_at: FieldValue.serverTimestamp(),

      // Server-facing: rules and quota checks
      is_premium: unlocked,
      expires_at: w.expiresAtMs,
      entitlement_state: w.state,

      // Diagnostics
      plan_id: w.productId ?? null,
      revenuecat_last_event: w.lastEvent ?? null,
      revenuecat_event_at: w.eventAtMs ?? Date.now(),
      revenuecat_updated_at: FieldValue.serverTimestamp(),

      // Written only by the events that state it — a grant. An expiry,
      // cancellation or billing issue says nothing about verification, and
      // writing the default there wiped the flag off the very subscription it
      // exists to make findable.
      ...(w.studentProductUnverified === undefined
        ? {}
        : { student_product_unverified: w.studentProductUnverified === true }),
    },
    { merge: true },
  );
}

/**
 * Far-future sentinel meaning "never expires".
 *
 * Deliberately a real timestamp rather than 0. Zero is ambiguous across the
 * stack — the app's EntitlementStore reads it as lifetime, but the Firestore
 * security rules require `expires_at > now`, so a 0 would silently fail every
 * rules-level premium check. A date in the year 9999 satisfies all three
 * consumers without special-casing.
 */
export const LIFETIME_EXPIRY_MS = 253_402_300_799_000;

/**
 * Grants a complimentary subscription.
 *
 * Used for the launch gift to existing users. PROMOTIONAL rather than PREMIUM
 * so these users are distinguishable in analytics from real payers, and so the
 * app can show them "your free month" instead of "manage subscription" — they
 * have nothing to manage in Play.
 *
 * Never shortens an existing entitlement: if the user already has longer
 * access (a real subscription, or a previous grant), that wins.
 *
 * @param days length of the grant, or null for a permanent one.
 */
export async function grantComplimentary(
  db: Firestore,
  uid: string,
  days: number | null,
  reason: string,
): Promise<{ granted: boolean; expiresAtMs: number }> {
  const userRef = db.doc(`users/${uid}`);

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(userRef);
    const data = snap.data() || {};

    // Idempotent: one grant per reason, ever.
    const alreadyKey = `comp_grant_${reason}`;
    if (data[alreadyKey]) {
      return { granted: false, expiresAtMs: Number(data.expires_at || 0) };
    }

    const now = Date.now();
    const target = days === null ? LIFETIME_EXPIRY_MS : now + days * 86_400_000;
    const existing = Number(data.expires_at || 0);

    // Real paid access always outranks a gift.
    if (existing > target) {
      tx.set(userRef, { [alreadyKey]: now }, { merge: true });
      return { granted: false, expiresAtMs: existing };
    }

    tx.set(
      userRef,
      {
        entitlement_tier: "PROMOTIONAL",
        entitlement_expires_at: target,
        entitlement_activated_at: now,
        is_premium: true,
        expires_at: target,
        entitlement_state: "active",
        plan_id: `complimentary_${reason}`,
        [alreadyKey]: now,
        revenuecat_updated_at: FieldValue.serverTimestamp(),
      },
      { merge: true },
    );

    return { granted: true, expiresAtMs: target };
  });
}
