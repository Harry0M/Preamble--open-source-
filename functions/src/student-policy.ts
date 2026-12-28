import crypto from "crypto";

/**
 * Youngest age the student offer is available to.
 *
 * 16 is the highest digital-consent age among the fifteen selling markets
 * (Ireland and Germany), and an academic mailbox implies 16+ in practice. The
 * app itself stays usable from 13; this floor gates student verification only.
 * Mirrored app-side by StudentEligibility.MIN_AGE — one constant per side.
 */
export const STUDENT_MIN_AGE = 16;
export const STUDENT_MAX_AGE_EXCLUSIVE = 25;
export const OTP_TTL_MS = 10 * 60 * 1000;
export const OTP_RESEND_COOLDOWN_MS = 60 * 1000;
export const OTP_MAX_DAILY_SENDS = 5;
export const OTP_MAX_VERIFY_ATTEMPTS = 5;
export const STUDENT_VALIDITY_DAYS = 365;

export interface ParsedEmail {
  normalizedEmail: string;
  domain: string;
}

/** Validates email syntax and extracts lowercase domain. Returns null when malformed. */
export function parseStudentEmail(raw: unknown): ParsedEmail | null {
  if (typeof raw !== "string") return null;
  const normalized = raw.trim().toLowerCase();
  if (normalized.length < 5 || normalized.length > 254) return null;
  const at = normalized.indexOf("@");
  if (at <= 0 || at !== normalized.lastIndexOf("@")) return null;

  const local = normalized.slice(0, at);
  const domain = normalized.slice(at + 1);
  if (!local || !domain || domain.length > 253) return null;
  if (!/^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+$/.test(local)) return null;
  if (!/^[a-z0-9.-]+\.[a-z]{2,}$/.test(domain)) return null;
  if (domain.startsWith(".") || domain.endsWith(".") || domain.includes("..")) return null;

  return { normalizedEmail: normalized, domain };
}

/**
 * Generates JetBrains SWOT candidate lookup paths (most specific to general) under `lib/domains/`.
 * Example: `cs.iitb.ac.in` -> `["in/ac/iitb/cs.txt", "in/ac/iitb.txt", "in/ac.txt"]`.
 */
export function swotCandidatePaths(domain: string): string[] {
  const labels = domain.toLowerCase().split(".").filter(Boolean);
  if (labels.length < 2) return [];
  const reversed = [...labels].reverse();
  const candidates: string[] = [];
  for (let len = reversed.length; len >= 2; len--) {
    candidates.push(`${reversed.slice(0, len).join("/")}.txt`);
  }
  // JetBrains swot also includes top-level edu.txt for accredited .edu domains.
  if (reversed[0] === "edu") {
    candidates.push("edu.txt");
  }
  return candidates;
}

/** Generates domain suffixes from most specific to TLD for stoplist matching. */
export function domainSuffixes(domain: string): string[] {
  const labels = domain.toLowerCase().split(".").filter(Boolean);
  const out: string[] = [];
  for (let i = 0; i < labels.length - 1; i++) {
    out.push(labels.slice(i).join("."));
  }
  return out;
}

/** Enforces the 16-to-24 age eligibility policy. Null age is allowed if profile hasn't supplied one yet unless strict=true. */
export function isEligibleStudentAge(age: unknown, strictRequireAge = true): boolean {
  if (age === null || age === undefined) return !strictRequireAge;
  const num = Number(age);
  if (!Number.isFinite(num) || num <= 0 || num > 120) return false;
  return num >= STUDENT_MIN_AGE && num < STUDENT_MAX_AGE_EXCLUSIVE;
}

export function hashOtp(uid: string, salt: string, otp: string): string {
  return crypto.createHash("sha256").update(`${uid}:${salt}:${otp}`).digest("hex");
}

/**
 * Document id for a mailbox, used by `student_emails/{hash}` (one mailbox, one
 * account) and `student_email_sends/{hash}` (the per-mailbox send budget).
 * Hashed rather than stored in the key so a document id never discloses a
 * student's address, and unsalted so the same mailbox always resolves to the
 * same document.
 */
export function hashEmail(normalizedEmail: string): string {
  return crypto.createHash("sha256").update(normalizedEmail.trim().toLowerCase()).digest("hex");
}

export function verifyOtpHash(uid: string, salt: string, candidateOtp: string, expectedHash: string): boolean {
  if (!/^\d{6}$/.test(candidateOtp)) return false;
  const actual = new Uint8Array(Buffer.from(hashOtp(uid, salt, candidateOtp), "hex"));
  const expected = new Uint8Array(Buffer.from(expectedHash, "hex"));
  if (actual.length !== expected.length) return false;
  return crypto.timingSafeEqual(actual, expected);
}

export function maskEmail(email: string): string {
  const at = email.indexOf("@");
  if (at <= 1) return email;
  const local = email.slice(0, at);
  const shown = local.slice(0, Math.min(2, local.length));
  return `${shown}${"*".repeat(Math.max(2, local.length - shown.length))}${email.slice(at)}`;
}
