import {test} from 'node:test';
import assert from 'node:assert/strict';
import {videoId, durationSeconds} from './youtubeMetadata.ts';

test('normalizes supported video URLs and refuses arbitrary targets', () => {
  const id = 'dQw4w9WgXcQ';
  for (const url of [`https://youtu.be/${id}?si=test`, `https://youtube.com/watch?v=${id}&t=20`, `https://m.youtube.com/shorts/${id}`]) assert.equal(videoId(url),id);
  for (const url of [`https://youtube.com.evil.com/watch?v=${id}`, `https://user@youtube.com/watch?v=${id}`, 'file:///etc/passwd','https://youtube.com/playlist?list=abc']) assert.equal(videoId(url),null);
});
test('uses full API duration rather than minutes mentioned in the title', () => {
  assert.equal(durationSeconds('PT20M30S'),1230);
  assert.equal(durationSeconds('PT1H2M3S'),3723);
  assert.equal(durationSeconds('P1DT1H'),90000);
  assert.equal(durationSeconds('PT0S'),null);
  assert.equal(durationSeconds('bad'),null);
});
