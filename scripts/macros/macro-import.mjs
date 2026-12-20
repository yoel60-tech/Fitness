import { readFileSync, readdirSync, existsSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { FieldValue } from "firebase-admin/firestore";
import { openFirestore, keyOf, needsMacros, round1 } from "./firestore.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));

const args = process.argv.slice(2);
const has = (name) => args.includes(`--${name}`);
const flag = (name, fallback) => {
  const at = args.indexOf(`--${name}`);
  return at >= 0 && args[at + 1] ? args[at + 1] : fallback;
};

const IN = join(HERE, flag("in", "filled"));
const MAPS = join(HERE, flag("map", "out"));
const APPLY = has("apply");
const ALLOW_MISMATCH = has("allow-mismatch");
const TOLERANCE = Number(flag("tolerance", 0.25));

/** Firestore refuses more than 500 writes per batch; this leaves headroom. */
const BATCH_LIMIT = 450;

const ALLOWED = new Set(["id", "carbsG", "fatG", "fiberG"]);

const readJson = (path) => JSON.parse(readFileSync(path, "utf8"));

if (!existsSync(IN)) {
  console.error(`No replies found in ${IN}. Save each Gemini reply there first.`);
  process.exit(1);
}

const savedMap = readJson(join(MAPS, "saved-macros.map.json")).map;
const entryMapFile = readJson(join(MAPS, "entry-items.map.json"));

/**
 * Every rule stated in PROMPT.md has a check here.
 *
 * The whole design assumes the model will sometimes go off-script, and this is
 * the only thing standing between that and permanently wrong data. A structural
 * problem rejects the entire file, because a malformed reply usually means the
 * model lost the thread for the whole chunk rather than for one row.
 */
function validate(file, payload, caloriesFor, expectedIds) {
  if (payload?.schema !== "fitness-macros/1") throw new Error(`${file}: wrong or missing schema`);
  if (!Array.isArray(payload.rows)) throw new Error(`${file}: no rows array`);

  const seen = new Set();
  const rows = [];
  const skipped = [];

  for (const row of payload.rows) {
    const extra = Object.keys(row).filter((k) => !ALLOWED.has(k));
    if (extra.length) throw new Error(`${file}: row ${row.id} carries ${extra.join(", ")}`);
    if (!row.id) throw new Error(`${file}: a row has no id`);
    if (seen.has(row.id)) throw new Error(`${file}: ${row.id} appears twice`);
    if (!expectedIds.has(row.id)) throw new Error(`${file}: ${row.id} was never sent`);
    seen.add(row.id);

    const { carbsG, fatG, fiberG } = row;
    if (carbsG === null && fatG === null && fiberG === null) {
      skipped.push({ id: row.id, why: "null" });
      continue;
    }

    const values = [carbsG, fatG, fiberG].map(Number);
    if (values.some((v) => !Number.isFinite(v) || v < 0)) {
      throw new Error(`${file}: ${row.id} has a non-numeric or negative value`);
    }

    const [carbs, fat, fiber] = values.map(round1);
    if (fiber > carbs) {
      skipped.push({ id: row.id, why: `fibre ${fiber} exceeds carbs ${carbs}` });
      continue;
    }

    // Checked against OUR calories, never the model's copy — it was never
    // given one, and a row that invented one would sail through.
    const calories = caloriesFor(row.id);
    const protein = savedMap[row.id]?.proteinG ?? 0;
    const implied = 4 * carbs + 4 * protein + 9 * fat;
    const off = calories > 0 ? Math.abs(implied - calories) / calories : 0;
    if (calories > 0 && off > TOLERANCE && !ALLOW_MISMATCH) {
      skipped.push({ id: row.id, why: `4/4/9 off by ${Math.round(off * 100)}%` });
      continue;
    }

    rows.push({ id: row.id, carbsG: carbs, fatG: fat, fiberG: fiber });
  }

  const missing = [...expectedIds].filter((id) => !seen.has(id));
  return { rows, skipped, missing };
}

function collect(kind, caloriesFor, expectedIdsFor) {
  const files = readdirSync(IN).filter((f) => f.startsWith(kind) && f.endsWith(".json"));
  const all = [];
  const skipped = [];
  const missing = [];

  for (const file of files.sort()) {
    const payload = readJson(join(IN, file));
    const source = join(MAPS, file);
    if (!existsSync(source)) throw new Error(`${file}: no matching chunk in ${MAPS}`);
    const expected = new Set(readJson(source).rows.map((r) => r.id));

    const result = validate(file, payload, caloriesFor, expected);
    all.push(...result.rows);
    skipped.push(...result.skipped.map((s) => ({ ...s, file })));
    missing.push(...result.missing.map((id) => ({ id, file })));
  }
  return { rows: all, skipped, missing };
}

const db = openFirestore();

const saved = collect("saved-macros", (id) => savedMap[id]?.calories ?? 0);
const entries = collect("entry-items", (id) => entryMapFile.calories[id] ?? 0);

console.log(`\nsaved foods : ${saved.rows.length} to apply, ${saved.skipped.length} skipped`);
console.log(`logged foods: ${entries.rows.length} to apply, ${entries.skipped.length} skipped`);
for (const s of [...saved.skipped, ...entries.skipped]) {
  console.log(`  skip ${s.id}: ${s.why}`);
}
for (const m of [...saved.missing, ...entries.missing]) {
  console.log(`  MISSING from the reply: ${m.id} (${m.file})`);
}

if (!APPLY) {
  console.log("\nDRY RUN — nothing written. Re-run with --apply.\n");
  process.exit(0);
}

// -------------------------------------------------------------- saved foods
let batch = db.batch();
let pending = 0;
let savedWritten = 0;

for (const row of saved.rows) {
  const target = savedMap[row.id];
  if (!target) continue;
  batch.set(
    db.doc(`families/${target.familyId}/${target.collection}/${target.docId}`),
    { carbsG: row.carbsG, fatG: row.fatG, fiberG: row.fiberG },
    { merge: true },
  );
  savedWritten += 1;
  if (++pending >= BATCH_LIMIT) {
    await batch.commit();
    batch = db.batch();
    pending = 0;
  }
}
if (pending) await batch.commit();

// ------------------------------------------------------------ logged history
const byKey = new Map();
for (const row of entries.rows) {
  const key = entryMapFile.keys[row.id];
  if (key) byKey.set(key, row);
}

let entriesTouched = 0;
let itemsTouched = 0;
batch = db.batch();
pending = 0;

for (const user of await db.collection("users").listDocuments()) {
  const snap = await user.collection("entries").get();
  for (const doc of snap.docs) {
    const data = doc.data();
    const items = data.items ?? [];
    let changed = false;

    const next = items.map((item) => {
      // Only fills what is missing, so a re-run finds nothing to do and the
      // whole thing is safe to repeat.
      if (!item?.name || !needsMacros(item)) return item;
      const fill = byKey.get(keyOf(item));
      if (!fill) return item;
      changed = true;
      itemsTouched += 1;
      return { ...item, carbsG: fill.carbsG, fatG: fill.fatG, fiberG: fill.fiberG };
    });

    if (!changed) continue;

    const sum = (key) => {
      const known = next.map((i) => i[key]).filter((v) => Number.isFinite(v));
      return known.length === next.length && known.length > 0 ? round1(known.reduce((a, b) => a + b, 0)) : null;
    };

    // Written exactly the way MealRepository.saveEntry writes them, so an entry
    // this script touched is indistinguishable from one the app wrote.
    const totals = { carbsG: "totalCarbsG", fatG: "totalFatG", fiberG: "totalFiberG" };
    const update = { items: next };
    for (const [field, name] of Object.entries(totals)) {
      const value = sum(field);
      update[name] = value === null ? FieldValue.delete() : value;
    }

    batch.update(doc.ref, update);
    entriesTouched += 1;
    if (++pending >= BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
}
if (pending) await batch.commit();

console.log(`
applied.
  saved foods updated : ${savedWritten}
  entries updated     : ${entriesTouched}  (${itemsTouched} items filled)

Run this again with --apply: it should report 0 entries updated. If it does
not, something is filling macros back in and is worth looking at.
`);
