import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import * as XLSX from "xlsx";
import { callableOptions } from "./usage";

/** Local calendar day for a timestamp, in the user's timezone. */
function dayKey(date: Date, timeZone: string): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(date);
}

function timeLabel(date: Date, timeZone: string): string {
  return new Intl.DateTimeFormat("he-IL", {
    timeZone,
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}

/**
 * Builds an .xlsx of the caller's own meals and returns it base64-encoded.
 * A month of entries is a few KB, comfortably inside the callable size limit.
 */
export const exportXlsx = onCall(callableOptions, async (request) => {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign in first");

  const fromMillis = Number(request.data?.fromMillis);
  const toMillis = Number(request.data?.toMillis);
  const timeZone = String(request.data?.timeZone ?? "Asia/Jerusalem");

  if (!Number.isFinite(fromMillis) || !Number.isFinite(toMillis)) {
    throw new HttpsError("invalid-argument", "Missing 'fromMillis' or 'toMillis'");
  }

  const db = getFirestore();

  const [profileSnap, entriesSnap] = await Promise.all([
    db.collection("users").doc(uid).get(),
    db
      .collection("users")
      .doc(uid)
      .collection("entries")
      .where("eatenAt", ">=", Timestamp.fromMillis(fromMillis))
      .where("eatenAt", "<=", Timestamp.fromMillis(toMillis))
      .orderBy("eatenAt", "asc")
      .get(),
  ]);

  const calorieGoal: number | null = profileSnap.data()?.dailyCalorieGoal ?? null;
  const proteinGoal: number | null = profileSnap.data()?.dailyProteinGoal ?? null;

  const rows = entriesSnap.docs.map((doc) => {
    const data = doc.data();
    const items = Array.isArray(data.items) ? (data.items as Record<string, unknown>[]) : [];

    // Coverage is derived from the items, never stored: it is the share of the
    // meal's calories that carried a macro figure at all. Without it a macro
    // column is unreadable while the library is only half filled in.
    const macro = (key: string) => {
      let grams = 0;
      let covered = 0;
      for (const item of items) {
        const value = item[key];
        if (typeof value !== "number" || !Number.isFinite(value)) continue;
        grams += value;
        covered += typeof item.calories === "number" ? item.calories : 0;
      }
      return { grams: Math.round(grams * 10) / 10, covered };
    };

    const carbs = macro("carbsG");
    const fat = macro("fatG");
    const fiber = macro("fiberG");

    return {
      eatenAt: (data.eatenAt as Timestamp).toDate(),
      rawText: (data.rawText as string) ?? "",
      totalCalories: (data.totalCalories as number) ?? 0,
      totalProteinG: (data.totalProteinG as number) ?? 0,
      carbs,
      fat,
      fiber,
      source: (data.source as string) ?? "text",
    };
  });

  // Sheet 1 — one row per meal.
  const mealSheet = XLSX.utils.json_to_sheet(
    rows.map((row) => ({
      "תאריך": dayKey(row.eatenAt, timeZone),
      "שעה": timeLabel(row.eatenAt, timeZone),
      "מה נאכל": row.rawText,
      "קלוריות": row.totalCalories,
      "חלבון (ג')": row.totalProteinG,
      // Blank, never 0: a zero in a spreadsheet cell is a claim that somebody
      // measured this and found none.
      "פחמימות (ג')": row.carbs.covered > 0 ? row.carbs.grams : "",
      "שומן (ג')": row.fat.covered > 0 ? row.fat.grams : "",
      "סיבים (ג')": row.fiber.covered > 0 ? row.fiber.grams : "",
      "מקור": row.source,
    })),
  );

  // Sheet 2 — daily totals against the goal.
  const byDay = new Map<
    string,
    { calories: number; protein: number; carbs: number; fat: number; fiber: number; covered: number }
  >();
  for (const row of rows) {
    const key = dayKey(row.eatenAt, timeZone);
    const acc = byDay.get(key) ??
      { calories: 0, protein: 0, carbs: 0, fat: 0, fiber: 0, covered: 0 };
    acc.calories += row.totalCalories;
    acc.protein += row.totalProteinG;
    acc.carbs += row.carbs.grams;
    acc.fat += row.fat.grams;
    acc.fiber += row.fiber.grams;
    // Carb coverage stands for the day: the three macros are filled in together,
    // so a separate figure for each would be three copies of one number.
    acc.covered += row.carbs.covered;
    byDay.set(key, acc);
  }

  const summarySheet = XLSX.utils.json_to_sheet(
    [...byDay.entries()].map(([day, totals]) => ({
      "תאריך": day,
      "קלוריות": totals.calories,
      "יעד קלוריות": calorieGoal ?? "",
      "נותרו קלוריות": calorieGoal === null ? "" : calorieGoal - totals.calories,
      "חלבון (ג')": Math.round(totals.protein * 10) / 10,
      "יעד חלבון": proteinGoal ?? "",
      "נותר חלבון":
        proteinGoal === null ? "" : Math.round((proteinGoal - totals.protein) * 10) / 10,
      "פחמימות (ג')": totals.covered > 0 ? Math.round(totals.carbs * 10) / 10 : "",
      "שומן (ג')": totals.covered > 0 ? Math.round(totals.fat * 10) / 10 : "",
      "סיבים (ג')": totals.covered > 0 ? Math.round(totals.fiber * 10) / 10 : "",
      "כיסוי מקרו":
        totals.calories > 0 ? `${Math.round((totals.covered / totals.calories) * 100)}%` : "",
    })),
  );

  const book = XLSX.utils.book_new();
  XLSX.utils.book_append_sheet(book, summarySheet, "סיכום יומי");
  XLSX.utils.book_append_sheet(book, mealSheet, "ארוחות");

  const base64 = XLSX.write(book, { type: "base64", bookType: "xlsx" });
  return { base64, entryCount: rows.length };
});
