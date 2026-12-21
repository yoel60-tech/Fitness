// The MCP tools. Each one is a thin shell over nutritionData.ts / planMeal.ts;
// all data access goes through the user-authenticated Firestore client in the
// context, so security rules apply to every call.

import { randomUUID } from "node:crypto";
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { z } from "zod/v4";
import { ParseMealError } from "./firebaseClients";
import { FirestoreError, type FirestoreRest } from "./firestoreRest";
import { round1 } from "./hebrew";
import * as data from "./nutritionData";
import { planMeal, totalsOf, type AiParse } from "./planMeal";
import { addDays, dayBounds, fridayOnOrBefore, isIsoDate, localDate, localTime, zonedToInstant } from "./time";
import type { MealItem } from "./types";

export interface ToolContext {
  uid: string;
  fs: FirestoreRest;
  tz: string;
  now: () => number;
  /** Calls the deployed parseMeal Cloud Function with the user's own ID token. */
  parseMeal: (text: string) => Promise<AiParse>;
}

type Result = { content: Array<{ type: "text"; text: string }>; isError?: boolean };

const json = (value: unknown, isError = false): Result => ({
  content: [{ type: "text", text: JSON.stringify(value, null, 2) }],
  ...(isError ? { isError: true } : {}),
});

class ToolInputError extends Error {}

/** Turns anything thrown inside a tool into a result the model can act on. */
async function guarded(run: () => Promise<Result>): Promise<Result> {
  try {
    return await run();
  } catch (e) {
    if (e instanceof ToolInputError) return json({ status: "error", error: e.message }, true);
    if (e instanceof ParseMealError) return json({ status: "error", saved: false, error: e.message }, true);
    if (e instanceof FirestoreError) {
      if (e.permissionDenied) {
        return json({
          status: "error",
          error: "הגישה נדחתה על ידי כללי האבטחה של Firestore עבור המשתמש המחובר. אין לעקוף זאת.",
          detail: e.message,
        }, true);
      }
      if (e.notFound) return json({ status: "error", error: "המסמך המבוקש לא נמצא." }, true);
      console.error("firestore error", e.status, e.code, e.message);
      return json({ status: "error", error: `שגיאת Firestore (${e.code}).` }, true);
    }
    console.error("tool failed", e);
    return json({ status: "error", error: "שגיאה בלתי צפויה בשרת. נסה שוב." }, true);
  }
}

const DATE_HELP = 'Calendar date as YYYY-MM-DD, or "today" / "yesterday" in the user\'s timezone.';
const dateParam = z.string().describe(DATE_HELP);

function resolveDate(input: string, ctx: ToolContext): string {
  const today = localDate(ctx.now(), ctx.tz);
  if (input === "today") return today;
  if (input === "yesterday") return addDays(today, -1);
  if (!isIsoDate(input)) throw new ToolInputError(`תאריך לא תקין: "${input}". יש להשתמש ב-YYYY-MM-DD.`);
  return input;
}

function parseTime(input: string): [number, number] {
  const m = /^([01]?\d|2[0-3]):([0-5]\d)$/.exec(input);
  if (!m) throw new ToolInputError(`שעה לא תקינה: "${input}". יש להשתמש ב-HH:mm.`);
  return [Number(m[1]), Number(m[2])];
}

/** When a meal was eaten: now by default; a date alone means midday, as late entry in the app. */
function resolveEatenAt(ctx: ToolContext, date?: string, time?: string): number {
  const now = ctx.now();
  const today = localDate(now, ctx.tz);
  const day = date ? resolveDate(date, ctx) : today;
  let at: number;
  if (time) {
    const [h, m] = parseTime(time);
    at = zonedToInstant(day, h, m, ctx.tz);
  } else if (day === today) {
    at = now;
  } else {
    at = zonedToInstant(day, 12, 0, ctx.tz);
  }
  if (at > now + 5 * 60_000) throw new ToolInputError("לא ניתן לרשום ארוחה בעתיד.");
  return at;
}

const itemOut = (i: MealItem) => ({
  name: i.name,
  quantity: i.quantity,
  unit: i.unit,
  calories: i.calories,
  protein_g: i.proteinG,
  carbs_g: i.carbsG,
  fat_g: i.fatG,
  fiber_g: i.fiberG,
});

const entryOut = (e: data.Entry, ctx: ToolContext) => ({
  entry_id: e.id,
  date: localDate(e.eatenAtMs, ctx.tz),
  time: localTime(e.eatenAtMs, ctx.tz),
  text: e.rawText,
  source: e.source,
  calories: e.totalCalories,
  protein_g: e.totalProteinG,
  carbs_g: e.totalCarbsG,
  fat_g: e.totalFatG,
  fiber_g: e.totalFiberG,
  items: e.items.map(itemOut),
});

// ---- daily summary (shared by log_meal and daily_summary) ----

async function summarize(ctx: ToolContext, date: string) {
  const [from, to] = dayBounds(date, ctx.tz);
  const [entries, profile, history] = await Promise.all([
    data.entriesBetween(ctx.fs, ctx.uid, from, to),
    data.getProfile(ctx.fs, ctx.uid),
    data.getGoalHistory(ctx.fs, ctx.uid),
  ]);
  const goals = data.goalsOn(date, history, profile);
  const calories = entries.reduce((s, e) => s + e.totalCalories, 0);
  const protein = round1(entries.reduce((s, e) => s + e.totalProteinG, 0));
  const items = entries.flatMap((e) => e.items);

  const against = (consumed: number, goal: number | null) => ({
    consumed,
    goal,
    remaining: goal === null ? null : round1(goal - consumed),
    over_goal_by: goal !== null && consumed > goal ? round1(consumed - goal) : 0,
    percent_of_goal: goal ? Math.round((consumed / goal) * 100) : null,
  });

  // Carbs/fat/fibre may be unmeasured on some rows; say how much of the day the
  // figure actually covers instead of letting a partial sum read as the total.
  const macro = (pick: (i: MealItem) => number | null, goal: number | null) => {
    let grams = 0, covered = 0, total = 0;
    for (const i of items) {
      total += i.calories;
      const v = pick(i);
      if (v === null) continue;
      grams += v;
      covered += i.calories;
    }
    return {
      grams: round1(grams),
      goal,
      calorie_coverage_percent: total === 0 ? null : Math.round((covered / total) * 100),
    };
  };

  return {
    date,
    entries: entries.length,
    calories: against(calories, goals.calories),
    protein_g: against(protein, goals.protein),
    carbs: macro((i) => i.carbsG, goals.carbs),
    fat: macro((i) => i.fatG, goals.fat),
    fiber: macro((i) => i.fiberG, null),
    goals_note: goals.calories === null && goals.protein === null
      ? "לא הוגדר יעד יומי. אפשר להגדיר באפליקציה."
      : undefined,
  };
}

// ---- registration ----

const itemSchema = z.object({
  name: z.string().min(1).max(200),
  quantity: z.number().min(0).max(100000),
  unit: z.string().max(40),
  calories: z.number().min(0).max(100000),
  protein_g: z.number().min(0).max(10000),
  carbs_g: z.number().min(0).max(10000).optional(),
  fat_g: z.number().min(0).max(10000).optional(),
  fiber_g: z.number().min(0).max(10000).optional(),
});

export function registerTools(server: McpServer, ctx: ToolContext): void {
  server.registerTool(
    "log_meal",
    {
      title: "Log a meal",
      description:
        "Log what the user ate from free text (Hebrew, e.g. \"אכלתי 2 ביצים וחצי אבוקדו\"). " +
        "First looks every food up in the household's saved meals and saved items and uses the saved, measured values; " +
        "only what is not saved is sent to the AI parser. " +
        "If a match is uncertain (two saved foods with the same name, a typed name that is only part of a saved name, " +
        "an amount in a unit the saved food is not measured in, or the AI needs a detail) NOTHING is saved and the result " +
        "has status \"needs_clarification\" with a question: ask the user that question, then call log_meal again with the " +
        "full text amended by their answer (use the exact saved name). Pass estimate_unmatched=true only if the user says " +
        "to just estimate instead of using a saved food. The meal is logged for now unless date/time are given.",
      inputSchema: {
        text: z.string().min(1).max(2000).describe("What was eaten, in the user's own words."),
        date: dateParam.optional().describe(`${DATE_HELP} Omit for today (late entry for another day).`),
        time: z.string().optional().describe("Local time HH:mm. Omit for now (or midday if a past date is given)."),
        estimate_unmatched: z.boolean().optional()
          .describe("true = do not stop for uncertain saved-food matches; estimate those parts with AI instead."),
      },
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const text = args.text.trim();
      if (!text) throw new ToolInputError("חסר טקסט.");
      const eatenAt = resolveEatenAt(ctx, args.date, args.time);

      const profile = await data.getProfile(ctx.fs, ctx.uid);
      if (!profile) {
        throw new ToolInputError("לא נמצא פרופיל באפליקציה לחשבון הזה. יש להתחבר פעם אחת באפליקציה עם אותו חשבון Google.");
      }
      const saved = await data.getSavedFoods(ctx.fs, profile.familyId);

      const plan = await planMeal(
        { text, meals: saved.meals, items: saved.items, estimateUnmatched: args.estimate_unmatched === true },
        ctx.parseMeal,
      );

      if (plan.status === "question") {
        return json({
          status: "needs_clarification",
          saved: false,
          question: plan.question,
          reason: plan.reason,
          candidates: plan.candidates,
          instructions:
            "Nothing was saved. Ask the user this question (in Hebrew). Then call log_meal again with the complete " +
            "text, adjusted by their answer — for a saved food use its exact name. If they want a plain estimate " +
            "instead of the saved food, pass estimate_unmatched=true.",
        });
      }

      const id = randomUUID();
      await data.createEntry(ctx.fs, ctx.uid, { id, eatenAtMs: eatenAt, rawText: text, source: plan.source, items: plan.items });

      // A use count is a nicety: never fail a logged meal over it.
      await data.recordSavedUses(ctx.fs, profile.familyId, plan.uses).catch((e) => console.warn("recordSavedUses", e));

      const totals = totalsOf(plan.items);
      const date = localDate(eatenAt, ctx.tz);
      const day = await summarize(ctx, date).catch(() => null);
      return json({
        status: "logged",
        entry_id: id,
        date,
        time: localTime(eatenAt, ctx.tz),
        items: plan.items.map(itemOut),
        totals: { calories: totals.calories, protein_g: totals.proteinG, carbs_g: totals.carbsG, fat_g: totals.fatG, fiber_g: totals.fiberG },
        used_saved_values_for: plan.fromSaved,
        estimated_by_ai: plan.estimated,
        low_confidence: plan.lowConfidence,
        notes: plan.notes || undefined,
        day_so_far: day ? { calories: day.calories, protein_g: day.protein_g } : undefined,
      });
    }),
  );

  server.registerTool(
    "list_entries",
    {
      title: "List logged meals",
      description: "List the meals logged on a date (or on a range of dates, up to 31 days), oldest first, with entry ids for update_entry / delete_entry.",
      inputSchema: {
        date: dateParam,
        end_date: dateParam.optional().describe("Last day of a range (inclusive). Omit for a single day."),
      },
      annotations: { readOnlyHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const from = resolveDate(args.date, ctx);
      const to = args.end_date ? resolveDate(args.end_date, ctx) : from;
      if (to < from) throw new ToolInputError("end_date לפני date.");
      if (new Date(to).getTime() - new Date(from).getTime() > 30 * 86_400_000) throw new ToolInputError("טווח מקסימלי: 31 ימים.");
      const [start] = dayBounds(from, ctx.tz);
      const [, end] = dayBounds(to, ctx.tz);
      const entries = await data.entriesBetween(ctx.fs, ctx.uid, start, end);
      return json({
        from, to,
        count: entries.length,
        total_calories: entries.reduce((s, e) => s + e.totalCalories, 0),
        total_protein_g: round1(entries.reduce((s, e) => s + e.totalProteinG, 0)),
        entries: entries.map((e) => entryOut(e, ctx)),
      });
    }),
  );

  server.registerTool(
    "update_entry",
    {
      title: "Update a logged meal",
      description:
        "Change an existing entry (id from list_entries or log_meal). Give only what changes. " +
        "`items`, when given, REPLACES the whole item list (send every row you want to keep, edited); totals are recomputed from the rows. " +
        "`date`/`time` move the meal to another moment.",
      inputSchema: {
        entry_id: z.string().min(1).max(200),
        items: z.array(itemSchema).min(1).max(50).optional()
          .describe("Full replacement list of rows. Use delete_entry to remove a meal entirely."),
        text: z.string().max(2000).optional().describe("Replace the stored description of the meal."),
        date: dateParam.optional(),
        time: z.string().optional().describe("Local time HH:mm."),
      },
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const entryId = validId(args.entry_id);
      const current = await data.getEntry(ctx.fs, ctx.uid, entryId);
      if (!current) throw new ToolInputError("לא נמצאה ארוחה עם המזהה הזה.");
      if (!args.items && args.text === undefined && !args.date && !args.time) {
        throw new ToolInputError("לא צוין מה לשנות.");
      }

      let eatenAt = current.eatenAtMs;
      if (args.date || args.time) {
        const day = args.date ? resolveDate(args.date, ctx) : localDate(current.eatenAtMs, ctx.tz);
        const [h, m] = args.time
          ? parseTime(args.time)
          : (localTime(current.eatenAtMs, ctx.tz).split(":").map(Number) as [number, number]);
        eatenAt = zonedToInstant(day, h, m, ctx.tz);
        if (eatenAt > ctx.now() + 5 * 60_000) throw new ToolInputError("לא ניתן להזיז ארוחה לעתיד.");
      }

      const items: MealItem[] = args.items
        ? args.items.map((i) => ({
            name: i.name.trim(),
            quantity: i.quantity,
            unit: i.unit.trim(),
            calories: Math.round(i.calories),
            proteinG: round1(i.protein_g),
            carbsG: i.carbs_g ?? null,
            fatG: i.fat_g ?? null,
            fiberG: i.fiber_g ?? null,
            confidence: 1,
          }))
        : current.items;
      const source = args.items && current.source === "needs_input" ? "text" : current.source;

      await data.replaceEntry(ctx.fs, ctx.uid, {
        id: entryId, eatenAtMs: eatenAt, rawText: args.text ?? current.rawText, source, items,
      });
      const updated = await data.getEntry(ctx.fs, ctx.uid, entryId);
      return json({ status: "updated", entry: updated ? entryOut(updated, ctx) : undefined });
    }),
  );

  server.registerTool(
    "delete_entry",
    {
      title: "Delete a logged meal",
      description:
        "Permanently delete one logged meal. Requires confirm=true, which you may only set after the user has explicitly " +
        "approved deleting THIS entry. Without confirm=true nothing is deleted and the entry is shown back for confirmation.",
      inputSchema: {
        entry_id: z.string().min(1).max(200),
        confirm: z.boolean().default(false).describe("Must be true, after explicit user approval."),
      },
      annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const entryId = validId(args.entry_id);
      const entry = await data.getEntry(ctx.fs, ctx.uid, entryId);
      if (!entry) throw new ToolInputError("לא נמצאה ארוחה עם המזהה הזה.");
      if (args.confirm !== true) {
        return json({
          status: "confirmation_required",
          deleted: false,
          entry: entryOut(entry, ctx),
          instructions: "Show this entry to the user and ask whether to delete it. Call again with confirm=true only if they say yes.",
        });
      }
      await data.deleteEntry(ctx.fs, ctx.uid, entryId);
      return json({ status: "deleted", deleted: true, entry_id: entryId, was: entryOut(entry, ctx) });
    }),
  );

  const cm = (what: string) => z.number().min(10).max(300).optional().describe(`${what}, in cm.`);
  server.registerTool(
    "add_measurement",
    {
      title: "Add a body measurement",
      description:
        "Record weekly body measurements. The app files one record per week under that week's Friday, so the date is " +
        "moved back to the Friday on or before it (default: this week's). Fields not given are left as they were, " +
        "so re-measuring the same week corrects it. At least one value is required.",
      inputSchema: {
        date: dateParam.optional().describe(`${DATE_HELP} Default: today.`),
        weight_kg: z.number().min(20).max(400).optional().describe("Body weight in kg."),
        waist_cm: cm("Waist"),
        belly_cm: cm("Belly"),
        chest_cm: cm("Chest"),
        thigh_cm: cm("Thigh"),
        arm_cm: cm("Arm"),
      },
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const values: Partial<Record<data.MeasurementField, number>> = {};
      if (args.weight_kg !== undefined) values.weightKg = args.weight_kg;
      if (args.waist_cm !== undefined) values.waistCm = args.waist_cm;
      if (args.belly_cm !== undefined) values.bellyCm = args.belly_cm;
      if (args.chest_cm !== undefined) values.chestCm = args.chest_cm;
      if (args.thigh_cm !== undefined) values.thighCm = args.thigh_cm;
      if (args.arm_cm !== undefined) values.armCm = args.arm_cm;
      if (Object.keys(values).length === 0) throw new ToolInputError("יש לציין לפחות מדידה אחת.");

      const requested = args.date ? resolveDate(args.date, ctx) : localDate(ctx.now(), ctx.tz);
      const friday = fridayOnOrBefore(requested);
      if (friday > localDate(ctx.now(), ctx.tz)) throw new ToolInputError("לא ניתן לרשום מדידה לעתיד.");
      const { mirroredWeight } = await data.saveMeasurement(ctx.fs, ctx.uid, friday, values);
      const [saved] = await data.listMeasurements(ctx.fs, ctx.uid, { from: friday, to: friday, limit: 1 });
      return json({
        status: "saved",
        week_of_friday: friday,
        requested_date: requested,
        note: friday !== requested ? `המדידה נשמרה תחת יום שישי ${friday}, כמו באפליקציה.` : undefined,
        profile_weight_updated: mirroredWeight,
        measurement: saved,
      });
    }),
  );

  server.registerTool(
    "list_measurements",
    {
      title: "List body measurements",
      description: "List the user's weekly body measurements, newest first.",
      inputSchema: {
        limit: z.number().int().min(1).max(104).default(12).describe("How many weeks (default 12)."),
        from: dateParam.optional().describe("Earliest date to include."),
        to: dateParam.optional().describe("Latest date to include."),
      },
      annotations: { readOnlyHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => {
      const rows = await data.listMeasurements(ctx.fs, ctx.uid, {
        limit: args.limit ?? 12,
        from: args.from ? resolveDate(args.from, ctx) : undefined,
        to: args.to ? resolveDate(args.to, ctx) : undefined,
      });
      return json({ count: rows.length, measurements: rows });
    }),
  );

  server.registerTool(
    "daily_summary",
    {
      title: "Daily summary against the goal",
      description:
        "Calories and protein eaten on a date against that day's goal (the goal in force on that date, not today's), " +
        "with what is left or by how much the day went over. Also carbs, fat and fibre where they were measured.",
      inputSchema: { date: dateParam },
      annotations: { readOnlyHint: true, openWorldHint: false },
    },
    (args) => guarded(async () => json(await summarize(ctx, resolveDate(args.date, ctx)))),
  );
}

/** Document ids go into a URL path: refuse anything that is not a plain id. */
function validId(id: string): string {
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(id)) throw new ToolInputError("מזהה ארוחה לא תקין.");
  return id;
}
