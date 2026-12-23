import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { randomInt } from "node:crypto";
import { callableOptions, spendQuota } from "./usage";

const INVITE_TTL_DAYS = 7;

/**
 * Family membership runs through Cloud Functions rather than the client,
 * because joining writes to another family's document — something the security
 * rules deliberately don't allow a client to do.
 */

function requireAuth(uid: string | undefined): string {
  if (!uid) throw new HttpsError("unauthenticated", "Sign in first");
  return uid;
}

/** Short, unambiguous code — no 0/O or 1/I to mistype. */
function generateCode(length = 6): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  let code = "";
  for (let i = 0; i < length; i++) {
    code += alphabet[randomInt(alphabet.length)];
  }
  return code;
}

export const createFamily = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const name = String(request.data?.name ?? "").trim();
  if (!name) throw new HttpsError("invalid-argument", "Missing family name");

  const db = getFirestore();
  const familyRef = db.collection("families").doc();

  await db.runTransaction(async (tx) => {
    tx.set(familyRef, {
      name,
      createdBy: uid,
      createdAt: FieldValue.serverTimestamp(),
    });
    tx.set(
      db.collection("users").doc(uid),
      { familyId: familyRef.id },
      { merge: true },
    );
  });

  return { familyId: familyRef.id };
});

export const createInvite = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const db = getFirestore();

  const user = await db.collection("users").doc(uid).get();
  const familyId = user.data()?.familyId;
  if (!familyId) throw new HttpsError("failed-precondition", "You have no family yet");

  const expiresAt = Timestamp.fromMillis(
    Date.now() + INVITE_TTL_DAYS * 24 * 60 * 60 * 1000,
  );

  // Retry on the rare collision rather than overwriting a live invite.
  for (let attempt = 0; attempt < 5; attempt++) {
    const code = generateCode();
    const ref = db.collection("invites").doc(code);
    const existing = await ref.get();
    if (existing.exists) continue;

    await ref.set({
      familyId,
      createdBy: uid,
      createdAt: FieldValue.serverTimestamp(),
      expiresAt,
      usedBy: null,
    });
    return { code, expiresAt: expiresAt.toMillis() };
  }

  throw new HttpsError("internal", "Could not allocate an invite code");
});

export const redeemInvite = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const code = String(request.data?.code ?? "").trim().toUpperCase();
  if (!code) throw new HttpsError("invalid-argument", "Missing code");
  // Stops anyone from guessing their way into a stranger's family.
  await spendQuota(uid, "invite");

  const db = getFirestore();
  const inviteRef = db.collection("invites").doc(code);

  // The transaction is what stops two people redeeming the same code at once.
  const familyId = await db.runTransaction(async (tx) => {
    const invite = await tx.get(inviteRef);
    if (!invite.exists) {
      throw new HttpsError("not-found", "קוד ההזמנה אינו קיים");
    }

    const data = invite.data()!;
    if (data.usedBy) {
      throw new HttpsError("failed-precondition", "קוד ההזמנה כבר נוצל");
    }
    if (data.expiresAt && data.expiresAt.toMillis() < Date.now()) {
      throw new HttpsError("failed-precondition", "תוקף קוד ההזמנה פג");
    }

    tx.update(inviteRef, { usedBy: uid, usedAt: FieldValue.serverTimestamp() });
    tx.set(
      db.collection("users").doc(uid),
      { familyId: data.familyId },
      { merge: true },
    );
    return data.familyId as string;
  });

  return { familyId };
});
