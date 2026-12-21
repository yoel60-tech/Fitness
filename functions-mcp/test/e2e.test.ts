import { after, before, test } from "node:test";
import assert from "node:assert/strict";
import { createHash, randomBytes } from "node:crypto";
import { createServer, type Server } from "node:http";
import type { AddressInfo } from "node:net";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StreamableHTTPClientTransport } from "@modelcontextprotocol/sdk/client/streamableHttp.js";
import { createHandler } from "../src/app";
import { FirebaseSessionError, type OAuthConfig, type VerifiedUser } from "../src/oauth";
import type { AiParse } from "../src/planMeal";
import { FakeFirestore } from "./fakeFirestore";

const SECRET = "test-secret-test-secret-test-secret";
const REDIRECT = "https://claude.ai/api/mcp/auth_callback";

const fs = new FakeFirestore();
let app: Server;
let base = "";
let now = Date.parse("2026-12-21T08:00:00Z"); // 10:00 in Israel
const aiCalls: string[] = [];
let aiAnswer: AiParse = { status: "parsed", notes: "", low_confidence: false, items: [] };

/** What the fake Firebase knows: id tokens, refresh tokens, who is who. */
const users: Record<string, { uid: string; email: string; provider: string }> = {
  "idtoken-alice": { uid: "alice", email: "alice@example.com", provider: "google.com" },
  "idtoken-bob": { uid: "bob", email: "bob@example.com", provider: "google.com" },
  "idtoken-pw": { uid: "alice", email: "alice@example.com", provider: "password" },
};
let authTimeOffset = 0;
const sessionDead = new Set<string>();
let refreshCalls = 0;

const fakeFetch: typeof fetch = async (input, init) => {
  const url = String(input);
  if (url.includes("cloudfunctions.net/parseMeal")) {
    const body = JSON.parse(String(init?.body));
    aiCalls.push(body.data.text);
    assert.match(String((init?.headers as any).authorization), /^Bearer idtoken-for-/);
    return new Response(JSON.stringify({ result: aiAnswer }), { status: 200 });
  }
  return fetch(input, init);
};

function config(): OAuthConfig {
  return {
    baseUrl: base,
    project: "test-project",
    webApiKey: "web-key",
    secret: SECRET,
    now: () => now,
    verifyIdToken: async (t): Promise<VerifiedUser> => {
      const u = users[t];
      if (!u) throw new Error("bad token");
      return { uid: u.uid, email: u.email, signInProvider: u.provider, authTimeSec: Math.floor(now / 1000) - authTimeOffset };
    },
    userHasProfile: async (uid) => fs.docs.has(`users/${uid}`),
    exchangeRefresh: async (rt) => {
      refreshCalls++;
      if (sessionDead.has(rt)) throw new FirebaseSessionError("TOKEN_EXPIRED");
      const uid = rt.split("-")[1];
      const idToken = `idtoken-for-${uid}-${refreshCalls}`;
      fs.tokens.set(idToken, uid);
      return { idToken, refreshToken: rt, expiresInSec: 3600, uid };
    },
    allowedEmails: [],
    extraRedirects: [],
  };
}

before(async () => {
  await fs.start();
  const handler = createHandler({
    oauth: config, timezone: () => "Asia/Jerusalem", fetchImpl: fakeFetch, firestoreHost: fs.url,
  });
  app = createServer(async (req, res) => {
    const chunks: Buffer[] = [];
    for await (const c of req) chunks.push(c as Buffer);
    const raw = Buffer.concat(chunks).toString();
    const ct = req.headers["content-type"] ?? "";
    (req as any).body = !raw ? undefined : ct.includes("json") ? JSON.parse(raw) : Object.fromEntries(new URLSearchParams(raw));
    await handler(req as any, res);
  });
  await new Promise<void>((r) => app.listen(0, "127.0.0.1", r));
  base = `http://127.0.0.1:${(app.address() as AddressInfo).port}`;

  fs.seed("users/alice", { displayName: "אליס", familyId: "fam1", dailyCalorieGoal: 2000, dailyProteinGoal: 120, weightKg: 70 });
  fs.seed("users/bob", { displayName: "בוב", familyId: "fam2" });
  const item = (name: string, calories: number, proteinG: number, qty: number, unit: string, extra = {}) =>
    ({ ownerId: "alice", name, calories, proteinG, defaultQuantity: qty, defaultUnit: unit, useCount: 0, ...extra });
  fs.seed("families/fam1/savedItems/egg", item("ביצה", 70, 6, 1, "יחידה", { carbsG: 0.5, fatG: 5, fiberG: 0 }));
  fs.seed("families/fam1/savedItems/avo", item("אבוקדו", 240, 3, 1, "יחידה"));
  fs.seed("families/fam1/savedItems/c5", item("קוטג' 5%", 110, 12, 1, "גביע"));
  fs.seed("families/fam1/savedItems/c3", item("קוטג' 3%", 90, 12, 1, "גביע"));
  fs.seed("families/fam1/savedMeals/shake", item("שייק חלבון", 250, 30, 1, "מנה"));
});

after(async () => {
  await fs.stop();
  await new Promise((r) => app.close(r));
});

// ---- helpers ----

const b64u = (b: Buffer) => b.toString("base64url");
function pkce() {
  const verifier = b64u(randomBytes(32));
  return { verifier, challenge: b64u(createHash("sha256").update(verifier).digest()) };
}
async function post(path: string, body: unknown, form = false) {
  return fetch(base + path, {
    method: "POST",
    headers: { "content-type": form ? "application/x-www-form-urlencoded" : "application/json" },
    body: form ? new URLSearchParams(body as any).toString() : JSON.stringify(body),
  });
}

async function register(redirect = REDIRECT) {
  const r = await post("/register", { client_name: "Claude", redirect_uris: [redirect], token_endpoint_auth_method: "none" });
  return { status: r.status, json: (await r.json()) as any };
}

/** The whole dance, minus the browser: returns tokens. */
let sessions = 0;
async function connect(idToken = "idtoken-alice", refresh = `refresh-alice-s${++sessions}`) {
  const reg = await register();
  const { verifier, challenge } = pkce();
  const params = new URLSearchParams({
    response_type: "code", client_id: reg.json.client_id, redirect_uri: REDIRECT, code_challenge: challenge,
    code_challenge_method: "S256", state: "st8", resource: `${base}/mcp`,
  });
  const page = await fetch(`${base}/authorize?${params}`);
  assert.equal(page.status, 200);
  const done = await post("/authorize/complete", {
    client_id: reg.json.client_id, redirect_uri: REDIRECT, code_challenge: challenge, state: "st8",
    scope: "nutrition", resource: `${base}/mcp`, decision: "allow", idToken, refreshToken: refresh,
  });
  const out = (await done.json()) as any;
  if (!done.ok) return { failed: out, status: done.status };
  const redirect = new URL(out.redirect);
  assert.equal(redirect.origin + redirect.pathname, REDIRECT);
  assert.equal(redirect.searchParams.get("state"), "st8");
  const code = redirect.searchParams.get("code")!;
  const tok = await post("/token", { grant_type: "authorization_code", code, redirect_uri: REDIRECT, client_id: reg.json.client_id, code_verifier: verifier }, true);
  return { tokens: (await tok.json()) as any, client_id: reg.json.client_id, code, verifier, status: tok.status };
}

async function mcpClient(accessToken: string) {
  const client = new Client({ name: "test", version: "1" });
  await client.connect(new StreamableHTTPClientTransport(new URL(`${base}/mcp`), {
    requestInit: { headers: { authorization: `Bearer ${accessToken}` } },
  }));
  return client;
}

async function call(client: Client, name: string, args: Record<string, unknown>) {
  const r: any = await client.callTool({ name, arguments: args });
  const text = r.content[0].text as string;
  return { isError: !!r.isError, json: JSON.parse(text) as any };
}

// ---- OAuth ----

test("discovery documents and the 401 challenge point at each other", async () => {
  const prm = (await (await fetch(`${base}/.well-known/oauth-protected-resource`)).json()) as any;
  assert.equal(prm.resource, `${base}/mcp`);
  assert.deepEqual(prm.authorization_servers, [base]);
  const asm = (await (await fetch(`${base}/.well-known/oauth-authorization-server`)).json()) as any;
  assert.deepEqual(asm.code_challenge_methods_supported, ["S256"]);
  assert.equal(asm.authorization_endpoint, `${base}/authorize`);
  assert.equal(asm.registration_endpoint, `${base}/register`);

  const res = await fetch(`${base}/mcp`, {
    method: "POST", headers: { "content-type": "application/json", accept: "application/json, text/event-stream" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "tools/list" }),
  });
  assert.equal(res.status, 401);
  assert.match(res.headers.get("www-authenticate")!, /resource_metadata="[^"]+\/\.well-known\/oauth-protected-resource"/);
});

test("registration only accepts Claude's callbacks and loopback", async () => {
  assert.equal((await register(REDIRECT)).status, 201);
  assert.equal((await register("https://claude.com/api/mcp/auth_callback")).status, 201);
  assert.equal((await register("http://localhost:6274/oauth/callback")).status, 201);
  assert.equal((await register("https://evil.example/cb")).status, 400);
  assert.equal((await register("http://evil.example/api/mcp/auth_callback")).status, 400);
});

test("authorize refuses an unregistered redirect_uri without redirecting to it", async () => {
  const reg = await register();
  const { challenge } = pkce();
  const res = await fetch(`${base}/authorize?` + new URLSearchParams({
    response_type: "code", client_id: reg.json.client_id, redirect_uri: "https://evil.example/cb",
    code_challenge: challenge, code_challenge_method: "S256",
  }), { redirect: "manual" });
  assert.equal(res.status, 400);
  assert.equal(res.headers.get("location"), null);
  // A forged client id is no better.
  const forged = await fetch(`${base}/authorize?` + new URLSearchParams({
    response_type: "code", client_id: reg.json.client_id.replace(/.$/, "A"), redirect_uri: REDIRECT,
    code_challenge: challenge, code_challenge_method: "S256",
  }));
  assert.equal(forged.status, 400);
});

test("authorize requires PKCE S256", async () => {
  const reg = await register();
  const res = await fetch(`${base}/authorize?` + new URLSearchParams({
    response_type: "code", client_id: reg.json.client_id, redirect_uri: REDIRECT, state: "s",
  }), { redirect: "manual" });
  assert.equal(res.status, 302);
  assert.match(res.headers.get("location")!, /error=invalid_request/);
  assert.match(res.headers.get("location")!, /state=s/);
});

test("the consent page is framed-denied and carries the request as inert data", async () => {
  const reg = await register();
  const { challenge } = pkce();
  const res = await fetch(`${base}/authorize?` + new URLSearchParams({
    response_type: "code", client_id: reg.json.client_id, redirect_uri: REDIRECT, code_challenge: challenge,
    code_challenge_method: "S256", state: `</script><script>alert(1)</script>`,
  }));
  const html = await res.text();
  assert.match(res.headers.get("content-security-policy")!, /frame-ancestors 'none'/);
  assert.equal(res.headers.get("cache-control"), "no-store");
  assert.ok(!html.includes("<script>alert(1)"), "state must not break out of the JSON block");
  assert.match(html, /signInWithPopup/);
});

test("full flow: code + PKCE -> tokens; the code works once; wrong verifier fails", async () => {
  const ok = await connect();
  assert.equal(ok.status, 200);
  assert.equal(ok.tokens.token_type, "Bearer");
  assert.ok(ok.tokens.access_token && ok.tokens.refresh_token);

  // Replaying the used code.
  const again = await post("/token", { grant_type: "authorization_code", code: ok.code, redirect_uri: REDIRECT, client_id: ok.client_id, code_verifier: ok.verifier }, true);
  assert.equal(again.status, 400);
  assert.equal(((await again.json()) as any).error, "invalid_grant");

  // A fresh code with the wrong verifier.
  const reg = await register();
  const { challenge } = pkce();
  const done = await post("/authorize/complete", {
    client_id: reg.json.client_id, redirect_uri: REDIRECT, code_challenge: challenge, decision: "allow",
    idToken: "idtoken-alice", refreshToken: "refresh-alice",
  });
  const code = new URL(((await done.json()) as any).redirect).searchParams.get("code")!;
  const bad = await post("/token", { grant_type: "authorization_code", code, redirect_uri: REDIRECT, client_id: reg.json.client_id, code_verifier: pkce().verifier }, true);
  assert.equal(((await bad.json()) as any).error, "invalid_grant");
});

test("sign-in must be Google, fresh, an existing profile, and the refresh token the same user's", async () => {
  const notGoogle = await connect("idtoken-pw", "refresh-alice");
  assert.equal((notGoogle as any).failed.error, "access_denied");

  authTimeOffset = 3600;
  const stale = await connect();
  assert.equal((stale as any).failed.error, "access_denied");
  authTimeOffset = 0;

  users["idtoken-ghost"] = { uid: "ghost", email: "g@example.com", provider: "google.com" };
  assert.equal(((await connect("idtoken-ghost", "refresh-ghost")) as any).status, 403); // no users/ghost doc

  const mismatch = await connect("idtoken-alice", "refresh-bob");
  assert.equal((mismatch as any).failed.error, "access_denied");
});

test("deny redirects with access_denied and issues nothing", async () => {
  const reg = await register();
  const done = await post("/authorize/complete", { client_id: reg.json.client_id, redirect_uri: REDIRECT, decision: "deny", state: "x" });
  const url = new URL(((await done.json()) as any).redirect);
  assert.equal(url.searchParams.get("error"), "access_denied");
  assert.equal(url.searchParams.get("code"), null);
});

test("refresh issues a new pair; a tampered or foreign token is refused", async () => {
  const c: any = await connect();
  const r1 = await post("/token", { grant_type: "refresh_token", refresh_token: c.tokens.refresh_token, client_id: c.client_id }, true);
  assert.equal(r1.status, 200);
  const t1 = (await r1.json()) as any;
  assert.notEqual(t1.access_token, c.tokens.access_token);
  const client = await mcpClient(t1.access_token);
  assert.equal((await client.listTools()).tools.length, 7);
  await client.close();

  const rt: string = c.tokens.refresh_token;
  const mid = rt.lastIndexOf(".") + 5;
  const flipped = rt.slice(0, mid) + (rt[mid] === "A" ? "B" : "A") + rt.slice(mid + 1);
  assert.equal((await post("/token", { grant_type: "refresh_token", refresh_token: flipped }, true)).status, 400);
  // An access token is not a refresh token, and vice versa.
  assert.equal((await post("/token", { grant_type: "refresh_token", refresh_token: c.tokens.access_token }, true)).status, 400);
  const asBearer = await fetch(`${base}/mcp`, { method: "POST", headers: { authorization: `Bearer ${c.tokens.refresh_token}`, "content-type": "application/json" }, body: "{}" });
  assert.equal(asBearer.status, 401);
  // Another client_id cannot use this refresh token.
  const other = await register("https://claude.com/api/mcp/auth_callback");
  assert.equal((await post("/token", { grant_type: "refresh_token", refresh_token: c.tokens.refresh_token, client_id: other.json.client_id }, true)).status, 400);
});

test("expired access token and revocation both end access", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);
  await client.close();

  await post("/revoke", { token: c.tokens.refresh_token }, true);
  const res = await fetch(`${base}/mcp`, { method: "POST", headers: { authorization: `Bearer ${c.tokens.access_token}`, "content-type": "application/json" }, body: "{}" });
  assert.equal(res.status, 401);

  const c2: any = await connect();
  const t0 = now;
  now += 2 * 3600_000;
  const expired = await fetch(`${base}/mcp`, { method: "POST", headers: { authorization: `Bearer ${c2.tokens.access_token}`, "content-type": "application/json" }, body: "{}" });
  assert.equal(expired.status, 401);
  now = t0;
});

test("a dead Firebase session revokes the grant instead of failing every call", async () => {
  const c: any = await connect("idtoken-alice", "refresh-alice-dead");
  sessionDead.add("refresh-alice-dead");
  const res = await fetch(`${base}/mcp`, { method: "POST", headers: { authorization: `Bearer ${c.tokens.access_token}`, "content-type": "application/json" }, body: "{}" });
  assert.equal(res.status, 401);
  assert.equal((await post("/token", { grant_type: "refresh_token", refresh_token: c.tokens.refresh_token }, true)).status, 400);
});

// ---- tools, over the real Streamable HTTP transport ----

test("tools/list exposes exactly the requested tools", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);
  const { tools } = await client.listTools();
  assert.deepEqual(tools.map((t) => t.name).sort(), [
    "add_measurement", "daily_summary", "delete_entry", "list_entries", "list_measurements", "log_meal", "update_entry",
  ]);
  assert.equal(tools.find((t) => t.name === "delete_entry")!.annotations?.destructiveHint, true);
  await client.close();
});

test("log_meal from saved foods, then summary, list, update, delete", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);
  aiCalls.length = 0;
  fs.requests.length = 0;

  const logged = await call(client, "log_meal", { text: "אכלתי 2 ביצים וחצי אבוקדו" });
  assert.equal(logged.json.status, "logged", JSON.stringify(logged.json));
  assert.equal(logged.json.totals.calories, 260);
  assert.deepEqual(logged.json.used_saved_values_for, ["ביצה", "אבוקדו"]);
  assert.deepEqual(aiCalls, [], "everything was saved: parseMeal must not be called");
  assert.equal(logged.json.day_so_far.calories.consumed, 260);

  // It reached Firestore as Alice, never as an admin.
  assert.ok(fs.requests.length > 0);
  assert.ok(fs.requests.every((r) => /^Bearer idtoken-for-alice-/.test(r.auth ?? "")));

  // Stored in the app's own shape.
  const doc = fs.raw(`users/alice/entries/${logged.json.entry_id}`)!;
  assert.ok("integerValue" in doc.totalCalories);
  assert.ok("doubleValue" in doc.totalProteinG, "protein is a double, as the app writes it");
  assert.ok("timestampValue" in doc.eatenAt);
  assert.equal(doc.source.stringValue, "saved");
  assert.equal(doc.items.arrayValue.values.length, 2);
  assert.ok(!("carbsG" in doc.items.arrayValue.values[1].mapValue.fields), "unknown macro stays absent, not zero");

  // Use counts were recorded on the saved foods.
  assert.equal(fs.plain("families/fam1/savedItems/egg")!.useCount, 1);
  assert.ok(typeof fs.plain("families/fam1/savedItems/egg")!.lastUsedAt === "string");

  const summary = await call(client, "daily_summary", { date: "today" });
  assert.equal(summary.json.calories.consumed, 260);
  assert.equal(summary.json.calories.goal, 2000);
  assert.equal(summary.json.calories.remaining, 1740);
  assert.equal(summary.json.protein_g.consumed, 13.5);
  assert.equal(summary.json.protein_g.remaining, 106.5);
  assert.equal(summary.json.carbs.calorie_coverage_percent, 54, "only the egg row had carbs measured");

  const list = await call(client, "list_entries", { date: "2026-12-21" });
  assert.equal(list.json.count, 1);
  assert.equal(list.json.entries[0].time, "10:00");

  const id = logged.json.entry_id;
  const upd = await call(client, "update_entry", {
    entry_id: id,
    items: [{ name: "ביצה", quantity: 3, unit: "יחידה", calories: 210, protein_g: 18 }],
  });
  assert.equal(upd.json.status, "updated");
  assert.equal(upd.json.entry.calories, 210);
  assert.equal(upd.json.entry.carbs_g, null);
  assert.equal(fs.plain(`users/alice/entries/${id}`)!.totalCalories, 210);
  assert.equal(fs.plain(`users/alice/entries/${id}`)!.totalCarbsG, undefined, "stale macro total was cleared");

  const moved = await call(client, "update_entry", { entry_id: id, date: "2026-12-20", time: "21:30" });
  assert.equal(moved.json.entry.date, "2026-12-20");
  assert.equal(moved.json.entry.time, "21:30");

  // delete needs an explicit confirm.
  const dry = await call(client, "delete_entry", { entry_id: id });
  assert.equal(dry.json.status, "confirmation_required");
  assert.ok(fs.docs.has(`users/alice/entries/${id}`));
  const nope = await call(client, "delete_entry", { entry_id: id, confirm: false });
  assert.equal(nope.json.deleted, false);
  const gone = await call(client, "delete_entry", { entry_id: id, confirm: true });
  assert.equal(gone.json.status, "deleted");
  assert.ok(!fs.docs.has(`users/alice/entries/${id}`));
  await client.close();
});

test("log_meal asks instead of saving when the match is uncertain", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);
  const before = [...fs.docs.keys()].filter((k) => k.startsWith("users/alice/entries/")).length;
  aiCalls.length = 0;

  const q = await call(client, "log_meal", { text: "קוטג'" });
  assert.equal(q.json.status, "needs_clarification");
  assert.equal(q.json.saved, false);
  assert.deepEqual(q.json.candidates.map((x: any) => x.name).sort(), ["קוטג' 3%", "קוטג' 5%"]);
  assert.deepEqual(aiCalls, []);
  assert.equal([...fs.docs.keys()].filter((k) => k.startsWith("users/alice/entries/")).length, before);

  const resolved = await call(client, "log_meal", { text: "קוטג' 5%" });
  assert.equal(resolved.json.status, "logged");
  assert.equal(resolved.json.totals.calories, 110);
  await client.close();
});

test("only the unsaved part goes to parseMeal, and a clarification from it is passed on", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);
  aiCalls.length = 0;
  aiAnswer = {
    status: "parsed", notes: "הנחתי מנה בינונית", low_confidence: true,
    items: [{ name: "חומוס", quantity: 50, unit: "גרם", calories: 90, protein_g: 4, carbs_g: 8, fat_g: 5, fiber_g: 3, confidence: 0.5 }],
  };
  const r = await call(client, "log_meal", { text: "ביצה עם חומוס", date: "2026-12-19", time: "08:00" });
  assert.deepEqual(aiCalls, ["חומוס"]);
  assert.equal(r.json.status, "logged");
  assert.equal(r.json.low_confidence, true);
  assert.deepEqual(r.json.estimated_by_ai, ["חומוס"]);
  assert.equal(r.json.totals.calories, 160);
  assert.equal(fs.plain(`users/alice/entries/${r.json.entry_id}`)!.source, "text");

  aiAnswer = { status: "needs_clarification", question: "כמה אורז אכלת?" };
  const q = await call(client, "log_meal", { text: "אורז" });
  assert.equal(q.json.status, "needs_clarification");
  assert.equal(q.json.question, "כמה אורז אכלת?");
  assert.equal(q.json.reason, "ai_needs_clarification");

  const future = await call(client, "log_meal", { text: "ביצה", date: "2027-01-05" });
  assert.equal(future.isError, true);
  await client.close();
});

test("measurements: filed under the Friday, merged, weight mirrored to the profile", async () => {
  const c: any = await connect();
  const client = await mcpClient(c.tokens.access_token);

  const a = await call(client, "add_measurement", { date: "2026-12-21", weight_kg: 71.5, waist_cm: 85 });
  assert.equal(a.json.status, "saved");
  assert.equal(a.json.week_of_friday, "2026-12-18");
  assert.equal(a.json.profile_weight_updated, true);
  assert.equal(fs.plain("users/alice")!.weightKg, 71.5);
  assert.equal(fs.plain("users/alice")!.familyId, "fam1", "mirroring weight must not touch other profile fields");
  assert.ok("doubleValue" in fs.raw("users/alice/measurements/2026-12-18")!.waistCm);

  // Same week again: merges, keeps the waist.
  const b = await call(client, "add_measurement", { date: "2026-12-18", weight_kg: 71.2 });
  assert.equal(b.json.measurement.waistCm, 85);
  assert.equal(b.json.measurement.weightKg, 71.2);

  // An older week must not roll the profile weight back.
  await call(client, "add_measurement", { date: "2026-12-04", weight_kg: 74 });
  assert.equal(fs.plain("users/alice")!.weightKg, 71.2);

  const list = await call(client, "list_measurements", { limit: 5 });
  assert.deepEqual(list.json.measurements.map((m: any) => m.date), ["2026-12-18", "2026-12-04"]);

  const none = await call(client, "add_measurement", {});
  assert.equal(none.isError, true);
  const absurd = await client.callTool({ name: "add_measurement", arguments: { weight_kg: 5 } });
  assert.equal((absurd as any).isError, true);
  await client.close();
});

test("security rules decide: a token that may not touch the data gets a clear refusal", async () => {
  // Bob's token pointed at Alice's data. The fake applies the rules; the server
  // must surface the denial rather than paper over it.
  const { FirestoreRest } = await import("../src/firestoreRest");
  const { registerTools } = await import("../src/tools");
  const { McpServer } = await import("@modelcontextprotocol/sdk/server/mcp.js");
  const { InMemoryTransport } = await import("@modelcontextprotocol/sdk/inMemory.js");

  fs.tokens.set("idtoken-bob-direct", "bob");
  const server = new McpServer({ name: "t", version: "1" });
  registerTools(server, {
    uid: "alice", fs: new FirestoreRest("test-project", "idtoken-bob-direct", fakeFetch, fs.url),
    tz: "Asia/Jerusalem", now: () => now, parseMeal: async () => aiAnswer,
  });
  const [a, b] = InMemoryTransport.createLinkedPair();
  const client = new Client({ name: "t", version: "1" });
  await Promise.all([server.connect(b), client.connect(a)]);

  const r = await call(client, "list_measurements", {});
  assert.equal(r.isError, true);
  assert.match(r.json.error, /כללי האבטחה/);
  const e = await call(client, "list_entries", { date: "today" });
  assert.equal(e.isError, true);
  await client.close();
});

test("GET /mcp is refused (stateless server) and CORS preflight works", async () => {
  assert.equal((await fetch(`${base}/mcp`)).status, 405);
  const pre = await fetch(`${base}/token`, { method: "OPTIONS", headers: { origin: "https://claude.ai", "access-control-request-method": "POST" } });
  assert.equal(pre.status, 204);
  assert.equal(pre.headers.get("access-control-allow-origin"), "*");
  assert.equal((await fetch(`${base}/nope`)).status, 404);
});
