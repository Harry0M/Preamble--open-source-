/**
 * revenuecat-client.ts — RevenueCat REST API v2, customer deletion only.
 *
 * Account deletion removes the RevenueCat customer whose app user ID is the
 * Firebase uid (decisions.md, decision 1, option A). RevenueCat queues the
 * deletion and processes it asynchronously; deleting the customer does not
 * cancel a Google Play subscription.
 *
 * Secrets (Secret Manager): REVENUECAT_SECRET_API_KEY, a v2 secret key with
 * only "Customer information: Read & write", and REVENUECAT_PROJECT_ID. Every
 * function that can reach this client must declare both in `secrets`.
 *
 * Emulator runs and tests never call RevenueCat: FUNCTIONS_EMULATOR=true
 * short-circuits before any request.
 */

export type RevenueCatDeletionResult =
  | "deleted"
  | "not_found"
  | "failed"
  | "skipped_emulator"
  | "skipped_unconfigured";

const API_BASE = "https://api.revenuecat.com/v2";

/** A hung request must not hold the whole deletion until the function times out. */
const REQUEST_TIMEOUT_MS = 15_000;

/** Deletes the RevenueCat customer `uid`. Never throws, and never logs the key. */
export async function deleteRevenueCatCustomer(uid: string): Promise<RevenueCatDeletionResult> {
  if (process.env.FUNCTIONS_EMULATOR === "true") return "skipped_emulator";

  // Both values were stored from Windows PowerShell and arrive with CRLF.
  const apiKey = (process.env.REVENUECAT_SECRET_API_KEY || "").trim();
  const projectId = (process.env.REVENUECAT_PROJECT_ID || "").trim();
  if (!apiKey || !projectId) {
    console.warn("deleteRevenueCatCustomer: REVENUECAT_SECRET_API_KEY or REVENUECAT_PROJECT_ID is empty");
    return "skipped_unconfigured";
  }

  const url = `${API_BASE}/projects/${encodeURIComponent(projectId)}/customers/${encodeURIComponent(uid)}`;
  try {
    const res = await fetch(url, {
      method: "DELETE",
      headers: { Authorization: `Bearer ${apiKey}` },
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
    if (res.status >= 200 && res.status < 300) return "deleted";
    if (res.status === 404) return "not_found";
    console.error("deleteRevenueCatCustomer: RevenueCat refused the deletion", { status: res.status });
    return "failed";
  } catch (err: any) {
    console.error("deleteRevenueCatCustomer: request failed", { error: err?.name || "Error" });
    return "failed";
  }
}
