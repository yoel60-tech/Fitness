import { defineSecret } from 'firebase-functions/params';
import { HttpsError, onCall } from 'firebase-functions/v2/https';
import { getFirestore } from 'firebase-admin/firestore';
import { durationSeconds, videoId } from './youtubeMetadata';
import { callableOptions, spendQuota } from './usage';

const key = defineSecret('YOUTUBE_API_KEY');

export const youtubeWorkoutMetadata = onCall({...callableOptions, secrets: [key], timeoutSeconds: 30}, async request => {
  if (!request.auth?.uid) throw new HttpsError('unauthenticated', 'Sign in first');
  const id = videoId(String(request.data?.url ?? '').slice(0, 2000));
  if (!id) throw new HttpsError('invalid-argument', 'Invalid YouTube video link');
  const ref = getFirestore().collection('youtubeWorkoutMetadata').doc(id);
  const cached = (await ref.get()).data();
  if (cached && Date.now() - Number(cached.fetchedAt) < 86400000) {
    return {title: cached.title, url: cached.url, durationSeconds: cached.durationSeconds};
  }
  await spendQuota(request.auth.uid, 'video');
  const params = new URLSearchParams({part: 'snippet,contentDetails', id, key: key.value()});
  const response = await fetch('https://www.googleapis.com/youtube/v3/videos?' + params, {signal: AbortSignal.timeout(15000)});
  if (!response.ok) throw new HttpsError('unavailable', 'Video lookup unavailable');
  const data = await response.json() as {items?: Array<{snippet?: {title?: string; liveBroadcastContent?: string}; contentDetails?: {duration?: string}}>};
  const item = data.items?.[0];
  if (!item?.snippet?.title) throw new HttpsError('not-found', 'Video unavailable');
  const result = {title: item.snippet.title.slice(0, 200), url: 'https://www.youtube.com/watch?v=' + id,
    durationSeconds: item.snippet.liveBroadcastContent === 'live' || item.snippet.liveBroadcastContent === 'upcoming'
      ? null : durationSeconds(item.contentDetails?.duration ?? '')};
  await ref.set({...result, fetchedAt: Date.now()});
  return result;
});
