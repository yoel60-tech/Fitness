import { test } from "node:test";
import assert from "node:assert/strict";
import { planMeal, totalsOf, type AiParse } from "./planMeal";
import type { SavedFood } from "./types";

function food(over: Partial<SavedFood> & Pick<SavedFood, "id" | "name" | "kind">): SavedFood {
  return {
    calories: 100, proteinG: 5, carbsG: null, fatG: null, fiberG: null,
    defaultQuantity: null, defaultUnit: null, useCount: 0, ...over,
  };
}

const egg = food({ id: "egg", kind: "item", name: "ביצה", calories: 70, proteinG: 6, defaultQuantity: 1, defaultUnit: "יחידה" });
const avocado = food({ id: "avo", kind: "item", name: "אבוקדו", calories: 240, proteinG: 3, defaultQuantity: 1, defaultUnit: "יחידה" });
const rice = food({ id: "rice", kind: "item", name: "אורז", calories: 130, proteinG: 2.7, defaultQuantity: 100, defaultUnit: "גרם" });
const pita = food({ id: "pita", kind: "item", name: "פיתה", calories: 200, proteinG: 7, defaultQuantity: 1, defaultUnit: "יחידה" });
const cottage5 = food({ id: "c5", kind: "item", name: "קוטג' 5%", calories: 110, proteinG: 12, defaultQuantity: 1, defaultUnit: "גביע" });
const cottage3 = food({ id: "c3", kind: "item", name: "קוטג' 3%", calories: 90, proteinG: 12, defaultQuantity: 1, defaultUnit: "גביע" });
const shake = food({ id: "shake", kind: "meal", name: "שייק חלבון", calories: 250, proteinG: 30, defaultQuantity: 1, defaultUnit: "מנה" });

const neverParse = async (): Promise<AiParse> => { throw new Error("parseMeal must not be called"); };
const base = { meals: [shake], items: [egg, avocado, rice, pita, cottage5, cottage3], estimateUnmatched: false };

test("everything saved: no AI call, saved values scaled by the amount", async () => {
  const plan = await planMeal({ ...base, text: "אכלתי 2 ביצים וחצי אבוקדו" }, neverParse);
  assert.equal(plan.status, "ready");
  if (plan.status !== "ready") return;
  assert.equal(plan.source, "saved");
  assert.deepEqual(plan.items.map((i) => [i.name, i.quantity, i.calories]), [["ביצה", 2, 140], ["אבוקדו", 0.5, 120]]);
  assert.equal(totalsOf(plan.items).calories, 260);
  assert.deepEqual(plan.uses.map((u) => u.id), ["egg", "avo"]);
});

test("an amount in the food's own unit is a ratio of the base portion", async () => {
  const plan = await planMeal({ ...base, text: "200 גרם אורז" }, neverParse);
  assert.equal(plan.status, "ready");
  if (plan.status !== "ready") return;
  assert.equal(plan.items[0].calories, 260);
  assert.equal(plan.items[0].quantity, 200);
  const trailing = await planMeal({ ...base, text: "אורז 50 גרם" }, neverParse);
  if (trailing.status !== "ready") throw new Error("expected ready");
  assert.equal(trailing.items[0].calories, 65);
});

test("a saved meal with a count in front is a number of portions", async () => {
  const plan = await planMeal({ ...base, text: "שתי מנות שייק חלבון" }, neverParse);
  if (plan.status !== "ready") throw new Error(JSON.stringify(plan));
  assert.equal(plan.items[0].calories, 500);
  assert.equal(plan.items[0].proteinG, 60);
});

test("a meal match does not swallow the rest of the sentence", async () => {
  let asked = "";
  const plan = await planMeal({ ...base, text: "שייק חלבון, סלט קצוץ" }, async (t) => {
    asked = t;
    return { status: "parsed", notes: "", low_confidence: false, items: [
      { name: "סלט קצוץ", quantity: 1, unit: "מנה", calories: 60, protein_g: 2, carbs_g: 8, fat_g: 2, fiber_g: 3, confidence: 0.8 },
    ] };
  });
  assert.equal(asked, "סלט קצוץ");
  if (plan.status !== "ready") throw new Error("expected ready");
  assert.deepEqual(plan.items.map((i) => i.name), ["שייק חלבון", "סלט קצוץ"]);
  assert.equal(plan.source, "text");
  assert.deepEqual(plan.uses.map((u) => u.id), ["shake"]);
});

test("only the unmatched part reaches parseMeal; 'with' separates foods", async () => {
  let asked = "";
  const plan = await planMeal({ ...base, text: "פיתה עם חומוס" }, async (t) => {
    asked = t;
    return { status: "parsed", notes: "", low_confidence: false, items: [
      { name: "חומוס", quantity: 50, unit: "גרם", calories: 90, protein_g: 4, carbs_g: 8, fat_g: 5, fiber_g: 3, confidence: 0.7 },
    ] };
  });
  assert.equal(asked, "חומוס");
  if (plan.status !== "ready") throw new Error("expected ready");
  assert.deepEqual(plan.items.map((i) => [i.name, i.calories]), [["פיתה", 200], ["חומוס", 90]]);
});

test("a duplicate row from the AI is dropped in favour of the measured one", async () => {
  const plan = await planMeal({ ...base, text: "פיתה 2 כפות חומוס" }, async () => ({
    status: "parsed", notes: "", low_confidence: false, items: [
      { name: "פיתה", quantity: 1, unit: "יחידה", calories: 999, protein_g: 1, carbs_g: 1, fat_g: 1, fiberG: 0, fiber_g: 0, confidence: 0.5 },
      { name: "חומוס", quantity: 2, unit: "כף", calories: 50, protein_g: 2, carbs_g: 4, fat_g: 3, fiber_g: 1, confidence: 0.9 },
    ],
  } as AiParse));
  if (plan.status !== "ready") throw new Error("expected ready");
  assert.deepEqual(plan.items.map((i) => [i.name, i.calories]), [["פיתה", 200], ["חומוס", 50]]);
});

test("nothing saved matches: the text goes to parseMeal untouched", async () => {
  let asked = "";
  await planMeal({ ...base, meals: [], items: [], text: "אכלתי פיתה עם חומוס" }, async (t) => {
    asked = t;
    return { status: "parsed", notes: "", low_confidence: false, items: [
      { name: "פיתה", quantity: 1, unit: "יחידה", calories: 200, protein_g: 7, carbs_g: 40, fat_g: 2, fiber_g: 2, confidence: 0.8 },
    ] };
  });
  assert.equal(asked, "אכלתי פיתה עם חומוס");
});

test("two saved foods with the same name: asks, saves nothing, does not call the AI", async () => {
  const dup = food({ id: "egg2", kind: "item", name: "ביצה", calories: 90 });
  const plan = await planMeal({ ...base, items: [egg, dup], text: "ביצה" }, neverParse);
  assert.equal(plan.status, "question");
  if (plan.status !== "question") return;
  assert.equal(plan.reason, "ambiguous_saved_match");
  assert.deepEqual(plan.candidates.map((c) => c.id).sort(), ["egg", "egg2"]);
});

test("a fragment of several saved names is a question, not an estimate", async () => {
  const plan = await planMeal({ ...base, text: "קוטג'" }, neverParse);
  assert.equal(plan.status, "question");
  if (plan.status !== "question") return;
  assert.deepEqual(plan.candidates.map((c) => c.id).sort(), ["c3", "c5"]);
});

test("the exact saved name resolves the same question", async () => {
  const plan = await planMeal({ ...base, text: "קוטג' 5%" }, neverParse);
  if (plan.status !== "ready") throw new Error(JSON.stringify(plan));
  assert.equal(plan.items[0].name, "קוטג' 5%");
  assert.equal(plan.items[0].quantity, 1); // the 5 is part of the name, not a count
});

test("a word stuck to a matched name is asked about", async () => {
  const plan = await planMeal({ ...base, text: "ביצה קשה" }, neverParse);
  assert.equal(plan.status, "question");
});

test("estimate_unmatched sends the doubtful segment to the AI intact", async () => {
  let asked = "";
  const plan = await planMeal({ ...base, estimateUnmatched: true, text: "קוטג'" }, async (t) => {
    asked = t;
    return { status: "parsed", notes: "", low_confidence: false, items: [
      { name: "קוטג'", quantity: 1, unit: "גביע", calories: 150, protein_g: 12, carbs_g: 4, fat_g: 9, fiber_g: 0, confidence: 0.6 },
    ] };
  });
  assert.equal(asked, "קוטג'");
  assert.equal(plan.status, "ready");
});

test("an amount in a unit the saved food is not measured in is asked about", async () => {
  const plan = await planMeal({ ...base, text: "2 כוסות אורז" }, neverParse);
  assert.equal(plan.status, "question");
  if (plan.status !== "question") return;
  assert.match(plan.question, /כוסות/);
});

test("the AI asking for detail becomes the tool's question, nothing is saved", async () => {
  const plan = await planMeal({ ...base, text: "אכלתי אורז עם עוף" }, async () => ({
    status: "needs_clarification", question: "כמה אורז, ואיך הוכן העוף?",
  }));
  assert.equal(plan.status, "question");
  if (plan.status !== "question") return;
  assert.equal(plan.reason, "ai_needs_clarification");
});

test("a percent sign is a strength, never a quantity", async () => {
  const plain = food({ id: "cot", kind: "item", name: "קוטג'", defaultQuantity: 1, defaultUnit: "גביע" });
  // Saved "קוטג'" + typed "קוטג' 5%": the 5 must not become five tubs. The
  // leftover "5%" is a modifier of the saved name, so it is asked about.
  const plan = await planMeal({ ...base, items: [plain], meals: [], text: "קוטג' 5%" }, neverParse);
  assert.equal(plan.status, "question");
  const counted = await planMeal({ ...base, items: [plain], meals: [], text: "2 קוטג'" }, neverParse);
  if (counted.status !== "ready") throw new Error("expected ready");
  assert.equal(counted.items[0].quantity, 2);
});

test("fused 'and' before a count: 'ביצה וחצי אבוקדו'", async () => {
  const plan = await planMeal({ ...base, text: "ביצה וחצי אבוקדו" }, neverParse);
  if (plan.status !== "ready") throw new Error(JSON.stringify(plan));
  assert.deepEqual(plan.items.map((i) => [i.name, i.quantity]), [["ביצה", 1], ["אבוקדו", 0.5]]);
});

test("empty or filler-only text is not saved as a zero-calorie meal", async () => {
  const plan = await planMeal({ ...base, text: "אכלתי" }, async () => ({
    status: "parsed", notes: "", low_confidence: false, items: [],
  }));
  assert.equal(plan.status, "question");
});
