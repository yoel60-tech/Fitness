// export-xlsx — builds an .xlsx of the caller's meals for a date range.
//
// Queries run with the caller's own JWT, so RLS decides what they may export.

import { createClient } from "npm:@supabase/supabase-js@2";
import * as XLSX from "npm:xlsx";
import { corsHeaders, errorResponse } from "../_shared/cors.ts";

interface EntryRow {
  eaten_at: string;
  raw_text: string | null;
  total_calories: number;
  total_protein_g: number;
  source: string;
}

/** Local calendar day for an ISO timestamp, in the user's timezone. */
function dayKey(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date(iso));
}

function timeLabel(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat("he-IL", {
    timeZone,
    hour: "2-digit",
    minute: "2-digit",
  }).format(new Date(iso));
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return errorResponse("Method not allowed", 405);
  }

  const authHeader = req.headers.get("Authorization");
  if (!authHeader) {
    return errorResponse("Missing Authorization header", 401);
  }

  let from: string, to: string, timeZone: string;
  try {
    const body = await req.json();
    from = String(body.from ?? "");
    to = String(body.to ?? "");
    timeZone = String(body.time_zone ?? "Asia/Jerusalem");
  } catch {
    return errorResponse("Invalid JSON body");
  }
  if (!from || !to) {
    return errorResponse("Missing 'from' or 'to' (ISO timestamps)");
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: authHeader } } },
  );

  const { data: userData, error: userError } = await supabase.auth.getUser();
  if (userError || !userData.user) {
    return errorResponse("Not authenticated", 401);
  }

  const { data: profile } = await supabase
    .from("profiles")
    .select("daily_calorie_goal, daily_protein_goal")
    .eq("id", userData.user.id)
    .maybeSingle();

  const { data: entries, error } = await supabase
    .from("meal_entries")
    .select("eaten_at, raw_text, total_calories, total_protein_g, source")
    .eq("user_id", userData.user.id)
    .gte("eaten_at", from)
    .lte("eaten_at", to)
    .order("eaten_at", { ascending: true })
    .returns<EntryRow[]>();

  if (error) {
    console.error("export-xlsx query failed", error);
    return errorResponse("Failed to load meals", 500);
  }

  const rows = entries ?? [];

  // Sheet 1 — one row per meal.
  const mealSheet = XLSX.utils.json_to_sheet(
    rows.map((row) => ({
      "תאריך": dayKey(row.eaten_at, timeZone),
      "שעה": timeLabel(row.eaten_at, timeZone),
      "מה נאכל": row.raw_text ?? "",
      "קלוריות": row.total_calories,
      "חלבון (ג')": row.total_protein_g,
      "מקור": row.source,
    })),
  );

  // Sheet 2 — daily totals against the goal.
  const byDay = new Map<string, { calories: number; protein: number }>();
  for (const row of rows) {
    const key = dayKey(row.eaten_at, timeZone);
    const acc = byDay.get(key) ?? { calories: 0, protein: 0 };
    acc.calories += row.total_calories;
    acc.protein += row.total_protein_g;
    byDay.set(key, acc);
  }

  const calorieGoal = profile?.daily_calorie_goal ?? null;
  const proteinGoal = profile?.daily_protein_goal ?? null;

  const summarySheet = XLSX.utils.json_to_sheet(
    [...byDay.entries()].map(([day, totals]) => ({
      "תאריך": day,
      "קלוריות": totals.calories,
      "יעד קלוריות": calorieGoal ?? "",
      "נותרו קלוריות": calorieGoal === null ? "" : calorieGoal - totals.calories,
      "חלבון (ג')": Math.round(totals.protein * 10) / 10,
      "יעד חלבון": proteinGoal ?? "",
      "נותר חלבון": proteinGoal === null
        ? ""
        : Math.round((proteinGoal - totals.protein) * 10) / 10,
    })),
  );

  const book = XLSX.utils.book_new();
  XLSX.utils.book_append_sheet(book, summarySheet, "סיכום יומי");
  XLSX.utils.book_append_sheet(book, mealSheet, "ארוחות");

  const buffer = XLSX.write(book, { type: "array", bookType: "xlsx" });

  return new Response(buffer, {
    headers: {
      ...corsHeaders,
      "Content-Type":
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      "Content-Disposition": `attachment; filename="fitness-${from.slice(0, 10)}-${to.slice(0, 10)}.xlsx"`,
    },
  });
});
