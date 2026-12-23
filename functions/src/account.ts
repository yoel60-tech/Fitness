import { getAuth } from "firebase-admin/auth";
import { FieldValue, Firestore, getFirestore, Query } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";

/** Applies one change to every document of a query, within Firestore's batch limit. */
async function updateAll(
  db: Firestore,
  query: Query,
  change: (batch: FirebaseFirestore.WriteBatch, ref: FirebaseFirestore.DocumentReference) => void,
): Promise<void> {
  const docs = (await query.get()).docs;
  for (let i = 0; i < docs.length; i += 400) {
    const batch = db.batch();
    docs.slice(i, i + 400).forEach((doc) => change(batch, doc.ref));
    await batch.commit();
  }
}

/**
 * Removes everything stored about one user.
 *
 * The saved meals and items are a shared household list: while anyone else is
 * still in the family they stay, with the departing user's id taken off them.
 * When the last member leaves, the whole family goes.
 *
 * Every step is safe to repeat, and the login itself is deleted last, so a
 * failure half way through can simply be retried.
 */
export async function eraseAccount(db: Firestore, uid: string): Promise<void> {
  const userRef = db.collection("users").doc(uid);
  const familyId = (await userRef.get()).data()?.familyId as string | undefined;
  const invites = db.collection("invites");
  const drop = (batch: FirebaseFirestore.WriteBatch, ref: FirebaseFirestore.DocumentReference) => {
    batch.delete(ref);
  };

  if (familyId) {
    const family = db.collection("families").doc(familyId);
    const members = await db.collection("users").where("familyId", "==", familyId).get();
    if (members.docs.every((doc) => doc.id === uid)) {
      await updateAll(db, invites.where("familyId", "==", familyId), drop);
      await db.recursiveDelete(family);
    } else {
      for (const name of ["savedMeals", "savedItems"]) {
        const list = family.collection(name);
        await updateAll(db, list.where("ownerId", "==", uid), (batch, ref) => {
          batch.update(ref, { ownerId: "" });
        });
        await updateAll(db, list.where("pinnedBy", "array-contains", uid), (batch, ref) => {
          batch.update(ref, { pinnedBy: FieldValue.arrayRemove(uid) });
        });
      }
      if ((await family.get()).data()?.createdBy === uid) await family.update({ createdBy: "" });
    }
  }

  await updateAll(db, invites.where("createdBy", "==", uid), drop);
  // A used code must stay used, without saying who used it.
  await updateAll(db, invites.where("usedBy", "==", uid), (batch, ref) => {
    batch.update(ref, { usedBy: "deleted" });
  });
  await db.recursiveDelete(userRef);
  await db.collection("usage").doc(uid).delete();
}

/**
 * Deletes the caller's account. App Check is deliberately not enforced: the
 * web deletion page calls this too, and a signed-in user deleting their own
 * data is exactly what it is for.
 */
export const deleteAccount = onCall(
  { region: "europe-west1", timeoutSeconds: 300 },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "Sign in first");
    try {
      await eraseAccount(getFirestore(), uid);
      await getAuth().deleteUser(uid);
    } catch (err) {
      console.error("deleteAccount failed", err);
      throw new HttpsError("internal", "המחיקה לא הושלמה. נסה שוב.");
    }
    return { deleted: true };
  },
);
