/**
 * Task parsing endpoint — used by voice input, notification edit, and task sheet.
 * Returns structured task JSON instead of conversational response.
 *
 * Zero Firestore reads per call:
 *  - Model is hardcoded here (change & redeploy to update)
 *  - Task context sent by client from local Room DB
 *  - Preferred languages sent by client from SharedPreferences
 */
import { hasPremiumAccess } from "./entitlement";
import { onRequest } from "firebase-functions/v2/https";
import { GoogleGenAI } from "@google/genai";
import { getAuth } from "firebase-admin/auth";
import { buildSystemPrompt, TaskSnapshot } from "./prompt-builder";
import { TASK_TOOLS_V2, TASK_TOOLS, toGeminiFunctionDeclarations } from "./tools-schema";
import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { isMistralModel } from "./config";
import { getRuntimeConfig } from "./runtime-config";
import { AI_SECRETS } from "./ai-chat";

const GEMINI_KEY = process.env.GEMINI_API_KEY || "";
const MISTRAL_KEY = process.env.MISTRAL_API_KEY || "";

async function verifyAuth(authHeader: string | undefined): Promise<string | null> {
  if (!authHeader?.startsWith("Bearer ")) return null;
  try {
    const decoded = await getAuth().verifyIdToken(authHeader.slice(7));
    return decoded.uid;
  } catch {
    return null;
  }
}

export const aiParseTask = onRequest(
  { cors: true, timeoutSeconds: 30, memory: "256MiB", secrets: AI_SECRETS },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const uid = await verifyAuth(req.headers.authorization);
    if (!uid) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    const {
      text: rawText,
      subtaskIntensity = 1,
      isNotificationEdit = false,
      appVersionCode = 11,
      preferredLanguages,
      tasks: clientTasks,
    } = req.body;

    if (!rawText || typeof rawText !== "string" || !rawText.trim()) {
      res.status(400).json({ error: "text required" });
      return;
    }

    // Anti-abuse: Cap input text length to 1000 chars
    const text = rawText.trim().slice(0, 1000);

    try {
      // Anti-abuse: Cap context to 40 tasks maximum, truncate long titles
      const tasks: TaskSnapshot[] = Array.isArray(clientTasks)
        ? clientTasks.slice(0, 40).map((t: any) => ({
            title: String(t.title || "").slice(0, 120),
            createdDate: String(t.createdDate || "").slice(0, 10),
            deadlineTime: typeof t.deadlineTime === "string" ? t.deadlineTime.slice(0, 5) : undefined,
            priority: Math.min(3, Math.max(0, Number(t.priority) || 0)),
            isCompleted: Boolean(t.isCompleted),
            isSyncing: Boolean(t.isSyncing),
          }))
        : [];

      // Preferred languages sent by client from SharedPreferences (free)
      const langs: string[] = Array.isArray(preferredLanguages)
        ? preferredLanguages.slice(0, 5).map(l => String(l).slice(0, 10))
        : [];

      // Build system prompt
      const systemPrompt = buildSystemPrompt({
        tasks,
        subtaskIntensity,
        isNotificationEdit,
        appVersionCode,
        preferredLanguages: langs.length > 0 ? langs : undefined,
      });

      // Model comes from Firestore config/ai (cached 60s) so it can be swapped
      // from the Firebase Console without a redeploy.
      const db = getFirestore("preamble");
      const runtime = await getRuntimeConfig(db);
      if (runtime.models.killSwitch) {
        res.status(503).json({ error: "AI is paused for maintenance." });
        return;
      }

      // Anti-abuse cap. Parsing is free for everyone by design — it is what
      // makes typing "gym tomorrow 7am" work — but every call is a paid model
      // request, so it cannot stay unmetered. The limit is set well above real
      // human use, so this only ever stops a script.
      const parseGate = await consumeParseQuota(db, uid, runtime.limits);
      if (!parseGate.allowed) {
        res.status(429).json({
          error: "PARSE_LIMIT_REACHED",
          message: "You've hit today's limit for AI task parsing. Resets at midnight UTC.",
          parsesRemaining: 0,
        });
        return;
      }

      const parseModel = runtime.models.parseModel;
      const isMistral = isMistralModel(parseModel);

      let toolCalls: Array<{ name: string; args: Record<string, string> }> = [];
      let responseText = "";

      if (isMistral) {
        // Mistral path
        const mistralBody: any = {
          model: parseModel,
          messages: [
            { role: "system", content: systemPrompt },
            { role: "user", content: text },
          ],
          tools: (appVersionCode >= 8 ? TASK_TOOLS_V2 : TASK_TOOLS).map(t => ({
            type: "function",
            function: { name: t.name, description: t.description, parameters: t.parameters },
          })),
          tool_choice: "auto",
        };

        const mistralRes = await fetch("https://api.mistral.ai/v1/chat/completions", {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Authorization": `Bearer ${MISTRAL_KEY}`,
          },
          body: JSON.stringify(mistralBody),
        });

        if (!mistralRes.ok) {
          throw new Error(`Mistral error: ${mistralRes.status}`);
        }

        const json: any = await mistralRes.json();
        const choice = json.choices?.[0]?.message;
        responseText = choice?.content || "";

        if (choice?.tool_calls) {
          for (const tc of choice.tool_calls) {
            if (tc.function?.name) {
              const args: Record<string, string> = {};
              try {
                const parsed = JSON.parse(tc.function.arguments || "{}");
                for (const [k, v] of Object.entries(parsed)) args[k] = String(v);
              } catch {}
              toolCalls.push({ name: tc.function.name, args });
            }
          }
        }
      } else {
        // Gemini path
        const ai = new GoogleGenAI({ apiKey: GEMINI_KEY });
        const response = await ai.models.generateContent({
          model: parseModel,
          contents: [{ role: "user", parts: [{ text }] }],
          config: {
            systemInstruction: systemPrompt,
            tools: [{ functionDeclarations: toGeminiFunctionDeclarations(appVersionCode) }] as any,
          },
        });

        const parts = response.candidates?.[0]?.content?.parts;
        if (parts) {
          for (const part of parts) {
            if (part.functionCall) {
              const fc = part.functionCall;
              const args: Record<string, string> = {};
              if (fc.args) {
                for (const [k, v] of Object.entries(fc.args)) args[k] = String(v);
              }
              toolCalls.push({ name: fc.name || "", args });
            }
            if (part.text) responseText += part.text;
          }
        }
      }

      res.json({
        success: true,
        toolCalls,
        text: responseText,
        model: parseModel,
      });

    } catch (err: any) {
      console.error("Parse task error:", err);
      res.status(500).json({
        success: false,
        error: err.message || "Internal error",
      });
    }
  }
);

/**
 * Counts one AI parse against the caller's daily allowance.
 *
 * Uses a date-stamped counter field on the user document, matching how chat and
 * task-push quotas are tracked, so the reset at midnight UTC needs no scheduled
 * job — yesterday's field simply stops being read.
 *
 * Fails **open** on a read error: a Firestore blip should degrade to an
 * unmetered parse, not to a user who cannot add a task. The cap exists to stop
 * runaway scripts, and a script cannot rely on provoking Firestore errors.
 */
async function consumeParseQuota(
  db: FirebaseFirestore.Firestore,
  uid: string,
  limits: { parseDailyLimitFree: number; parseDailyLimitPro: number },
): Promise<{ allowed: boolean; remaining: number }> {
  const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  const field = `ai_parse_${stamp}`;
  const userRef = db.doc(`users/${uid}`);

  try {
    const snap = await userRef.get();
    const data = snap.data() || {};

    const isPro = hasPremiumAccess(data);
    const cap = isPro ? limits.parseDailyLimitPro : limits.parseDailyLimitFree;

    const used = Number(data[field] || 0);
    if (used >= cap) return { allowed: false, remaining: 0 };

    await userRef.set({ [field]: FieldValue.increment(1) }, { merge: true });
    return { allowed: true, remaining: Math.max(0, cap - used - 1) };
  } catch (err: any) {
    console.warn("consumeParseQuota: failing open", { uid, error: err?.message });
    return { allowed: true, remaining: -1 };
  }
}
