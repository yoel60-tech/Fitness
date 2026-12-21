// The consent page: Google sign-in through Firebase Auth, then "allow".
// Hebrew, right-to-left, like the app. Everything user-influenced reaches the
// DOM through textContent, and the request parameters travel as inert JSON.

export interface PageConfig {
  firebase: { apiKey: string; authDomain: string; projectId: string };
  request: {
    client_id: string; redirect_uri: string; code_challenge: string;
    state: string; scope: string; resource: string;
  };
  clientName: string;
  redirectHost: string;
}

const escapeJson = (v: unknown): string =>
  JSON.stringify(v).replace(/</g, "\\u003c").replace(/>/g, "\\u003e").replace(/&/g, "\\u0026").replace(/\u2028/g, "\\u2028").replace(/\u2029/g, "\\u2029");

export function errorPage(message: string): string {
  return `<!doctype html><html lang="he" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>שגיאה</title>
<style>body{font-family:system-ui,sans-serif;max-width:30rem;margin:4rem auto;padding:0 1rem;color:#222}</style></head>
<body><h1>לא ניתן להתחבר</h1><p id="m"></p><script>document.getElementById("m").textContent=${JSON.stringify(message).replace(/</g, "\\u003c")}</script></body></html>`;
}

export function authorizePage(cfg: PageConfig): string {
  return `<!doctype html>
<html lang="he" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex">
<title>חיבור לאפליקציית התזונה</title>
<style>
  :root{color-scheme:light dark}
  body{font-family:system-ui,-apple-system,"Segoe UI",sans-serif;max-width:28rem;margin:3rem auto;padding:0 1.25rem;line-height:1.5}
  h1{font-size:1.4rem;margin-bottom:.25rem}
  .card{border:1px solid #8884;border-radius:12px;padding:1.25rem;margin-top:1.25rem}
  ul{padding-inline-start:1.2rem}
  button{font:inherit;padding:.7rem 1.1rem;border-radius:10px;border:1px solid #8886;background:#2e7d32;color:#fff;cursor:pointer;margin-inline-end:.5rem;margin-top:.5rem}
  button.secondary{background:transparent;color:inherit}
  button:disabled{opacity:.5;cursor:default}
  .muted{opacity:.7;font-size:.9rem}
  #err{color:#c62828;margin-top:1rem;min-height:1.4em}
  [hidden]{display:none!important}
</style>
</head>
<body>
<h1>חיבור לאפליקציית התזונה</h1>
<p><strong id="client"></strong> מבקש גישה לחשבון שלך.</p>
<div class="card">
  <div id="step-signin">
    <p>התחבר עם אותו חשבון Google שבו אתה משתמש באפליקציה.</p>
    <button id="signin" type="button">התחברות עם Google</button>
  </div>
  <div id="step-consent" hidden>
    <p>מחובר כ-<strong id="who" dir="ltr"></strong></p>
    <p>האפליקציה המחוברת תוכל, בשמך ובהרשאות שלך בלבד:</p>
    <ul>
      <li>לקרוא ולרשום ארוחות, לערוך אותן ולמחוק אותן</li>
      <li>לקרוא ולרשום מדידות גוף</li>
      <li>לקרוא את הארוחות והפריטים השמורים של המשפחה</li>
    </ul>
    <p class="muted">היא לא תראה את הסיסמה שלך. אפשר לבטל את החיבור בכל עת.</p>
    <button id="allow" type="button">אישור</button>
    <button id="deny" type="button" class="secondary">ביטול</button>
  </div>
  <p id="err" role="alert"></p>
</div>
<p class="muted">לאחר האישור תועבר חזרה אל <span id="host" dir="ltr"></span>.</p>
<script type="application/json" id="cfg">${escapeJson(cfg)}</script>
<script type="module">
import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import { getAuth, GoogleAuthProvider, signInWithPopup, signInWithRedirect, getRedirectResult, signOut }
  from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";

const cfg = JSON.parse(document.getElementById("cfg").textContent);
const $ = (id) => document.getElementById(id);
$("client").textContent = cfg.clientName;
$("host").textContent = cfg.redirectHost;

const auth = getAuth(initializeApp(cfg.firebase));
const provider = new GoogleAuthProvider();
provider.setCustomParameters({ prompt: "select_account" });
let user = null;

const fail = (m) => { $("err").textContent = m; };
function signedIn(u) {
  user = u;
  $("who").textContent = u.email || u.displayName || u.uid;
  $("step-signin").hidden = true;
  $("step-consent").hidden = false;
  fail("");
}

$("signin").addEventListener("click", async () => {
  fail("");
  $("signin").disabled = true;
  try {
    await signOut(auth);
    signedIn((await signInWithPopup(auth, provider)).user);
  } catch (e) {
    if (e && (e.code === "auth/popup-blocked" || e.code === "auth/operation-not-supported-in-this-environment")) {
      await signInWithRedirect(auth, provider);
      return;
    }
    if (e && e.code === "auth/unauthorized-domain") fail("הדומיין הזה לא מורשה ב-Firebase Auth (Authorized domains).");
    else if (e && e.code !== "auth/popup-closed-by-user" && e.code !== "auth/cancelled-popup-request") fail("ההתחברות נכשלה. נסה שוב.");
    $("signin").disabled = false;
  }
});

getRedirectResult(auth).then((r) => { if (r && r.user) signedIn(r.user); }).catch(() => fail("ההתחברות נכשלה. נסה שוב."));

async function finish(decision) {
  $("allow").disabled = $("deny").disabled = true;
  try {
    const body = { ...cfg.request, decision };
    if (decision === "allow") {
      body.idToken = await user.getIdToken(true);
      body.refreshToken = user.refreshToken;
    }
    const res = await fetch("/authorize/complete", {
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body),
    });
    const out = await res.json().catch(() => ({}));
    if (res.ok && out.redirect) { location.assign(out.redirect); return; }
    fail(out.error_description || "האישור נכשל. נסה שוב.");
  } catch (e) {
    fail("האישור נכשל. נסה שוב.");
  }
  $("allow").disabled = $("deny").disabled = false;
}
$("allow").addEventListener("click", () => finish("allow"));
$("deny").addEventListener("click", () => finish("deny"));
</script>
</body>
</html>`;
}
