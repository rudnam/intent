// The week's alarm, as the phone keeps it: a time for each weekday (Su to Sa,
// minutes after midnight) or null for off, and one date skipped once.

import { parseDay } from './days.ts';

export type Alarm = {
  alarms: (number | null)[];
  skip?: string;
  /** What it rings with; missing is the phone's own alarm sound. */
  sound?: Sound;
  updatedAt: number;
  /** The phone has this version and will ring it. */
  onPhone?: boolean;
};

/** The phone's own alarm sound, or one of Intent's (sounds/make.py), which play here too. */
export const SOUNDS = ['phone', 'marimba', 'bell', 'pulse'] as const;
export type Sound = (typeof SOUNDS)[number];

/** The file of one of Intent's sounds; the phone's own can't be played here. */
export const soundFile = (s: Sound): string | null => (s === 'phone' ? null : `/sounds/alarm_${s}.wav`);

const pad = (n: number) => String(n).padStart(2, '0');
/** "2026-12-17" */
export const dateOf = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/** "5:00" */
export const hm = (minutes: number) => `${Math.floor(minutes / 60)}:${pad(minutes % 60)}`;

/** "05:00", for a time input. */
export const hhmm = (minutes: number) => `${pad(Math.floor(minutes / 60))}:${pad(minutes % 60)}`;

/** Minutes after midnight from "05:00"; null if it isn't a time. */
export function minutesOf(value: string): number | null {
  const m = /^(\d{1,2}):(\d{2})$/.exec(value);
  if (!m) return null;
  const h = Number(m[1]), min = Number(m[2]);
  return h < 24 && min < 60 ? h * 60 + min : null;
}

/** When the alarm rings next, strictly after now; null when every day is off. */
export function nextAlarm(a: Alarm, now: Date): Date | null {
  for (let i = 0; i <= 7; i++) {
    const date = new Date(now.getFullYear(), now.getMonth(), now.getDate() + i);
    const m = a.alarms[date.getDay()];
    if (m == null || a.skip === dateOf(date)) continue;
    const at = new Date(date.getFullYear(), date.getMonth(), date.getDate(), Math.floor(m / 60), m % 60);
    if (at > now) return at;
  }
  return null;
}

/** The alarm with its next ring skipped, or with the skip undone. */
export function skipNext(a: Alarm, now: Date, skip: boolean): Alarm {
  const next = skip ? nextAlarm({ ...a, skip: undefined }, now) : null;
  return { ...a, skip: next ? dateOf(next) : undefined };
}

/** The skipped date, if it is still ahead (a skip in the past means nothing). */
export function skipping(a: Alarm, now: Date): string | undefined {
  return a.skip && parseDay(a.skip) >= new Date(now.getFullYear(), now.getMonth(), now.getDate(), 12) ? a.skip : undefined;
}
