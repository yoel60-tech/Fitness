// Runs on the Firestore emulator (see .github/workflows/verify.yml). Needs `npm run build`.
const test = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp } = require("../node_modules/firebase-admin/lib/app");
const { getFirestore } = require("../node_modules/firebase-admin/lib/firestore");
const { eraseAccount } = require("../lib/account");

initializeApp({ projectId: process.env.GCLOUD_PROJECT || "demo-fitness" });
const db = getFirestore();
const exists = async (path) => (await db.doc(path).get()).exists;

async function seedFamily(family, members) {
  await db.doc(`families/${family}`).set({ name: family, createdBy: members[0] });
  for (const uid of members) {
    await db.doc(`users/${uid}`).set({ familyId: family });
    await db.doc(`users/${uid}/entries/e1`).set({ totalCalories: 100 });
    await db.doc(`users/${uid}/measurements/2026-12-18`).set({ weightKg: 70 });
    await db.doc(`usage/${uid}`).set({ day: "2026-12-23" });
  }
  await db.doc(`families/${family}/savedMeals/m1`).set({ ownerId: members[0], pinnedBy: members });
  await db.doc(`invites/${family}-code`).set({ familyId: family, createdBy: members[0], usedBy: null });
}

test("deleting one member keeps the shared list, without their id", async () => {
  await seedFamily("fam-two", ["del-a", "del-b"]);
  await eraseAccount(db, "del-a");

  for (const path of ["users/del-a", "users/del-a/entries/e1", "users/del-a/measurements/2026-12-18",
    "usage/del-a", "invites/fam-two-code"]) {
    assert.equal(await exists(path), false, path);
  }
  assert.equal(await exists("users/del-b/entries/e1"), true);
  const meal = (await db.doc("families/fam-two/savedMeals/m1").get()).data();
  assert.equal(meal.ownerId, "");
  assert.deepEqual(meal.pinnedBy, ["del-b"]);
  assert.equal((await db.doc("families/fam-two").get()).data().createdBy, "");
});

test("the last member takes the family with them, and twice is harmless", async () => {
  await seedFamily("fam-solo", ["del-solo"]);
  await eraseAccount(db, "del-solo");
  await eraseAccount(db, "del-solo");

  for (const path of ["users/del-solo", "families/fam-solo", "families/fam-solo/savedMeals/m1",
    "invites/fam-solo-code"]) {
    assert.equal(await exists(path), false, path);
  }
});
