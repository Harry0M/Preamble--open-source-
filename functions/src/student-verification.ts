import crypto from "crypto";
import { onRequest } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import {
  FieldValue,
  getFirestore,
  type DocumentData,
  type DocumentReference,
  type Firestore,
} from "firebase-admin/firestore";
import { writeStudentVerification } from "./entitlement";
import {
  isMailerConfigured,
  messageFor,
  sendStudentOtpEmail,
  type MailerFailure,
} from "./student-mailer";
import {
  OTP_MAX_DAILY_SENDS,
  OTP_MAX_VERIFY_ATTEMPTS,
  OTP_RESEND_COOLDOWN_MS,
  OTP_TTL_MS,
  STUDENT_MAX_AGE_EXCLUSIVE,
  STUDENT_MIN_AGE,
  STUDENT_VALIDITY_DAYS,
  domainSuffixes,
  hashEmail,
  hashOtp,
  isEligibleStudentAge,
  maskEmail,
  parseStudentEmail,
  swotCandidatePaths,
  verifyOtpHash,
} from "./student-policy";

const SWOT_BASE_URL = "https://raw.githubusercontent.com/JetBrains/swot/master/lib/domains";
const SWOT_CACHE_TTL_MS = 30 * 60 * 1000;
const DAY_MS = 86_400_000;

interface CacheEntry<T> {
  value: T;
  expiresAtMs: number;
}

let stoplistCache: CacheEntry<Set<string>> | null = null;
const swotLookupCache = new Map<string, CacheEntry<string | null>>();

async function verifyAuth(authHeader: string | undefined) {
  if (!authHeader?.startsWith("Bearer ")) return null;
  try {
    return await getAuth().verifyIdToken(authHeader.slice(7));
  } catch {
    return null;
  }
}

async function fetchWithTimeout(url: string, timeoutMs = 4500): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, { signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

async function loadSwotStoplist(): Promise<Set<string>> {
  const now = Date.now();
  if (stoplistCache && stoplistCache.expiresAtMs > now) {
    return stoplistCache.value;
  }
  try {
    const res = await fetchWithTimeout(`${SWOT_BASE_URL}/stoplist.txt`);
    if (!res.ok) return new Set();
    const lines = (await res.text())
      .split(/\r?\n/)
      .map((l) => l.trim().toLowerCase())
      .filter((l) => l.length > 0 && !l.startsWith("#"));
    const set = new Set(lines);
    stoplistCache = { value: set, expiresAtMs: now + SWOT_CACHE_TTL_MS };
    return set;
  } catch {
    return new Set();
  }
}

interface StudentRuntimeConfig {
  allowedDomains: Set<string>;
  blockedDomains: Set<string>;
  /**
   * The configured Resend sender, or null when none is set.
   *
   * There is deliberately no default: the old fallback was Resend's shared
   * test domain, which only delivers to the Resend account owner, so it made
   * every real student's code silently undeliverable. Precedence is
   * `config/student.fromEmail`, then the optional `RESEND_FROM_EMAIL` env var,
   * then unconfigured — and unconfigured refuses before a challenge is issued.
   */
  fromEmail: string | null;
}

async function loadStudentConfig(db: Firestore): Promise<StudentRuntimeConfig> {
  const envFrom = process.env.RESEND_FROM_EMAIL?.trim() || null;
  try {
    const snap = await db.doc("config/student").get();
    const data = snap.data() || {};
    const toSet = (arr: unknown) =>
      new Set(
        Array.isArray(arr)
          ? arr.map((x) => String(x || "").trim().toLowerCase()).filter(Boolean)
          : [],
      );
    const configuredFrom =
      typeof data.fromEmail === "string" && data.fromEmail.trim() ? data.fromEmail.trim() : null;
    return {
      allowedDomains: toSet(data.allowedDomains),
      blockedDomains: toSet(data.blockedDomains),
      fromEmail: configuredFrom ?? envFrom,
    };
  } catch {
    return { allowedDomains: new Set(), blockedDomains: new Set(), fromEmail: envFrom };
  }
}

/**
 * The answer to "is this an academic domain", with "we could not find out" kept
 * separate from "no".
 *
 * Collapsing the two is how a GitHub outage tells a real student they are not a
 * student, which is both wrong and unactionable.
 */
type SwotLookup =
  | { status: "match"; institutionName: string }
  | { status: "no-match" }
  | { status: "unavailable" };

/**
 * Checks JetBrains/swot on GitHub plus Firestore allow/block overrides for academic affiliation.
 * Only a definitive answer is cached — an outage must not be remembered as "not a student".
 */
async function lookupCollegeInSwot(
  domain: string,
  config: StudentRuntimeConfig,
): Promise<SwotLookup> {
  const suffixes = domainSuffixes(domain);
  if (suffixes.some((s) => config.blockedDomains.has(s))) return { status: "no-match" };
  if (suffixes.some((s) => config.allowedDomains.has(s))) {
    return { status: "match", institutionName: domain };
  }

  const now = Date.now();
  const cached = swotLookupCache.get(domain);
  if (cached && cached.expiresAtMs > now) {
    return cached.value === null
      ? { status: "no-match" }
      : { status: "match", institutionName: cached.value };
  }

  const stoplist = await loadSwotStoplist();
  if (suffixes.some((s) => stoplist.has(s))) {
    swotLookupCache.set(domain, { value: null, expiresAtMs: now + SWOT_CACHE_TTL_MS });
    return { status: "no-match" };
  }

  const paths = swotCandidatePaths(domain);

  // Query candidates concurrently from most specific to broader. A 404 is a
  // real answer ("this path is not in the registry"); anything else — a network
  // error, a timeout, a 5xx — means we never got one.
  const results = await Promise.all(
    paths.map(async (relPath) => {
      try {
        const res = await fetchWithTimeout(`${SWOT_BASE_URL}/${relPath}`);
        if (res.status === 404) return { relPath, kind: "miss" as const };
        if (!res.ok) return { relPath, kind: "error" as const };
        const body = (await res.text()).trim();
        const firstLine = body.split(/\r?\n/)[0]?.trim() || domain;
        return { relPath, kind: "hit" as const, firstLine };
      } catch {
        return { relPath, kind: "error" as const };
      }
    }),
  );

  for (const relPath of paths) {
    const hit = results.find((r) => r.relPath === relPath && r.kind === "hit");
    if (hit && hit.kind === "hit") {
      swotLookupCache.set(domain, { value: hit.firstLine, expiresAtMs: now + SWOT_CACHE_TTL_MS });
      return { status: "match", institutionName: hit.firstLine };
    }
  }

  if (results.some((r) => r.kind === "error")) {
    console.error("SWOT registry unreachable", { domain, paths: paths.length });
    return { status: "unavailable" };
  }

  swotLookupCache.set(domain, { value: null, expiresAtMs: now + SWOT_CACHE_TTL_MS });
  return { status: "no-match" };
}

/** The two send-budget documents as they stood before a send was reserved. */
interface SendBudgetSnapshot {
  otp: DocumentData | null;
  sends: DocumentData | null;
}

/**
 * What the reservation transaction decided.
 *
 * A refusal that has to COST something cannot be a thrown error: the throw
 * rolls the transaction back and the charge with it. Those answers come back as
 * a value and are turned into a response by the caller instead.
 */
type Reservation =
  /** A code may be sent; [previous] is what to hand back if the send fails. */
  | { kind: "reserved"; previous: SendBudgetSnapshot }
  /** The mailbox is verified on another account, and the asker was charged. */
  | { kind: "claimed" };

/**
 * Puts the send budget back exactly as it was.
 *
 * The send is reserved inside the transaction — that is what makes the cooldown
 * and the daily caps race-free — so a send that then fails for a reason the
 * student can do nothing about (Resend's 100/day cap, or an unreachable email
 * service) has to be handed back rather than silently spent.
 */
async function restoreSendBudget(
  db: Firestore,
  otpDocRef: DocumentReference,
  sendsRef: DocumentReference,
  previous: SendBudgetSnapshot,
): Promise<void> {
  try {
    await db.runTransaction(async (tx) => {
      if (previous.otp) tx.set(otpDocRef, previous.otp);
      else tx.delete(otpDocRef);
      if (previous.sends) tx.set(sendsRef, previous.sends);
      else tx.delete(sendsRef);
    });
  } catch (err: any) {
    console.error("Could not restore student send budget", { error: err?.message });
  }
}

/** Transient failures cost the user nothing; a rejected address stays spent. */
function refundsSend(failure: MailerFailure): boolean {
  return failure === "quota" || failure === "unavailable";
}

/**
 * Counts a wrong code against the OTP_MAX_VERIFY_ATTEMPTS ceiling.
 *
 * Deliberately outside the transaction that found the code wrong: that
 * transaction ends in a throw, which rolls back every write made inside it. The
 * increment used to live there, so `attempts` never left zero and the ceiling
 * never fired — the only thing bounding a brute force was the 10-minute TTL.
 *
 * Best effort by design: if the challenge has since expired or been consumed
 * there is nothing left to count against, and the user's answer must not depend
 * on this write succeeding.
 */
async function recordFailedAttempt(otpDocRef: DocumentReference): Promise<void> {
  try {
    await otpDocRef.update({ attempts: FieldValue.increment(1) });
  } catch (err: any) {
    console.error("Could not record a failed student OTP attempt", { error: err?.message });
  }
}

export const studentVerificationStart = onRequest(
  {
    cors: true,
    timeoutSeconds: 30,
    memory: "256MiB",
    secrets: ["RESEND_API_KEY"],
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const decoded = await verifyAuth(req.headers.authorization);
    if (!decoded?.uid) {
      res.status(401).json({
        reason: "auth_required",
        error: "Please sign in first to verify your student email.",
      });
      return;
    }

    const parsed = parseStudentEmail(req.body?.collegeEmail);
    if (!parsed) {
      res.status(400).json({
        reason: "invalid_email",
        error: "Enter a valid college email address.",
      });
      return;
    }

    const uid = decoded.uid;
    const db = getFirestore("preamble");
    const emailHash = hashEmail(parsed.normalizedEmail);

    try {
      const config = await loadStudentConfig(db);
      const fromEmail = config.fromEmail;
      // Refuse BEFORE issuing a challenge: a misconfigured sender must never
      // burn one of the five daily sends.
      if (!isMailerConfigured(fromEmail)) {
        console.error("studentVerificationStart: mailer not configured", {
          hasApiKey: Boolean(process.env.RESEND_API_KEY),
          hasFromEmail: Boolean(fromEmail),
        });
        res.status(503).json({
          reason: "not_configured",
          error: "Student verification is not available yet. Please try again later.",
        });
        return;
      }

      const userSnap = await db.doc(`users/${uid}`).get();
      const userData = userSnap.data() || {};
      // Stored profile age takes precedence over request payload to prevent bypasses.
      const age = userData.age ?? req.body?.age;
      if (!isEligibleStudentAge(age, true)) {
        res.status(403).json({
          reason: "age_ineligible",
          error: `The student plan is for students aged ${STUDENT_MIN_AGE} to ${
            STUDENT_MAX_AGE_EXCLUSIVE - 1
          }. Add your age in your profile if it is missing.`,
        });
        return;
      }

      const lookup = await lookupCollegeInSwot(parsed.domain, config);
      if (lookup.status === "unavailable") {
        res.status(503).json({
          reason: "registry_unavailable",
          error:
            "We couldn't check your college right now. The academic registry is unreachable, so please try again in a few minutes.",
        });
        return;
      }
      if (lookup.status === "no-match") {
        res.status(400).json({
          reason: "domain_not_recognized",
          error: `Domain "${parsed.domain}" was not found in the JetBrains academic registry. Use an official college email.`,
        });
        return;
      }
      const institutionName = lookup.institutionName;

      const now = Date.now();
      const otp = String(crypto.randomInt(100000, 1000000));
      const salt = crypto.randomBytes(16).toString("hex");
      const otpHash = hashOtp(uid, salt, otp);
      const otpDocRef = db.doc(`student_otp/${uid}`);
      const claimRef = db.doc(`student_emails/${emailHash}`);
      const sendsRef = db.doc(`student_email_sends/${emailHash}`);

      const dayKey = new Date(now).toISOString().slice(0, 10);
      const reservation = await db.runTransaction<Reservation>(async (tx) => {
        const [otpSnap, claimSnap, sendsSnap] = await tx.getAll(otpDocRef, claimRef, sendsRef);

        const prev = otpSnap.data() || {};
        const sends = sendsSnap.data() || {};

        // Both limits apply per account AND per mailbox — otherwise N accounts
        // can hammer one student's inbox N x OTP_MAX_DAILY_SENDS times a day.
        const lastSentAt = Math.max(Number(prev.sentAtMs || 0), Number(sends.lastSentAtMs || 0));
        if (now - lastSentAt < OTP_RESEND_COOLDOWN_MS) {
          const waitSec = Math.ceil((OTP_RESEND_COOLDOWN_MS - (now - lastSentAt)) / 1000);
          throw new Error(`COOLDOWN:${waitSec}`);
        }
        const dailyCount = prev.dayKey === dayKey ? Number(prev.dailyCount || 0) : 0;
        const mailboxDailyCount = sends.dayKey === dayKey ? Number(sends.dailyCount || 0) : 0;
        if (dailyCount >= OTP_MAX_DAILY_SENDS || mailboxDailyCount >= OTP_MAX_DAILY_SENDS) {
          throw new Error("DAILY_LIMIT");
        }

        // One mailbox, one account. The claim is written by …Confirm; a second
        // account cannot even request a code for an already-verified mailbox.
        //
        // Checked AFTER the cooldown and the caps, and charged rather than
        // thrown: an answer that cost nothing let any signed-in account read the
        // claim state of any college address off a 409, as often as it liked.
        // The charge is the ASKER's: one of their five daily sends and their
        // cooldown, on their own student_otp/{uid}. It used to come out of the
        // mailbox's budget, so five free probes exhausted a claimed address for
        // the day and locked its owner out of re-verifying. The merge keeps any
        // code the asker has pending for their own mailbox.
        if (claimSnap.exists && String(claimSnap.data()?.uid || "") !== uid) {
          tx.set(
            otpDocRef,
            { dayKey, dailyCount: dailyCount + 1, sentAtMs: now },
            { merge: true },
          );
          return { kind: "claimed" };
        }

        tx.set(otpDocRef, {
          uid,
          email: parsed.normalizedEmail,
          domain: parsed.domain,
          institutionName,
          salt,
          otpHash,
          attempts: 0,
          sentAtMs: now,
          expiresAtMs: now + OTP_TTL_MS,
          dayKey,
          dailyCount: dailyCount + 1,
        });
        tx.set(sendsRef, {
          dayKey,
          dailyCount: mailboxDailyCount + 1,
          lastSentAtMs: now,
        });

        return {
          kind: "reserved",
          previous: {
            otp: otpSnap.exists ? otpSnap.data() ?? null : null,
            sends: sendsSnap.exists ? sendsSnap.data() ?? null : null,
          },
        };
      });

      if (reservation.kind === "claimed") {
        res.status(409).json({
          reason: "email_claimed",
          error:
            "This college email is already verified on another Preamble account. Sign in to that account, or use a different college email.",
        });
        return;
      }

      const delivery = await sendStudentOtpEmail({
        fromEmail,
        toEmail: parsed.normalizedEmail,
        otp,
        institutionName,
      });

      if (!delivery.ok) {
        const failure = delivery.failure ?? "unavailable";
        if (refundsSend(failure)) {
          await restoreSendBudget(db, otpDocRef, sendsRef, reservation.previous);
        }
        // Distinct from a wrong code and from "not a student": nothing the user
        // typed is at fault, and there is nothing for them to correct.
        res.status(failure === "quota" ? 503 : 502).json({
          reason: `email_${failure}`,
          error: delivery.error || messageFor(failure),
        });
        return;
      }

      res.status(200).json({
        ok: true,
        institutionName,
        maskedEmail: maskEmail(parsed.normalizedEmail),
        expiresInSeconds: Math.floor(OTP_TTL_MS / 1000),
      });
    } catch (err: any) {
      const msg = String(err?.message || "");
      if (msg.startsWith("COOLDOWN:")) {
        const sec = msg.split(":")[1] || "60";
        res.status(429).json({
          reason: "cooldown",
          retryAfterSeconds: Number(sec),
          error: `Please wait ${sec}s before requesting a new code.`,
        });
        return;
      }
      if (msg === "DAILY_LIMIT") {
        res.status(429).json({
          reason: "daily_limit",
          error: "Daily verification limit reached. Try again tomorrow.",
        });
        return;
      }
      console.error("studentVerificationStart failed", { uid, error: msg });
      res.status(500).json({ reason: "internal", error: "Could not start student verification." });
    }
  },
);

export const studentVerificationConfirm = onRequest(
  {
    cors: true,
    timeoutSeconds: 30,
    memory: "256MiB",
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const decoded = await verifyAuth(req.headers.authorization);
    if (!decoded?.uid) {
      res.status(401).json({ reason: "auth_required", error: "Unauthorized" });
      return;
    }

    const otp = typeof req.body?.otp === "string" ? req.body.otp.trim() : "";
    if (!/^\d{6}$/.test(otp)) {
      res.status(400).json({
        reason: "invalid_code_format",
        error: "Enter the 6-digit verification code.",
      });
      return;
    }

    const uid = decoded.uid;
    const db = getFirestore("preamble");
    const otpDocRef = db.doc(`student_otp/${uid}`);
    const now = Date.now();
    const validityExpiresAtMs = now + STUDENT_VALIDITY_DAYS * DAY_MS;

    try {
      const result = await db.runTransaction(async (tx) => {
        const snap = await tx.get(otpDocRef);
        const data = snap.data() || {};
        // A document with no code in it is only a claim probe's charge (see
        // …Start). There is no challenge to check, so the answer is "request a
        // code first", not "expired".
        if (!snap.exists || !data.otpHash) {
          throw new Error("NO_CHALLENGE");
        }
        const expiresAtMs = Number(data.expiresAtMs || 0);
        const attempts = Number(data.attempts || 0);

        const institutionName = String(data.institutionName || data.domain || "Verified College");
        const studentEmail = String(data.email || "");
        const studentDomain = String(data.domain || "");

        // Read the claim before any write: Firestore requires every read in a
        // transaction to precede every write, and re-reading it here is what
        // stops two concurrent confirms both winning the same mailbox.
        const claimRef = db.doc(`student_emails/${hashEmail(studentEmail)}`);
        const claimSnap = await tx.get(claimRef);

        if (now > expiresAtMs) {
          tx.delete(otpDocRef);
          throw new Error("EXPIRED");
        }
        if (attempts >= OTP_MAX_VERIFY_ATTEMPTS) {
          throw new Error("TOO_MANY_ATTEMPTS");
        }

        const valid = verifyOtpHash(uid, String(data.salt || ""), otp, String(data.otpHash || ""));
        if (!valid) {
          // Counted outside this transaction — see recordFailedAttempt.
          throw new Error("INVALID_CODE");
        }

        if (claimSnap.exists && String(claimSnap.data()?.uid || "") !== uid) {
          throw new Error("EMAIL_CLAIMED");
        }

        tx.delete(otpDocRef);
        tx.set(claimRef, {
          uid,
          email: studentEmail,
          domain: studentDomain,
          claimedAtMs: now,
        });
        writeStudentVerification(tx, db, uid, {
          email: studentEmail,
          domain: studentDomain,
          institutionName,
          verifiedAtMs: now,
          expiresAtMs: validityExpiresAtMs,
        });

        return { institutionName, studentEmail, validityExpiresAtMs };
      });

      res.status(200).json({
        verified: true,
        institutionName: result.institutionName,
        studentEmail: result.studentEmail,
        studentValidityExpiresAtMs: result.validityExpiresAtMs,
      });
    } catch (err: any) {
      const msg = String(err?.message || "");
      switch (msg) {
        case "NO_CHALLENGE":
          res.status(400).json({
            reason: "no_challenge",
            error: "Request a verification code first.",
          });
          return;
        case "EXPIRED":
          res.status(400).json({ reason: "expired", error: "Code expired. Request a new one." });
          return;
        case "TOO_MANY_ATTEMPTS":
          res.status(429).json({
            reason: "too_many_attempts",
            error: "Too many wrong attempts. Request a new code.",
          });
          return;
        case "INVALID_CODE":
          await recordFailedAttempt(otpDocRef);
          res.status(400).json({
            reason: "invalid_code",
            error: "Incorrect code. Check your email and try again.",
          });
          return;
        case "EMAIL_CLAIMED":
          res.status(409).json({
            reason: "email_claimed",
            error:
              "This college email is already verified on another Preamble account. Sign in to that account, or use a different college email.",
          });
          return;
        default:
          console.error("studentVerificationConfirm failed", { uid, error: msg });
          res.status(500).json({ reason: "internal", error: "Verification failed. Please try again." });
      }
    }
  },
);
