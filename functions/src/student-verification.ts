import crypto from "crypto";
import { onRequest } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, type Firestore } from "firebase-admin/firestore";
import {
  OTP_MAX_DAILY_SENDS,
  OTP_MAX_VERIFY_ATTEMPTS,
  OTP_RESEND_COOLDOWN_MS,
  OTP_TTL_MS,
  STUDENT_VALIDITY_DAYS,
  domainSuffixes,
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
  fromEmail: string;
}

async function loadStudentConfig(db: Firestore): Promise<StudentRuntimeConfig> {
  const defaultFrom = process.env.RESEND_FROM_EMAIL || "Preamble <onboarding@resend.dev>";
  try {
    const snap = await db.doc("config/student").get();
    const data = snap.data() || {};
    const toSet = (arr: unknown) =>
      new Set(
        Array.isArray(arr)
          ? arr.map((x) => String(x || "").trim().toLowerCase()).filter(Boolean)
          : [],
      );
    return {
      allowedDomains: toSet(data.allowedDomains),
      blockedDomains: toSet(data.blockedDomains),
      fromEmail: typeof data.fromEmail === "string" && data.fromEmail.trim()
        ? data.fromEmail.trim()
        : defaultFrom,
    };
  } catch {
    return { allowedDomains: new Set(), blockedDomains: new Set(), fromEmail: defaultFrom };
  }
}

/**
 * Checks JetBrains/swot on GitHub plus Firestore allow/block overrides for academic affiliation.
 * Returns the recognized institution name or null when not registered.
 */
async function lookupCollegeInSwot(
  domain: string,
  config: StudentRuntimeConfig,
): Promise<string | null> {
  const suffixes = domainSuffixes(domain);
  if (suffixes.some((s) => config.blockedDomains.has(s))) return null;
  if (suffixes.some((s) => config.allowedDomains.has(s))) {
    return domain;
  }

  const now = Date.now();
  const cached = swotLookupCache.get(domain);
  if (cached && cached.expiresAtMs > now) {
    return cached.value;
  }

  const stoplist = await loadSwotStoplist();
  if (suffixes.some((s) => stoplist.has(s))) {
    swotLookupCache.set(domain, { value: null, expiresAtMs: now + SWOT_CACHE_TTL_MS });
    return null;
  }

  const paths = swotCandidatePaths(domain);
  let resolvedName: string | null = null;

  // Query candidates concurrently from most specific to broader.
  const results = await Promise.all(
    paths.map(async (relPath) => {
      try {
        const res = await fetchWithTimeout(`${SWOT_BASE_URL}/${relPath}`);
        if (!res.ok) return null;
        const body = (await res.text()).trim();
        const firstLine = body.split(/\r?\n/)[0]?.trim() || domain;
        return { relPath, firstLine };
      } catch {
        return null;
      }
    }),
  );

  for (const relPath of paths) {
    const hit = results.find((r) => r && r.relPath === relPath);
    if (hit) {
      resolvedName = hit.firstLine;
      break;
    }
  }

  swotLookupCache.set(domain, { value: resolvedName, expiresAtMs: now + SWOT_CACHE_TTL_MS });
  return resolvedName;
}

async function postResendEmail(params: {
  apiKey: string;
  fromEmail: string;
  toEmail: string;
  otp: string;
  institutionName: string;
}): Promise<{ ok: boolean; error?: string }> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${params.apiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: params.fromEmail,
        to: [params.toEmail],
        subject: `Preamble student verification code: ${params.otp}`,
        text: [
          `Your Preamble student verification code is: ${params.otp}`,
          ``,
          `Institution: ${params.institutionName}`,
          `This code expires in 10 minutes. If you didn't request this, you can safely ignore this email.`,
        ].join("\n"),
        html: `
          <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; color: #111;">
            <h2 style="margin: 0 0 8px;">Verify your student status</h2>
            <p style="margin: 0 0 18px; color: #555; font-size: 14px;">
              Enter this 6-digit code in Preamble to unlock the student plan for <strong>${params.institutionName}</strong>.
            </p>
            <div style="background: #f4f4f6; border-radius: 12px; padding: 18px; text-align: center; font-size: 32px; font-weight: 800; letter-spacing: 6px; margin-bottom: 18px;">
              ${params.otp}
            </div>
            <p style="margin: 0; color: #777; font-size: 12px;">
              Expires in 10 minutes. Never share this code with anyone.
            </p>
          </div>
        `.trim(),
      }),
      signal: controller.signal,
    });

    if (!response.ok) {
      const text = await response.text().catch(() => "");
      console.error("Resend email delivery failed", { status: response.status, text });
      return { ok: false, error: `Email delivery failed (${response.status}).` };
    }
    return { ok: true };
  } catch (err: any) {
    console.error("Resend request error", { error: err?.message });
    return { ok: false, error: "Could not reach email service." };
  } finally {
    clearTimeout(timer);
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
      res.status(401).json({ error: "Please sign in first to verify your student email." });
      return;
    }

    const parsed = parseStudentEmail(req.body?.collegeEmail);
    if (!parsed) {
      res.status(400).json({ error: "Enter a valid college email address." });
      return;
    }

    const resendKey = process.env.RESEND_API_KEY || "";
    if (!resendKey) {
      res.status(503).json({
        error: "Student email service is not configured yet (RESEND_API_KEY missing).",
      });
      return;
    }

    const uid = decoded.uid;
    const db = getFirestore("preamble");

    try {
      const userSnap = await db.doc(`users/${uid}`).get();
      const userData = userSnap.data() || {};
      // Stored profile age takes precedence over request payload to prevent bypasses.
      const age = userData.age ?? req.body?.age;
      if (!isEligibleStudentAge(age, true)) {
        res.status(403).json({
          error: "Student discount is only available for students under 25.",
        });
        return;
      }

      const config = await loadStudentConfig(db);
      const institutionName = await lookupCollegeInSwot(parsed.domain, config);
      if (!institutionName) {
        res.status(400).json({
          error: `Domain "${parsed.domain}" was not found in the JetBrains academic registry. Use an official college email.`,
        });
        return;
      }

      const now = Date.now();
      const otp = String(crypto.randomInt(100000, 1000000));
      const salt = crypto.randomBytes(16).toString("hex");
      const otpHash = hashOtp(uid, salt, otp);
      const otpDocRef = db.doc(`student_otp/${uid}`);

      const dayKey = new Date(now).toISOString().slice(0, 10);
      await db.runTransaction(async (tx) => {
        const existingSnap = await tx.get(otpDocRef);
        const prev = existingSnap.data() || {};
        const lastSentAt = Number(prev.sentAtMs || 0);
        if (now - lastSentAt < OTP_RESEND_COOLDOWN_MS) {
          const waitSec = Math.ceil((OTP_RESEND_COOLDOWN_MS - (now - lastSentAt)) / 1000);
          throw new Error(`COOLDOWN:${waitSec}`);
        }
        const dailyCount = prev.dayKey === dayKey ? Number(prev.dailyCount || 0) : 0;
        if (dailyCount >= OTP_MAX_DAILY_SENDS) {
          throw new Error("DAILY_LIMIT");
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
      });

      const delivery = await postResendEmail({
        apiKey: resendKey,
        fromEmail: config.fromEmail,
        toEmail: parsed.normalizedEmail,
        otp,
        institutionName,
      });

      if (!delivery.ok) {
        res.status(502).json({ error: delivery.error || "Failed to send verification email." });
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
        res.status(429).json({ error: `Please wait ${sec}s before requesting a new code.` });
        return;
      }
      if (msg === "DAILY_LIMIT") {
        res.status(429).json({ error: "Daily verification limit reached. Try again tomorrow." });
        return;
      }
      console.error("studentVerificationStart failed", { uid, error: msg });
      res.status(500).json({ error: "Could not start student verification." });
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
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    const otp = typeof req.body?.otp === "string" ? req.body.otp.trim() : "";
    if (!/^\d{6}$/.test(otp)) {
      res.status(400).json({ error: "Enter the 6-digit verification code." });
      return;
    }

    const uid = decoded.uid;
    const db = getFirestore("preamble");
    const otpDocRef = db.doc(`student_otp/${uid}`);
    const userDocRef = db.doc(`users/${uid}`);
    const now = Date.now();
    const validityExpiresAtMs = now + STUDENT_VALIDITY_DAYS * DAY_MS;

    try {
      const result = await db.runTransaction(async (tx) => {
        const snap = await tx.get(otpDocRef);
        if (!snap.exists) {
          throw new Error("NO_CHALLENGE");
        }
        const data = snap.data() || {};
        const expiresAtMs = Number(data.expiresAtMs || 0);
        const attempts = Number(data.attempts || 0);

        if (now > expiresAtMs) {
          tx.delete(otpDocRef);
          throw new Error("EXPIRED");
        }
        if (attempts >= OTP_MAX_VERIFY_ATTEMPTS) {
          throw new Error("TOO_MANY_ATTEMPTS");
        }

        const valid = verifyOtpHash(uid, String(data.salt || ""), otp, String(data.otpHash || ""));
        if (!valid) {
          tx.update(otpDocRef, { attempts: attempts + 1 });
          throw new Error("INVALID_CODE");
        }

        const institutionName = String(data.institutionName || data.domain || "Verified College");
        const studentEmail = String(data.email || "");
        const studentDomain = String(data.domain || "");

        tx.delete(otpDocRef);
        tx.set(
          userDocRef,
          {
            student_verified: true,
            student_email: studentEmail,
            student_domain: studentDomain,
            student_institution: institutionName,
            student_verified_at: now,
            entitlement_student_expires_at: validityExpiresAtMs,
            student_updated_at: FieldValue.serverTimestamp(),
          },
          { merge: true },
        );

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
          res.status(400).json({ error: "Request a verification code first." });
          return;
        case "EXPIRED":
          res.status(400).json({ error: "Code expired. Request a new one." });
          return;
        case "TOO_MANY_ATTEMPTS":
          res.status(429).json({ error: "Too many wrong attempts. Request a new code." });
          return;
        case "INVALID_CODE":
          res.status(400).json({ error: "Incorrect code. Check your email and try again." });
          return;
        default:
          console.error("studentVerificationConfirm failed", { uid, error: msg });
          res.status(500).json({ error: "Verification failed. Please try again." });
      }
    }
  },
);
