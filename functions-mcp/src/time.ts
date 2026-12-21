// Calendar-day arithmetic in a named timezone, without a date library.
// The app decides the day of a meal by its eatenAt in the device's local zone,
// midnight to midnight (DateTimes.kt); the server has to pick a zone, so it is
// configurable (MCP_TIMEZONE) and defaults to Israel.

export const DEFAULT_TZ = "Asia/Jerusalem";

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

export function isIsoDate(s: string): boolean {
  const m = ISO_DATE.exec(s);
  if (!m) return false;
  const d = new Date(Date.UTC(+m[1], +m[2] - 1, +m[3]));
  return d.getUTCFullYear() === +m[1] && d.getUTCMonth() === +m[2] - 1 && d.getUTCDate() === +m[3];
}

/** Offset of [tz] from UTC at [instant], in ms (positive east of Greenwich). */
function offsetMs(instant: number, tz: string): number {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: tz, hourCycle: "h23",
    year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit",
  }).formatToParts(new Date(instant));
  const get = (t: string) => Number(parts.find((p) => p.type === t)!.value);
  const asUtc = Date.UTC(get("year"), get("month") - 1, get("day"), get("hour"), get("minute"), get("second"));
  return asUtc - Math.floor(instant / 1000) * 1000;
}

/** The instant at which the wall clock in [tz] reads the given date and time. */
export function zonedToInstant(date: string, hh: number, mm: number, tz: string): number {
  const m = ISO_DATE.exec(date);
  if (!m) throw new Error(`bad date ${date}`);
  const wall = Date.UTC(+m[1], +m[2] - 1, +m[3], hh, mm, 0);
  // Two passes settle the offset across a DST change.
  let guess = wall - offsetMs(wall, tz);
  guess = wall - offsetMs(guess, tz);
  return guess;
}

/** yyyy-MM-dd of [instant] on the wall clock of [tz]. */
export function localDate(instant: number, tz: string): string {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: tz, year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(new Date(instant));
  const get = (t: string) => parts.find((p) => p.type === t)!.value;
  return `${get("year")}-${get("month")}-${get("day")}`;
}

/** HH:mm of [instant] on the wall clock of [tz]. */
export function localTime(instant: number, tz: string): string {
  return new Intl.DateTimeFormat("en-GB", {
    timeZone: tz, hour: "2-digit", minute: "2-digit", hourCycle: "h23",
  }).format(new Date(instant));
}

export function addDays(date: string, days: number): string {
  const m = ISO_DATE.exec(date)!;
  const d = new Date(Date.UTC(+m[1], +m[2] - 1, +m[3] + days));
  return d.toISOString().slice(0, 10);
}

/** [start, end) of a local day, as epoch ms. End is the start of the next day. */
export function dayBounds(date: string, tz: string): [number, number] {
  return [zonedToInstant(date, 0, 0, tz), zonedToInstant(addDays(date, 1), 0, 0, tz)];
}

/** 0 = Sunday .. 6 = Saturday. */
export function dayOfWeek(date: string): number {
  const m = ISO_DATE.exec(date)!;
  return new Date(Date.UTC(+m[1], +m[2] - 1, +m[3])).getUTCDay();
}

/** The Friday on or before [date] — the key a weekly measurement is filed under. */
export function fridayOnOrBefore(date: string): string {
  return addDays(date, -((dayOfWeek(date) - 5 + 7) % 7));
}

export function daysBetween(from: string, to: string): number {
  const f = ISO_DATE.exec(from)!;
  const t = ISO_DATE.exec(to)!;
  return Math.round((Date.UTC(+t[1], +t[2] - 1, +t[3]) - Date.UTC(+f[1], +f[2] - 1, +f[3])) / 86_400_000);
}
