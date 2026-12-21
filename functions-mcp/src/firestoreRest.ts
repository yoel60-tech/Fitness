// Firestore over REST, authenticated with the *user's* Firebase ID token.
//
// This is the point of the whole server's data path: the Admin SDK bypasses
// security rules, this does not. Every read and write below reaches Firestore
// as the signed-in user, so firestore.rules decides what is allowed — exactly
// as it does for the phone. The Admin SDK is used only for the OAuth
// bookkeeping (store.ts), never for nutrition data.

export type FsValue =
  | { nullValue: null }
  | { booleanValue: boolean }
  | { integerValue: string }
  | { doubleValue: number }
  | { timestampValue: string }
  | { stringValue: string }
  | { arrayValue: { values?: FsValue[] } }
  | { mapValue: { fields?: Record<string, FsValue> } };

export interface FsDoc {
  name: string;
  fields?: Record<string, FsValue>;
}

export class FirestoreError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) {
    super(message);
  }
  get permissionDenied(): boolean { return this.status === 403 || this.code === "PERMISSION_DENIED"; }
  get notFound(): boolean { return this.status === 404 || this.code === "NOT_FOUND"; }
}

/** A wrapper that forces a JS number to be written as a double ("20" stays 20.0). */
export class Dbl { constructor(readonly n: number) {} }
/** A timestamp, written as timestampValue. */
export class Ts { constructor(readonly ms: number) {} }

export function encode(v: unknown): FsValue {
  if (v === null || v === undefined) return { nullValue: null };
  if (v instanceof Ts) return { timestampValue: new Date(v.ms).toISOString() };
  if (v instanceof Dbl) return { doubleValue: v.n };
  if (typeof v === "boolean") return { booleanValue: v };
  if (typeof v === "number") {
    if (!Number.isFinite(v)) throw new Error("non-finite number");
    return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  }
  if (typeof v === "string") return { stringValue: v };
  if (Array.isArray(v)) return { arrayValue: { values: v.map(encode) } };
  if (typeof v === "object") return { mapValue: { fields: encodeFields(v as Record<string, unknown>) } };
  throw new Error(`cannot encode ${typeof v}`);
}

/** Skips undefined, so an absent value stays absent ("unknown" is not "zero"). */
export function encodeFields(o: Record<string, unknown>): Record<string, FsValue> {
  const out: Record<string, FsValue> = {};
  for (const [k, v] of Object.entries(o)) if (v !== undefined) out[k] = encode(v);
  return out;
}

export function decode(v: FsValue | undefined): unknown {
  if (!v) return undefined;
  if ("nullValue" in v) return null;
  if ("booleanValue" in v) return v.booleanValue;
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return v.doubleValue;
  if ("timestampValue" in v) return v.timestampValue;
  if ("stringValue" in v) return v.stringValue;
  if ("arrayValue" in v) return (v.arrayValue.values ?? []).map(decode);
  if ("mapValue" in v) return decodeFields(v.mapValue.fields ?? {});
  return undefined;
}

export function decodeFields(f: Record<string, FsValue>): Record<string, unknown> {
  return Object.fromEntries(Object.entries(f).map(([k, v]) => [k, decode(v)]));
}

export interface Decoded { id: string; path: string; data: Record<string, unknown> }

export function decodeDoc(doc: FsDoc): Decoded {
  const path = doc.name.split("/documents/")[1] ?? doc.name;
  return { id: path.split("/").pop()!, path, data: decodeFields(doc.fields ?? {}) };
}

export type Write =
  | {
      kind: "set"; path: string; fields: Record<string, unknown>;
      /** Only these field paths are touched (merge). Omitted = replace the document. */
      mask?: string[];
      serverTimes?: string[];
      mustExist?: boolean; mustNotExist?: boolean;
    }
  | { kind: "increment"; path: string; fieldIncrements: Record<string, number>; serverTimes?: string[]; mustExist?: boolean }
  | { kind: "delete"; path: string };

export class FirestoreRest {
  private readonly base: string;

  constructor(
    private readonly project: string,
    private readonly idToken: string,
    private readonly fetchImpl: typeof fetch = fetch,
    host = "https://firestore.googleapis.com",
  ) {
    this.base = `${host}/v1/projects/${project}/databases/(default)/documents`;
  }

  private docName(path: string): string {
    return `projects/${this.project}/databases/(default)/documents/${path}`;
  }

  private async call(method: string, url: string, body?: unknown): Promise<any> {
    const res = await this.fetchImpl(url, {
      method,
      headers: { authorization: `Bearer ${this.idToken}`, "content-type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(20_000),
    });
    const text = await res.text();
    let json: any;
    try { json = text ? JSON.parse(text) : {}; } catch { json = { error: { message: text } }; }
    if (!res.ok) {
      const e = Array.isArray(json) ? json[0]?.error : json.error;
      throw new FirestoreError(res.status, e?.status ?? String(res.status), e?.message ?? `Firestore ${res.status}`);
    }
    return json;
  }

  async get(path: string): Promise<Decoded | null> {
    try {
      return decodeDoc(await this.call("GET", `${this.base}/${path}`));
    } catch (e) {
      if (e instanceof FirestoreError && e.notFound) return null;
      throw e;
    }
  }

  /** Lists a collection, following pages up to [max] documents. */
  async list(collectionPath: string, max = 1000): Promise<Decoded[]> {
    const out: Decoded[] = [];
    let token = "";
    do {
      const q = new URLSearchParams({ pageSize: "300" });
      if (token) q.set("pageToken", token);
      const page = await this.call("GET", `${this.base}/${collectionPath}?${q}`);
      for (const d of (page.documents ?? []) as FsDoc[]) out.push(decodeDoc(d));
      token = page.nextPageToken ?? "";
    } while (token && out.length < max);
    return out.slice(0, max);
  }

  /** Runs a structured query against a collection under [parentPath] ("" = root). */
  async query(parentPath: string, structuredQuery: Record<string, unknown>): Promise<Decoded[]> {
    const url = `${this.base}${parentPath ? `/${parentPath}` : ""}:runQuery`;
    const rows = (await this.call("POST", url, { structuredQuery })) as Array<{ document?: FsDoc }>;
    return rows.filter((r) => r.document).map((r) => decodeDoc(r.document!));
  }

  async commit(writes: Write[]): Promise<void> {
    const body = {
      writes: writes.map((w) => {
        if (w.kind === "delete") return { delete: this.docName(w.path) };
        if (w.kind === "increment") {
          return {
            transform: {
              document: this.docName(w.path),
              fieldTransforms: [
                ...Object.entries(w.fieldIncrements).map(([fieldPath, n]) => ({ fieldPath, increment: { integerValue: String(n) } })),
                ...(w.serverTimes ?? []).map((fieldPath) => ({ fieldPath, setToServerValue: "REQUEST_TIME" })),
              ],
            },
            ...(w.mustExist ? { currentDocument: { exists: true } } : {}),
          };
        }
        return {
          update: { name: this.docName(w.path), fields: encodeFields(w.fields) },
          ...(w.mask ? { updateMask: { fieldPaths: w.mask } } : {}),
          ...(w.serverTimes?.length
            ? { updateTransforms: w.serverTimes.map((fieldPath) => ({ fieldPath, setToServerValue: "REQUEST_TIME" })) }
            : {}),
          ...(w.mustExist ? { currentDocument: { exists: true } } : {}),
          ...(w.mustNotExist ? { currentDocument: { exists: false } } : {}),
        };
      }),
    };
    await this.call("POST", `${this.base}:commit`, body);
  }
}
