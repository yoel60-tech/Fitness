// Run against the isolated demo emulator described in docs/WORKOUTS.md.
// No credentials or production project are used.
import assert from 'node:assert/strict';
import { before, test } from 'node:test';

const project = process.env.GCLOUD_PROJECT || 'demo-workout-tests';
const host = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8187';
const base = `http://${host}/v1/projects/${project}/databases/(default)/documents`;
function token(uid) {
  const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none', typ: 'JWT' })}.${encode({ sub: uid, user_id: uid,
    aud: project, iss: `https://securetoken.google.com/${project}`, iat: Math.floor(Date.now() / 1000),
    exp: Math.floor(Date.now() / 1000) + 3600, firebase: { sign_in_provider: 'custom', identities: {} } })}.`;
}
function value(v) {
  if (v === null) return { nullValue: null };
  if (Array.isArray(v)) return { arrayValue: { values: v.map(value) } };
  if (typeof v === 'object') return { mapValue: { fields: fields(v) } };
  if (typeof v === 'number') return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  if (typeof v === 'boolean') return { booleanValue: v };
  return { stringValue: v };
}
const fields = object => Object.fromEntries(Object.entries(object).map(([k, v]) => [k, value(v)]));
async function request(path, uid, method = 'GET', data) {
  return fetch(`${base}/${path}`, { method, headers: {
    'Content-Type': 'application/json', ...(uid ? { Authorization: `Bearer ${uid === 'owner' ? uid : token(uid)}` } : {}),
  }, body: data ? JSON.stringify({ fields: fields(data) }) : undefined });
}
const workout = id => ({ id, name: 'אימון בדיקה', startedAt: 1000, date: '2026-09-17', finishedAt: null,
  completed: false, exerciseIds: ['pull'], exercises: [{ exerciseId: 'pull', name: 'מתח',
    sets: [{ id: 's1', weightKg: null, reps: 8 }, { id: 's2', weightKg: 2.5, reps: 6 }] }] });

before(async () => {
  for (const [uid, familyId] of [['alice', 'home'], ['bob', 'home'], ['eve', 'other']]) {
    assert.equal((await request(`users/${uid}`, 'owner', 'PATCH', { familyId })).status, 200);
  }
  assert.equal((await request('users/alice/workouts/shared', 'owner', 'PATCH', workout('shared'))).status, 200);
});
test('owner can save independent weighted and bodyweight sets', async () => {
  const response = await request('users/alice/workouts/own', 'alice', 'PATCH', workout('own'));
  assert.equal(response.status, 200, await response.text());
  const stored = await (await request('users/alice/workouts/own', 'alice')).json();
  const sets = stored.fields.exercises.arrayValue.values[0].mapValue.fields.sets.arrayValue.values;
  assert.equal(sets[0].mapValue.fields.weightKg.nullValue, null);
  assert.equal(sets[1].mapValue.fields.weightKg.doubleValue, 2.5);
});
test('spouse can read but cannot modify or delete the other log', async () => {
  assert.equal((await request('users/alice/workouts/shared', 'bob')).status, 200);
  assert.equal((await request('users/alice/workouts/shared', 'bob', 'PATCH', workout('shared'))).status, 403);
  assert.equal((await request('users/alice/workouts/shared', 'bob', 'DELETE')).status, 403);
});
test('unrelated and signed-out users cannot read workouts', async () => {
  assert.equal((await request('users/alice/workouts/shared', 'eve')).status, 403);
  assert.equal((await request('users/alice/workouts/shared', null)).status, 403);
});
test('mismatched ids and malformed workout structures are rejected', async () => {
  assert.equal((await request('users/alice/workouts/wrong', 'alice', 'PATCH', workout('different'))).status, 403);
  assert.equal((await request('users/alice/workouts/bad', 'alice', 'PATCH', { ...workout('bad'), exercises: 'invalid' })).status, 403);
});
test('exercise rest time is bounded and owned', async () => {
  const data = { id: 'pull', name: 'מתח', restSeconds: 90 };
  assert.equal((await request('users/alice/strengthExercises/pull', 'alice', 'PATCH', data)).status, 200);
  assert.equal((await request('users/alice/strengthExercises/pull', 'alice', 'PATCH', { ...data, restSeconds: -1 })).status, 403);
  assert.equal((await request('users/alice/strengthExercises/pull', 'eve', 'PATCH', data)).status, 403);
});
test('plans are independent and only their owner can edit them', async () => {
  const data = { id: 'a', name: 'A', exercises: [] };
  assert.equal((await request('users/alice/workoutPlans/a', 'alice', 'PATCH', data)).status, 200);
  assert.equal((await request('users/alice/workoutPlans/a', 'bob')).status, 200);
  assert.equal((await request('users/alice/workoutPlans/a', 'bob', 'PATCH', data)).status, 403);
});
test('owner can delete a workout', async () => {
  assert.equal((await request('users/alice/workouts/delete-me', 'alice', 'PATCH', workout('delete-me'))).status, 200);
  assert.equal((await request('users/alice/workouts/delete-me', 'alice', 'DELETE')).status, 200);
});

test('each spouse has their own activity log and rotation plans even with matching ids', async () => {
  const alice = {...workout('personal'), name: 'Resistance', planId: 'a'};
  const bob = {...workout('personal'), name: 'Video workout', exercises: [], exerciseIds: [],
    activityType: 'youtube', durationMinutes: 20.5, videoUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', finishedAt: 5, completed: true};
  assert.equal((await request('users/alice/workouts/personal', 'alice', 'PATCH', alice)).status, 200);
  assert.equal((await request('users/bob/workouts/personal', 'bob', 'PATCH', bob)).status, 200);
  const first = await (await request('users/alice/workouts/personal','alice')).json();
  const second = await (await request('users/bob/workouts/personal','bob')).json();
  assert.equal(first.fields.name.stringValue,'Resistance');
  assert.equal(second.fields.durationMinutes.doubleValue,20.5);
  for (const uid of ['alice','bob']) assert.equal((await request(`users/${uid}/workoutPlans/rotation`, uid, 'PATCH',
    {id:'rotation', name:uid, exercises:[],cycleSlot:'A'})).status,200);
  assert.equal((await request('users/bob/workoutPlans/rotation','alice','PATCH',{id:'rotation',name:'wrong',exercises:[],cycleSlot:'B'})).status,403);
});
