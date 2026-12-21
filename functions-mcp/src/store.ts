// OAuth bookkeeping: authorization codes, grants and tokens.
//
// This is the only place the Admin SDK touches Firestore, and only for these
// collections (mcpCodes / mcpGrants / mcpTokens). firestore.rules has no match
// for them, so clients are denied by default; nutrition data never goes through
// here. Documents are keyed by the SHA-256 of the secret they represent, so a
// database read does not reveal a usable code or token.

import { getFirestore } from "firebase-admin/firestore";

export interface CodeRecord {
  clientId: string;
  redirectUri: string;
  codeChallenge: string;
  resource: string;
  scope: string;
  uid: string;
  /** The user's Firebase refresh token, sealed with MCP_ENC_KEY. */
  sealedFirebaseRefresh: string;
  expiresAt: number;
}

export interface GrantRecord {
  uid: string;
  clientId: string;
  sealedFirebaseRefresh: string;
  createdAt: number;
  revoked: boolean;
}

export interface TokenRecord {
  type: "access" | "refresh";
  grantId: string;
  expiresAt: number;
  /** Refresh only: set when it has been exchanged, to detect a stolen-token replay. */
  rotatedAt?: number;
}

export interface Store {
  putCode(hash: string, rec: CodeRecord): Promise<void>;
  /** Atomically reads and deletes: a code works once. */
  takeCode(hash: string): Promise<CodeRecord | null>;
  putGrant(id: string, rec: GrantRecord): Promise<void>;
  getGrant(id: string): Promise<GrantRecord | null>;
  revokeGrant(id: string): Promise<void>;
  putToken(hash: string, rec: TokenRecord): Promise<void>;
  getToken(hash: string): Promise<TokenRecord | null>;
  markRotated(hash: string, at: number): Promise<void>;
  deleteToken(hash: string): Promise<void>;
}

const DAY_MS = 24 * 3600_000;

export class FirestoreStore implements Store {
  private db = () => getFirestore();

  // `expireAt` is a real Timestamp so a Firestore TTL policy can sweep expired
  // documents (see docs/MCP.md); the logic itself uses the numeric expiresAt.
  async putCode(hash: string, rec: CodeRecord) {
    await this.db().collection("mcpCodes").doc(hash).set({ ...rec, expireAt: new Date(rec.expiresAt + DAY_MS) });
  }

  async takeCode(hash: string): Promise<CodeRecord | null> {
    const ref = this.db().collection("mcpCodes").doc(hash);
    return this.db().runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      if (!snap.exists) return null;
      tx.delete(ref);
      return snap.data() as CodeRecord;
    });
  }

  async putGrant(id: string, rec: GrantRecord) {
    await this.db().collection("mcpGrants").doc(id).set(rec);
  }

  async getGrant(id: string) {
    const s = await this.db().collection("mcpGrants").doc(id).get();
    return s.exists ? (s.data() as GrantRecord) : null;
  }

  async revokeGrant(id: string) {
    await this.db().collection("mcpGrants").doc(id).set({ revoked: true }, { merge: true });
  }

  async putToken(hash: string, rec: TokenRecord) {
    await this.db().collection("mcpTokens").doc(hash).set({ ...rec, expireAt: new Date(rec.expiresAt + DAY_MS) });
  }

  async getToken(hash: string) {
    const s = await this.db().collection("mcpTokens").doc(hash).get();
    return s.exists ? (s.data() as TokenRecord) : null;
  }

  async markRotated(hash: string, at: number) {
    await this.db().collection("mcpTokens").doc(hash).set({ rotatedAt: at }, { merge: true });
  }

  async deleteToken(hash: string) {
    await this.db().collection("mcpTokens").doc(hash).delete();
  }
}

export class MemoryStore implements Store {
  codes = new Map<string, CodeRecord>();
  grants = new Map<string, GrantRecord>();
  tokens = new Map<string, TokenRecord>();
  async putCode(h: string, r: CodeRecord) { this.codes.set(h, r); }
  async takeCode(h: string) { const r = this.codes.get(h) ?? null; this.codes.delete(h); return r; }
  async putGrant(i: string, r: GrantRecord) { this.grants.set(i, r); }
  async getGrant(i: string) { return this.grants.get(i) ?? null; }
  async revokeGrant(i: string) { const g = this.grants.get(i); if (g) g.revoked = true; }
  async putToken(h: string, r: TokenRecord) { this.tokens.set(h, r); }
  async getToken(h: string) { return this.tokens.get(h) ?? null; }
  async markRotated(h: string, at: number) { const t = this.tokens.get(h); if (t) t.rotatedAt = at; }
  async deleteToken(h: string) { this.tokens.delete(h); }
}
