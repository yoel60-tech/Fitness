import { z } from "zod";

const id = z.string().regex(/^[A-Za-z0-9_-]{1,128}$/);
const name = z.string().trim().min(1).max(160);
const time = z.iso.datetime({ offset: true });
const reps = z.number().int().min(1).max(10000);
const weight = z.number().positive().max(10000).nullable();
const exercise = {
  id: id.optional(), exerciseId: id, name, restSeconds: z.number().int().min(0).max(1800).default(120),
  suggestedWeightKg: weight.default(null), suggestedReps: reps.nullable().default(null),
  targetSets: z.number().int().min(1).max(100).default(3),
};
const set = z.strictObject({ id: id.optional(), reps, weightKg: weight, performedAt: time });
const performed = z.array(z.strictObject({ ...exercise, sets: z.array(set).max(40) })).max(30)
  .refine(items => items.some(item => item.sets.length), "At least one recorded set is required.");
const prescription = z.array(z.strictObject(exercise)).max(30);
const workout = z.strictObject({ name, startedAt: time, finishedAt: time.nullable(), exercises: performed });
const plan = z.strictObject({ name, exercises: prescription });
const patch = schema => schema.partial().refine(fields => Object.keys(fields).length > 0, "Provide a change.");

function nested(items, planned) {
  const entryIds = new Set();
  const setIds = new Set();
  function unique(given, used) {
    const value = given ?? crypto.randomUUID();
    if (used.has(value)) throw new Error("Exercise row and set IDs must be unique within a record.");
    used.add(value);
    return value;
  }
  return items.map(item => ({
    ...item, id: unique(item.id, entryIds),
    sets: planned ? [] : item.sets.map(record => ({
      ...record, id: unique(record.id, setIds), performedAt: Date.parse(record.performedAt),
    })),
  }));
}

function workoutFields(input, existing = {}) {
  const fields = {};
  const started = input.startedAt === undefined ? existing.startedAt : Date.parse(input.startedAt);
  const finished = input.finishedAt === undefined ? (existing.finishedAt ?? null) :
    input.finishedAt === null ? null : Date.parse(input.finishedAt);
  if (!Number.isSafeInteger(started) || (finished !== null && (!Number.isSafeInteger(finished) || finished < started))) {
    throw new Error("The start and finish times are inconsistent.");
  }
  if (input.name !== undefined) fields.name = input.name;
  if (input.startedAt !== undefined) {
    fields.startedAt = started;
    fields.date = new Intl.DateTimeFormat("sv-SE", {
      timeZone: existing.zoneId ?? "Asia/Jerusalem", dateStyle: "short",
    }).format(new Date(started));
  }
  if (input.finishedAt !== undefined) {
    fields.finishedAt = finished;
    fields.completed = finished !== null;
  }
  if (input.exercises !== undefined) {
    fields.exercises = nested(input.exercises, false);
    fields.exerciseIds = [...new Set(fields.exercises.filter(item => item.sets.length).map(item => item.exerciseId))];
  }
  return fields;
}

function planFields(input) {
  return { ...(input.name !== undefined && { name: input.name }),
    ...(input.exercises !== undefined && { exercises: nested(input.exercises, true) }) };
}

export const writeTools = {
  create_strength_workout: {
    schema: z.strictObject({ id, workout }),
    description: "Create one strength workout with user-reported performed sets. Supply a new stable ID and reuse it on retry.",
    collection: "workouts", create: true,
    fields: ({ id, workout }) => ({ id, activityType: "strength", zoneId: "Asia/Jerusalem", ...workoutFields(workout) }),
  },
  update_strength_workout: {
    schema: z.strictObject({ id, changes: patch(workout) }),
    description: "Update specified fields on one strength workout. Supplying exercises replaces the exercise/set list.",
    collection: "workouts", create: false,
    fields: ({ changes }, existing) => workoutFields(changes, existing),
  },
  create_strength_plan: {
    schema: z.strictObject({ id, plan }),
    description: "Create a new strength prescription. Supply a new stable ID and reuse it on retry.",
    collection: "workoutPlans", create: true,
    fields: ({ id, plan }) => ({ id, cycleSlot: null, ...planFields(plan) }),
  },
  update_strength_plan: {
    schema: z.strictObject({ id, changes: patch(plan) }),
    description: "Update the name or exercise prescriptions of a plan. Supplying exercises replaces the list.",
    collection: "workoutPlans", create: false,
    fields: ({ changes }) => planFields(changes),
  },
};
