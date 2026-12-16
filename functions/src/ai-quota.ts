/**
 * Quota endpoint.
 *
 *   GET /aiCreditsBalance → everything the app needs to render the AI allowance.
 *
 * The route name is kept for backwards compatibility: installs already in the
 * wild call `aiCreditsBalance`, and renaming it would break them until they
 * update. The legacy credit fields in the response exist for the same reason.
 *
 * Replaces the former ai-credits.ts, which also exposed `aiCreditsReward` for
 * rewarded ads. Preamble is subscription-funded and ships no ad SDK, so there is
 * no reward to claim and that endpoint is gone — leaving it live would have been
 * a free token faucet with no revenue behind it.
 *
 * Limits come from Firestore `config/limits`, so the numbers here can be retuned
 * from the console without a redeploy or an app release.
 */
import { hasPremiumAccess } from "./entitlement";
import { onRequest } from "firebase-functions/v2/https";
import { getFirestore } from "firebase-admin/firestore";
import { getAuth } from "firebase-admin/auth";
import { mistralBonusField, mistralUsedField, isAdminUid } from "./config";
import {
  getRuntimeConfig,
  tokensRemaining as computeTokensRemaining,
  tokensToMessages,
  type LimitsConfig,
} from "./runtime-config";

/** The model whose budget the quota UI reports on. */
const PRIMARY_MODEL = "ministral-8b-latest";

async function verifyAuth(authHeader: string | undefined): Promise<string | null> {
  if (!authHeader?.startsWith("Bearer ")) return null;
  try {
    const decoded = await getAuth().verifyIdToken(authHeader.slice(7));
    return decoded.uid;
  } catch {
    return null;
  }
}

function dailyBaseline(limits: LimitsConfig, isPro: boolean): number {
  const table = isPro ? limits.dailyProTokens : limits.dailyFreeTokens;
  return table[PRIMARY_MODEL] ?? (isPro ? 120_000 : 24_000);
}

export const aiCreditsBalance = onRequest(
  { cors: true, timeoutSeconds: 10 },
  async (req, res) => {
    if (req.method !== "GET") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const uid = await verifyAuth(req.headers.authorization);
    if (!uid) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    const db = getFirestore("preamble");
    const [{ limits }, userDoc] = await Promise.all([
      getRuntimeConfig(db),
      db.doc(`users/${uid}`).get(),
    ]);
    const data = userDoc.data() || {};

    const pro = isAdminUid(uid) || hasPremiumAccess(data);
    const usedToday = Number(data[mistralUsedField(PRIMARY_MODEL)] || 0);
    const bonusToday = Number(data[mistralBonusField(PRIMARY_MODEL)] || 0);
    const tokensLeft = computeTokensRemaining(limits, PRIMARY_MODEL, usedToday, bonusToday, pro);

    res.json({
      messagesRemaining: tokensToMessages(limits, tokensLeft),
      messagesPerDay: tokensToMessages(limits, dailyBaseline(limits, pro)),
      tokensRemaining: tokensLeft,
      isPro: pro,
      expiresAtMs: pro ? Number(data.expires_at || 0) : 0,
      entitlementState: pro ? (data.entitlement_state ?? "active")
        : data.entitlement_state === "paused" ? "paused"
        : data.entitlement_state && data.entitlement_state !== "none" ? "expired" : "none",
      resetAt: "midnight UTC",

      // Legacy fields kept so installs predating the quota rework keep parsing.
      balance: data.ai_credits ?? 0,
      totalEarned: data.ai_credits_total_earned ?? 0,
      totalSpent: data.ai_credits_total_spent ?? 0,
      firstBonusClaimed: data.ai_credits_first_bonus ?? false,
    });
  }
);
