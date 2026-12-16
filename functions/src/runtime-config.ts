/**
 * Live, console-editable runtime configuration.
 *
 * Everything in here can be changed from the Firebase Console without a redeploy
 * and without an app update. Reads are cached per instance for 60 s, so the cost
 * is at most one document read per minute per warm instance.
 *
 *   Database: "preamble"
 *   Documents: config/ai      → which model answers, and the kill switch
 *              config/limits  → free + Pro daily quotas, ad rewards, abuse caps
 *
 * HOW TO CHANGE THE CHAT MODEL (no deploy, no app release):
 *   Firebase Console → Firestore → database "preamble" → config/ai
 *   → edit `chatModel` → takes effect within 60 s.
 *
 * Any value left unset falls back to the DEFAULT_* objects below, so a missing or
 * partially-filled document can never take the AI offline.
 */
import type { Firestore } from "firebase-admin/firestore";

// ---------------------------------------------------------------------------
// Models
// ---------------------------------------------------------------------------

/**
 * Models the server will actually accept. A typo in the console falls back to the
 * default rather than sending an unknown model id to a provider and 400-ing every
 * request in production.
 */
export const ALLOWED_MODELS = [
  // Mistral
  "ministral-8b-latest",
  "ministral-3b-latest",
  "mistral-small-latest",
  "mistral-medium-latest",
  "mistral-large-latest",
  // Google
  "gemini-2.5-flash-lite",
  "gemini-2.5-flash",
  "gemini-2.5-pro",
] as const;

export interface ModelConfig {
  /** Model that answers AI chat. */
  chatModel: string;
  /** Model that parses free-text into structured tasks. */
  parseModel: string;
  /** Background model that distils long-term memory facts. */
  memoryModel: string;
  /** Model that builds the "plan my day" response. */
  plannerModel: string;
  /** True disables every AI entry point immediately. */
  killSwitch: boolean;
  /** How many prior messages to replay as context. */
  maxHistoryWindow: number;
}

const DEFAULT_MODELS: ModelConfig = {
  chatModel: "ministral-8b-latest",
  parseModel: "mistral-small-latest",
  memoryModel: "gemini-2.5-flash-lite",
  plannerModel: "gemini-2.5-flash",
  killSwitch: false,
  maxHistoryWindow: 12,
};

// ---------------------------------------------------------------------------
// Quotas, ad rewards and abuse caps
// ---------------------------------------------------------------------------

export interface LimitsConfig {
  /**
   * Average weighted tokens a single chat turn costs, used only to translate
   * token budgets into the "N messages left" the app shows. Measure this against
   * real traffic and correct it here; it does not affect billing or enforcement.
   */
  avgTokensPerMessage: number;

  /** Free-tier daily weighted-token budget, per model. Resets midnight UTC. */
  dailyFreeTokens: Record<string, number>;
  /** Pro daily weighted-token budget, per model. */
  dailyProTokens: Record<string, number>;
  /** Daily message caps for the zero-marginal-cost Gemini models. -1 = unlimited. */
  flashDailyMessages: Record<string, number>;

  /**
   * Daily cap on AI task parsing, per user, for the free plan.
   *
   * Parsing is a headline free-tier feature — it is what makes typing
   * "gym tomorrow 7am" feel like magic — but it still costs a Mistral call
   * every time. Before this cap it was completely unmetered, which is an
   * unbounded bill waiting to happen. Set generously: a real user parses a
   * handful of tasks a day, so this only ever bites a script.
   */
  parseDailyLimitFree: number;
  /** Same cap for subscribers. */
  parseDailyLimitPro: number;

  /** How many tasks one user may push to others per day. */
  taskPushDailyLimit: number;
  /** How many tasks one user may push to the *same* recipient per day. */
  taskPushPerRecipientDailyLimit: number;
  /** Minimum seconds between two pushes from the same user. */
  taskPushCooldownSeconds: number;
  /** Distinct recipients one user may push to per day. */
  taskPushDistinctRecipientsPerDay: number;
}

/**
 * Defaults are sized from measured cost, not from optimism.
 *
 * A real chat turn on ministral-8b runs ~4 000 tokens once the system prompt,
 * the tool schema and the replayed history are counted, which at Mistral's
 * $0.10 / 1 M token rate is ~$0.0004 per message.
 *
 *   Free  40 000 tokens/day  ≈ 10 messages  ≈ $0.004 / user / day
 *   Pro  200 000 tokens/day  ≈ 50 messages  ≈ $0.020 / user / day
 *   Ad    16 000 tokens      ≈  4 messages  ≈ $0.0016 per ad watched
 *
 * The per-ad grant is deliberately sized against the *weakest* ad market
 * (India, where rewarded video for a non-game app realises roughly
 * $0.0015-0.003 per completed view) so the reward is never loss-making
 * anywhere. Tier-1 traffic at ~$0.009-0.016 per view simply earns more margin
 * on an identical reward, which keeps the offer the same for every user.
 */
const DEFAULT_LIMITS: LimitsConfig = {
  avgTokensPerMessage: 4_000,

  /**
   * Free tier: ~6 messages/day.
   *
   * Sized against the actual daily loop rather than generosity. A typical
   * engaged user spends about five turns a day (plan the morning, add two or
   * three tasks, check in once). Six means that loop always completes, but any
   * real exploration reaches the wall — which is the only thing that creates
   * upgrade pressure now that there is no ad fallback. Costs at most
   * ~$0.0024/user/day, i.e. the free tier is pure acquisition spend.
   */
  dailyFreeTokens: {
    "ministral-8b-latest": 24_000,
    "ministral-3b-latest": 24_000,
    "mistral-small-latest": 14_000,
    "mistral-medium-latest": 4_000,
    "mistral-large-latest": 4_000,
  },
  /**
   * Pro tier: ~30 messages/day.
   *
   * Deliberately not unlimited. At the launch price points the thinnest cell is
   * an Indian annual subscription, which nets about $0.52/month after Google's
   * cut. A 30-message ceiling costs at most ~$0.36/month, so even a user who
   * maxes out every single day stays profitable. Raising this to 50/day would
   * make that same user loss-making, which is exactly the trap a cheap annual
   * plan plus an uncapped tier sets.
   */
  dailyProTokens: {
    "ministral-8b-latest": 120_000,
    "ministral-3b-latest": 120_000,
    "mistral-small-latest": 70_000,
    "mistral-medium-latest": 14_000,
    "mistral-large-latest": 14_000,
  },
  flashDailyMessages: {
    "gemini-2.5-flash-lite": -1,
    "gemini-2.5-flash": 100,
    "gemini-2.5-pro": 20,
  },

  // ~60 parses/day costs at most $0.012/user/day on mistral-small. A human
  // adding tasks by voice or notification will never reach it; a loop will.
  parseDailyLimitFree: 60,
  parseDailyLimitPro: 300,

  taskPushDailyLimit: 40,
  taskPushPerRecipientDailyLimit: 15,
  taskPushCooldownSeconds: 3,
  taskPushDistinctRecipientsPerDay: 25,
};

export interface RuntimeConfig {
  models: ModelConfig;
  limits: LimitsConfig;
}

// ---------------------------------------------------------------------------
// Cached loader
// ---------------------------------------------------------------------------

const CACHE_TTL_MS = 60_000;
let cached: RuntimeConfig | null = null;
let cachedAt = 0;

/** Reads both config documents, merged over defaults. Cached for 60 s. */
export async function getRuntimeConfig(db: Firestore): Promise<RuntimeConfig> {
  const now = Date.now();
  if (cached && now - cachedAt < CACHE_TTL_MS) return cached;

  let models: ModelConfig = { ...DEFAULT_MODELS };
  let limits: LimitsConfig = cloneLimits(DEFAULT_LIMITS);

  try {
    const [aiDoc, limitsDoc] = await Promise.all([
      db.doc("config/ai").get(),
      db.doc("config/limits").get(),
    ]);

    if (aiDoc.exists) models = mergeModels(aiDoc.data() || {});
    if (limitsDoc.exists) limits = mergeLimits(limitsDoc.data() || {});
  } catch (err) {
    // A config read failure must never take chat down.
    console.warn("runtime-config: falling back to defaults", err);
  }

  cached = { models, limits };
  cachedAt = now;
  return cached;
}

/** Drops the cache so the next read picks up a console edit immediately. */
export function invalidateRuntimeConfig() {
  cached = null;
  cachedAt = 0;
}

function mergeModels(data: Record<string, any>): ModelConfig {
  return {
    chatModel: pickModel(data.chatModel, DEFAULT_MODELS.chatModel),
    parseModel: pickModel(data.parseModel, DEFAULT_MODELS.parseModel),
    memoryModel: pickModel(data.memoryModel, DEFAULT_MODELS.memoryModel),
    plannerModel: pickModel(data.plannerModel, DEFAULT_MODELS.plannerModel),
    killSwitch: data.killSwitch === true,
    maxHistoryWindow: clampNumber(data.maxHistoryWindow, 2, 40, DEFAULT_MODELS.maxHistoryWindow),
  };
}

function mergeLimits(data: Record<string, any>): LimitsConfig {
  const base = cloneLimits(DEFAULT_LIMITS);
  return {
    avgTokensPerMessage: clampNumber(data.avgTokensPerMessage, 200, 50_000, base.avgTokensPerMessage),

    dailyFreeTokens: mergeNumberMap(base.dailyFreeTokens, data.dailyFreeTokens),
    dailyProTokens: mergeNumberMap(base.dailyProTokens, data.dailyProTokens),
    flashDailyMessages: mergeNumberMap(base.flashDailyMessages, data.flashDailyMessages, -1),

    parseDailyLimitFree: clampNumber(data.parseDailyLimitFree, 1, 100_000, base.parseDailyLimitFree),
    parseDailyLimitPro: clampNumber(data.parseDailyLimitPro, 1, 100_000, base.parseDailyLimitPro),

    taskPushDailyLimit: clampNumber(data.taskPushDailyLimit, 1, 10_000, base.taskPushDailyLimit),
    taskPushPerRecipientDailyLimit:
      clampNumber(data.taskPushPerRecipientDailyLimit, 1, 10_000, base.taskPushPerRecipientDailyLimit),
    taskPushCooldownSeconds: clampNumber(data.taskPushCooldownSeconds, 0, 3_600, base.taskPushCooldownSeconds),
    taskPushDistinctRecipientsPerDay:
      clampNumber(data.taskPushDistinctRecipientsPerDay, 1, 10_000, base.taskPushDistinctRecipientsPerDay),
  };
}

function pickModel(value: unknown, fallback: string): string {
  if (typeof value !== "string") return fallback;
  const trimmed = value.trim();
  return (ALLOWED_MODELS as readonly string[]).includes(trimmed) ? trimmed : fallback;
}

function clampNumber(value: unknown, min: number, max: number, fallback: number): number {
  const n = typeof value === "number" ? value : Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, Math.round(n)));
}

/** Overlays console-supplied per-model numbers onto the defaults. */
function mergeNumberMap(
  base: Record<string, number>,
  override: unknown,
  min = 0,
): Record<string, number> {
  const out = { ...base };
  if (override && typeof override === "object") {
    for (const [key, raw] of Object.entries(override as Record<string, unknown>)) {
      const n = typeof raw === "number" ? raw : Number(raw);
      if (Number.isFinite(n) && n >= min) out[key] = Math.round(n);
    }
  }
  return out;
}

function cloneLimits(limits: LimitsConfig): LimitsConfig {
  return {
    ...limits,
    dailyFreeTokens: { ...limits.dailyFreeTokens },
    dailyProTokens: { ...limits.dailyProTokens },
    flashDailyMessages: { ...limits.flashDailyMessages },
  };
}

// ---------------------------------------------------------------------------
// Quota maths (config-driven versions of the old hardcoded helpers)
// ---------------------------------------------------------------------------

/** Total weighted tokens available today = tier baseline + ad bonuses earned. */
export function dailyTokenBudget(
  limits: LimitsConfig,
  model: string,
  bonusToday: number,
  isPro: boolean,
): number {
  const table = isPro ? limits.dailyProTokens : limits.dailyFreeTokens;
  const fallback = isPro ? 200_000 : 40_000;
  return (table[model] ?? fallback) + Math.max(0, bonusToday);
}

/** Weighted tokens left in today's budget. */
export function tokensRemaining(
  limits: LimitsConfig,
  model: string,
  usedToday: number,
  bonusToday: number,
  isPro: boolean,
): number {
  return Math.max(0, dailyTokenBudget(limits, model, bonusToday, isPro) - Math.max(0, usedToday));
}

/** Daily message cap for a zero-marginal-cost model. -1 means unlimited. */
export function flashMessagesRemaining(
  limits: LimitsConfig,
  model: string,
  usedToday: number,
): number {
  const limit = limits.flashDailyMessages[model] ?? 100;
  if (limit < 0) return -1;
  return Math.max(0, limit - Math.max(0, usedToday));
}

/**
 * Turns a token budget into the message count the app shows. Users reason in
 * messages, not tokens, so every quota surface in the UI is derived from this.
 */
export function tokensToMessages(limits: LimitsConfig, tokens: number): number {
  if (tokens < 0) return -1;
  return Math.floor(tokens / Math.max(1, limits.avgTokensPerMessage));
}
