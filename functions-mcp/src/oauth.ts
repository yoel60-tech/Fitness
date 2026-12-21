// OAuth 2.1 authorization server for the MCP endpoint.
//
// Firebase Auth is not an OAuth server, so this is one, with Firebase doing the
// only thing it is good at here: proving who the user is (Google sign-in).
//   - authorization code + PKCE (S256 only), public clients, no client secret
//   - dynamic client registration (RFC 7591), stateless and redirect-restricted
//   - access tokens (1 h) and rotating refresh tokens, opaque and revocable
//   - tokens are bound to this resource (RFC 8707 `resource`)
// Behind each grant sits the user's Firebase refresh token, sealed at rest; it
// is exchanged for a fresh Firebase ID token on demand, and THAT token is what
// authenticates every Firestore call, so security rules apply.

import { randomUUID } from "node:crypto";
import {
  pkceMatches, randomToken, seal, sha256Hex, signClientId, unseal, verifyClientId,
} from "./crypto";
import type { Store } from "./store";
import { authorizePage, errorPage } from "./authorizePage";

export interface HttpReq {
  method: string;
  path: string;
  query: Record<string, string | undefined>;
  body: any;
  headers: Record<string, string | undefined>;
}
export interface HttpRes {
  status: number;
  headers?: Record<string, string>;
  json?: unknown;
  html?: string;
  empty?: boolean;
}

export interface VerifiedUser {
  uid: string;
  email?: string;
  signInProvider?: string;
  authTimeSec: number;
}

export interface FirebaseTokens { idToken: string; refreshToken: string; expiresInSec: number; uid: string }

export interface OAuthConfig {
  baseUrl: string;
  project: string;
  webApiKey: string;
  secret: string;
  store: Store;
  now: () => number;
  verifyIdToken: (idToken: string) => Promise<VerifiedUser>;
  userHasProfile: (uid: string) => Promise<boolean>;
  exchangeRefresh: (refreshToken: string) => Promise<FirebaseTokens>;
  /** Empty = any Google account that already has a profile in the app. */
  allowedEmails: string[];
  extraRedirects: string[];
}

export const ACCESS_TTL_S = 3600;
export const REFRESH_TTL_S = 60 * 24 * 3600;
const CODE_TTL_MS = 5 * 60_000;
const REFRESH_REUSE_GRACE_MS = 60_000;
const LOGIN_FRESH_S = 10 * 60;
export const SCOPE = "nutrition";

export const resourceUrl = (c: { baseUrl: string }): string => `${c.baseUrl}/mcp`;

/** Claude's connector callbacks, plus loopback for local tools. */
export function redirectAllowed(uri: string, extra: string[]): boolean {
  if (extra.includes(uri)) return true;
  let u: URL;
  try { u = new URL(uri); } catch { return false; }
  if (u.hash) return false;
  if (u.protocol === "https:" && (u.host === "claude.ai" || u.host === "claude.com") && u.pathname === "/api/mcp/auth_callback") return true;
  if (u.protocol === "http:" && (u.hostname === "localhost" || u.hostname === "127.0.0.1" || u.hostname === "[::1]")) return true;
  return false;
}

const NO_STORE = { "cache-control": "no-store", pragma: "no-cache" };
const oauthError = (status: number, error: string, description?: string): HttpRes => ({
  status, headers: NO_STORE, json: { error, ...(description ? { error_description: description } : {}) },
});

export const sameResource = (given: string | undefined, c: { baseUrl: string }): boolean =>
  !given || given.replace(/\/+$/, "") === resourceUrl(c);

function withParams(uri: string, params: Record<string, string | undefined>): string {
  const u = new URL(uri);
  for (const [k, v] of Object.entries(params)) if (v !== undefined) u.searchParams.set(k, v);
  return u.toString();
}

const first = (v: unknown): string | undefined => (typeof v === "string" ? v : undefined);

export function metadataProtectedResource(c: OAuthConfig): unknown {
  return {
    resource: resourceUrl(c),
    authorization_servers: [c.baseUrl],
    bearer_methods_supported: ["header"],
    scopes_supported: [SCOPE],
    resource_name: "Fitness nutrition tracker",
  };
}

export function metadataAuthorizationServer(c: OAuthConfig): unknown {
  return {
    issuer: c.baseUrl,
    authorization_endpoint: `${c.baseUrl}/authorize`,
    token_endpoint: `${c.baseUrl}/token`,
    registration_endpoint: `${c.baseUrl}/register`,
    revocation_endpoint: `${c.baseUrl}/revoke`,
    response_types_supported: ["code"],
    grant_types_supported: ["authorization_code", "refresh_token"],
    code_challenge_methods_supported: ["S256"],
    token_endpoint_auth_methods_supported: ["none"],
    scopes_supported: [SCOPE],
  };
}

export async function handleOAuth(req: HttpReq, c: OAuthConfig): Promise<HttpRes | null> {
  const { method, path } = req;

  if (method === "GET" && path.startsWith("/.well-known/oauth-protected-resource")) {
    return { status: 200, headers: { "cache-control": "public, max-age=300" }, json: metadataProtectedResource(c) };
  }
  if (method === "GET" && path.startsWith("/.well-known/oauth-authorization-server")) {
    return { status: 200, headers: { "cache-control": "public, max-age=300" }, json: metadataAuthorizationServer(c) };
  }
  if (path === "/register" && method === "POST") return register(req, c);
  if (path === "/authorize" && method === "GET") return authorize(req, c);
  if (path === "/authorize/complete" && method === "POST") return complete(req, c);
  if (path === "/token" && method === "POST") return token(req, c);
  if (path === "/revoke" && method === "POST") return revoke(req, c);
  return null;
}

// ---- registration ----

function register(req: HttpReq, c: OAuthConfig): HttpRes {
  const b = req.body ?? {};
  const uris: unknown = b.redirect_uris;
  if (!Array.isArray(uris) || uris.length === 0 || uris.length > 5 || !uris.every((u) => typeof u === "string")) {
    return oauthError(400, "invalid_redirect_uri", "redirect_uris must be a list of 1 to 5 URIs");
  }
  if (!uris.every((u: string) => redirectAllowed(u, c.extraRedirects))) {
    return oauthError(400, "invalid_redirect_uri", "this redirect URI is not allowed for this server");
  }
  const method = b.token_endpoint_auth_method;
  if (method !== undefined && method !== "none") {
    return oauthError(400, "invalid_client_metadata", "only public clients (token_endpoint_auth_method=none) are supported");
  }
  const name = (first(b.client_name) ?? "MCP client").replace(/[\u0000-\u001f]/g, "").slice(0, 80) || "MCP client";
  return {
    status: 201,
    headers: NO_STORE,
    json: {
      client_id: signClientId(c.secret, { name, redirectUris: uris as string[] }),
      client_name: name,
      redirect_uris: uris,
      grant_types: ["authorization_code", "refresh_token"],
      response_types: ["code"],
      token_endpoint_auth_method: "none",
      client_id_issued_at: Math.floor(c.now() / 1000),
    },
  };
}

// ---- authorization ----

interface AuthRequest {
  client_id: string; redirect_uri: string; code_challenge: string;
  state: string; scope: string; resource: string;
}

/** Everything that must hold before we trust a redirect_uri enough to bounce to it. */
function checkClient(clientId: string | undefined, redirectUri: string | undefined, c: OAuthConfig) {
  const info = clientId ? verifyClientId(c.secret, clientId) : null;
  if (!info) return { error: "unknown client" as const };
  if (!redirectUri || !info.redirectUris.includes(redirectUri) || !redirectAllowed(redirectUri, c.extraRedirects)) {
    return { error: "redirect_uri is not registered for this client" as const };
  }
  return { info };
}

function authorize(req: HttpReq, c: OAuthConfig): HttpRes {
  const q = req.query;
  const page = (status: number, html: string): HttpRes => ({
    status, html, headers: { ...NO_STORE, ...PAGE_HEADERS },
  });

  const checked = checkClient(q.client_id, q.redirect_uri, c);
  if ("error" in checked) return page(400, errorPage("הבקשה אינה תקינה: " + checked.error));

  const redirectError = (error: string, description: string): HttpRes => ({
    status: 302, headers: { location: withParams(q.redirect_uri!, { error, error_description: description, state: q.state }), ...NO_STORE },
  });

  if (q.response_type !== "code") return redirectError("unsupported_response_type", "response_type must be code");
  if (!q.code_challenge || q.code_challenge_method !== "S256" || !/^[A-Za-z0-9\-._~]{43,128}$/.test(q.code_challenge)) {
    return redirectError("invalid_request", "PKCE with code_challenge_method=S256 is required");
  }
  if (!sameResource(q.resource, c)) return redirectError("invalid_target", "unknown resource");

  const request: AuthRequest = {
    client_id: q.client_id!, redirect_uri: q.redirect_uri!, code_challenge: q.code_challenge,
    state: q.state ?? "", scope: SCOPE, resource: resourceUrl(c),
  };
  return page(200, authorizePage({
    firebase: { apiKey: c.webApiKey, authDomain: `${c.project}.firebaseapp.com`, projectId: c.project },
    request,
    clientName: checked.info.name,
    redirectHost: new URL(request.redirect_uri).host,
  }));
}

const PAGE_HEADERS = {
  "content-security-policy": "frame-ancestors 'none'; base-uri 'none'; object-src 'none'; form-action 'self'",
  "x-frame-options": "DENY",
  "referrer-policy": "no-referrer",
  "x-content-type-options": "nosniff",
};

async function complete(req: HttpReq, c: OAuthConfig): Promise<HttpRes> {
  const b = req.body ?? {};
  const checked = checkClient(first(b.client_id), first(b.redirect_uri), c);
  if ("error" in checked) return oauthError(400, "invalid_request", checked.error);
  const redirectUri = b.redirect_uri as string;
  const state = first(b.state) || undefined;

  if (b.decision === "deny") {
    return { status: 200, headers: NO_STORE, json: { redirect: withParams(redirectUri, { error: "access_denied", state }) } };
  }
  const challenge = first(b.code_challenge);
  if (b.decision !== "allow" || !challenge || !/^[A-Za-z0-9\-._~]{43,128}$/.test(challenge)) {
    return oauthError(400, "invalid_request", "בקשה לא תקינה.");
  }
  if (!sameResource(first(b.resource), c)) return oauthError(400, "invalid_target", "unknown resource");

  const idToken = first(b.idToken);
  const refreshToken = first(b.refreshToken);
  if (!idToken || !refreshToken) return oauthError(400, "invalid_request", "ההתחברות חסרה.");

  let user: VerifiedUser;
  try {
    user = await c.verifyIdToken(idToken);
  } catch {
    return oauthError(401, "access_denied", "ההתחברות לא אומתה. נסה שוב.");
  }
  if (user.signInProvider !== "google.com") return oauthError(403, "access_denied", "יש להתחבר עם Google.");
  if (c.now() / 1000 - user.authTimeSec > LOGIN_FRESH_S) return oauthError(401, "access_denied", "ההתחברות ישנה מדי. התחבר שוב.");
  if (c.allowedEmails.length > 0 && !(user.email && c.allowedEmails.includes(user.email.toLowerCase()))) {
    return oauthError(403, "access_denied", "החשבון הזה לא מורשה לחיבור.");
  }
  if (!(await c.userHasProfile(user.uid))) {
    return oauthError(403, "access_denied", "לחשבון הזה אין נתונים באפליקציה. התחבר באפליקציה עם Google ואז נסה שוב.");
  }

  // The refresh token must be real, and must belong to the user just verified.
  let tokens: FirebaseTokens;
  try {
    tokens = await c.exchangeRefresh(refreshToken);
  } catch {
    return oauthError(502, "server_error", "לא ניתן היה לאמת את ההתחברות מול Firebase.");
  }
  if (tokens.uid !== user.uid) return oauthError(401, "access_denied", "ההתחברות לא תואמת.");

  const code = randomToken();
  await c.store.putCode(sha256Hex(code), {
    clientId: b.client_id, redirectUri, codeChallenge: challenge, resource: resourceUrl(c), scope: SCOPE,
    uid: user.uid,
    sealedFirebaseRefresh: seal(c.secret, tokens.refreshToken, `code:${user.uid}`),
    expiresAt: c.now() + CODE_TTL_MS,
  });
  return { status: 200, headers: NO_STORE, json: { redirect: withParams(redirectUri, { code, state }) } };
}

// ---- tokens ----

async function issue(c: OAuthConfig, grantId: string): Promise<unknown> {
  const access = randomToken();
  const refresh = randomToken();
  await Promise.all([
    c.store.putToken(sha256Hex(access), { type: "access", grantId, expiresAt: c.now() + ACCESS_TTL_S * 1000 }),
    c.store.putToken(sha256Hex(refresh), { type: "refresh", grantId, expiresAt: c.now() + REFRESH_TTL_S * 1000 }),
  ]);
  return { access_token: access, token_type: "Bearer", expires_in: ACCESS_TTL_S, refresh_token: refresh, scope: SCOPE };
}

async function token(req: HttpReq, c: OAuthConfig): Promise<HttpRes> {
  const b = req.body ?? {};
  const grantType = first(b.grant_type);

  if (grantType === "authorization_code") {
    const code = first(b.code);
    const verifier = first(b.code_verifier);
    if (!code || !verifier) return oauthError(400, "invalid_request", "code and code_verifier are required");
    const rec = await c.store.takeCode(sha256Hex(code));
    if (!rec || rec.expiresAt < c.now()) return oauthError(400, "invalid_grant", "invalid or expired code");
    if (first(b.client_id) !== rec.clientId || first(b.redirect_uri) !== rec.redirectUri) {
      return oauthError(400, "invalid_grant", "client or redirect_uri mismatch");
    }
    if (!pkceMatches(verifier, rec.codeChallenge)) return oauthError(400, "invalid_grant", "PKCE verification failed");
    if (!sameResource(first(b.resource), c)) return oauthError(400, "invalid_target", "unknown resource");

    const grantId = randomUUID();
    await c.store.putGrant(grantId, {
      uid: rec.uid, clientId: rec.clientId,
      // Re-sealed under the grant, so the code's binding does not follow it.
      sealedFirebaseRefresh: seal(c.secret, unseal(c.secret, rec.sealedFirebaseRefresh, `code:${rec.uid}`), `grant:${grantId}`),
      createdAt: c.now(), revoked: false,
    });
    return { status: 200, headers: NO_STORE, json: await issue(c, grantId) };
  }

  if (grantType === "refresh_token") {
    const presented = first(b.refresh_token);
    if (!presented) return oauthError(400, "invalid_request", "refresh_token is required");
    const hash = sha256Hex(presented);
    const rec = await c.store.getToken(hash);
    if (!rec || rec.type !== "refresh" || rec.expiresAt < c.now()) return oauthError(400, "invalid_grant", "invalid refresh token");
    const grant = await c.store.getGrant(rec.grantId);
    if (!grant || grant.revoked) return oauthError(400, "invalid_grant", "grant revoked");
    if (first(b.client_id) && first(b.client_id) !== grant.clientId) return oauthError(400, "invalid_grant", "client mismatch");

    if (rec.rotatedAt !== undefined) {
      // Already exchanged. Within a short grace it is a retry (a lost response, a
      // second tab); later than that it is a replay of a leaked token, so the
      // whole grant goes.
      if (c.now() - rec.rotatedAt > REFRESH_REUSE_GRACE_MS) {
        await c.store.revokeGrant(rec.grantId);
        return oauthError(400, "invalid_grant", "refresh token reuse detected; grant revoked");
      }
    } else {
      await c.store.markRotated(hash, c.now());
    }
    return { status: 200, headers: NO_STORE, json: await issue(c, rec.grantId) };
  }

  return oauthError(400, "unsupported_grant_type", "grant_type must be authorization_code or refresh_token");
}

async function revoke(req: HttpReq, c: OAuthConfig): Promise<HttpRes> {
  const t = first(req.body?.token);
  if (t) {
    const rec = await c.store.getToken(sha256Hex(t));
    // Revoking either token ends the whole grant: they share one Firebase session.
    if (rec) await c.store.revokeGrant(rec.grantId);
  }
  // RFC 7009: answer 200 whether or not the token was known.
  return { status: 200, headers: NO_STORE, json: {} };
}

// ---- authenticating an MCP request ----

export interface Authenticated { grantId: string; uid: string; firebaseIdToken: string }

const idTokenCache = new Map<string, { idToken: string; exp: number }>();

/** Resolves a bearer token to a user and a live Firebase ID token for them. */
export async function authenticate(bearer: string | undefined, c: OAuthConfig): Promise<Authenticated | null> {
  if (!bearer) return null;
  const rec = await c.store.getToken(sha256Hex(bearer));
  if (!rec || rec.type !== "access" || rec.expiresAt < c.now()) return null;
  const grant = await c.store.getGrant(rec.grantId);
  if (!grant || grant.revoked) return null;

  const cached = idTokenCache.get(rec.grantId);
  if (cached && cached.exp > c.now() + 60_000) {
    return { grantId: rec.grantId, uid: grant.uid, firebaseIdToken: cached.idToken };
  }

  let tokens: FirebaseTokens;
  try {
    tokens = await c.exchangeRefresh(unseal(c.secret, grant.sealedFirebaseRefresh, `grant:${rec.grantId}`));
  } catch (e) {
    // The user's Firebase session is gone (account disabled, sessions revoked):
    // the grant cannot work any more, so end it instead of failing every call.
    if (e instanceof FirebaseSessionError) await c.store.revokeGrant(rec.grantId);
    return null;
  }
  if (tokens.uid !== grant.uid) return null;
  if (tokens.refreshToken !== unseal(c.secret, grant.sealedFirebaseRefresh, `grant:${rec.grantId}`)) {
    await c.store.putGrant(rec.grantId, {
      ...grant, sealedFirebaseRefresh: seal(c.secret, tokens.refreshToken, `grant:${rec.grantId}`),
    });
  }
  idTokenCache.set(rec.grantId, { idToken: tokens.idToken, exp: c.now() + tokens.expiresInSec * 1000 });
  return { grantId: rec.grantId, uid: grant.uid, firebaseIdToken: tokens.idToken };
}

/** The Firebase refresh token was rejected for good (not a transient failure). */
export class FirebaseSessionError extends Error {}

export function wwwAuthenticate(c: { baseUrl: string }, error?: string): string {
  return `Bearer resource_metadata="${c.baseUrl}/.well-known/oauth-protected-resource"` +
    (error ? `, error="${error}"` : "");
}
