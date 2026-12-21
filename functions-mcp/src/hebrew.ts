// Hebrew food-text helpers. A port of HebrewFoodText.kt / FoodUnits.kt from the
// Android app (core module), so that a phrase is understood the same way here
// as it is on the phone. No Firebase imports: unit-testable with plain Node.

const NIQQUD = /[\u0591-\u05C7]/g;

/**
 * Lowercase, niqqud and punctuation stripped, whitespace collapsed.
 *
 * One deliberate difference from the app: a decimal point between digits
 * survives ("1.5", and "1,5" is read as 1.5). The app strips it, which turns
 * "1,5" into two tokens; keeping it makes a saved name like "חלב 1.5%" and the
 * typed text normalise to the same thing, and keeps "1.5 כוסות" a number.
 */
export function normalize(raw: string): string {
  return raw
    .toLowerCase()
    .replace(NIQQUD, "")
    .replace(/(\d),(\d)/g, "$1.$2")
    .replace(/[^\p{L}\p{N} .]/gu, " ")
    .replace(/(?<!\d)\.|\.(?!\d)/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

const QUANTITY_WORDS: Record<string, number> = {
  "חצי": 0.5,
  "אחד": 1, "אחת": 1,
  "שני": 2, "שתי": 2, "שניים": 2, "שתיים": 2,
  "שלוש": 3, "שלושה": 3,
  "ארבע": 4, "ארבעה": 4,
  "חמש": 5, "חמישה": 5,
  "שש": 6, "שישה": 6,
  "שבע": 7, "שבעה": 7,
  "שמונה": 8,
  "תשע": 9, "תשעה": 9,
  "עשר": 10, "עשרה": 10,
  "עשרים": 20, "שלושים": 30, "ארבעים": 40, "חמישים": 50,
  "שישים": 60, "ששים": 60, "שבעים": 70, "שמונים": 80, "תשעים": 90,
  "מאה": 100, "מאתיים": 200,
  "רבע": 0.25, "שליש": 1 / 3, "שלושרבעי": 0.75,
};

/** A digit ("2", "1.5") or a Hebrew number word ("שתי"); null if the token is neither. */
export function quantityFor(token: string): number | null {
  const t = token.replace(",", ".");
  if (/^\d+(\.\d+)?$/.test(t)) {
    const n = Number(t);
    return n > 0 ? n : null;
  }
  return QUANTITY_WORDS[token] ?? null;
}

/**
 * A number word with a fused "and" ("וחצי", "וחמש"). Only used right in front
 * of a food that has just been recognised, where "וחצי אבוקדו" can only mean
 * half an avocado — never as a general quantity ("וקפה" is not a number, and
 * neither is a stray "ושתיים").
 */
export function fusedQuantityFor(token: string): number | null {
  if (token.length < 2 || !token.startsWith("ו")) return null;
  return QUANTITY_WORDS[token.slice(1)] ?? null;
}

/**
 * [token] plus the singular forms it could plausibly be, so a saved "ביצה" is
 * still found when someone writes "2 ביצים". Only the two regular plural
 * suffixes; failing to recognise an irregular plural is the safe direction.
 */
export function singularCandidates(token: string): string[] {
  if (token.length <= 3) return [token];
  let suffix: string;
  if (token.endsWith("ים")) suffix = "ים";
  else if (token.endsWith("ות")) suffix = "ות";
  else return [token];
  const stem = token.slice(0, -suffix.length);
  return [token, stem, stem + "ה"];
}

/**
 * Whether [inputToken] as typed refers to [savedToken] from a saved name —
 * tolerating a plural and (when [allowVav]) a fused "and" prefix.
 */
export function tokenMatches(inputToken: string, savedToken: string, allowVav: boolean): boolean {
  if (singularCandidates(inputToken).includes(savedToken)) return true;
  if (allowVav && inputToken.length > 1 && inputToken.startsWith("ו")) {
    return singularCandidates(inputToken.slice(1)).includes(savedToken);
  }
  return false;
}

// ---- units (FoodUnits.kt) ----

const SYNONYMS = new Map<string, string>();
function alias(canonical: string, ...spellings: string[]): void {
  SYNONYMS.set(normalize(canonical), canonical);
  for (const s of spellings) SYNONYMS.set(normalize(s), canonical);
}
alias("גרם", "גר", "ג", "גרמים");
alias("קילו", "קג", "קילוגרם", 'ק"ג');
alias('מ"ל', "מל", "מיליליטר");
alias("ליטר", "ליטרים");
alias("יחידה", "יחידות", "יח", "יח'");
alias("כף", "כפות");
alias("כפית", "כפיות");
alias("כוס", "כוסות");
alias("פרוסה", "פרוסות");
alias("מנה", "מנות");
alias("חתיכה", "חתיכות");
alias("קופסה", "קופסאות");
alias("בקבוק", "בקבוקים");
alias("אריזה", "אריזות");
alias("צלחת", "צלחות");
alias("כדור", "כדורים");

/** True when [token] (already normalised) measures a food instead of naming one. */
export function isMeasureWord(token: string): boolean {
  return SYNONYMS.has(token);
}

export function canonicalUnit(raw: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return trimmed;
  return SYNONYMS.get(normalize(trimmed)) ?? trimmed;
}

export function sameUnit(a?: string | null, b?: string | null): boolean {
  if (!a?.trim() || !b?.trim()) return false;
  return canonicalUnit(a) === canonicalUnit(b);
}

export function round1(n: number): number {
  return Math.round(n * 10) / 10;
}
