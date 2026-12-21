// A small in-memory stand-in for the Firestore REST API, with the access model
// of firestore.rules (owner-only paths, family-only paths) evaluated against the
// bearer token. It lets the end-to-end test prove two things the unit tests
// cannot: the server sends the USER's token, and a denial reaches the caller.

import { createServer, type Server } from "node:http";
import type { AddressInfo } from "node:net";

type Fields = Record<string, any>;

export class FakeFirestore {
  docs = new Map<string, Fields>();
  /** token -> uid */
  tokens = new Map<string, string>();
  requests: Array<{ method: string; path: string; auth: string | undefined }> = [];
  server!: Server;
  url = "";

  async start(): Promise<void> {
    this.server = createServer((req, res) => void this.handle(req, res));
    await new Promise<void>((r) => this.server.listen(0, "127.0.0.1", r));
    this.url = `http://127.0.0.1:${(this.server.address() as AddressInfo).port}`;
  }
  async stop(): Promise<void> { await new Promise((r) => this.server.close(r)); }

  /** Seeds a plain JS object as a document. */
  seed(path: string, obj: Record<string, unknown>): void { this.docs.set(path, toFields(obj)); }
  plain(path: string): Record<string, unknown> | undefined {
    const f = this.docs.get(path);
    return f ? fromFields(f) : undefined;
  }
  raw(path: string): Fields | undefined { return this.docs.get(path); }

  private familyOf(uid: string): string | undefined {
    return this.plain(`users/${uid}`)?.familyId as string | undefined;
  }

  /** The rules, reduced to what this server touches. */
  private allowed(op: "read" | "write", path: string, uid: string): boolean {
    const s = path.split("/");
    if (s[0] === "users") {
      if (s[1] === uid) return true;
      return false; // other people's data: not in this model's reach
    }
    if (s[0] === "families") return this.familyOf(uid) === s[1];
    return op === "read" && false;
  }

  private async handle(req: import("node:http").IncomingMessage, res: import("node:http").ServerResponse) {
    const chunks: Buffer[] = [];
    for await (const c of req) chunks.push(c as Buffer);
    const body = chunks.length ? JSON.parse(Buffer.concat(chunks).toString()) : undefined;
    const url = new URL(req.url!, this.url);
    const auth = req.headers.authorization;
    this.requests.push({ method: req.method!, path: url.pathname, auth });

    const reply = (status: number, json: unknown) => res.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(json));
    const denied = () => reply(403, { error: { code: 403, status: "PERMISSION_DENIED", message: "Missing or insufficient permissions." } });

    const uid = auth?.startsWith("Bearer ") ? this.tokens.get(auth.slice(7)) : undefined;
    if (!uid) return reply(401, { error: { code: 401, status: "UNAUTHENTICATED", message: "bad token" } });

    const root = "/v1/projects/test-project/databases/(default)/documents";
    if (!url.pathname.startsWith(root)) return reply(404, { error: { code: 404, status: "NOT_FOUND" } });
    const rest = decodeURIComponent(url.pathname.slice(root.length)).replace(/^\//, "");
    const name = (p: string) => `projects/test-project/databases/(default)/documents/${p}`;

    if (rest === ":commit" && req.method === "POST") {
      for (const w of body.writes) {
        const p = (w.update?.name ?? w.delete ?? w.transform?.document).split("/documents/")[1];
        if (!this.allowed("write", p, uid)) return denied();
      }
      // Validate preconditions first so a failed commit changes nothing.
      for (const w of body.writes) {
        const p = (w.update?.name ?? w.delete ?? w.transform?.document).split("/documents/")[1];
        const exists = this.docs.has(p);
        if (w.currentDocument?.exists === true && !exists) return reply(404, { error: { code: 404, status: "NOT_FOUND", message: "no document" } });
        if (w.currentDocument?.exists === false && exists) return reply(409, { error: { code: 409, status: "ALREADY_EXISTS" } });
      }
      for (const w of body.writes) {
        if (w.delete) { this.docs.delete(w.delete.split("/documents/")[1]); continue; }
        if (w.transform) {
          const p = w.transform.document.split("/documents/")[1];
          const f = this.docs.get(p)!;
          for (const t of w.transform.fieldTransforms) {
            if (t.increment) f[t.fieldPath] = { integerValue: String(Number(f[t.fieldPath]?.integerValue ?? 0) + Number(t.increment.integerValue)) };
            if (t.setToServerValue) f[t.fieldPath] = { timestampValue: new Date().toISOString() };
          }
          continue;
        }
        const p = w.update.name.split("/documents/")[1];
        const incoming: Fields = w.update.fields ?? {};
        let next: Fields;
        if (w.updateMask) {
          next = { ...(this.docs.get(p) ?? {}) };
          for (const fp of w.updateMask.fieldPaths) { if (fp in incoming) next[fp] = incoming[fp]; else delete next[fp]; }
        } else next = { ...incoming };
        for (const t of w.updateTransforms ?? []) next[t.fieldPath] = { timestampValue: new Date().toISOString() };
        this.docs.set(p, next);
      }
      return reply(200, { writeResults: body.writes.map(() => ({})) });
    }

    if (rest.endsWith(":runQuery") && req.method === "POST") {
      const parent = rest.slice(0, -":runQuery".length);
      const q = body.structuredQuery;
      const col = q.from[0].collectionId;
      const prefix = `${parent}/${col}/`;
      if (!this.allowed("read", `${prefix}x`, uid)) return denied();
      let rows = [...this.docs.entries()].filter(([p]) => p.startsWith(prefix) && !p.slice(prefix.length).includes("/"));
      const filters = q.where?.compositeFilter?.filters ?? [];
      const val = (v: any) => v.timestampValue ?? v.stringValue;
      for (const f of filters) {
        const { field, op, value } = f.fieldFilter;
        rows = rows.filter(([, fl]) => {
          const a = val(fl[field.fieldPath] ?? {});
          const b = val(value);
          if (a === undefined) return false;
          const x = value.timestampValue ? Date.parse(a) : a;
          const y = value.timestampValue ? Date.parse(b) : b;
          return op === "GREATER_THAN_OR_EQUAL" ? x >= y : op === "LESS_THAN" ? x < y : op === "LESS_THAN_OR_EQUAL" ? x <= y : op === "GREATER_THAN" ? x > y : false;
        });
      }
      const ob = q.orderBy?.[0];
      if (ob) {
        const sign = ob.direction === "DESCENDING" ? -1 : 1;
        rows.sort(([, a], [, b]) => {
          const x = val(a[ob.field.fieldPath]), y = val(b[ob.field.fieldPath]);
          return x < y ? -sign : x > y ? sign : 0;
        });
      }
      if (q.limit) rows = rows.slice(0, q.limit);
      return reply(200, rows.length ? rows.map(([p, fields]) => ({ document: { name: name(p), fields }, readTime: "x" })) : [{ readTime: "x" }]);
    }

    if (req.method === "GET") {
      const segs = rest.split("/");
      if (segs.length % 2 === 0) {
        if (!this.allowed("read", rest, uid)) return denied();
        const d = this.docs.get(rest);
        return d ? reply(200, { name: name(rest), fields: d }) : reply(404, { error: { code: 404, status: "NOT_FOUND", message: "Document not found" } });
      }
      if (!this.allowed("read", `${rest}/x`, uid)) return denied();
      const documents = [...this.docs.entries()]
        .filter(([p]) => p.startsWith(`${rest}/`) && !p.slice(rest.length + 1).includes("/"))
        .map(([p, fields]) => ({ name: name(p), fields }));
      return reply(200, documents.length ? { documents } : {});
    }
    return reply(400, { error: { code: 400, message: "unsupported in fake" } });
  }
}

export function toFields(o: Record<string, unknown>): Fields {
  const enc = (v: any): any =>
    v === null ? { nullValue: null }
    : typeof v === "string" ? { stringValue: v }
    : typeof v === "boolean" ? { booleanValue: v }
    : typeof v === "number" ? (Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v })
    : Array.isArray(v) ? { arrayValue: { values: v.map(enc) } }
    : v instanceof Date ? { timestampValue: v.toISOString() }
    : { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, enc(x)])) } };
  return Object.fromEntries(Object.entries(o).map(([k, v]) => [k, enc(v)]));
}

export function fromFields(f: Fields): Record<string, unknown> {
  const dec = (v: any): any =>
    "stringValue" in v ? v.stringValue : "integerValue" in v ? Number(v.integerValue) : "doubleValue" in v ? v.doubleValue
    : "booleanValue" in v ? v.booleanValue : "timestampValue" in v ? v.timestampValue : "nullValue" in v ? null
    : "arrayValue" in v ? (v.arrayValue.values ?? []).map(dec)
    : Object.fromEntries(Object.entries(v.mapValue.fields ?? {}).map(([k, x]) => [k, dec(x)]));
  return Object.fromEntries(Object.entries(f).map(([k, v]) => [k, dec(v)]));
}
