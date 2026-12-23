import { getFirestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import { CallKind, consume, limitsFrom, quotaDay } from "./quota";

/**
 * Shared options for every callable. App Check (Play Integrity) is switched on
 * with ENFORCE_APP_CHECK=true once it is configured in the Firebase console —
 * turning it on before that locks out every installed copy.
 */
export const callableOptions = {
  region: "europe-west1",
  enforceAppCheck: process.env.ENFORCE_APP_CHECK === "true",
} as const;

/** Kinds that reach the Claude API and so also count against the global ceiling. */
const AI_KINDS: CallKind[] = ["text", "photo"];

/**
 * Counts one call against the caller's daily allowance, or throws.
 * The `usage` collection is closed to clients by the security rules.
 */
export async function spendQuota(uid: string, kind: CallKind): Promise<void> {
  const limits = limitsFrom(process.env);
  const day = quotaDay(new Date());
  const db = getFirestore();
  const userRef = db.collection("usage").doc(uid);
  const globalRef = AI_KINDS.includes(kind) ? db.collection("usage").doc("_global") : null;

  await db.runTransaction(async (tx) => {
    const user = (await tx.get(userRef)).data();
    const global = globalRef ? (await tx.get(globalRef)).data() : undefined;

    const nextUser = consume(user, day, kind, limits.perUser[kind]);
    if (!nextUser) {
      throw new HttpsError("resource-exhausted", "הגעת למכסה היומית. אפשר להזין ידנית או לנסות מחר.");
    }
    if (globalRef) {
      const nextGlobal = consume(global, day, "ai", limits.globalAi);
      if (!nextGlobal) {
        throw new HttpsError("resource-exhausted", "השירות עמוס היום. אפשר להזין ידנית או לנסות מחר.");
      }
      tx.set(globalRef, nextGlobal);
    }
    tx.set(userRef, nextUser);
  });
}
