// Turns free text into the rows of a meal, or into a question.
//
// Order is the app's own (QuickAddListenerService.logDictation):
//   1. whatever the family has already measured — saved meals and saved items —
//      is taken from the sentence, with the saved numbers, no AI;
//   2. only what is left goes to parseMeal;
//   3. the two halves are merged, the saved one winning any collision.
// And where the app would quietly guess (a tie, a half-matched name, an amount
// in the wrong unit) this returns a question instead, and saves nothing.

import { normalize, round1 } from "./hebrew";
import {
  analyzeSegment, mergeMealItems, possibleFoods, toMealItem,
  type FoodMatch, type Run, type Tie, type Tok,
} from "./matcher";
import type { MealItem, SavedFood } from "./types";

export type AiParse =
  | { status: "needs_clarification"; question: string }
  | {
      status: "parsed";
      items: Array<{
        name: string; quantity: number; unit: string; calories: number;
        protein_g: number; carbs_g: number; fat_g: number; fiber_g: number; confidence: number;
      }>;
      notes: string;
      low_confidence: boolean;
    };

export interface SavedUse { id: string; isMeal: boolean; name: string }

export interface Candidate { id: string; name: string; kind: "meal" | "item"; calories: number; protein_g: number; per: string }

export type Plan =
  | {
      status: "question";
      question: string;
      /** Why nothing was saved. */
      reason: "ambiguous_saved_match" | "ai_needs_clarification" | "nothing_recognised";
      candidates: Candidate[];
    }
  | {
      status: "ready";
      items: MealItem[];
      source: "saved" | "text";
      uses: SavedUse[];
      fromSaved: string[];
      estimated: string[];
      notes: string;
      lowConfidence: boolean;
    };

export interface PlanInput {
  text: string;
  meals: SavedFood[];
  items: SavedFood[];
  /** The user said "just estimate it" — do not stop for uncertain saved matches. */
  estimateUnmatched: boolean;
}

const rawWords = (toks: Tok[]): string =>
  [...new Map(toks.map((t) => [t.rawIdx, t.raw])).values()].join(" ");

const per = (f: SavedFood): string =>
  `${f.defaultQuantity ?? 1} ${f.defaultUnit ?? (f.kind === "meal" ? "מנה" : "יחידה")}`;

const describe = (f: SavedFood): string => `${f.name} (${f.calories} קל׳, ${f.proteinG} ג׳ חלבון ל-${per(f)})`;

const toCandidate = (f: SavedFood): Candidate => ({
  id: f.id, name: f.name, kind: f.kind, calories: f.calories, protein_g: f.proteinG, per: per(f),
});

/** Splits on what a person uses to separate foods when typing or dictating. */
export function splitSegments(text: string): string[] {
  return text.split(/[,،;\n]+/).map((s) => s.trim()).filter(Boolean);
}

interface Doubt { text: string; candidates: SavedFood[] }

function tieDoubt(t: Tie): Doubt {
  return {
    text: `"${t.phrase}" מתאים ליותר מפריט שמור אחד באותו שם: ${t.candidates.map(describe).join(" | ")}.`,
    candidates: t.candidates,
  };
}

function attachedDoubt(run: Run): Doubt {
  const words = rawWords(run.tokens);
  const food = run.after?.food;
  const measuresOnly = run.tokens.every((t) => t.qty !== null || /^\d/.test(t.norm) || isUnitLike(t));
  if (food && measuresOnly) {
    return {
      text: `"${words}" ליד "${food.name}": הפריט השמור נמדד ב-${per(food)}, לא באותה יחידה. כמה ${food.defaultUnit ?? "יחידות"} זה בערך?`,
      candidates: [food],
    };
  }
  return {
    text: `אחרי "${run.after?.spoken ?? ""}" (שמור: ${food ? describe(food) : "?"}) נשארו המילים "${words}". האם הן חלק מאותו פריט שמור, או מאכל נוסף?`,
    candidates: food ? [food] : [],
  };
}

function isUnitLike(t: Tok): boolean {
  return ["גרם", "כוס", "כף", "כפית", "פרוסה", "מנה", "חתיכה", "יחידה", "ליטר", "קילו", "קופסה", "בקבוק", "אריזה", "צלחת", "כדור"]
    .some((u) => normalize(u) === t.norm || t.norm.startsWith(normalize(u).slice(0, -1)));
}

function fragmentDoubt(run: Run, possible: SavedFood[]): Doubt {
  return {
    text: `"${rawWords(run.tokens)}" דומה לפריטים שמורים: ${possible.map(describe).join(" | ")}. לאיזה התכוונת?`,
    candidates: possible,
  };
}

export async function planMeal(
  input: PlanInput,
  parse: (text: string) => Promise<AiParse>,
): Promise<Plan> {
  const foods = [...input.meals, ...input.items];
  const segments = splitSegments(input.text);

  const matched: FoodMatch[] = [];
  const toEstimate: string[] = [];
  const doubts: Doubt[] = [];

  for (const segment of segments) {
    const a = analyzeSegment(segment, foods);

    const segmentDoubts: Doubt[] = [
      ...a.ties.map(tieDoubt),
      ...a.runs.filter((r) => r.attached).map(attachedDoubt),
    ];
    const free = a.runs.filter((r) => !r.attached);
    for (const run of free) {
      const possible = possibleFoods(run.tokens, foods);
      if (possible.length > 0) segmentDoubts.push(fragmentDoubt(run, possible));
    }

    if (segmentDoubts.length > 0) {
      if (!input.estimateUnmatched) {
        doubts.push(...segmentDoubts);
        continue;
      }
      // Explicitly told to estimate: the whole segment goes to the AI intact,
      // rather than half of it being forced onto a saved value.
      toEstimate.push(segment);
      continue;
    }

    matched.push(...a.matches);
    if (a.matches.length === 0) {
      // Nothing recognised here: send the sentence as written, conjunctions and all.
      if (free.length > 0 || a.runs.length === 0) toEstimate.push(segment);
    } else if (free.length > 0) {
      toEstimate.push(free.map((r) => rawWords(r.tokens)).join(", "));
    }
  }

  if (doubts.length > 0) {
    return {
      status: "question",
      reason: "ambiguous_saved_match",
      question: doubts.length === 1
        ? doubts[0].text
        : doubts.map((d, i) => `${i + 1}. ${d.text}`).join("\n"),
      candidates: dedupe(doubts.flatMap((d) => d.candidates)).map(toCandidate),
    };
  }

  const exactItems = matched.map(toMealItem);
  let aiItems: MealItem[] = [];
  let notes = "";
  let lowConfidence = false;

  const aiText = toEstimate.join(", ").trim();
  if (aiText) {
    const parsed = await parse(aiText);
    if (parsed.status === "needs_clarification") {
      return { status: "question", reason: "ai_needs_clarification", question: parsed.question, candidates: [] };
    }
    aiItems = parsed.items.map((i) => ({
      name: i.name,
      quantity: i.quantity,
      unit: i.unit,
      calories: Math.round(i.calories),
      proteinG: round1(i.protein_g),
      carbsG: i.carbs_g,
      fatG: i.fat_g,
      fiberG: i.fiber_g,
      confidence: i.confidence,
    }));
    notes = parsed.notes;
    lowConfidence = parsed.low_confidence;
  }

  const items = mergeMealItems(exactItems, aiItems);
  if (items.length === 0) {
    return {
      status: "question",
      reason: "nothing_recognised",
      question: "לא הצלחתי לזהות אוכל בטקסט. מה אכלת, ובאיזו כמות?",
      candidates: [],
    };
  }

  // Which saved foods actually made it into the meal (the app counts uses by
  // normalised name, after the merge, so a row dropped by the merge is not a use).
  const present = new Set(items.map((i) => normalize(i.name)));
  const seen = new Set<string>();
  const uses: SavedUse[] = [];
  for (const m of matched) {
    const key = `${m.food.kind}:${m.food.id}`;
    if (present.has(normalize(m.food.name)) && !seen.has(key)) {
      seen.add(key);
      uses.push({ id: m.food.id, isMeal: m.food.kind === "meal", name: m.food.name });
    }
  }

  return {
    status: "ready",
    items,
    source: aiItems.length === 0 ? "saved" : "text",
    uses,
    fromSaved: exactItems.map((i) => i.name),
    estimated: aiItems.filter((a) => !exactItems.some((e) => normalize(e.name) === normalize(a.name))).map((i) => i.name),
    notes,
    lowConfidence,
  };
}

function dedupe(foods: SavedFood[]): SavedFood[] {
  const seen = new Set<string>();
  return foods.filter((f) => {
    const k = `${f.kind}:${f.id}`;
    if (seen.has(k)) return false;
    seen.add(k);
    return true;
  });
}

/** Totals the way MealRepository.saveEntry derives them: from the rows. */
export function totalsOf(items: MealItem[]): {
  calories: number; proteinG: number; carbsG: number | null; fatG: number | null; fiberG: number | null;
} {
  const knownSum = (pick: (i: MealItem) => number | null): number | null => {
    const known = items.map(pick).filter((v): v is number => v !== null);
    return known.length === 0 ? null : round1(known.reduce((s, v) => s + v, 0));
  };
  return {
    calories: items.reduce((s, i) => s + i.calories, 0),
    proteinG: round1(items.reduce((s, i) => s + i.proteinG, 0)),
    carbsG: knownSum((i) => i.carbsG),
    fatG: knownSum((i) => i.fatG),
    fiberG: knownSum((i) => i.fiberG),
  };
}
