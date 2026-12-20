import { readFileSync, existsSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { initializeApp, cert } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";

const HERE = dirname(fileURLToPath(import.meta.url));

/**
 * Opens Firestore with a service-account key.
 *
 * Exits rather than falling back to application-default credentials: ADC on a
 * developer machine can quietly point at a different project, and a macro
 * backfill written into the wrong database is not something you notice quickly.
 */
export function openFirestore() {
  const envPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  const localPath = join(HERE, "serviceAccount.json");
  const path = envPath && existsSync(envPath) ? envPath
    : existsSync(localPath) ? localPath
      : null;

  if (!path) {
    console.error(
      [
        "No service-account key found.",
        "",
        "  1. Firebase Console -> project fitness-ffe92 -> Project settings",
        "     -> Service accounts -> Generate new private key",
        "  2. Save it as scripts/macros/serviceAccount.json",
        "",
        "That file is a full-admin credential: it bypasses every security rule.",
        "It is gitignored. Never paste it anywhere. If it leaks, revoke it from",
        "the same console page.",
      ].join("\n"),
    );
    process.exit(1);
  }

  const key = JSON.parse(readFileSync(path, "utf8"));
  initializeApp({ credential: cert(key), projectId: key.project_id });
  console.log(`connected to ${key.project_id} as ${key.client_email}`);
  return getFirestore();
}

/**
 * The matching key for one logged food: name, unit, and calories.
 *
 * Calories rather than quantity because within one food the macros scale with
 * the calories, so the calories ARE the portion, expressed in the one dimension
 * already trusted. Name alone would give 100 g and 300 g of rice the same
 * answer; name and unit would too, since "גרם" is the unit in both.
 *
 * Deliberately conservative — it does not reproduce HebrewFoodText's prefix
 * stripping or plural folding. Over-normalising merges genuinely different
 * foods, and there is no undo once macros are written.
 */
export const norm = (s) =>
  String(s ?? "")
    .normalize("NFC")
    .trim()
    .replace(/\s+/g, " ")
    .replace(/[.,;:!?"'״׳]+$/u, "")
    .toLowerCase();

export const keyOf = (item) =>
  [norm(item.name), norm(item.unit ?? ""), Math.round(Number(item.calories) || 0)].join("");

/** True when this food still needs at least one macro figure. */
export const needsMacros = (data) =>
  ["carbsG", "fatG", "fiberG"].some((k) => !Number.isFinite(data?.[k]));

export const round1 = (n) => Math.round(n * 10) / 10;
