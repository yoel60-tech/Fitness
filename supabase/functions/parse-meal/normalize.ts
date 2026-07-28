// Pure normalisation of the model's output.
// Kept free of Deno/network APIs so it can be unit-tested with plain Node.

export interface ParsedItem {
  name: string;
  quantity: number;
  unit: string;
  calories: number;
  protein_g: number;
  confidence: number;
}

export type ParseResult =
  | { status: "needs_clarification"; question: string }
  | {
      status: "parsed";
      items: ParsedItem[];
      total_calories: number;
      total_protein_g: number;
      notes: string;
      low_confidence: boolean;
    };

/** Anything below this and the app highlights the row for review. */
export const LOW_CONFIDENCE_THRESHOLD = 0.6;

function num(value: unknown, fallback = 0): number {
  const n = typeof value === "number" ? value : Number(value);
  return Number.isFinite(n) ? n : fallback;
}

function str(value: unknown): string {
  return typeof value === "string" ? value.trim() : "";
}

function clamp01(n: number): number {
  return Math.min(1, Math.max(0, n));
}

function round1(n: number): number {
  return Math.round(n * 10) / 10;
}

/**
 * Validates and normalises the model's JSON. Totals are always recomputed from
 * the items here rather than trusted from the model, so the numbers the user
 * sees always add up to the rows they can see and edit.
 */
export function normalizeParseResult(raw: unknown): ParseResult {
  const root = (raw ?? {}) as Record<string, unknown>;

  const rawItems = Array.isArray(root.items) ? root.items : [];
  const items: ParsedItem[] = rawItems
    .map((entry) => {
      const item = (entry ?? {}) as Record<string, unknown>;
      return {
        name: str(item.name),
        quantity: Math.max(0, num(item.quantity)),
        unit: str(item.unit),
        // Negative or non-numeric values would corrupt the daily total.
        calories: Math.max(0, Math.round(num(item.calories))),
        protein_g: Math.max(0, round1(num(item.protein_g))),
        confidence: clamp01(num(item.confidence, 0.5)),
      };
    })
    .filter((item) => item.name.length > 0);

  const question = str(root.question);

  // A clarification with no question is useless — fall through to parsed so the
  // user at least gets an editable preview instead of an empty screen.
  if (root.status === "needs_clarification" && question.length > 0) {
    return { status: "needs_clarification", question };
  }

  // The model asked implicitly: no items and a question. Same treatment.
  if (items.length === 0 && question.length > 0) {
    return { status: "needs_clarification", question };
  }

  return {
    status: "parsed",
    items,
    total_calories: items.reduce((sum, i) => sum + i.calories, 0),
    total_protein_g: round1(items.reduce((sum, i) => sum + i.protein_g, 0)),
    notes: str(root.notes),
    low_confidence: items.some((i) => i.confidence < LOW_CONFIDENCE_THRESHOLD),
  };
}
