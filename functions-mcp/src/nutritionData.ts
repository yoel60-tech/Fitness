// Reads and writes of the nutrition data model, in exactly the shape the
// Android app uses (FirestoreDataSource.kt), over a user-authenticated client.
//
//   users/{uid}                          profile + current goals (familyId)
//   users/{uid}/entries/{id}             a logged meal
//   users/{uid}/measurements/{Friday}    weekly body measurements
//   users/{uid}/goalHistory/{from}       what the goal was, from a date forward
//   families/{fid}/savedMeals|savedItems the household's measured foods

import { Dbl, Ts, type Decoded, type FirestoreRest } from "./firestoreRest";
import { round1 } from "./hebrew";
import { totalsOf, type SavedUse } from "./planMeal";
import type { MealItem, SavedFood } from "./types";

const num = (v: unknown): number | null => (typeof v === "number" && Number.isFinite(v) ? v : null);
const str = (v: unknown): string => (typeof v === "string" ? v : "");

// ---- profile & goals ----

export interface Profile {
  familyId: string | null;
  displayName: string | null;
  dailyCalorieGoal: number | null;
  dailyProteinGoal: number | null;
  dailyCarbGoal: number | null;
  dailyFatGoal: number | null;
}

export async function getProfile(fs: FirestoreRest, uid: string): Promise<Profile | null> {
  const doc = await fs.get(`users/${uid}`);
  if (!doc) return null;
  const d = doc.data;
  return {
    familyId: typeof d.familyId === "string" && d.familyId ? d.familyId : null,
    displayName: typeof d.displayName === "string" ? d.displayName : null,
    dailyCalorieGoal: num(d.dailyCalorieGoal),
    dailyProteinGoal: num(d.dailyProteinGoal),
    dailyCarbGoal: num(d.dailyCarbGoal),
    dailyFatGoal: num(d.dailyFatGoal),
  };
}

export interface GoalRecord {
  effectiveFrom: string;
  calorieGoal: number | null;
  proteinGoal: number | null;
  carbGoal: number | null;
  fatGoal: number | null;
}

export async function getGoalHistory(fs: FirestoreRest, uid: string): Promise<GoalRecord[]> {
  const docs = await fs.list(`users/${uid}/goalHistory`, 500);
  return docs.map((d) => ({
    effectiveFrom: str(d.data.effectiveFrom) || d.id,
    calorieGoal: num(d.data.calorieGoal),
    proteinGoal: num(d.data.proteinGoal),
    carbGoal: num(d.data.carbGoal),
    fatGoal: num(d.data.fatGoal),
  }));
}

/**
 * The goals in force on [date] (GoalTimeline.kt): a record applies from its own
 * date forward, never backward; before the first record, today's profile goals.
 */
export function goalsOn(
  date: string, history: GoalRecord[], profile: Profile | null,
): { calories: number | null; protein: number | null; carbs: number | null; fat: number | null } {
  const record = history
    .filter((r) => r.effectiveFrom && r.effectiveFrom <= date)
    .sort((a, b) => (a.effectiveFrom < b.effectiveFrom ? 1 : -1))[0];
  if (!record) {
    return {
      calories: profile?.dailyCalorieGoal ?? null, protein: profile?.dailyProteinGoal ?? null,
      carbs: null, fat: null,
    };
  }
  return { calories: record.calorieGoal, protein: record.proteinGoal, carbs: record.carbGoal, fat: record.fatGoal };
}

// ---- saved foods ----

function toSaved(d: Decoded, kind: "meal" | "item"): SavedFood {
  return {
    id: d.id,
    kind,
    name: str(d.data.name),
    calories: Math.round(num(d.data.calories) ?? 0),
    proteinG: num(d.data.proteinG) ?? 0,
    carbsG: num(d.data.carbsG),
    fatG: num(d.data.fatG),
    fiberG: num(d.data.fiberG),
    defaultQuantity: num(d.data.defaultQuantity),
    defaultUnit: str(d.data.defaultUnit) || null,
    useCount: num(d.data.useCount) ?? 0,
  };
}

export async function getSavedFoods(
  fs: FirestoreRest, familyId: string | null,
): Promise<{ meals: SavedFood[]; items: SavedFood[] }> {
  if (!familyId) return { meals: [], items: [] };
  const [meals, items] = await Promise.all([
    fs.list(`families/${familyId}/savedMeals`),
    fs.list(`families/${familyId}/savedItems`),
  ]);
  return {
    meals: meals.map((d) => toSaved(d, "meal")).filter((f) => f.name),
    items: items.map((d) => toSaved(d, "item")).filter((f) => f.name),
  };
}

/** Counts a use of each saved food that made it into the meal (SavedUsageRepository). */
export async function recordSavedUses(fs: FirestoreRest, familyId: string | null, uses: SavedUse[]): Promise<void> {
  if (!familyId || uses.length === 0) return;
  await fs.commit(
    uses.map((u) => ({
      kind: "increment" as const,
      path: `families/${familyId}/${u.isMeal ? "savedMeals" : "savedItems"}/${u.id}`,
      fieldIncrements: { useCount: 1 },
      serverTimes: ["lastUsedAt"],
      // Never resurrect a food somebody deleted a moment ago.
      mustExist: true,
    })),
  );
}

// ---- entries ----

export interface Entry {
  id: string;
  eatenAtMs: number;
  rawText: string;
  source: string;
  totalCalories: number;
  totalProteinG: number;
  totalCarbsG: number | null;
  totalFatG: number | null;
  totalFiberG: number | null;
  items: MealItem[];
}

function toEntry(d: Decoded): Entry {
  const items = (Array.isArray(d.data.items) ? d.data.items : []).flatMap((raw): MealItem[] => {
    const r = raw as Record<string, unknown>;
    if (typeof r?.name !== "string") return [];
    return [{
      name: r.name,
      quantity: num(r.quantity) ?? 1,
      unit: str(r.unit),
      calories: Math.round(num(r.calories) ?? 0),
      proteinG: num(r.proteinG) ?? 0,
      carbsG: num(r.carbsG),
      fatG: num(r.fatG),
      fiberG: num(r.fiberG),
      confidence: num(r.confidence) ?? 1,
    }];
  });
  const ts = typeof d.data.eatenAt === "string" ? Date.parse(d.data.eatenAt) : 0;
  return {
    id: d.id,
    eatenAtMs: Number.isFinite(ts) ? ts : 0,
    rawText: str(d.data.rawText),
    source: str(d.data.source) || "text",
    totalCalories: Math.round(num(d.data.totalCalories) ?? 0),
    totalProteinG: num(d.data.totalProteinG) ?? 0,
    totalCarbsG: num(d.data.totalCarbsG),
    totalFatG: num(d.data.totalFatG),
    totalFiberG: num(d.data.totalFiberG),
    items,
  };
}

export async function getEntry(fs: FirestoreRest, uid: string, id: string): Promise<Entry | null> {
  const d = await fs.get(`users/${uid}/entries/${id}`);
  return d ? toEntry(d) : null;
}

/** Entries eaten in [fromMs, toMs), oldest first. */
export async function entriesBetween(fs: FirestoreRest, uid: string, fromMs: number, toMs: number): Promise<Entry[]> {
  const docs = await fs.query(`users/${uid}`, {
    from: [{ collectionId: "entries" }],
    where: {
      compositeFilter: {
        op: "AND",
        filters: [
          { fieldFilter: { field: { fieldPath: "eatenAt" }, op: "GREATER_THAN_OR_EQUAL", value: { timestampValue: new Date(fromMs).toISOString() } } },
          { fieldFilter: { field: { fieldPath: "eatenAt" }, op: "LESS_THAN", value: { timestampValue: new Date(toMs).toISOString() } } },
        ],
      },
    },
    orderBy: [{ field: { fieldPath: "eatenAt" }, direction: "ASCENDING" }],
    limit: 500,
  });
  return docs.map(toEntry);
}

function itemToFields(i: MealItem): Record<string, unknown> {
  // Optional macros are omitted rather than written as null, so "unknown"
  // survives a round trip instead of coming back as a measured zero.
  return {
    name: i.name,
    quantity: new Dbl(i.quantity),
    unit: i.unit,
    calories: i.calories,
    proteinG: new Dbl(i.proteinG),
    ...(i.carbsG !== null ? { carbsG: new Dbl(i.carbsG) } : {}),
    ...(i.fatG !== null ? { fatG: new Dbl(i.fatG) } : {}),
    ...(i.fiberG !== null ? { fiberG: new Dbl(i.fiberG) } : {}),
    confidence: new Dbl(i.confidence),
  };
}

function entryFields(e: { eatenAtMs: number; rawText: string; source: string; items: MealItem[] }): Record<string, unknown> {
  const t = totalsOf(e.items);
  return {
    eatenAt: new Ts(e.eatenAtMs),
    rawText: e.rawText,
    totalCalories: t.calories,
    totalProteinG: new Dbl(t.proteinG),
    ...(t.carbsG !== null ? { totalCarbsG: new Dbl(t.carbsG) } : {}),
    ...(t.fatG !== null ? { totalFatG: new Dbl(t.fatG) } : {}),
    ...(t.fiberG !== null ? { totalFiberG: new Dbl(t.fiberG) } : {}),
    source: e.source,
    items: e.items.map(itemToFields),
  };
}

export async function createEntry(
  fs: FirestoreRest, uid: string,
  e: { id: string; eatenAtMs: number; rawText: string; source: string; items: MealItem[] },
): Promise<void> {
  await fs.commit([{ kind: "set", path: `users/${uid}/entries/${e.id}`, fields: entryFields(e), mustNotExist: true }]);
}

/** Rewrites an existing entry (the app overwrites on edit, too). */
export async function replaceEntry(
  fs: FirestoreRest, uid: string,
  e: { id: string; eatenAtMs: number; rawText: string; source: string; items: MealItem[] },
): Promise<void> {
  const fields = entryFields(e);
  // Masked to the fields this server owns, so anything else on the document is
  // left alone — and a macro that is now unknown is deleted, not kept stale.
  await fs.commit([{
    kind: "set", path: `users/${uid}/entries/${e.id}`, fields, mustExist: true,
    mask: [
      "eatenAt", "rawText", "totalCalories", "totalProteinG", "totalCarbsG", "totalFatG",
      "totalFiberG", "source", "items",
    ],
  }]);
}

export async function deleteEntry(fs: FirestoreRest, uid: string, id: string): Promise<void> {
  await fs.commit([{ kind: "delete", path: `users/${uid}/entries/${id}` }]);
}

// ---- measurements ----

export const MEASUREMENT_FIELDS = ["weightKg", "waistCm", "bellyCm", "chestCm", "thighCm", "armCm"] as const;
export type MeasurementField = (typeof MEASUREMENT_FIELDS)[number];

export interface Measurement {
  date: string;
  weightKg: number | null;
  waistCm: number | null;
  bellyCm: number | null;
  chestCm: number | null;
  thighCm: number | null;
  armCm: number | null;
  recordedAt: string | null;
}

function toMeasurement(d: Decoded): Measurement {
  return {
    date: str(d.data.date) || d.id,
    weightKg: num(d.data.weightKg),
    waistCm: num(d.data.waistCm),
    bellyCm: num(d.data.bellyCm),
    chestCm: num(d.data.chestCm),
    thighCm: num(d.data.thighCm),
    armCm: num(d.data.armCm),
    recordedAt: typeof d.data.recordedAt === "string" ? d.data.recordedAt : null,
  };
}

export async function listMeasurements(
  fs: FirestoreRest, uid: string, opts: { from?: string; to?: string; limit: number },
): Promise<Measurement[]> {
  const filters: unknown[] = [];
  if (opts.from) filters.push({ fieldFilter: { field: { fieldPath: "date" }, op: "GREATER_THAN_OR_EQUAL", value: { stringValue: opts.from } } });
  if (opts.to) filters.push({ fieldFilter: { field: { fieldPath: "date" }, op: "LESS_THAN_OR_EQUAL", value: { stringValue: opts.to } } });
  const docs = await fs.query(`users/${uid}`, {
    from: [{ collectionId: "measurements" }],
    ...(filters.length ? { where: { compositeFilter: { op: "AND", filters } } } : {}),
    orderBy: [{ field: { fieldPath: "date" }, direction: "DESCENDING" }],
    limit: opts.limit,
  });
  return docs.map(toMeasurement);
}

/**
 * Saves one Friday, merging into whatever is already there (re-measuring the
 * same week corrects it rather than adding a second record), and mirrors the
 * weight onto the profile when this is the newest week — MeasurementRepository
 * does the same, so the BMR estimate in the app stays current.
 */
export async function saveMeasurement(
  fs: FirestoreRest, uid: string, date: string, values: Partial<Record<MeasurementField, number>>,
): Promise<{ mirroredWeight: boolean }> {
  const fields: Record<string, unknown> = { date };
  for (const [k, v] of Object.entries(values)) if (v !== undefined) fields[k] = new Dbl(v);
  await fs.commit([{
    kind: "set",
    path: `users/${uid}/measurements/${date}`,
    fields,
    mask: Object.keys(fields),
    serverTimes: ["recordedAt"],
  }]);

  let mirrored = false;
  if (values.weightKg !== undefined) {
    const newest = await listMeasurements(fs, uid, { limit: 1 });
    if (newest.length === 0 || newest[0].date <= date) {
      await fs.commit([{
        kind: "set", path: `users/${uid}`, fields: { weightKg: new Dbl(values.weightKg) }, mask: ["weightKg"],
      }]);
      mirrored = true;
    }
  }
  return { mirroredWeight: mirrored };
}

export { round1 };
