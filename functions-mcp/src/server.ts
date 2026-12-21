// Entry point for a plain Node host (Render). Configuration is environment
// variables; there is no database, so the only secret that matters is
// MCP_ENC_KEY (it seals every code and token).

import { createServer } from "node:http";
import { getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { createHandler } from "./app";
import { exchangeRefreshToken } from "./firebaseClients";
import { FirestoreRest } from "./firestoreRest";
import type { OAuthConfig } from "./oauth";
import { DEFAULT_TZ } from "./time";

const env = (name: string, fallback?: string): string => {
  const v = process.env[name] ?? fallback;
  if (v === undefined || v === "") throw new Error(`Missing environment variable ${name}`);
  return v;
};
const list = (s: string | undefined): string[] => (s ?? "").split(",").map((x) => x.trim()).filter(Boolean);

const project = env("FIREBASE_PROJECT_ID", "fitness-ffe92");
const baseUrl = env("MCP_PUBLIC_URL", process.env.RENDER_EXTERNAL_URL).replace(/\/+$/, "");
const secret = env("MCP_ENC_KEY");
const webApiKey = env("MCP_WEB_API_KEY");
if (secret.length < 24) throw new Error("MCP_ENC_KEY must be a long random string");

// No credentials needed: verifying a Firebase ID token only uses Google's public keys.
if (getApps().length === 0) initializeApp({ projectId: project });

const oauth: OAuthConfig = {
  baseUrl,
  project,
  webApiKey,
  secret,
  now: () => Date.now(),
  verifyIdToken: async (idToken) => {
    const t = await getAuth().verifyIdToken(idToken);
    return { uid: t.uid, email: t.email, signInProvider: t.firebase?.sign_in_provider, authTimeSec: t.auth_time };
  },
  // Read as the user: users/{uid} is readable by its owner under firestore.rules.
  userHasProfile: async (uid, idToken) => (await new FirestoreRest(project, idToken).get(`users/${uid}`)) !== null,
  exchangeRefresh: (rt) => exchangeRefreshToken(webApiKey, rt, `${baseUrl}/`),
  allowedEmails: list(process.env.MCP_ALLOWED_EMAILS).map((e) => e.toLowerCase()),
  extraRedirects: list(process.env.MCP_EXTRA_REDIRECTS),
};

const handle = createHandler({ oauth: () => oauth, timezone: () => process.env.MCP_TIMEZONE || DEFAULT_TZ });
const MAX_BODY = 256 * 1024;

createServer(async (req, res) => {
  if (req.url === "/healthz") return void res.writeHead(200, { "content-type": "text/plain" }).end("ok");
  try {
    const chunks: Buffer[] = [];
    let size = 0;
    for await (const chunk of req) {
      size += (chunk as Buffer).length;
      if (size > MAX_BODY) return void res.writeHead(413).end();
      chunks.push(chunk as Buffer);
    }
    const raw = Buffer.concat(chunks).toString("utf8");
    const type = req.headers["content-type"] ?? "";
    let body: unknown;
    if (raw) {
      try {
        body = type.includes("json") ? JSON.parse(raw) : Object.fromEntries(new URLSearchParams(raw));
      } catch {
        return void res.writeHead(400, { "content-type": "application/json" }).end('{"error":"invalid_request"}');
      }
    }
    (req as typeof req & { body?: unknown }).body = body;
    await handle(req, res);
  } catch (e) {
    console.error("request failed", e);
    if (!res.headersSent) res.writeHead(500).end();
  }
}).listen(Number(process.env.PORT ?? 8080), "0.0.0.0", () => console.log(`fitness-mcp listening, public url ${baseUrl}`));
