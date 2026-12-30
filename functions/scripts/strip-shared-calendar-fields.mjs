// One-off: delete calendar-only fields (location, meeting link, attendees...)
// from every collaborativeTasks/{id}.task on the named "preamble" database.
// New writes are stripped by the onCollaborativeTask* triggers; this cleans
// the documents written before they shipped.
//
// Uses Application Default Credentials. Dry run by default: it only counts.
//   cd functions; npm run build
//   node scripts/strip-shared-calendar-fields.mjs --project <projectId>          (dry run)
//   node scripts/strip-shared-calendar-fields.mjs --project <projectId> --apply  (writes)
// Run it only with the owner's approval.
import { applicationDefault, initializeApp } from "firebase-admin/app";
import { FieldPath, FieldValue, getFirestore } from "firebase-admin/firestore";
import { calendarFieldsPresent } from "../lib/shared-task-privacy.js";

const args = process.argv.slice(2);
const apply = args.includes("--apply");
const projectIndex = args.indexOf("--project");
const projectId = projectIndex >= 0 ? args[projectIndex + 1] : undefined;
if (!projectId) {
  console.error("Usage: node scripts/strip-shared-calendar-fields.mjs --project <projectId> [--apply]");
  process.exit(2);
}

const app = initializeApp({ credential: applicationDefault(), projectId });
const db = getFirestore(app, "preamble");
const PAGE = 500;

let scanned = 0;
let affected = 0;
const keyCounts = {};
const writer = apply ? db.bulkWriter() : null;
let last = null;

for (;;) {
  let query = db.collection("collaborativeTasks").orderBy(FieldPath.documentId()).limit(PAGE);
  if (last) query = query.startAfter(last);
  const page = await query.get();
  if (page.empty) break;
  for (const snap of page.docs) {
    scanned += 1;
    const keys = calendarFieldsPresent(snap.get("task"));
    if (keys.length === 0) continue;
    affected += 1;
    for (const key of keys) keyCounts[key] = (keyCounts[key] || 0) + 1;
    if (writer) {
      const [first, ...rest] = keys;
      const more = rest.flatMap((key) => [new FieldPath("task", key), FieldValue.delete()]);
      writer.update(snap.ref, new FieldPath("task", first), FieldValue.delete(), ...more);
    }
  }
  last = page.docs[page.docs.length - 1];
  if (page.size < PAGE) break;
}

if (writer) await writer.close();
console.log(JSON.stringify({ projectId, apply, scanned, affected, keyCounts }, null, 2));
if (!apply && affected > 0) console.log("Dry run: nothing written. Re-run with --apply to delete these fields.");
