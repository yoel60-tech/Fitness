import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { openFirestore, keyOf, norm, needsMacros } from "./firestore.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));

const args = process.argv.slice(2);
const flag = (name, fallback) => {
  const at = args.indexOf(`--${name}`);
  return at >= 0 && args[at + 1] ? args[at + 1] : fallback;
};

const CHUNK = Number(flag("chunk", 150));
const OUT = join(HERE, flag("out", "out"));

const pad = (n) => String(n).padStart(3, "0");

/**
 * Writes the rows in chunks Gemini can answer in one reply.
 *
 * 150 rows is roughly 18 KB in and 3k tokens back — comfortably inside one
 * response with no truncation risk, and small enough that a chunk that comes
 * back wrong costs one re-paste rather than the whole job.
 */
function writeChunks(kind, rows, basename) {
  const chunks = Math.max(1, Math.ceil(rows.length / CHUNK));
  for (let i = 0; i < chunks; i++) {
    const slice = rows.slice(i * CHUNK, (i + 1) * CHUNK);
    writeFileSync(
      join(OUT, `${basename}.${pad(i + 1)}.json`),
      JSON.stringify({ schema: "fitness-macros/1", kind, chunk: i + 1, chunks, rows: slice }, null, 2),
      "utf8",
    );
  }
  return chunks;
}

const db = openFirestore();
mkdirSync(OUT, { recursive: true });

// ---------------------------------------------------------------- saved foods
const savedRows = [];
const savedMap = {};
let savedSeq = 0;

for (const family of await db.collection("families").listDocuments()) {
  for (const collection of ["savedMeals", "savedItems"]) {
    const snap = await family.collection(collection).get();
    for (const doc of snap.docs) {
      const data = doc.data();
      if (!needsMacros(data)) continue;

      const id = `s${pad(++savedSeq)}`;
      savedRows.push({
        id,
        collection,
        name: data.name ?? "",
        calories: data.calories ?? 0,
        proteinG: data.proteinG ?? 0,
        defaultQuantity: data.defaultQuantity ?? null,
        defaultUnit: data.defaultUnit ?? null,
      });
      // The document id and family never reach Gemini: they add nothing to the
      // estimate and only invite the model to echo them back wrong.
      savedMap[id] = {
        familyId: family.id,
        collection,
        docId: doc.id,
        calories: data.calories ?? 0,
        proteinG: data.proteinG ?? 0,
      };
    }
  }
}

// ------------------------------------------------------------- logged history
const entryGroups = new Map();

for (const user of await db.collection("users").listDocuments()) {
  const snap = await user.collection("entries").get();
  for (const doc of snap.docs) {
    for (const item of doc.data().items ?? []) {
      if (!item?.name || !needsMacros(item)) continue;
      const key = keyOf(item);
      const group = entryGroups.get(key) ?? {
        key,
        name: item.name,
        unit: item.unit ?? "",
        calories: Math.round(Number(item.calories) || 0),
        proteinG: Number(item.proteinG) || 0,
        quantities: new Map(),
        occurrences: 0,
      };
      group.occurrences += 1;
      const q = Number(item.quantity) || 1;
      group.quantities.set(q, (group.quantities.get(q) ?? 0) + 1);
      entryGroups.set(key, group);
    }
  }
}

// Highest-impact foods first, so stopping halfway still covers most of the diary.
const grouped = [...entryGroups.values()].sort((a, b) => b.occurrences - a.occurrences);

const entryRows = [];
const entryKeys = {};
const entryCalories = {};
let entrySeq = 0;

for (const group of grouped) {
  const id = `e${pad(++entrySeq)}`;
  const modal = [...group.quantities.entries()].sort((a, b) => b[1] - a[1])[0];
  entryRows.push({
    id,
    name: group.name,
    unit: group.unit,
    // Informational only — it is NOT part of the key, and where a group holds
    // several quantities the model is told not to lean on it.
    quantity: modal[0],
    quantityVaries: group.quantities.size > 1,
    calories: group.calories,
    proteinG: group.proteinG,
    occurrences: group.occurrences,
  });
  entryKeys[id] = group.key;
  entryCalories[id] = group.calories;
}

const savedChunks = writeChunks("saved", savedRows, "saved-macros");
const entryChunks = writeChunks("entryItems", entryRows, "entry-items");

writeFileSync(
  join(OUT, "saved-macros.map.json"),
  JSON.stringify({ schema: "fitness-macros/1", kind: "savedMap", map: savedMap }, null, 2),
  "utf8",
);

// Never given to Gemini. Hebrew round-tripping through a chat window picks up
// RTL marks and gets NFC/NFD-shuffled, so the id is resolved back to its key
// here rather than from anything the model returns.
writeFileSync(
  join(OUT, "entry-items.map.json"),
  JSON.stringify(
    {
      schema: "fitness-macros/1",
      kind: "entryItemsMap",
      keys: entryKeys,
      calories: entryCalories,
      stats: { distinct: entryRows.length, occurrences: grouped.reduce((s, g) => s + g.occurrences, 0) },
    },
    null,
    2,
  ),
  "utf8",
);

console.log(`
saved foods needing macros : ${savedRows.length}  (${savedChunks} chunk(s))
distinct logged foods      : ${entryRows.length}  (${entryChunks} chunk(s))

Files are in ${OUT}
Give Gemini PROMPT.md, then one chunk file per turn. Save each reply into filled/
under the SAME filename. Do not send it the .map.json files.
`);
