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
  /** Whether the day is skipped: no habit is due on it. The later change wins. */
  skip?: Tick;
};

export type Tick = { done: boolean; at: number };

/**
 * A habit (an item of the routine, in the API): due every day, on days (0 is
 * Sunday) or times a week. One with pomodoro is done by finishing a pomodoro on it.
 */
export type Habit = {
  id: string;
  name: string;
  days?: number[];
  times?: number;
  pomodoro?: boolean;
  /** Former names, which older pomodoros carry. */
  was?: string[];
  /** From before habits: kept, not shown. */
  part?: string;
};

/** The label a pomodoro belongs to, falling back to the day's legacy label. */
export const pomodoroLabel = (p: Pomodoro, m?: Morning): string | undefined => p.label?.trim() || m?.label?.trim() || undefined;

export type Settings = {
  label: string;
  focusMinutes: number;
  breakMinutes: number;
  routine?: Habit[];
  /** What this app knows of a habit, so the server keeps what an older one leaves out. */
  v?: number;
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
