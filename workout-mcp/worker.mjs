import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { WebStandardStreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/webStandardStreamableHttp.js";
import { z } from "zod";
import { writeTools } from "./write-tools.mjs";

const timezone = "Asia/Jerusalem";
const date = z.iso.date();
const ownerId = /^[A-Za-z0-9_-]{1,128}$/;
const maxRows = 2000;
const recentScan = 25;
const field = name => ({ fieldPath: name });

class WorkoutError extends Error {}

async function authorized(request, secret) {
  const token = request.headers.get("Authorization")?.match(/^Bearer ([A-Za-z0-9_-]{43})$/i)?.[1];
  if (!token || !/^[A-Za-z0-9_-]{43}$/.test(secret ?? "")) return false;
  const hashes = await Promise.all([token, secret].map(value => crypto.subtle.digest("SHA-256", new TextEncoder().encode(value))));
  const [left, right] = hashes.map(hash => new Uint8Array(hash));
  let diff = 0;
  for (let i = 0; i < left.length; i++) diff |= left[i] ^ right[i];
  return diff === 0;
}

function decode(value) {
  if ("stringValue" in value) return value.stringValue;
  if ("integerValue" in value) return Number(value.integerValue);
  if ("doubleValue" in value) return value.doubleValue;
  if ("mapValue" in value) return decodeFields(value.mapValue.fields);
  if ("arrayValue" in value) return (value.arrayValue.values ?? []).map(decode);
  return null;
}

function decodeFields(fields = {}) {
  return Object.fromEntries(Object.entries(fields).map(([name, value]) => [name, decode(value)]));
}

function encode(value) {
  if (value === null) return { nullValue: null };
  if (Array.isArray(value)) return { arrayValue: { values: value.map(encode) } };
  if (typeof value === "object") return { mapValue: { fields: encodeFields(value) } };
  if (typeof value === "boolean") return { booleanValue: value };
  if (typeof value === "string") return { stringValue: value };
  return Number.isSafeInteger(value) ? { integerValue: String(value) } : { doubleValue: value };
}

function encodeFields(fields) {
  return Object.fromEntries(Object.entries(fields).map(([key, value]) => [key, encode(value)]));
}

function source(env, fetcher) {
  const { FIREBASE_PROJECT_ID: project, WORKOUT_OWNER_UID: owner, WORKOUT_READER_UID: reader,
    FIREBASE_API_KEY: apiKey, WORKOUT_READER_REFRESH_TOKEN: refresh } = env;
  if (!/^[a-z][a-z0-9-]{4,29}$/.test(project ?? "") || !ownerId.test(owner ?? "") ||
      !ownerId.test(reader ?? "") || reader === owner || !apiKey || !refresh) {
    throw new WorkoutError("Workout data source is not configured.");
  }
  let login;
  async function token() {
    const response = await fetcher("https://securetoken.googleapis.com/v1/token?key=" + encodeURIComponent(apiKey), {
      method: "POST", body: new URLSearchParams({ grant_type: "refresh_token", refresh_token: refresh }), redirect: "error",
    });
    if (!response.ok) throw new WorkoutError("Workout reader sign-in failed.");
    const payload = await response.json();
    if (payload.user_id !== reader || !payload.id_token) throw new WorkoutError("Workout reader identity did not match.");
    return payload.id_token;
  }
  const database = "projects/" + project + "/databases/(default)";
  const documents = database + "/documents";
  const userPath = "users/" + owner;
  async function firestore(path, body) {
    return fetcher("https://firestore.googleapis.com/v1/" + path, {
      method: body ? "POST" : "GET", redirect: "error",
      headers: { Authorization: "Bearer " + await (login ??= token()), "Content-Type": "application/json" },
      body: body ? JSON.stringify(body) : undefined,
    });
  }
  async function read(collectionId, range) {
    // Fixed path, collection names and projections. No caller-supplied UID.
    const workout = collectionId === "workouts";
    const select = workout
      ? ["name", "startedAt", "date", "finishedAt", "planId", "activityType", "exercises"]
      : ["name", "cycleSlot", "exercises"];
    const structuredQuery = {
      from: [{ collectionId }],
      select: { fields: select.map(field) },
      orderBy: [{ field: field(workout ? (range ? "date" : "startedAt") : "__name__"), direction: workout ? "DESCENDING" : "ASCENDING" }],
      limit: workout && !range ? recentScan : maxRows + 1,
    };
    if (workout) {
      const strength = { fieldFilter: { field: field("activityType"), op: "EQUAL", value: { stringValue: "strength" } } };
      structuredQuery.where = range ? { compositeFilter: { op: "AND", filters: [
        strength,
        { fieldFilter: { field: field("date"), op: "GREATER_THAN_OR_EQUAL", value: { stringValue: range.from } } },
        { fieldFilter: { field: field("date"), op: "LESS_THAN_OR_EQUAL", value: { stringValue: range.to } } },
      ] } } : strength;
    }
    const response = await firestore(documents + "/" + userPath + ":runQuery", { structuredQuery });
    if (!response.ok) throw new WorkoutError("Firestore workout read failed (" + response.status + ").");
    const rows = (await response.json()).flatMap(row => row.document ? [
      { ...decodeFields(row.document.fields), id: row.document.name.split("/").at(-1) },
    ] : []);
    if (rows.length > maxRows && (range || !workout)) throw new WorkoutError("Too many source records. Request a shorter date range.");
    return rows;
  }
  async function write(tool, args) {
    const path = documents + "/" + userPath + "/" + tool.collection + "/" + args.id;
    let existing, precondition;
    if (tool.create) {
      precondition = { exists: false };
    } else {
      const current = await firestore(path);
      if (!current.ok) throw new WorkoutError("Cannot read the requested record (" + current.status + ").");
      const record = await current.json();
      if (typeof record.updateTime !== "string") throw new WorkoutError("Record version missing.");
      precondition = { updateTime: record.updateTime };
      existing = decodeFields(record.fields);
    }
    let data;
    try {
      data = tool.fields(args, existing);
    } catch (error) {
      throw new WorkoutError(error instanceof RangeError ? "Invalid workout time zone." : error.message);
    }
    const write = { update: { name: path, fields: encodeFields(data) }, currentDocument: precondition };
    if (!tool.create) write.updateMask = { fieldPaths: Object.keys(data) };
    const response = await firestore(documents + ":commit", { writes: [write] });
    if (!response.ok) {
      const code = (await response.json().catch(() => null))?.error?.status;
      if (["ABORTED", "ALREADY_EXISTS", "FAILED_PRECONDITION"].includes(code)) {
        throw new WorkoutError("Record already exists or changed. Read the latest record before retrying.");
      }
      throw new WorkoutError("Firestore workout write failed (" + response.status + ").");
    }
    return { id: args.id, action: tool.create ? "created" : "updated" };
  }
  return { read, write };
}

const number = value => typeof value === "number" && Number.isFinite(value) ? value : null;
const string = value => typeof value === "string" ? value : null;
const array = value => Array.isArray(value) ? value : [];

function logged(row) {
  if (row.activityType !== "strength") return null;
  if (number(row.startedAt) === null || !date.safeParse(row.date).success) return null;
  const exercises = array(row.exercises).flatMap(exercise => {
    const sets = array(exercise?.sets).flatMap(set => Number.isInteger(set?.reps) && set.reps > 0 ? [{
      id: string(set.id), reps: set.reps, weightKg: number(set.weightKg), performedAtMs: number(set.performedAt),
    }] : []);
    return sets.length ? [{ id: string(exercise.id), exerciseId: string(exercise.exerciseId), name: string(exercise.name), sets }] : [];
  });
  if (!exercises.length) return null;
  return {
    id: row.id, name: string(row.name), date: row.date, startedAtMs: row.startedAt,
    finishedAtMs: number(row.finishedAt), status: number(row.finishedAt) === null ? "in_progress" : "finished",
    planId: string(row.planId), exercises,
  };
}

const dayMs = 86400000;
const dateMs = value => Date.parse(value + "T00:00:00Z");
const isoDate = value => new Date(value).toISOString().slice(0, 10);
function today() {
  return new Intl.DateTimeFormat("sv-SE", { timeZone: timezone, dateStyle: "short" }).format(new Date());
}
function rangeOf(from, to, maxDays) {
  const days = (dateMs(to) - dateMs(from)) / dayMs;
  if (days < 0 || days >= maxDays) throw new WorkoutError("Use an ordered range of at most " + maxDays + " days.");
  return { from, to };
}

const inputs = {
  strength_history: z.strictObject({ from: date, to: date, exercise: z.string().trim().min(1).max(120).optional() }),
  latest_strength_workout: z.strictObject({ finishedOnly: z.boolean().optional() }),
  weekly_strength_trend: z.strictObject({ weeks: z.number().int().min(1).max(16).default(8), asOf: date.optional() }),
  strength_plans: z.strictObject({}),
};
const descriptions = {
  strength_history: "List actual logged strength sets for inclusive workout dates (up to 90 days), optionally filtered by exercise name or ID.",
  latest_strength_workout: "Find the latest strength session that contains logged sets. Optionally require a finished session.",
  weekly_strength_trend: "Count logged strength sessions, workout days, sets, reps and recorded external volume by Monday-start week. Includes empty weeks.",
  strength_plans: "List planned strength workouts and prescribed targets. These are plans only.",
};

function register(server, read, write) {
  async function history(range) {
    return (await read("workouts", range)).map(logged).filter(Boolean).sort((a, b) => b.startedAtMs - a.startedAtMs);
  }
  const handlers = {
    strength_history: async ({ from, to, exercise }) => {
      const range = rangeOf(from, to, 90);
      const needle = exercise?.normalize("NFC").toLowerCase();
      const workouts = await history(range);
      return { ...range, workouts: needle ? workouts.map(workout => ({
        ...workout, exercises: workout.exercises.filter(item => item.exerciseId === exercise ||
          item.name?.normalize("NFC").toLowerCase().includes(needle)),
      })).filter(workout => workout.exercises.length) : workouts };
    },
    latest_strength_workout: async ({ finishedOnly = false }) => {
      const rows = await read("workouts");
      const workout = rows.map(logged).find(item => item && (!finishedOnly || item.status === "finished")) ?? null;
      if (!workout && rows.length === recentScan) throw new WorkoutError("No matching workout in the most recent source records. Use a date range.");
      return { workout };
    },
    weekly_strength_trend: async ({ weeks, asOf = today() }) => {
      const end = dateMs(asOf);
      const monday = end - ((new Date(end).getUTCDay() + 6) % 7) * dayMs;
      const first = monday - (weeks - 1) * 7 * dayMs;
      const workouts = await history({ from: isoDate(first), to: asOf });
      return { timezone, asOf, weeks: Array.from({ length: weeks }, (_, index) => {
        const start = first + index * 7 * dayMs;
        const from = isoDate(start);
        const to = isoDate(Math.min(start + 6 * dayMs, end));
        const sessions = workouts.filter(workout => workout.date >= from && workout.date <= to);
        const sets = sessions.flatMap(workout => workout.exercises.flatMap(exercise => exercise.sets));
        const weighted = sets.filter(set => set.weightKg !== null);
        return {
          from, to, sessions: sessions.length, finishedSessions: sessions.filter(workout => workout.status === "finished").length,
          workoutDays: new Set(sessions.map(workout => workout.date)).size, sets: sets.length,
          reps: sets.reduce((sum, set) => sum + set.reps, 0), setsWithRecordedWeight: weighted.length,
          recordedVolumeKg: weighted.length ? weighted.reduce((sum, set) => sum + set.weightKg * set.reps, 0) : null,
        };
      }) };
    },
    strength_plans: async () => ({ plans: (await read("workoutPlans")).map(row => ({
      id: row.id, status: "planned", name: string(row.name), cycleSlot: string(row.cycleSlot),
      exercises: array(row.exercises).filter(Boolean).map(exercise => ({
        id: string(exercise.id), exerciseId: string(exercise.exerciseId), name: string(exercise.name), restSeconds: number(exercise.restSeconds), targetSets: number(exercise.targetSets),
        suggestedReps: number(exercise.suggestedReps), suggestedWeightKg: number(exercise.suggestedWeightKg),
      })),
    })) }),
  };

  for (const [name, tool] of Object.entries(writeTools)) {
    server.registerTool(name, {
      description: tool.description, inputSchema: tool.schema,
      annotations: { readOnlyHint: false, destructiveHint: !tool.create, openWorldHint: false, idempotentHint: false },
    }, async args => {
      try {
        const result = await write(tool, args);
        return { structuredContent: result, content: [{ type: "text", text: JSON.stringify(result) }] };
      } catch (error) {
        return { isError: true, content: [{ type: "text", text: error instanceof WorkoutError ? error.message : "Workout write failed." }] };
      }
    });
  }
  for (const [name, inputSchema] of Object.entries(inputs)) {
    server.registerTool(name, {
      description: descriptions[name], inputSchema,
      annotations: { readOnlyHint: true, destructiveHint: false, openWorldHint: false },
    }, async args => {
      try {
        const result = await handlers[name](args);
        return { structuredContent: result, content: [{ type: "text", text: JSON.stringify(result) }] };
      } catch (error) {
        return { isError: true, content: [{ type: "text", text: error instanceof WorkoutError ? error.message : "Workout data is unavailable." }] };
      }
    });
  }
}

export async function handle(request, env, fetcher = (input, init) => fetch(input, init)) {
  const url = new URL(request.url);
  const headers = { "Cache-Control": "no-store" };
  if (url.pathname !== "/mcp") return new Response(null, { status: 404, headers });
  if (!await authorized(request, env.WORKOUT_MCP_TOKEN)) {
    return new Response(null, { status: 401, headers: { ...headers, "WWW-Authenticate": 'Bearer realm="fitness-workouts"' } });
  }
  if (request.headers.has("Origin") && request.headers.get("Origin") !== url.origin) {
    return new Response(null, { status: 403, headers });
  }
  if (request.method !== "POST") return new Response(null, { status: 405, headers: { ...headers, Allow: "POST" } });
  const server = new McpServer({ name: "fitness-workout-reader", version: "1.0.0" });
  const transport = new WebStandardStreamableHTTPServerTransport({ enableJsonResponse: true });
  let store;
  const getStore = () => store ??= source(env, fetcher);
  register(server, (...args) => getStore().read(...args), (...args) => getStore().write(...args));
  try {
    await server.connect(transport);
    const response = await transport.handleRequest(request);
    const outputHeaders = new Headers(response.headers);
    outputHeaders.set("Cache-Control", "no-store");
    return new Response(response.body, { status: response.status, headers: outputHeaders });
  } finally {
    await server.close();
  }
}

export default { fetch: (request, env) => handle(request, env) };
