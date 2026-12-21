// The HTTP surface: OAuth endpoints and the MCP endpoint behind one handler.
// Framework-free (Node req/res, with the parsed body Cloud Functions provides),
// so the same code runs in production and in the local end-to-end test.

import type { IncomingMessage, ServerResponse } from "node:http";
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/streamableHttp.js";
import { makeParseMeal } from "./firebaseClients";
import { FirestoreRest } from "./firestoreRest";
import {
  authenticate, handleOAuth, wwwAuthenticate,
  type HttpReq, type HttpRes, type OAuthConfig,
} from "./oauth";
import { registerTools } from "./tools";

export interface AppDeps {
  oauth: () => OAuthConfig;
  timezone: () => string;
  fetchImpl?: typeof fetch;
  /** Overrides for tests (emulator / fake servers). */
  firestoreHost?: string;
  parseMealRegion?: string;
}

type NodeReq = IncomingMessage & { body?: unknown; path?: string; query?: Record<string, unknown> };

const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, content-type, mcp-protocol-version, mcp-session-id, accept",
  "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
  "access-control-expose-headers": "www-authenticate, mcp-session-id",
  "access-control-max-age": "600",
};

function send(res: ServerResponse, r: HttpRes): void {
  const headers: Record<string, string> = { ...CORS, ...(r.headers ?? {}) };
  if (r.json !== undefined) {
    headers["content-type"] = "application/json; charset=utf-8";
    res.writeHead(r.status, headers).end(JSON.stringify(r.json));
  } else if (r.html !== undefined) {
    headers["content-type"] = "text/html; charset=utf-8";
    res.writeHead(r.status, headers).end(r.html);
  } else {
    res.writeHead(r.status, headers).end();
  }
}

export function createHandler(deps: AppDeps) {
  return async (req: NodeReq, res: ServerResponse): Promise<void> => {
    try {
      const url = new URL(req.url ?? "/", "http://local");
      const path = (req.path ?? url.pathname).replace(/\/+$/, "") || "/";
      const method = (req.method ?? "GET").toUpperCase();

      if (method === "OPTIONS") return send(res, { status: 204 });

      const query: Record<string, string | undefined> = {};
      for (const [k, v] of url.searchParams) query[k] = v;
      const headers: Record<string, string | undefined> = {};
      for (const [k, v] of Object.entries(req.headers)) headers[k] = Array.isArray(v) ? v[0] : v;
      const httpReq: HttpReq = { method, path, query, body: req.body, headers };

      const oauth = deps.oauth();

      const handled = await handleOAuth(httpReq, oauth);
      if (handled) return send(res, handled);

      if (path === "/mcp" || path === "/") {
        if (method !== "POST") {
          // Stateless server: no standalone SSE stream and no sessions to end.
          return send(res, { status: 405, headers: { allow: "POST" }, json: { error: "method_not_allowed" } });
        }
        const bearer = /^Bearer\s+(.+)$/i.exec(headers.authorization ?? "")?.[1];
        const user = await authenticate(bearer, oauth);
        if (!user) {
          return send(res, {
            status: 401,
            headers: { "www-authenticate": wwwAuthenticate(oauth, bearer ? "invalid_token" : undefined) },
            json: { error: "unauthorized", error_description: "Sign in through the OAuth flow." },
          });
        }

        const fs = new FirestoreRest(oauth.project, user.firebaseIdToken, deps.fetchImpl, deps.firestoreHost);
        const server = new McpServer({ name: "fitness-nutrition", version: "1.0.0" });
        registerTools(server, {
          uid: user.uid,
          fs,
          tz: deps.timezone(),
          now: oauth.now,
          parseMeal: makeParseMeal(oauth.project, user.firebaseIdToken, deps.parseMealRegion, deps.fetchImpl),
        });

        // Stateless: a fresh server and transport per request, JSON (not SSE) replies.
        const transport = new StreamableHTTPServerTransport({ sessionIdGenerator: undefined, enableJsonResponse: true });
        res.on("close", () => { void transport.close(); void server.close(); });
        for (const [k, v] of Object.entries(CORS)) res.setHeader(k, v);
        await server.connect(transport);
        await transport.handleRequest(req, res, req.body);
        return;
      }

      return send(res, { status: 404, json: { error: "not_found" } });
    } catch (e) {
      console.error("request failed", e);
      if (!res.headersSent) send(res, { status: 500, json: { error: "server_error" } });
    }
  };
}
