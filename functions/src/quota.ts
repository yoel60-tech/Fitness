// Daily usage limits for the calls that cost money. Pure logic, no Firebase.

export type CallKind = "text" | "photo" | "video" | "invite";

export interface Limits {
  /** Per user, per day. */
  perUser: Record<CallKind, number>;
  /** All users together, per day — the ceiling on the AI bill. */
  globalAi: number;
}

/** A positive number from the environment, or the default. 0 is allowed and means "off". */
function limit(env: Record<string, string | undefined>, name: string, fallback: number): number {
  const raw = env[name];
  const value = raw === undefined || raw.trim() === "" ? NaN : Number(raw);
  return Number.isFinite(value) && value >= 0 ? Math.floor(value) : fallback;
}

export function limitsFrom(env: Record<string, string | undefined>): Limits {
  return {
    perUser: {
      text: limit(env, "DAILY_AI_LIMIT", 40),
      photo: limit(env, "DAILY_PHOTO_LIMIT", 10),
      video: limit(env, "DAILY_VIDEO_LIMIT", 30),
      invite: limit(env, "DAILY_INVITE_ATTEMPTS", 10),
    },
    globalAi: limit(env, "GLOBAL_DAILY_AI_LIMIT", 500),
  };
}

/** Counters of one document, which restart when the day changes. */
export interface Counters {
  day?: string;
  counts?: Partial<Record<CallKind | "ai", number>>;
}

/** The counters after one more call, or null when the call is over the limit. */
export function consume(
  current: Counters | undefined,
  day: string,
  key: CallKind | "ai",
  max: number,
): Required<Counters> | null {
  const counts = current?.day === day ? { ...current.counts } : {};
  const used = counts[key] ?? 0;
  if (used >= max) return null;
  counts[key] = used + 1;
  return { day, counts };
}

/** Calendar day in Israel, which is when the app's users expect a reset. */
export function quotaDay(now: Date): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Jerusalem",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(now);
}
