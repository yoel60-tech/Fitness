// Checks on an uploaded plate photo, before it costs anything.

/** About 3 MB of JPEG; the app sends a few hundred KB. */
export const MAX_BASE64_LENGTH = 4_000_000;

/** The base64 JPEG the app sent, or null when it is not one. */
export function jpegBase64(value: unknown): string | null {
  if (typeof value !== "string" || value.length === 0 || value.length > MAX_BASE64_LENGTH) return null;
  // FF D8 FF, the start of every JPEG, is "/9j/" in base64.
  if (!value.startsWith("/9j/") || !/^[A-Za-z0-9+/]+={0,2}$/.test(value)) return null;
  return value;
}
