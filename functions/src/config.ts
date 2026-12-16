/**
 * Static helpers that are *not* runtime-tunable.
 *
 * Everything an operator might want to change at runtime — which model answers,
 * the daily free limit, the ad reward, the abuse caps — now lives in Firestore
 * and is loaded by runtime-config.ts. See that file for how to change the model
 * from the Firebase Console without a redeploy.
 *
 * What stays here is the stuff that is structural rather than editorial:
 * provider detection, the shape of the per-day Firestore counter fields, and the
 * relative cost weighting between models.
 */

// ---------------------------------------------------------------------------
// Fallbacks (used only if Firestore config is unreachable on a cold start)
// ---------------------------------------------------------------------------

/** Last-resort model if both Firestore config and its defaults are unavailable. */
export const DEFAULT_MODEL = "ministral-8b-latest";
export const DEFAULT_MODE = "concise";

// ---------------------------------------------------------------------------
// Admin UIDs (developer overrides — bypass all quotas)
// ---------------------------------------------------------------------------

export const ADMIN_UIDS: string[] = [];

export function isAdminUid(uid?: string): boolean {
  if (!uid) return false;
  return ADMIN_UIDS.includes(uid);
}

// ---------------------------------------------------------------------------
// Provider detection
// ---------------------------------------------------------------------------

/** Whether a model id belongs to Mistral AI. */
export function isMistralModel(model: string): boolean {
  return (
    model.includes("mistral") ||
    model.includes("ministral") ||
    model.includes("mixtral") ||
    model.includes("codestral") ||
    model.includes("pixtral")
  );
}

/**
 * Metered models consume a daily token budget; the rest are capped by a plain
 * message count because their marginal cost to us is effectively zero.
 */
export const isMistralPremium = isMistralModel;

export function isFreeModel(model: string): boolean {
  return !isMistralPremium(model);
}

// ---------------------------------------------------------------------------
// Per-day Firestore counter fields
// ---------------------------------------------------------------------------
//
// Usage is stored as date-stamped fields on the user document rather than in a
// subcollection, which keeps the quota pre-check to the single user read the
// request already performs. Yesterday's fields simply stop being read, so the
// reset at midnight UTC needs no scheduled job.

function todayStamp(): string {
  return new Date().toISOString().slice(0, 10).replace(/-/g, "");
}

/** Short per-model tag so counter field names stay compact. */
function modelTag(model: string): string {
  if (model.includes("mini")) return "mn";
  if (model.includes("medium")) return "mm";
  if (model.includes("large")) return "ml";
  return "ms";
}

/** Field holding messages used today for a non-metered (Gemini) model. */
export function flashDailyMsgField(model: string): string {
  const tier = model.includes("lite") ? "fll" : model.includes("pro") ? "flp" : "fl";
  return `ai_fm_${tier}_${todayStamp()}`;
}

/** Field holding weighted tokens used today for a metered model. */
export function mistralUsedField(model: string): string {
  return `ai_mt_used_${modelTag(model)}_${todayStamp()}`;
}

/** Field holding bonus tokens granted by rewarded ads today. */
export function mistralBonusField(model: string): string {
  return `ai_mt_bonus_${modelTag(model)}_${todayStamp()}`;
}

// ---------------------------------------------------------------------------
// Relative model cost
// ---------------------------------------------------------------------------

/**
 * Cost multiplier against the ministral-8b baseline, so a budget expressed in
 * "tokens" debits proportionally more for an expensive model. This is a property
 * of provider pricing rather than an operator preference, which is why it is not
 * in the Firestore config.
 */
export const MISTRAL_COST_WEIGHT: Record<string, number> = {
  "ministral-3b-latest": 1,
  "ministral-8b-latest": 1,
  "mistral-small-latest": 2,
  "mistral-medium-latest": 10,
  "mistral-large-latest": 20,
};

/** Weighted tokens a real call debits from the daily budget. */
export function mistralWeightedTokens(model: string, totalTokens: number): number {
  return Math.round(totalTokens * (MISTRAL_COST_WEIGHT[model] ?? 1));
}

// ---------------------------------------------------------------------------
// Referral rewards (growth loops — two-sided referral invites)
// ---------------------------------------------------------------------------

/** AI credits granted to EACH side of an eligible referred signup. */
export const REFERRAL_REWARD = 50;

/**
 * Master switch for the two-sided Referral_Reward (social-hub-redesign Req 8).
 *
 * Sourced from the `REFERRAL_REWARDS_ENABLED` environment variable and defaults
 * to disabled in Development_Mode (the current pre-launch state). When false,
 * `gatedReferralDecision` never returns `Eligible`, so the credit-increment
 * transaction in `onReferralFriendship` never runs and no user's AI-credit
 * balance is modified on account of a referral (Req 8.1, 8.5). Flipping this
 * back to "true" re-enables the reward without touching attribution or the
 * invite/friendship flow (Req 8.4).
 */
export const REFERRAL_REWARDS_ENABLED: boolean =
  (process.env.REFERRAL_REWARDS_ENABLED ?? "false") === "true";

/**
 * "Genuinely new account" tolerance window. The referred account's creation
 * time must fall within ±this many ms of the attribution timestamp for the
 * referral to be eligible (guards against rewarding pre-existing accounts).
 */
export const REFERRAL_NEW_ACCOUNT_WINDOW_MS = 24 * 60 * 60 * 1000; // 24 hours

// ---------------------------------------------------------------------------
// Shared
// ---------------------------------------------------------------------------

export const PREDEFINED_TAGS = [
  "Health", "Fitness", "Work", "Meeting", "Study", "Food",
  "Family", "Social", "Shopping", "Finance", "Travel",
  "Home", "Errand", "Creative", "Ideas", "Personal",
];
