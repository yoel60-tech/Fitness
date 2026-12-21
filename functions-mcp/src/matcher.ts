// Finds saved meals / saved items inside a sentence of free Hebrew.
//
// Ported from SavedMealMatcher.kt and SavedItemExtractor.kt, with two changes
// that matter for a tool whose caller cannot "look at the preview":
//   1. Meals and items are searched together, per comma-separated segment, so
//      "שייק חלבון, פיתה" cannot silently drop the pitta behind a meal match.
//   2. Nothing ambiguous is guessed. Ties, words left attached to a match
//      ("קוטג' 5%" against a saved "קוטג'") and amounts in a unit the saved
//      food is not measured in are reported, so the caller can ask.

import {
  fusedQuantityFor, isMeasureWord, normalize, quantityFor, round1, sameUnit, tokenMatches,
} from "./hebrew";
import type { MealItem, SavedFood } from "./types";

/** Words around a food that carry no meaning for matching (FILLERS in the app). */
const FILLERS = new Set([
  "אכלתי", "אכלנו", "אכל", "אכלה",
  "שתיתי", "שתינו", "שתה", "שתתה",
  "לקחתי", "לקחנו",
  "היום", "עכשיו", "עוד", "גם", "של",
  "בבוקר", "בצהריים", "בערב", "בלילה", "בצהרים",
]);

/** Words that join two foods: what follows one starts a new, separate food. */
const CONJUNCTIONS = new Set(["ו", "עם", "וגם", "ועוד", "ועם", "בנוסף", "+", "&"]);

export interface Tok {
  /** Index of the whitespace-separated word this came from. */
  rawIdx: number;
  raw: string;
  norm: string;
  /** "5%" is a strength, never a quantity. */
  pct: boolean;
  qty: number | null;
  noise: boolean;
  separator: boolean;
}

export function tokenize(segment: string): Tok[] {
  const out: Tok[] = [];
  segment.trim().split(/\s+/).filter(Boolean).forEach((raw, rawIdx) => {
    const pct = raw.includes("%");
    if (raw === "+" || raw === "&") {
      out.push({ rawIdx, raw, norm: raw, pct: false, qty: null, noise: true, separator: true });
      return;
    }
    for (const norm of normalize(raw).split(" ").filter(Boolean)) {
      const separator = CONJUNCTIONS.has(norm);
      out.push({
        rawIdx, raw, norm, pct,
        qty: pct ? null : quantityFor(norm),
        noise: separator || FILLERS.has(norm),
        separator,
      });
    }
  });
  return out;
}

interface Candidate {
  food: SavedFood;
  tokens: string[];
}

export function candidatesFor(foods: SavedFood[]): Candidate[] {
  return foods
    .map((food) => ({ food, tokens: normalize(food.name).split(" ").filter(Boolean) }))
    .filter((c) => c.tokens.length > 0);
}

function sliceMatches(slice: Tok[], name: string[]): boolean {
  if (slice.length !== name.length) return false;
  return slice.every((t, i) => !t.noise && tokenMatches(t.norm, name[i], i === 0));
}

export interface FoodMatch {
  food: SavedFood;
  /** In the food's own unit, or null when no number was written. */
  amount: number | null;
  /** True when a unit word ("גרם") was written with the amount. */
  hadUnit: boolean;
  /** Text as the user wrote it, for messages. */
  spoken: string;
}

export interface Tie {
  phrase: string;
  candidates: SavedFood[];
}

export interface Run {
  tokens: Tok[];
  /** Directly follows a recognised food with no "and" between — a modifier or an orphan amount. */
  attached: boolean;
  /** The food it is attached to, for the question. */
  after: FoodMatch | null;
}

export interface SegmentAnalysis {
  matches: FoodMatch[];
  ties: Tie[];
  runs: Run[];
}

type Found =
  | { kind: "food"; food: SavedFood; length: number }
  | { kind: "tie"; tie: Tie; length: number };

/**
 * The saved food that starts at [index], longest name first. A tie between two
 * foods that normalise to the same name is reported rather than guessed —
 * except meal-versus-item, where the meal wins, as in the app (meals are
 * matched first there).
 */
function matchAt(index: number, toks: Tok[], candidates: Candidate[]): Found | null {
  const lengths = [...new Set(candidates.map((c) => c.tokens.length))].sort((a, b) => b - a);
  for (const length of lengths) {
    if (index + length > toks.length) continue;
    const slice = toks.slice(index, index + length);
    let matching = candidates.filter((c) => c.tokens.length === length && sliceMatches(slice, c.tokens));
    if (matching.length === 0) continue;
    if (matching.length > 1 && matching.some((c) => c.food.kind === "meal")) {
      matching = matching.filter((c) => c.food.kind === "meal");
    }
    if (matching.length === 1) return { kind: "food", food: matching[0].food, length };
    return {
      kind: "tie",
      length,
      tie: { phrase: slice.map((t) => t.raw).join(" "), candidates: matching.map((c) => c.food) },
    };
  }
  return null;
}

export function analyzeSegment(segment: string, foods: SavedFood[]): SegmentAnalysis {
  const toks = tokenize(segment);
  const candidates = candidatesFor(foods);
  const matches: FoodMatch[] = [];
  const ties: Tie[] = [];
  const consumed: boolean[] = toks.map(() => false);
  const matchAtTok = new Map<number, FoodMatch>();
  const tieSpans: Array<[number, number]> = [];

  let i = 0;
  while (i < toks.length) {
    if (toks[i].noise || candidates.length === 0) { i++; continue; }
    const found = matchAt(i, toks, candidates);
    if (!found) { i++; continue; }
    if (found.kind === "tie") {
      ties.push(found.tie);
      tieSpans.push([i, i + found.length]);
      i += found.length;
      continue;
    }
    const { food, length } = found;
    const unit = food.defaultUnit;

    // A number right before the food ("2 פיתות", "חצי אבוקדו", "200 גרם אורז").
    let amount: number | null = null;
    let hadUnit = false;
    let numberAt = i - 1;
    if (numberAt >= 0 && unit && !consumed[numberAt] && sameUnit(toks[numberAt].raw, unit)) {
      numberAt -= 1;
      hadUnit = true;
    }
    if (numberAt >= 0 && !consumed[numberAt]) {
      const q = toks[numberAt].qty ?? fusedQuantityFor(toks[numberAt].norm);
      if (q !== null && !toks[numberAt].pct) {
        amount = q;
        for (let k = numberAt; k < i; k++) consumed[k] = true;
      } else {
        hadUnit = false;
      }
    } else {
      hadUnit = false;
    }

    let end = i + length;

    // The amount after the food ("אבטיח 60 גרם"). Guarded: a forward number can
    // belong to the NEXT food ("פיתה 2 ביצים"), so it is only taken when the
    // food's own unit follows it, or when nothing does.
    if (amount === null && end < toks.length && !consumed[end] && !toks[end].pct) {
      const forward = toks[end].qty;
      if (forward !== null) {
        const after = end + 1;
        const unitFollows = after < toks.length && !!unit && sameUnit(toks[after].raw, unit);
        const nothingFollows = after >= toks.length;
        if (unitFollows || nothingFollows) {
          amount = forward;
          hadUnit = unitFollows;
          end = unitFollows ? after + 1 : after;
        }
      }
    }

    for (let k = i; k < end; k++) consumed[k] = true;
    const match: FoodMatch = {
      food, amount, hadUnit,
      spoken: toks.slice(numberAt >= 0 && amount !== null && numberAt < i ? numberAt : i, end).map((t) => t.raw).join(" "),
    };
    matches.push(match);
    matchAtTok.set(i, match);
    // Remember which match ends where, to decide what leftovers are attached to.
    matchAtTok.set(end - 1, match);
    i = end;
  }

  // Leftovers: maximal runs of tokens that nothing claimed.
  const runs: Run[] = [];
  let k = 0;
  while (k < toks.length) {
    const inTie = tieSpans.some(([a, b]) => k >= a && k < b);
    if (consumed[k] || inTie || toks[k].noise) { k++; continue; }
    const start = k;
    while (
      k < toks.length && !consumed[k] && !toks[k].noise &&
      !tieSpans.some(([a, b]) => k >= a && k < b)
    ) k++;
    const runToks = toks.slice(start, k);

    // Attached means the token just before the run belongs to a match and is
    // not separated by "and"/"with". "של"/"גם"-style fillers do not break it.
    let p = start - 1;
    while (p >= 0 && toks[p].noise && !toks[p].separator) p--;
    const prevIsMatch = p >= 0 && consumed[p] && !toks[p].noise;
    const startsWithVav = runToks[0].norm.length > 1 && runToks[0].norm.startsWith("ו") && !runToks[0].pct;
    const after = prevIsMatch ? matchAtTok.get(p) ?? null : null;
    // A run that opens with a count and then names something ("2 כפות חומוס"
    // after "פיתה") is the next food, not a modifier of the previous one.
    const hasIdentity = runToks.some((t) => t.qty === null && !isMeasureWord(t.norm) && fusedQuantityFor(t.norm) === null);
    const startsNewFood = runToks[0].qty !== null && hasIdentity;
    const attachedAfter = prevIsMatch && !startsWithVav && !startsNewFood;

    // Pure amounts right BEFORE a food ("2 כוסות אבטיח") are orphaned too.
    const onlyMeasures = runToks.every((t) => t.qty !== null || isMeasureWord(t.norm) || fusedQuantityFor(t.norm) !== null);
    let nextIsMatch = false;
    let n = k;
    while (n < toks.length && toks[n].noise && !toks[n].separator) n++;
    if (n < toks.length && consumed[n] && !toks[n].noise) nextIsMatch = true;
    const beforeMatch = onlyMeasures && nextIsMatch;
    const beforeMatchFood = beforeMatch ? matchAtTok.get(n) ?? null : null;

    runs.push({
      tokens: runToks,
      attached: attachedAfter || beforeMatch,
      after: attachedAfter ? after : beforeMatchFood,
    });
  }

  return { matches, ties, runs };
}

// ---- turning a match into a diary row ----

function scale(value: number | null, ratio: number): number | null {
  return value === null ? null : round1(value * ratio);
}

/**
 * The matched food as a diary item.
 *
 * Saved values describe one base portion, so the scale is the written amount
 * over that base ("200" of a 100 g food is twice, not two hundred times). The
 * one exception is a bare count in front of a *meal* ("2 שייק חלבון"), which
 * is a number of portions — the same reading SavedMealMatcher gives it.
 */
export function toMealItem(match: FoodMatch): MealItem {
  const { food } = match;
  const base = food.defaultQuantity && food.defaultQuantity > 0 ? food.defaultQuantity : 1;
  let ratio: number;
  let quantity: number;
  if (match.amount === null) {
    ratio = 1;
    quantity = base;
  } else if (food.kind === "meal" && !match.hadUnit) {
    ratio = match.amount;
    quantity = base * match.amount;
  } else {
    ratio = match.amount / base;
    quantity = match.amount;
  }
  return {
    name: food.name,
    quantity,
    unit: food.defaultUnit ?? (food.kind === "meal" ? "מנה" : "יחידה"),
    calories: Math.round(food.calories * ratio),
    proteinG: round1(food.proteinG * ratio),
    carbsG: scale(food.carbsG, ratio),
    fatG: scale(food.fatG, ratio),
    fiberG: scale(food.fiberG, ratio),
    confidence: 1,
  };
}

/**
 * Folds recognised rows together with what the AI returned, one row per food.
 * The recognised half wins every collision: its numbers were measured by the
 * household, the AI's were guessed from a name.
 */
export function mergeMealItems(exact: MealItem[], estimated: MealItem[]): MealItem[] {
  if (exact.length === 0 || estimated.length === 0) return [...exact, ...estimated];
  const taken = new Set(exact.map((i) => normalize(i.name)).filter(Boolean));
  return [...exact, ...estimated.filter((i) => !taken.has(normalize(i.name)))];
}

/**
 * Saved foods the phrase might be, without being a clean match: the typed
 * words are only part of a saved name ("קוטג'" for "קוטג' 5%"), or contain a
 * saved name non-contiguously. Used to ask rather than silently estimate.
 */
export function possibleFoods(run: Tok[], foods: SavedFood[]): SavedFood[] {
  const identity = run.filter((t) => !t.noise && t.qty === null && !isMeasureWord(t.norm) && fusedQuantityFor(t.norm) === null);
  if (identity.length === 0) return [];
  const result: SavedFood[] = [];
  for (const { food, tokens } of candidatesFor(foods)) {
    const typedIsFragment =
      tokens.length > identity.length &&
      identity.every((t) => tokens.some((n) => tokenMatches(t.norm, n, true)));
    const savedInsideTyped =
      tokens.length >= 2 &&
      tokens.every((n) => identity.some((t) => tokenMatches(t.norm, n, true)));
    if (typedIsFragment || savedInsideTyped) result.push(food);
  }
  return result.sort((a, b) => b.useCount - a.useCount).slice(0, 5);
}
