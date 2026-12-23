import { test } from "node:test";
import assert from "node:assert/strict";
import { consume, limitsFrom, quotaDay } from "./quota.ts";

test("counts up to the limit and then refuses", () => {
  let state = consume(undefined, "2026-12-23", "text", 2)!;
  state = consume(state, "2026-12-23", "text", 2)!;
  assert.equal(state.counts.text, 2);
  assert.equal(consume(state, "2026-12-23", "text", 2), null);
});

test("kinds are counted apart and a new day starts over", () => {
  const state = consume(undefined, "2026-12-23", "text", 1)!;
  assert.equal(consume(state, "2026-12-23", "photo", 1)!.counts.text, 1);
  assert.deepEqual(consume(state, "2026-12-24", "text", 1), { day: "2026-12-24", counts: { text: 1 } });
});

test("a limit of zero blocks everything", () => {
  assert.equal(consume(undefined, "2026-12-23", "ai", 0), null);
});

test("limits come from the environment, bad values fall back", () => {
  const limits = limitsFrom({ DAILY_AI_LIMIT: "5", DAILY_PHOTO_LIMIT: "-1", GLOBAL_DAILY_AI_LIMIT: "" });
  assert.equal(limits.perUser.text, 5);
  assert.equal(limits.perUser.photo, 10);
  assert.equal(limits.globalAi, 500);
});

test("the day follows Israel time", () => {
  assert.equal(quotaDay(new Date("2026-12-23T23:30:00Z")), "2026-12-24");
});
