import { test } from "node:test";
import assert from "node:assert/strict";
import { addDays, dayBounds, fridayOnOrBefore, localDate, localTime, zonedToInstant } from "./time";

const TZ = "Asia/Jerusalem";

test("a local day is midnight to midnight in the zone, not in UTC", () => {
  // 2026-07-01 is summer time in Israel (UTC+3).
  const [start, end] = dayBounds("2026-07-01", TZ);
  assert.equal(new Date(start).toISOString(), "2026-06-30T21:00:00.000Z");
  assert.equal(new Date(end).toISOString(), "2026-07-01T21:00:00.000Z");
  // Winter time (UTC+2).
  assert.equal(new Date(dayBounds("2026-12-21", TZ)[0]).toISOString(), "2026-12-20T22:00:00.000Z");
});

test("a late-night meal belongs to the local day it was eaten", () => {
  const eaten = Date.parse("2026-12-21T22:30:00Z"); // 00:30 on the 22nd locally
  assert.equal(localDate(eaten, TZ), "2026-12-22");
  assert.equal(localTime(eaten, TZ), "00:30");
});

test("day length across the DST change is 23 hours", () => {
  // Israel springs forward on the Friday before the last Sunday of March.
  const [s, e] = dayBounds("2026-03-27", TZ);
  assert.equal((e - s) / 3_600_000, 23);
});

test("zonedToInstant round-trips", () => {
  const t = zonedToInstant("2026-12-21", 8, 15, TZ);
  assert.equal(localDate(t, TZ), "2026-12-21");
  assert.equal(localTime(t, TZ), "08:15");
});

test("the measurement key is the Friday on or before the date", () => {
  assert.equal(fridayOnOrBefore("2026-12-18"), "2026-12-18"); // a Friday
  assert.equal(fridayOnOrBefore("2026-12-21"), "2026-12-18"); // Monday
  assert.equal(fridayOnOrBefore("2026-12-19"), "2026-12-18"); // Saturday
  assert.equal(addDays("2026-12-31", 1), "2027-01-01");
});
