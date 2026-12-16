/**
 * Abuse protection for task pushing.
 *
 * Sharing a task is free for every user — there is no paywall and no premium
 * gate. What this module stops is the thing that free sharing invites: one
 * account spraying tasks at strangers, or at one unlucky person, as a way to
 * spam or harass.
 *
 * Why a post-commit trigger rather than a callable: the client writes the
 * canonical `/collaborativeTasks/{taskId}` document directly, so there is no
 * request to intercept. Instead each creation is audited immediately after it
 * lands; a push that breaches a limit is reverted (the canonical document is
 * deleted, un-sharing the task) before any assignment notification is sent, and
 * the sender is put in a short cool-off that the security rules enforce at the
 * edge so repeat attempts cost nothing.
 *
 * The sender never loses their own task: only the shared copy is removed, so a
 * false positive degrades to "this stayed private" rather than data loss.
 *
 * Every threshold lives in Firestore `config/limits` (see runtime-config.ts) and
 * can be retuned from the Firebase Console without a redeploy.
 */
import type { Firestore } from "firebase-admin/firestore";
import { FieldValue } from "firebase-admin/firestore";
import { getRuntimeConfig, type LimitsConfig } from "./runtime-config";

/** Why a push was refused. Used for logging and for the sender-facing reason. */
export type PushRefusal =
  | "COOLING_OFF"
  | "RATE_TOO_FAST"
  | "DAILY_LIMIT"
  | "RECIPIENT_LIMIT"
  | "TOO_MANY_RECIPIENTS";

export type PushVerdict =
  | { allowed: true }
  | { allowed: false; refusal: PushRefusal; detail: string };

function todayStamp(): string {
  return new Date().toISOString().slice(0, 10).replace(/-/g, "");
}

/** Milliseconds until the next midnight UTC, when the daily counters reset. */
function msUntilUtcMidnight(now: number): number {
  const next = new Date(now);
  next.setUTCHours(24, 0, 0, 0);
  return Math.max(60_000, next.getTime() - now);
}

/**
 * Audits one task push and records it against the sender's daily counters.
 *
 * Runs as a single transaction on the sender's user document so two concurrent
 * pushes cannot both slip past the same limit. Counters are date-stamped fields,
 * so they reset at midnight UTC with no scheduled cleanup.
 */
export async function auditTaskPush(
  db: Firestore,
  senderUid: string,
  recipientUids: string[],
  now: number = Date.now(),
): Promise<PushVerdict> {
  const { limits } = await getRuntimeConfig(db);
  const recipients = [...new Set(recipientUids.filter(uid => uid && uid !== senderUid))];

  // A push with no real recipient is not a push; nothing to police.
  if (recipients.length === 0) return { allowed: true };

  const stamp = todayStamp();
  const countField = `tp_count_${stamp}`;
  const recipientsField = `tp_recips_${stamp}`;
  const userRef = db.doc(`users/${senderUid}`);

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(userRef);
    const data = snap.data() || {};

    // 1. Already cooling off from an earlier breach.
    const blockedUntil = Number(data.tp_blocked_until || 0);
    if (blockedUntil > now) {
      return refuse(
        "COOLING_OFF",
        `Sharing paused for another ${Math.ceil((blockedUntil - now) / 60_000)} min.`,
      );
    }

    // 2. Burst protection — a human cannot share two tasks in the same instant.
    const lastPush = Number(data.tp_last_ms || 0);
    const minGapMs = limits.taskPushCooldownSeconds * 1000;
    if (lastPush > 0 && now - lastPush < minGapMs) {
      return refuse("RATE_TOO_FAST", "Slow down a moment before sharing again.");
    }

    // 3. Daily volume across all recipients.
    const sentToday = Number(data[countField] || 0);
    if (sentToday + 1 > limits.taskPushDailyLimit) {
      return refuse(
        "DAILY_LIMIT",
        `You've shared the daily maximum of ${limits.taskPushDailyLimit} tasks. Resets at midnight UTC.`,
        msUntilUtcMidnight(now),
      );
    }

    // 4. Fan-out breadth: how many different people in one day.
    const perRecipient: Record<string, number> =
      data[recipientsField] && typeof data[recipientsField] === "object"
        ? { ...(data[recipientsField] as Record<string, number>) }
        : {};
    const distinctAfter = new Set([...Object.keys(perRecipient), ...recipients]).size;
    if (distinctAfter > limits.taskPushDistinctRecipientsPerDay) {
      return refuse(
        "TOO_MANY_RECIPIENTS",
        `You've shared with the daily maximum of ${limits.taskPushDistinctRecipientsPerDay} people.`,
        msUntilUtcMidnight(now),
      );
    }

    // 5. Depth at one person — the harassment case.
    for (const uid of recipients) {
      const already = Number(perRecipient[uid] || 0);
      if (already + 1 > limits.taskPushPerRecipientDailyLimit) {
        return refuse(
          "RECIPIENT_LIMIT",
          `You've already shared ${limits.taskPushPerRecipientDailyLimit} tasks with this person today.`,
          msUntilUtcMidnight(now),
        );
      }
    }

    // Allowed — record it.
    const update: Record<string, any> = {
      [countField]: FieldValue.increment(1),
      tp_last_ms: now,
    };
    for (const uid of recipients) {
      update[`${recipientsField}.${uid}`] = FieldValue.increment(1);
    }
    tx.set(userRef, update, { merge: true });

    return { allowed: true } as PushVerdict;

    /** Records the cool-off and returns the refusal. */
    function refuse(refusal: PushRefusal, detail: string, blockForMs?: number): PushVerdict {
      const coolOff = blockForMs ?? minGapMs;
      tx.set(
        userRef,
        {
          tp_blocked_until: now + coolOff,
          tp_last_refusal: refusal,
          tp_last_refusal_at: now,
        },
        { merge: true },
      );
      return { allowed: false, refusal, detail };
    }
  });
}

/**
 * Reverts a push that breached a limit.
 *
 * Deletes the canonical shared document so the task simply stops being shared.
 * The sender keeps their own local task, and recipients who have not yet synced
 * never see it. Also records the breach for review, which is what makes a
 * pattern of abuse visible rather than just silently throttled.
 */
export async function revertTaskPush(
  db: Firestore,
  taskId: string,
  senderUid: string,
  recipientUids: string[],
  verdict: Extract<PushVerdict, { allowed: false }>,
): Promise<void> {
  const audit = {
    taskId,
    senderUid,
    recipientUids: recipientUids.slice(0, 50),
    refusal: verdict.refusal,
    detail: verdict.detail,
    at: Date.now(),
  };

  // Record first: if the delete fails we still want the evidence.
  await db
    .collection("taskPushViolations")
    .doc(`${senderUid}_${taskId}_${Date.now()}`)
    .set(audit)
    .catch(err => console.error("revertTaskPush: audit write failed", err?.message));

  await db
    .doc(`collaborativeTasks/${taskId}`)
    .delete()
    .catch(err => console.error("revertTaskPush: delete failed", err?.message));

  console.warn("task push refused", audit);
}

/** Exposed for tests and for an admin surface that wants to show the thresholds. */
export function describeTaskPushLimits(limits: LimitsConfig): string {
  return [
    `${limits.taskPushDailyLimit}/day total`,
    `${limits.taskPushPerRecipientDailyLimit}/day per person`,
    `${limits.taskPushDistinctRecipientsPerDay} people/day`,
    `${limits.taskPushCooldownSeconds}s between shares`,
  ].join(", ");
}
