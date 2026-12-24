import assert from "node:assert/strict";
import test from "node:test";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StreamableHTTPClientTransport } from "@modelcontextprotocol/sdk/client/streamableHttp.js";
import { handle } from "./worker.mjs";

const env = {
  FIREBASE_PROJECT_ID: "demo-fitness", WORKOUT_OWNER_UID: "owner", WORKOUT_READER_UID: "reader",
  WORKOUT_READER_REFRESH_TOKEN: "fake-refresh", FIREBASE_API_KEY: "fake-key", WORKOUT_MCP_TOKEN: "A".repeat(43),
};
const endpoint = new URL("https://worker.invalid/mcp");
const performed = { exerciseId: "row", name: "Row", sets: [
  { reps: 8, weightKg: 10, performedAt: 123 }, { reps: 6, weightKg: null },
] };
function workout(id, date, starts, extra = {}) {
  return { id, date, startedAt: starts, activityType: "strength", exercises: [performed], ...extra };
}
const workouts = [
  workout("cardio", "2026-12-07", 500, { activityType: "walking" }),
  workout("empty", "2026-12-07", 400, { exercises: [{ ...performed, sets: [] }] }),
  workout("started", "2026-12-07", 300),
  workout("finished", "2026-11-29", 200, { finishedAt: 280, notes: "private" }),
];
function encode(value) {
  if (value === null) return { nullValue: null };
  if (Array.isArray(value)) return { arrayValue: { values: value.map(encode) } };
  if (typeof value === "object") return { mapValue: { fields: fields(value) } };
  if (typeof value === "number") return { integerValue: String(value) };
  return { stringValue: value };
}
const fields = row => Object.fromEntries(Object.entries(row).map(([key, value]) => [key, encode(value)]));

test("MCP HTTP client reads logged sets and separates plans, with limited Firestore requests", async () => {
  let queries = 0;
  const upstream = async (input, init) => {
    if (input.endsWith("/workouts/started") || input.endsWith("/workoutPlans/plan")) {
      assert.equal(init.method, "GET");
      return Response.json({ updateTime: "2026-12-07T08:00:00Z", fields: fields(workouts[2]) });
    }
    assert.equal(init.method, "POST");
    if (input.startsWith("https://securetoken.googleapis.com/")) {
      return Response.json({ user_id: "reader", id_token: "mock-id-token" });
    }
    if (input.endsWith(":commit")) {
      assert.match(input, /demo-fitness.*documents:commit$/);
      const [write] = JSON.parse(init.body).writes;
      assert.match(write.update.name, /users\/owner\/(workouts|workoutPlans)\//);
      if (write.currentDocument.exists === false) {
        assert.ok(write.update.fields.id);
        if (write.update.name.includes("/workouts/")) {
          assert.equal(write.update.fields.activityType.stringValue, "strength");
          assert.equal(write.update.fields.completed.booleanValue, true);
        }
      } else {
        assert.deepEqual(write.currentDocument, { updateTime: "2026-12-07T08:00:00Z" });
        assert.deepEqual(write.updateMask, { fieldPaths: ["name"] });
      }
      return Response.json({});
    }
    queries++;
    assert.match(input, /\/demo-fitness\/databases\/\(default\)\/documents\/users\/owner:runQuery$/);
    assert.equal(init.headers.Authorization, "Bearer mock-id-token");
    const query = JSON.parse(init.body).structuredQuery;
    const [{ collectionId }] = query.from;
    assert.ok(["workouts", "workoutPlans"].includes(collectionId));
    const filters = query.where?.compositeFilter?.filters ?? (query.where ? [query.where] : []);
    const constraints = filters.filter(item => item.fieldFilter.field.fieldPath === "date").map(item => item.fieldFilter.value.stringValue);
    if (collectionId === "workouts") assert.deepEqual(filters[0].fieldFilter, {
      field: { fieldPath: "activityType" }, op: "EQUAL", value: { stringValue: "strength" },
    });
    const rows = collectionId === "workouts" ? workouts.filter(row => row.activityType === "strength" && (!constraints.length ||
      (row.date >= constraints[0] && row.date <= constraints[1]))) : [
      { id: "plan", name: "Plan", exercises: [{ ...performed, targetSets: 3, suggestedReps: 9 }] },
    ];
    if (collectionId === "workouts" && !constraints.length) assert.equal(query.limit, 25);
    return Response.json(rows.map(row => ({ document: { name: "documents/" + row.id, fields: fields(row) } })));
  };
  const bridge = (input, init) => handle(new Request(input, init), env, upstream);
  const unauthorized = await bridge(endpoint, { method: "POST" });
  assert.equal(unauthorized.status, 401);
  assert.equal(await bridge(endpoint, { method: "GET", headers: { Authorization: "Bearer " + env.WORKOUT_MCP_TOKEN } }).then(r => r.status), 405);
  assert.equal(queries, 0);

  const client = new Client({ name: "test", version: "1" });
  const transport = new StreamableHTTPClientTransport(endpoint, {
    fetch: bridge, requestInit: { headers: { Authorization: "Bearer " + env.WORKOUT_MCP_TOKEN } },
  });
  await client.connect(transport);
  try {
    const { tools } = await client.listTools();
    assert.equal(tools.length, 8);
    assert.equal(tools.filter(tool => tool.annotations.readOnlyHint).length, 4);
    assert.ok(tools.every(tool => !tool.name.includes("delete")));
    const call = (name, args = {}) => client.callTool({ name, arguments: args });
    assert.equal((await call("latest_strength_workout")).structuredContent.workout.id, "started");
    assert.equal((await call("latest_strength_workout", { finishedOnly: true })).structuredContent.workout.id, "finished");
    const { workouts: history } = (await call("strength_history", { from: "2026-11-29", to: "2026-12-07", exercise: "row" })).structuredContent;
    assert.deepEqual(history.map(item => item.id), ["started", "finished"]);
    assert.equal(history[0].exercises[0].sets[1].weightKg, null);
    assert.equal(history[1].notes, undefined);
    const { weeks } = (await call("weekly_strength_trend", { weeks: 3, asOf: "2026-12-07" })).structuredContent;
    assert.deepEqual(weeks.map(row => row.sessions), [1, 0, 1]);
    assert.deepEqual(weeks.map(row => row.recordedVolumeKg), [80, null, 80]);
    assert.equal(weeks[2].from, "2026-12-07");
    const { plans } = (await call("strength_plans")).structuredContent;
    assert.equal(plans[0].status, "planned");
    assert.equal(plans[0].exercises[0].sets, undefined);
    const start = "2026-12-07T08:00:00Z", finish = "2026-12-07T08:20:00Z";
    const record = { name: "Test", startedAt: start, finishedAt: finish, exercises: [
      { exerciseId: "row", name: "Row", sets: [{ reps: 8, weightKg: 10, performedAt: start }] },
    ] };
    assert.equal((await call("create_strength_workout", { id: "new", workout: record })).structuredContent.action, "created");
    assert.equal((await call("update_strength_workout", { id: "started", changes: { name: "Renamed" } })).structuredContent.action, "updated");
    assert.equal((await call("create_strength_plan", { id: "new", plan: { name: "Plan", exercises: [] } })).structuredContent.action, "created");
    assert.equal((await call("update_strength_plan", { id: "plan", changes: { name: "Renamed" } })).structuredContent.action, "updated");
    assert.ok((await call("update_strength_workout", { id: "started", changes: { activityType: "walking" } })).isError);
    assert.ok((await call("create_strength_plan", { id: "new", plan: { name: "Plan", exercises: record.exercises } })).isError);
    assert.ok((await call("strength_history", { from: "2026-12-07", to: "2026-12-01" })).isError);
  } finally {
    await client.close();
  }
});
