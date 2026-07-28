// Run with: node --experimental-strip-types --test normalize.test.ts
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
  // Otherwise the user would get an empty screen with nothing to answer.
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
