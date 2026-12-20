const assert = require('node:assert/strict');
const {initializeApp} = require('firebase-admin/app');
if (!process.env.FIRESTORE_EMULATOR_HOST || !process.env.GCLOUD_PROJECT?.startsWith('demo-')) throw new Error('Demo emulator required');
initializeApp({projectId: process.env.GCLOUD_PROJECT});
process.env.YOUTUBE_API_KEY = 'test-only';
const {youtubeWorkoutMetadata} = require('./lib/youtubeWorkout');
const {getFirestore} = require('firebase-admin/firestore');
async function main() {
  await assert.rejects(youtubeWorkoutMetadata.run({data:{}}), e => e.code === 'unauthenticated');
  await assert.rejects(youtubeWorkoutMetadata.run({auth:{uid:'bob'},data:{url:'https://evil.test'}}), e => e.code === 'invalid-argument');
  await getFirestore().collection('youtubeWorkoutMetadata').doc('dQw4w9WgXcQ').delete();
  let requests = 0;
  const original = global.fetch;
  global.fetch = async url => {
    assert.ok(String(url).startsWith('https://www.googleapis.com/youtube/v3/videos?'));
    requests++;
    return {ok:true, json:async () => ({items:[{snippet:{title:'אימון גוף מלא',liveBroadcastContent:'none'},contentDetails:{duration:'PT20M30S'}}]})};
  };
  const first = await youtubeWorkoutMetadata.run({auth:{uid:'bob'},data:{url:'https://youtu.be/dQw4w9WgXcQ'}});
  assert.equal(first.title,'אימון גוף מלא');
  assert.equal(first.durationSeconds,1230);
  const second = await youtubeWorkoutMetadata.run({auth:{uid:'alice'},data:{url:'https://youtube.com/watch?v=dQw4w9WgXcQ'}});
  assert.deepEqual(second,first);
  assert.equal(requests,1);
  global.fetch = original;
  console.log('YouTube callable integration passed: auth, validation, metadata, cache.');
}
main().catch(e => {console.error(e);process.exitCode=1;});
