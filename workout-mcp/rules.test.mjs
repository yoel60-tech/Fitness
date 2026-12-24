import assert from "node:assert/strict";
import { test } from "node:test";

const project = "demo-workout-reader";
const origin = new URL(process.env.WORKOUT_TEST_EMULATOR);
assert.equal(origin.hostname, "127.0.0.1");
const base = origin.href.replace(/\/$/, "") + "/v1/projects/" + project + "/databases/(default)/documents";
const enc = data => Buffer.from(JSON.stringify(data)).toString("base64url");
const token = (sub, workoutRead, workoutWrite) => enc({ alg: "none", typ: "JWT" }) + "." + enc({
  sub, user_id: sub, aud: project, iss: "https://securetoken.google.com/" + project,
  iat: Math.floor(Date.now() / 1000), exp: Math.floor(Date.now() / 1000) + 3600,
  firebase: { sign_in_provider: "custom", identities: {} }, workoutRead, workoutWrite,
}) + ".";
const reader = token("dedicated-reader", true);
const editor = token("dedicated-reader", true, true);
const athlete = token("athlete");
const partner = token("partner");
const familyId = { stringValue: "demo-family" };

async function request(path, auth, method = "GET", payload) {
  const result = await fetch(base + path, {
    method, headers: { Authorization: "Bearer " + auth, "Content-Type": "application/json" },
    body: payload && JSON.stringify(payload), signal: AbortSignal.timeout(5000),
  });
  return { status: result.status, body: await result.json().catch(() => null) };
}

const strength = {
  id: { stringValue: "strength" }, name: { stringValue: "Test" },
  startedAt: { integerValue: "1000" }, date: { stringValue: "2026-12-01" },
  activityType: { stringValue: "strength" }, exercises: { arrayValue: {} }, exerciseIds: { arrayValue: {} },
};
const strengthFilter = { fieldFilter: { field: { fieldPath: "activityType" }, op: "EQUAL", value: { stringValue: "strength" } } };

test("dedicated editor can create and update only the owner’s allowed records", async () => {
  for (const [path, fields] of Object.entries({
    "/users/athlete": { familyId },
    "/users/partner": { familyId },
    "/users/athlete/workouts/strength": strength,
    "/users/athlete/workouts/cardio": { activityType: { stringValue: "walking" } },
    "/users/athlete/workouts/legacy": { date: strength.date },
    "/users/athlete/workoutPlans/plan": { id: { stringValue: "plan" }, name: strength.name, exercises: { arrayValue: {} } },
    "/users/partner/workouts/strength": strength,
    "/users/partner/workoutPlans/plan": { name: strength.name },
    "/users/athlete/entries/meal": { name: strength.name },
    "/users/athlete/measurements/week": { name: strength.name },
    "/users/athlete/strengthExercises/exercise": { name: strength.name },
    "/families/demo-family/savedItems/food": { name: strength.name },
  })) assert.equal((await request(path, "owner", "PATCH", { fields })).status, 200, path);

  for (const path of ["/users/athlete/workouts/strength", "/users/athlete/workoutPlans/plan"]) {
    assert.equal((await request(path, reader)).status, 200);
    assert.equal((await request(path, token("dedicated-reader"))).status, 403);
    assert.equal((await request(path, token("other", true))).status, 403);
    assert.equal((await request(path, reader, "PATCH", { fields: strength })).status, 403);
    assert.equal((await request(path, reader, "DELETE")).status, 403);
    assert.equal((await request(path, partner)).status, 200);
  }

  for (const path of [
    "/users/athlete", "/users/partner", "/users/athlete/workouts/cardio", "/users/athlete/workouts/legacy",
    "/users/partner/workouts/strength", "/users/partner/workoutPlans/plan",
    "/users/athlete/entries/meal", "/users/athlete/measurements/week", "/users/athlete/strengthExercises/exercise",
    "/families/demo-family/savedItems/food",
  ]) {
    assert.equal((await request(path, reader)).status, 403, path);
    assert.equal((await request(path, editor)).status, 403, path);
  }

  assert.equal((await request("/users/dedicated-reader", reader, "PATCH", { fields: { familyId } })).status, 403);
  assert.equal((await request("/users/dedicated-reader/workouts/strength", reader, "PATCH", { fields: strength })).status, 403);
  assert.equal((await request("/users/athlete/workouts/strength", athlete, "PATCH", { fields: strength })).status, 200);
  assert.equal((await request("/users/athlete/entries/meal", athlete)).status, 200);
  assert.equal((await request("/users/athlete/entries/meal", partner)).status, 200);

  const writes = [
    ["/users/athlete/workouts/new", { ...strength, id: { stringValue: "new" }, zoneId: { stringValue: "Asia/Jerusalem" } }],
    ["/users/athlete/workoutPlans/new", { id: { stringValue: "new" }, name: strength.name, exercises: { arrayValue: {} } }],
  ];
  for (const [path, fields] of writes) {
    assert.equal((await request(path, editor, "PATCH", { fields })).status, 200);
    assert.equal((await request(path, editor, "PATCH", { fields: { ...fields, name: { stringValue: "Changed" } } })).status, 200);
    assert.equal((await request(path, editor, "PATCH", { fields: { ...fields, ownerId: { stringValue: "partner" } } })).status, 403);
    assert.equal((await request(path, editor, "DELETE")).status, 403);
  }
  const changedType = { ...writes[0][1], activityType: { stringValue: "walking" } };
  assert.equal((await request(writes[0][0], editor, "PATCH", { fields: changedType })).status, 403);
  assert.equal((await request("/users/athlete/workouts/cardio", editor, "PATCH", { fields: { ...writes[0][1], id: { stringValue: "cardio" } } })).status, 403);
  assert.equal((await request("/users/athlete/workoutPlans/new", editor, "PATCH",
    { fields: { ...writes[1][1], cycleSlot: { stringValue: "A" } } })).status, 403);
  for (const path of ["/users/partner/workouts/new", "/users/athlete/entries/new", "/users/dedicated-reader"]) {
    assert.equal((await request(path, editor, "PATCH", { fields: writes[0][1] })).status, 403);
  }

  const query = (owner, collectionId, where, order) => request("/users/" + owner + ":runQuery", reader, "POST", {
    structuredQuery: { from: [{ collectionId }], ...(where && { where }),
      ...(order && { orderBy: [{ field: { fieldPath: order }, direction: "DESCENDING" }] }),
      select: { fields: [{ fieldPath: "name" }] }, limit: 25 },
  });
  assert.equal((await query("athlete", "workouts")).status, 403);
  assert.equal((await query("partner", "workouts", strengthFilter)).status, 403);
  assert.equal((await query("athlete", "workoutPlans")).status, 200);
  const recent = await query("athlete", "workouts", strengthFilter, "startedAt");
  assert.equal(recent.status, 200, JSON.stringify(recent.body));
  assert.deepEqual(recent.body.flatMap(row => row.document?.name ?? []).sort(), [
    "projects/" + project + "/databases/(default)/documents/users/athlete/workouts/new",
    "projects/" + project + "/databases/(default)/documents/users/athlete/workouts/strength",
  ]);
  const window = await query("athlete", "workouts", { compositeFilter: { op: "AND", filters: [
    strengthFilter, { fieldFilter: { field: { fieldPath: "date" }, op: "GREATER_THAN_OR_EQUAL", value: strength.date } },
    { fieldFilter: { field: { fieldPath: "date" }, op: "LESS_THAN_OR_EQUAL", value: strength.date } },
  ] } }, "date");
  assert.equal(window.status, 200, JSON.stringify(window.body));
});
