import { getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { defineSecret, defineString, projectID } from "firebase-functions/params";
import { onRequest } from "firebase-functions/v2/https";
import { createHandler } from "./app";
import { exchangeRefreshToken } from "./firebaseClients";
import type { OAuthConfig } from "./oauth";
import { FirestoreStore } from "./store";
import { DEFAULT_TZ } from "./time";

if (getApps().length === 0) initializeApp();

// Key material for sealing refresh tokens and signing client ids. Any long
// random string: `firebase functions:secrets:set MCP_ENC_KEY`.
const encKey = defineSecret("MCP_ENC_KEY");
// The Firebase *Web* API key (public; Project settings -> General -> Web API key).
// Not named FIREBASE_*: the CLI reserves that prefix for itself.
const webApiKey = defineString("MCP_WEB_API_KEY");
const timezone = defineString("MCP_TIMEZONE", { default: DEFAULT_TZ });
// Public origin. Empty = https://<project>.web.app (Firebase Hosting in front).
const publicUrl = defineString("MCP_PUBLIC_URL", { default: "" });
// Comma-separated. Empty = any Google account that already has a profile in the app.
const allowedEmails = defineString("MCP_ALLOWED_EMAILS", { default: "" });
const extraRedirects = defineString("MCP_EXTRA_REDIRECTS", { default: "" });

const list = (s: string): string[] => s.split(",").map((x) => x.trim()).filter(Boolean);

const store = new FirestoreStore();

function oauthConfig(): OAuthConfig {
  const project = projectID.value();
  const baseUrl = (publicUrl.value() || `https://${project}.web.app`).replace(/\/+$/, "");
  const apiKey = webApiKey.value();
  return {
    baseUrl,
    project,
    webApiKey: apiKey,
    secret: encKey.value(),
    store,
    now: () => Date.now(),
    verifyIdToken: async (idToken) => {
      // checkRevoked = true: a signed-out or disabled account cannot connect.
      const t = await getAuth().verifyIdToken(idToken, true);
      return { uid: t.uid, email: t.email, signInProvider: t.firebase?.sign_in_provider, authTimeSec: t.auth_time };
    },
    userHasProfile: async (uid) => (await getFirestore().collection("users").doc(uid).get()).exists,
    exchangeRefresh: (rt) => exchangeRefreshToken(apiKey, rt, `${baseUrl}/`),
    allowedEmails: list(allowedEmails.value()).map((e) => e.toLowerCase()),
    extraRedirects: list(extraRedirects.value()),
  };
}

const handler = createHandler({ oauth: oauthConfig, timezone: () => timezone.value() });

/**
 * Remote MCP server (Streamable HTTP) for the nutrition tracker, with its own
 * OAuth 2.1 authorization server in front of Firebase Auth. Public at the
 * network level — every route that matters checks a bearer token itself.
 *
 * Reached through Firebase Hosting rewrites (see firebase.json), so the OAuth
 * endpoints can live at the root of the origin, where clients look for them.
 */
export const mcp = onRequest(
  {
    region: "europe-west1",
    invoker: "public",
    secrets: [encKey],
    timeoutSeconds: 120,
    memory: "512MiB",
    maxInstances: 10,
    cors: false,
  },
  (req, res) => handler(req, res),
);
