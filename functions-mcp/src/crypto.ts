import { createCipheriv, createDecipheriv, createHash, createHmac, hkdfSync, randomBytes, timingSafeEqual } from "node:crypto";

export const b64u = (b: Buffer): string => b.toString("base64url");

export const sha256Hex = (s: string): string => createHash("sha256").update(s).digest("hex");

/** 256 random bits, URL-safe: authorization codes, access and refresh tokens. */
export const randomToken = (): string => b64u(randomBytes(32));

export function safeEqual(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/** PKCE S256: BASE64URL(SHA256(verifier)) must equal the stored challenge. */
export function pkceMatches(verifier: string, challenge: string): boolean {
  if (!/^[A-Za-z0-9\-._~]{43,128}$/.test(verifier)) return false;
  return safeEqual(b64u(createHash("sha256").update(verifier).digest()), challenge);
}

/** Separate keys for separate jobs, all derived from the one secret. */
function subkey(secret: string, purpose: string): Buffer {
  return Buffer.from(hkdfSync("sha256", Buffer.from(secret), Buffer.alloc(0), `fitness-mcp/${purpose}`, 32));
}

/** AES-256-GCM. Output: v1.<iv>.<tag>.<ciphertext>, all base64url. */
export function seal(secret: string, plaintext: string, aad: string): string {
  const iv = randomBytes(12);
  const c = createCipheriv("aes-256-gcm", subkey(secret, "seal"), iv);
  c.setAAD(Buffer.from(aad));
  const ct = Buffer.concat([c.update(plaintext, "utf8"), c.final()]);
  return ["v1", b64u(iv), b64u(c.getAuthTag()), b64u(ct)].join(".");
}

export function unseal(secret: string, sealed: string, aad: string): string {
  const [v, iv, tag, ct] = sealed.split(".");
  if (v !== "v1" || !iv || !tag || !ct) throw new Error("bad sealed value");
  const d = createDecipheriv("aes-256-gcm", subkey(secret, "seal"), Buffer.from(iv, "base64url"));
  d.setAAD(Buffer.from(aad));
  d.setAuthTag(Buffer.from(tag, "base64url"));
  return Buffer.concat([d.update(Buffer.from(ct, "base64url")), d.final()]).toString("utf8");
}

/**
 * Dynamic client registration without storage: the client_id carries the
 * registration (name + redirect URIs) and an HMAC over it. Anyone can register,
 * nobody can forge or alter one, and nothing is written per registration.
 */
export interface ClientInfo { name: string; redirectUris: string[] }

export function signClientId(secret: string, info: ClientInfo): string {
  const body = b64u(Buffer.from(JSON.stringify({ n: info.name, r: info.redirectUris })));
  const mac = b64u(createHmac("sha256", subkey(secret, "client")).update(body).digest());
  return `${body}.${mac}`;
}

export function verifyClientId(secret: string, clientId: string): ClientInfo | null {
  const [body, mac, extra] = clientId.split(".");
  if (!body || !mac || extra !== undefined) return null;
  const want = b64u(createHmac("sha256", subkey(secret, "client")).update(body).digest());
  if (!safeEqual(mac, want)) return null;
  try {
    const j = JSON.parse(Buffer.from(body, "base64url").toString("utf8"));
    if (typeof j.n !== "string" || !Array.isArray(j.r) || !j.r.every((u: unknown) => typeof u === "string")) return null;
    return { name: j.n, redirectUris: j.r };
  } catch {
    return null;
  }
}
