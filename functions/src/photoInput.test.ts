import { test } from "node:test";
import assert from "node:assert/strict";
import { jpegBase64, MAX_BASE64_LENGTH } from "./photoInput.ts";

test("accepts a base64 JPEG", () => {
  const data = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]).toString("base64");
  assert.equal(jpegBase64(data), data);
});

test("refuses other formats, garbage and oversized uploads", () => {
  assert.equal(jpegBase64(Buffer.from([0x89, 0x50, 0x4e, 0x47]).toString("base64")), null);
  assert.equal(jpegBase64("/9j/ not base64!"), null);
  assert.equal(jpegBase64("/9j/" + "A".repeat(MAX_BASE64_LENGTH)), null);
  assert.equal(jpegBase64(undefined), null);
});
