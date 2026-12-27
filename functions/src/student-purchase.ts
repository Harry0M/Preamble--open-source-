import { onRequest } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";

async function verifyAuth(authHeader: string | undefined) {
  if (!authHeader?.startsWith("Bearer ")) return null;
  try {
    return await getAuth().verifyIdToken(authHeader.slice(7));
  } catch {
    return null;
  }
}

/** Returns server-authoritative student verification status for the signed-in user. */
export const studentStatus = onRequest(
  {
    cors: true,
    timeoutSeconds: 15,
    memory: "256MiB",
  },
  async (req, res) => {
    if (req.method !== "GET" && req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed" });
      return;
    }

    const decoded = await verifyAuth(req.headers.authorization);
    if (!decoded?.uid) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }

    try {
      const db = getFirestore("preamble");
      const snap = await db.doc(`users/${decoded.uid}`).get();
      const data = snap.data() || {};
      const now = Date.now();
      const expiresAtMs = Number(data.entitlement_student_expires_at || 0);
      const verified = data.student_verified === true && (expiresAtMs === 0 || expiresAtMs > now);

      res.status(200).json({
        verified,
        institutionName: verified ? String(data.student_institution || "") : "",
        studentEmail: verified ? String(data.student_email || "") : "",
        studentValidityExpiresAtMs: verified ? expiresAtMs : 0,
      });
    } catch (err: any) {
      console.error("studentStatus failed", { error: err?.message });
      res.status(500).json({ error: "Could not load student status." });
    }
  },
);
