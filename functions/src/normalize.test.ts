// Run with: node --experimental-strip-types --test src/normalize.test.ts
import { test } from "node:test";
import assert from "node:assert/strict";
import { normalizeParseResult } from "./normalize.ts";

test("recomputes totals from the items rather than trusting the model", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [
      { name: "ביצה", quantity: 2, unit: "יחידה", calories: 156, protein_g: 12.6, confidence: 0.95 },
      { name: "חלב", quantity: 1, unit: "כוס", calories: 120, protein_g: 8, confidence: 0.9 },
    ],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.total_calories, 276);
  assert.equal(result.total_protein_g, 20.6);
  assert.equal(result.low_confidence, false);
});

test("clamps negative and non-numeric values so totals stay sane", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [
      { name: "עוגה", quantity: -1, unit: "פרוסה", calories: -50, protein_g: "לא ידוע", confidence: 5 },
    ],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.deepEqual(result.items[0], {
    name: "עוגה",
    quantity: 0,
    unit: "פרוסה",
    calories: 0,
    protein_g: 0,
    carbs_g: 0,
    fat_g: 0,
    fiber_g: 0,
    confidence: 1,
  });
  assert.equal(result.total_calories, 0);
});

test("flags low confidence so the app can highlight the row", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "הנחתי מנה בינונית",
    items: [
      { name: "אורז", quantity: 1, unit: "מנה", calories: 200, protein_g: 4, confidence: 0.4 },
    ],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.low_confidence, true);
  assert.equal(result.notes, "הנחתי מנה בינונית");
});

test("passes a clarifying question through", () => {
  const result = normalizeParseResult({
    status: "needs_clarification",
    question: "כמה אורז, בערך?",
    items: [],
    notes: "",
  });

  assert.equal(result.status, "needs_clarification");
  if (result.status !== "needs_clarification") return;
  assert.equal(result.question, "כמה אורז, בערך?");
});

test("falls back to parsed when a clarification carries no question", () => {
  const result = normalizeParseResult({
    status: "needs_clarification",
    question: "   ",
    notes: "",
    items: [
      { name: "תפוח", quantity: 1, unit: "יחידה", calories: 95, protein_g: 0.5, confidence: 0.9 },
    ],
  });

  assert.equal(result.status, "parsed");
});

test("treats no items plus a question as a clarification", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "מה היה הגודל של המנה?",
    items: [],
    notes: "",
  });

  assert.equal(result.status, "needs_clarification");
});

test("drops unnamed items and survives a malformed payload", () => {
  const result = normalizeParseResult({
    status: "parsed",
    items: [{ name: "  ", calories: 100 }, null],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.items.length, 0);
  assert.equal(result.total_calories, 0);
});

test("recomputes the macro totals from the rows, like the other totals", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [
      {
        name: "פיתה", quantity: 1, unit: "יחידה", calories: 250,
        protein_g: 8, carbs_g: 50, fat_g: 1.2, fiber_g: 2, confidence: 0.9,
      },
      {
        name: "ביצה", quantity: 1, unit: "יחידה", calories: 70,
        protein_g: 6, carbs_g: 0.6, fat_g: 5, fiber_g: 0, confidence: 0.9,
      },
    ],
    // Deliberately wrong: the server never trusts the model's own totals.
    total_carbs_g: 999,
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.total_carbs_g, 50.6);
  assert.equal(result.total_fat_g, 6.2);
  assert.equal(result.total_fiber_g, 2);
});

test("fibre above the carb figure is clamped down to it", () => {
  // Fibre is part of the carbohydrate figure, never additional to it, so the
  // model returning more fibre than carbs is a contradiction the app cannot
  // render — better clamped than passed through.
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [
      {
        name: "סלרי", quantity: 1, unit: "יחידה", calories: 10,
        protein_g: 0.5, carbs_g: 2, fat_g: 0.1, fiber_g: 9, confidence: 0.8,
      },
    ],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.items[0].fiber_g, 2);
  assert.equal(result.total_fiber_g, 2);
});

test("a reply with no macro keys at all still parses", () => {
  // An older model reply, or one that dropped the fields. It must not throw,
  // and the day it lands in must not be poisoned with NaN.
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [{ name: "תפוח", quantity: 1, unit: "יחידה", calories: 95, protein_g: 0.5, confidence: 0.9 }],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.items[0].carbs_g, 0);
  assert.equal(result.items[0].fat_g, 0);
  assert.equal(result.total_carbs_g, 0);
});

test("negative and non-numeric macros clamp to zero", () => {
  const result = normalizeParseResult({
    status: "parsed",
    question: "",
    notes: "",
    items: [
      {
        name: "משהו", quantity: 1, unit: "יחידה", calories: 100,
        protein_g: 1, carbs_g: -8, fat_g: "הרבה", fiber_g: -1, confidence: 0.7,
      },
    ],
  });

  assert.equal(result.status, "parsed");
  if (result.status !== "parsed") return;
  assert.equal(result.items[0].carbs_g, 0);
  assert.equal(result.items[0].fat_g, 0);
  assert.equal(result.items[0].fiber_g, 0);
});
