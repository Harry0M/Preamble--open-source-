/**
 * safety-policy.ts — pure validation and rate-limit logic for the safety
 * callables in ./safety.ts (blocking, abuse reports, AI-response reports).
 *
 * No firebase imports, so functions/tests/safety-policy.test.mjs can exercise
 * it directly against the compiled lib/ output.
 */

export const ABUSE_REASONS = [
  "harassment",
  "hate",
  "sexual",
  "violence",
  "spam",
  "impersonation",
  "illegal",
  "other",
] as const;
export type AbuseReason = (typeof ABUSE_REASONS)[number];

export const AI_REASONS = ["harmful", "hateful", "sexual", "false", "privacy", "other"] as const;
export type AiReason = (typeof AI_REASONS)[number];

export const ABUSE_CONTEXT_TYPES = ["friend", "friend_request", "shared_task", "circle"] as const;
export type AbuseContextType = (typeof ABUSE_CONTEXT_TYPES)[number];

export const ABUSE_REPORTS_PER_DAY = 20;
export const AI_REPORTS_PER_DAY = 30;
export const DETAILS_MAX = 1000;
export const AI_RESPONSE_MAX = 8000;
export const AI_PROMPT_MAX = 2000;
export const AI_ID_MAX = 200;
export const AI_MODEL_MAX = 100;
export const UID_MAX = 128;
export const CONTEXT_ID_MAX = 200;

export type ParseResult<T> = { ok: true; value: T } | { ok: false; reason: string };

export interface ReportCounter {
  dayKey: string;
  abuse: number;
  ai: number;
}

/** UTC calendar day of `now` (ms or Date) as "YYYY-MM-DD". */
export function dayKeyUtc(now: number | Date): string {
  const date = typeof now === "number" ? new Date(now) : now;
  return date.toISOString().slice(0, 10);
}

function count(value: unknown): number {
  return typeof value === "number" && Number.isFinite(value) && value > 0 ? Math.floor(value) : 0;
}

/**
 * Charge one report of `kind` against the caller's daily counter. A counter
 * from an earlier day starts over at zero. Returns the counter to store, or
 * null when this report would exceed `limit`.
 */
export function bumpCounter(
  prev: unknown,
  dayKey: string,
  kind: "abuse" | "ai",
  limit: number
): ReportCounter | null {
  const p = prev && typeof prev === "object" ? (prev as Record<string, unknown>) : {};
  const sameDay = p.dayKey === dayKey;
  const next: ReportCounter = {
    dayKey,
    abuse: sameDay ? count(p.abuse) : 0,
    ai: sameDay ? count(p.ai) : 0,
  };
  next[kind] += 1;
  return next[kind] > limit ? null : next;
}

/** Trimmed string capped at `max`; "" for anything that is not a string. */
export function cleanText(value: unknown, max: number): string {
  return typeof value === "string" ? value.trim().slice(0, max) : "";
}

function cleanUid(value: unknown): string | null {
  const uid = typeof value === "string" ? value.trim() : "";
  return uid.length > 0 && uid.length <= UID_MAX && !uid.includes("/") ? uid : null;
}

function isOneOf<T extends string>(list: readonly T[], value: unknown): value is T {
  return typeof value === "string" && (list as readonly string[]).includes(value);
}

export interface BlockInput {
  targetUid: string;
  blocked: boolean;
}

export function parseBlockInput(data: unknown, callerUid: string): ParseResult<BlockInput> {
  const d = data && typeof data === "object" ? (data as Record<string, unknown>) : {};
  const targetUid = cleanUid(d.targetUid);
  if (!targetUid) return { ok: false, reason: "targetUid is required." };
  if (targetUid === callerUid) return { ok: false, reason: "You can't block yourself." };
  if (typeof d.blocked !== "boolean") return { ok: false, reason: "blocked must be true or false." };
  return { ok: true, value: { targetUid, blocked: d.blocked } };
}

export interface AbuseReportInput {
  reportedUid: string;
  contextType: AbuseContextType;
  contextId: string | null;
  reason: AbuseReason;
  details: string;
  alsoBlock: boolean;
}

export function parseAbuseReportInput(
  data: unknown,
  callerUid: string
): ParseResult<AbuseReportInput> {
  const d = data && typeof data === "object" ? (data as Record<string, unknown>) : {};
  const reportedUid = cleanUid(d.reportedUid);
  if (!reportedUid) return { ok: false, reason: "reportedUid is required." };
  if (reportedUid === callerUid) return { ok: false, reason: "You can't report yourself." };
  if (!isOneOf(ABUSE_CONTEXT_TYPES, d.contextType)) {
    return { ok: false, reason: "contextType is not valid." };
  }
  const contextType = d.contextType;
  const contextId = cleanText(d.contextId, CONTEXT_ID_MAX) || null;
  if ((contextType === "shared_task" || contextType === "circle") && !contextId) {
    return { ok: false, reason: "contextId is required for this report." };
  }
  if (contextId && contextId.includes("/")) return { ok: false, reason: "contextId is not valid." };
  if (!isOneOf(ABUSE_REASONS, d.reason)) return { ok: false, reason: "reason is not valid." };
  if (d.alsoBlock !== undefined && d.alsoBlock !== null && typeof d.alsoBlock !== "boolean") {
    return { ok: false, reason: "alsoBlock must be true or false." };
  }
  return {
    ok: true,
    value: {
      reportedUid,
      contextType,
      contextId,
      reason: d.reason,
      details: cleanText(d.details, DETAILS_MAX),
      alsoBlock: d.alsoBlock === true,
    },
  };
}

export interface AiReportInput {
  conversationId: string;
  messageId: string;
  responseText: string;
  promptText: string | null;
  model: string | null;
  reason: AiReason;
  details: string;
  appVersionCode: number | null;
}

export function parseAiReportInput(data: unknown): ParseResult<AiReportInput> {
  const d = data && typeof data === "object" ? (data as Record<string, unknown>) : {};
  const conversationId = cleanText(d.conversationId, AI_ID_MAX);
  if (!conversationId) return { ok: false, reason: "conversationId is required." };
  const messageId = cleanText(d.messageId, AI_ID_MAX);
  if (!messageId) return { ok: false, reason: "messageId is required." };
  const responseText = cleanText(d.responseText, AI_RESPONSE_MAX);
  if (!responseText) return { ok: false, reason: "responseText is required." };
  if (!isOneOf(AI_REASONS, d.reason)) return { ok: false, reason: "reason is not valid." };
  let appVersionCode: number | null = null;
  if (d.appVersionCode !== undefined && d.appVersionCode !== null) {
    if (typeof d.appVersionCode !== "number" || !Number.isInteger(d.appVersionCode) || d.appVersionCode < 0) {
      return { ok: false, reason: "appVersionCode is not valid." };
    }
    appVersionCode = d.appVersionCode;
  }
  return {
    ok: true,
    value: {
      conversationId,
      messageId,
      responseText,
      promptText: cleanText(d.promptText, AI_PROMPT_MAX) || null,
      model: cleanText(d.model, AI_MODEL_MAX) || null,
      reason: d.reason,
      details: cleanText(d.details, DETAILS_MAX),
      appVersionCode,
    },
  };
}
