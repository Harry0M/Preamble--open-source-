// The functions emulator reads declared secrets from functions/.secret.local.
// Write dummy values once so the emulator never asks for (or uses) real ones.
// The file is gitignored at the repo root; an existing file is left untouched.
import fs from "node:fs";

const target = new URL("../functions/.secret.local", import.meta.url);
if (fs.existsSync(target)) {
  console.log("functions/.secret.local exists; leaving it unchanged.");
} else {
  fs.writeFileSync(
    target,
    [
      "REVENUECAT_WEBHOOK_SECRET=emulator-webhook-secret",
      "REVENUECAT_SECRET_API_KEY=emulator-dummy-revenuecat-key",
      "REVENUECAT_PROJECT_ID=emulator-dummy-project",
      "GEMINI_API_KEY=emulator-dummy-gemini-key",
      "MISTRAL_API_KEY=emulator-dummy-mistral-key",
      "RESEND_API_KEY=emulator-dummy-resend-key",
      "ADMIN_TASK_SECRET=emulator-dummy-admin-secret",
      "",
    ].join("\n")
  );
  console.log("Wrote functions/.secret.local with dummy emulator values.");
}
