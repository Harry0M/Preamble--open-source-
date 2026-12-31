/**
 * Preamble AI Cloud Functions — Entry Point.
 * Exports all HTTP endpoints.
 */
import { initializeApp } from "firebase-admin/app";

// Initialize Firebase Admin (uses default credentials in Cloud Functions)
initializeApp();

// Chat endpoints
export { aiChat, aiChatContinue } from "./ai-chat";

// Task parsing (voice, notification, task sheet)
export { aiParseTask } from "./ai-parse-task";

// Plan-My-Day (Track A — credit-charged one-shot scheduling proposal)
export { aiPlanDay } from "./ai-plan-day";
// aiResolveAssignees removed: assignee resolution now runs client-side in
// AiParsingWorker via DefaultAssigneeResolver (Requirement 9.9).

// AI quota endpoint (route name kept for installs already in the wild)
export { aiCreditsBalance } from "./ai-quota";

// User problem reports
export { submitProblemReport } from "./problem-reports";

// Database task counter triggers
export { onTaskCreated, onTaskDeleted } from "./counters";

// Social engagement: nudge callable + kudos reaction trigger (data-only FCM)
export { sendNudge } from "./nudge";
export { onCollaborativeTaskReaction } from "./kudos";

// Safety: user blocking, abuse reports and AI-response reports (Admin SDK)
export { setUserBlocked, submitAbuseReport, reportAiResponse } from "./safety";

// Account deletion: in-app callable, admin-panel email requests, daily retention sweep
export { deleteAccount, onDeletionRequested } from "./account-deletion";
export { retentionSweep } from "./retention";

// WS7 social/collaborative notifications: invite-accepted + task assigned/changed/completed (data-only FCM)
export { onFriendRequestAccepted, onCollaborativeTaskCreated, onCollaborativeTaskUpdated } from "./social-notifications";

// Growth loops: two-sided referral reward trigger (Admin-SDK credit transaction)
export { onReferralFriendship } from "./referrals";

// Shared circles: membership propagation + delete cascade trigger (Admin-SDK fan-out)
export { onCirclesMembershipChanged } from "./circles";

// RevenueCat Subscription Webhook (server-to-server entitlement sync)
export { revenueCatWebhook } from "./revenuecat-webhook";

// Launch gift: one free month for the pre-paid-plans cohort
export { grantLaunchGift, claimLaunchGift } from "./launch-gift";

// Student verification & discount status
export { studentVerificationStart, studentVerificationConfirm } from "./student-verification";
export { studentStatus } from "./student-purchase";

