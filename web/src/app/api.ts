// The server's API, in the same JSON the phone keeps.

export type Pomodoro = { start: number; end?: number; done?: boolean; label?: string };

/** A stop within a pomodoro's first minute is taken as a slip and left out. */
export const MIN_COUNTED_MS = 60_000;

/**
 * Whether a pomodoro counts: running, finished, or stopped after at least a minute.
 * One stopped early counts for the time it ran and looks like any other, just shorter.
 */
export const counts = (p: Pomodoro): boolean => !p.end || !!p.done || p.end - p.start >= MIN_COUNTED_MS;

export type Morning = {
  day: string;
  label?: string;
  pomodoros: Pomodoro[];
  /** Start times of the pomodoros deleted from this day. */
  deleted?: number[];
  /** Routine ticks by item id; the later change to an item wins. */
  routine?: Record<string, Tick>;
  journal?: Journal;
};

/** What was written about a day: the entry, and how the day felt. */
export type Journal = {
  text: string;
  /** What to do first the next morning; no longer asked for, shown where it was written. */
  tomorrow?: string;
  /** 1 (awful) to 5 (great), 0 once taken back. */
  mood?: number;
  /** The entry's version: when it last changed. */
  at: number;
  /** Who wrote this version. */
  by?: string;
  /** The version this was edited from (0: none), while the server doesn't have it. */
  base?: number;
};

export type Tick = { done: boolean; at: number };

export type RoutinePart = 'morning' | 'day' | 'evening';

/** An item of the routine checklist. */
export type RoutineItem = { id: string; name: string; part?: RoutinePart; days?: number[] };

/** The label a pomodoro belongs to, falling back to the day's legacy label. */
export const pomodoroLabel = (p: Pomodoro, m?: Morning): string | undefined => p.label?.trim() || m?.label?.trim() || undefined;

/** Whether every item of the routine is ticked (never, when there are none). */
export const allDone = (items: RoutineItem[], m?: Morning): boolean => items.length > 0 && items.every((i) => m?.routine?.[i.id]?.done);

export type Settings = {
  label: string;
  focusMinutes: number;
  breakMinutes: number;
  routine?: RoutineItem[];
  timeZone?: string;
  updatedAt: number;
};

export type Phase = 'idle' | 'focus' | 'break';

export type Focus = {
  phase: Phase;
  startedAt: number;
  endsAt: number;
  paused?: boolean;
  left?: number;
  number: number;
  length: number;
  label?: string;
  device: 'phone' | 'web';
  /** When the session's first pomodoro started: the same until Stop. */
  run?: number;
  /** The last run stopped from elsewhere, as the server says. */
  stopped?: number;
  updatedAt: number;
};

export type Changes = { rev: number; mornings: Morning[]; settings?: Settings; focus?: Focus };

export class Unauthorized extends Error {}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(path, {
    method,
    headers: body === undefined ? {} : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    credentials: 'same-origin',
  });
  if (res.status === 401) throw new Unauthorized();
  if (!res.ok) {
    const e = await res.json().catch(() => ({ error: res.statusText }));
    throw new Error(e.error ?? res.statusText);
  }
  return res.status === 204 ? (undefined as T) : res.json();
}

export const api = {
  me: () => request<{ email: string }>('GET', '/api/me'),
  sync: (after: number) =>
    request<Changes>('GET', `/api/sync?after=${after}&tz=${encodeURIComponent(Intl.DateTimeFormat().resolvedOptions().timeZone)}`),
  putMorning: (m: Partial<Morning> & { day: string }) =>
    request<Morning>('PUT', `/api/mornings/${m.day}`, { pomodoros: [], ...m }),
  putSettings: (s: Settings) => request<Settings>('PUT', '/api/settings', s),
  putFocus: (f: Focus) => request<Focus>('PUT', '/api/focus', f),
  signOut: () => request<void>('POST', '/api/auth/signout'),
  describeClient: (q: string) => request<{ client_name: string; redirect_host: string }>('GET', `/api/mcp/authorize?${q}`),
  decideClient: (body: Record<string, unknown>) => request<{ redirect_to: string }>('POST', '/api/mcp/authorize', body),
};

export const DEFAULT_SETTINGS: Settings = { label: '', focusMinutes: 25, breakMinutes: 5, updatedAt: 0 };
export const IDLE: Focus = { phase: 'idle', startedAt: 0, endsAt: 0, number: 0, length: 0, device: 'web', updatedAt: 0 };
