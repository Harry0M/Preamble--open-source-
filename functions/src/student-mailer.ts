/**
 * The one place that talks to Resend.
 *
 * Split out of `student-verification.ts` so the sender is a seam: the from
 * address arrives as configuration (`config/student.fromEmail`, with the
 * optional `RESEND_FROM_EMAIL` env var as an override) and there is
 * deliberately NO default. The previous default, Resend's shared test domain,
 * only delivers to the Resend account owner, so it made every real student's
 * code silently undeliverable while looking configured.
 *
 * The caller needs the failure *kind*, not just a message: a 100/day quota
 * refusal is nobody's fault and must not read as a wrong code, must not read as
 * "you are not a student", and must not consume one of the user's five daily
 * sends.
 */

const RESEND_ENDPOINT = "https://api.resend.com/emails";
const SEND_TIMEOUT_MS = 8000;

/** Why a send did not happen. */
export type MailerFailure =
  /** Resend refused for rate or quota reasons (the free plan caps at 100/day). */
  | "quota"
  /** Resend could not be reached, or answered 5xx. */
  | "unavailable"
  /** Resend rejected the request itself — usually an unverified sender. */
  | "rejected";

export interface MailerResult {
  ok: boolean;
  failure?: MailerFailure;
  /** Message safe to show the user. */
  error?: string;
}

export interface StudentOtpEmail {
  toEmail: string;
  otp: string;
  institutionName: string;
  /** Resolved sender, exactly as configured ("Preamble <no-reply@...>"). */
  fromEmail: string;
}

/**
 * True when both halves of the sender exist: the `RESEND_API_KEY` secret and a
 * configured from-address.
 *
 * The address is passed in because it lives in Firestore (`config/student`),
 * which the caller has already read; the key is read here so the secret stays
 * in one module. `studentVerificationStart` checks this BEFORE issuing a
 * challenge, so a misconfiguration never burns a send.
 */
export function isMailerConfigured(fromEmail: string | null | undefined): fromEmail is string {
  if (!process.env.RESEND_API_KEY) return false;
  return typeof fromEmail === "string" && fromEmail.trim().length > 0;
}

/**
 * Escapes text that came from somewhere else before it crosses into markup.
 *
 * `institutionName` is the first line of a file fetched from the JetBrains SWOT
 * repository, so it is third-party content; delivery only ever goes to the
 * student's own mailbox, which bounds the blast radius, but interpolating it
 * raw is how that bound becomes the only thing standing in the way.
 */
function escapeHtml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

/** Classifies a Resend HTTP response. */
function classify(status: number, body: string): MailerFailure {
  if (status === 429) return "quota";
  // Resend names the daily cap in the body; some plans report it as 403.
  if (/quota|rate.?limit/i.test(body)) return "quota";
  if (status >= 500) return "unavailable";
  return "rejected";
}

/**
 * Sends the student OTP.
 *
 * Purely transactional content — code, institution and expiry, nothing
 * promotional — so no anti-spam consent or unsubscribe obligation attaches.
 */
export async function sendStudentOtpEmail(params: StudentOtpEmail): Promise<MailerResult> {
  const apiKey = process.env.RESEND_API_KEY || "";
  if (!apiKey || !params.fromEmail.trim()) {
    return {
      ok: false,
      failure: "rejected",
      error: "Student verification is not available yet.",
    };
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), SEND_TIMEOUT_MS);
  try {
    const response = await fetch(RESEND_ENDPOINT, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${apiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: params.fromEmail.trim(),
        to: [params.toEmail],
        // The code stays out of the subject: a subject line is readable from a
        // lock-screen notification preview, which defeats the point of sending
        // it to a mailbox only the student can open.
        subject: "Your Preamble student verification code",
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
              Enter this 6-digit code in Preamble to unlock the student plan for <strong>${escapeHtml(params.institutionName)}</strong>.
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
      const failure = classify(response.status, text);
      console.error("Resend email delivery failed", { status: response.status, text, failure });
      return { ok: false, failure, error: messageFor(failure) };
    }
    return { ok: true };
  } catch (err: any) {
    console.error("Resend request error", { error: err?.message });
    return { ok: false, failure: "unavailable", error: messageFor("unavailable") };
  } finally {
    clearTimeout(timer);
  }
}

/** The user-facing sentence for each failure kind. */
export function messageFor(failure: MailerFailure): string {
  switch (failure) {
    case "quota":
      return "We couldn't send the code right now. Please try again later. This didn't use up any of your attempts.";
    case "unavailable":
      return "We couldn't reach the email service. Please try again in a few minutes.";
    case "rejected":
      return "We couldn't send the code to that address. Please try again later.";
  }
}
