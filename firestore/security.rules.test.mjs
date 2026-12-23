// Run against the isolated demo emulator:
//   npx firebase-tools emulators:exec --only firestore --project demo-fitness \
//     "node --test firestore/*.rules.test.mjs"
import assert from 'node:assert/strict';
import { before, test } from 'node:test';

const project = process.env.GCLOUD_PROJECT || 'demo-workout-tests';
const host = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8187';
const base = `http://${host}/v1/projects/${project}/databases/(default)/documents`;

function token(uid) {
  const encode = v => Buffer.from(JSON.stringify(v)).toString('base64url');
  return `${encode({ alg: 'none', typ: 'JWT' })}.${encode({ sub: uid, user_id: uid,
    aud: project, iss: `https://securetoken.google.com/${project}`, iat: Math.floor(Date.now() / 1000),
    exp: Math.floor(Date.now() / 1000) + 3600, firebase: { sign_in_provider: 'custom', identities: {} } })}.`;
}
const fields = o => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, { stringValue: v }]));
const request = (path, uid, method = 'GET', data) => fetch(`${base}/${path}`, {
  method,
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${uid === 'owner' ? uid : token(uid)}` },
  body: data ? JSON.stringify({ fields: fields(data) }) : undefined,
});

before(async () => {
  await request('users/sec-victim', 'owner', 'PATCH', { familyId: 'sec-home' });
  await request('usage/sec-victim', 'owner', 'PATCH', { day: '2026-01-01' });
});

test('a new profile cannot arrive already inside a family', async () => {
  const response = await request('users/sec-intruder', 'sec-intruder', 'PATCH', { familyId: 'sec-home' });
  assert.equal(response.status, 403);
});
test('a new profile without a family is allowed', async () => {
  const response = await request('users/sec-new', 'sec-new', 'PATCH', { displayName: 'חדש' });
  assert.equal(response.status, 200);
});
test('usage counters are closed to clients', async () => {
  assert.equal((await request('usage/sec-victim', 'sec-victim')).status, 403);
  assert.equal((await request('usage/sec-victim', 'sec-victim', 'DELETE')).status, 403);
});
