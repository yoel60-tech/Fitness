import type { AiParse } from "./planMeal";
import { FirebaseSessionError, type FirebaseTokens } from "./oauth";

/** Error codes from securetoken that mean the session is gone for good. */
const DEAD_SESSION = new Set([
  "TOKEN_EXPIRED", "USER_DISABLED", "USER_NOT_FOUND", "INVALID_REFRESH_TOKEN", "INVALID_GRANT_TYPE", "MISSING_REFRESH_TOKEN",
]);

/**
 * Firebase refresh token -> fresh ID token (securetoken REST API).
 *
 * The Referer header is sent because a web API key is commonly restricted to
 * the app's own origins, and a server-side call carries none by itself.
 */
export async function exchangeRefreshToken(
  apiKey: string, refreshToken: string, referer: string, fetchImpl: typeof fetch = fetch,
): Promise<FirebaseTokens> {
  const res = await fetchImpl(`https://securetoken.googleapis.com/v1/token?key=${encodeURIComponent(apiKey)}`, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded", referer },
    body: new URLSearchParams({ grant_type: "refresh_token", refresh_token: refreshToken }).toString(),
    signal: AbortSignal.timeout(15_000),
  });
  const body: any = await res.json().catch(() => ({}));
  if (!res.ok) {
    const code = String(body?.error?.message ?? "").split(" ")[0];
    if (DEAD_SESSION.has(code)) throw new FirebaseSessionError(code);
    throw new Error(`securetoken ${res.status} ${code}`);
  }
  return {
    idToken: String(body.id_token),
    refreshToken: String(body.refresh_token),
    expiresInSec: Number(body.expires_in) || 3600,
    uid: String(body.user_id),
  };
}

export class ParseMealError extends Error {}

/**
 * Calls the existing parseMeal callable Cloud Function as the user. The callable
 * wire protocol is plain HTTPS: POST {data} with the caller's ID token, answer
 * {result} or {error}. parseMeal itself is untouched.
 */
export function makeParseMeal(
  project: string, idToken: string, region = "europe-west1", fetchImpl: typeof fetch = fetch,
): (text: string) => Promise<AiParse> {
  return async (text) => {
    const res = await fetchImpl(`https://${region}-${project}.cloudfunctions.net/parseMeal`, {
      method: "POST",
      headers: { "content-type": "application/json", authorization: `Bearer ${idToken}` },
      body: JSON.stringify({ data: { text } }),
      // Under the 60 s ceiling of a Hosting rewrite, so a slow parse fails cleanly.
      signal: AbortSignal.timeout(50_000),
    }).catch((e) => {
      throw new ParseMealError(e?.name === "TimeoutError" ? "פענוח הארוחה לקח יותר מדי זמן. נסה שוב." : "לא ניתן להגיע לשירות הפענוח.");
    });
    const body: any = await res.json().catch(() => ({}));
    if (!res.ok || body?.error) {
      throw new ParseMealError(String(body?.error?.message ?? "שגיאה בפענוח הארוחה. נסה שוב."));
    }
    const r = body?.result;
    if (r?.status === "needs_clarification" && typeof r.question === "string") return r as AiParse;
    if (r?.status === "parsed" && Array.isArray(r.items)) return r as AiParse;
    throw new ParseMealError("תשובה לא צפויה משירות הפענוח.");
  };
}
