// The pomodoro timer as plain functions, the web's version of the phone's
// FocusService: focus, a break, focus again, until Stop. Each step returns
// the new timer and the morning writes it implies; App.tsx applies them.

import type { Focus, Morning, Pomodoro, Settings } from './api.ts';
import { dayOf } from './days.ts';

const MINUTE = 60_000;

/** A change to the morning of day: pomodoros to merge in or delete, a label to set. */
export type MorningWrite = { day: string; pomodoros: Pomodoro[]; label?: string; deleted?: number[]; routine?: Morning['routine']; journal?: Morning['journal'] };

/** Which sound to play: start when a pomodoro begins, end when one finishes. */
export type Sound = 'start' | 'end' | null;

export type Step = { focus: Focus; writes: MorningWrite[]; sound: Sound };

function focusPhase(now: number, number: number, s: Settings, run?: number): Focus {
  const length = s.focusMinutes * MINUTE;
  return { phase: 'focus', startedAt: now, endsAt: now + length, number, length, label: s.label || undefined, device: 'web', run, updatedAt: now };
}

export function start(now: number, s: Settings): Step {
  const lbl = s.label.trim() || undefined;
  const f = focusPhase(now, 1, s, now);
  return { focus: f, writes: [{ day: dayOf(now), pomodoros: [{ start: now, label: lbl }], label: lbl }], sound: 'start' };
}

export function pause(f: Focus, now: number): Focus {
  return { ...f, paused: true, left: Math.max(0, f.endsAt - now), updatedAt: now };
}

export function resume(f: Focus, now: number): Focus {
  return { ...f, paused: false, endsAt: now + (f.left ?? 0), left: 0, updatedAt: now };
}

/** Stopping mid-pomodoro keeps it in the log as unfinished. */
export function stop(f: Focus, now: number): Step {
  const writes = f.phase === 'focus' ? [{ day: dayOf(f.startedAt), pomodoros: [{ start: f.startedAt, end: now, label: f.label?.trim() || undefined }] }] : [];
  return { focus: { ...f, phase: 'idle', paused: false, updatedAt: now }, writes, sound: null };
}

/**
 * The stop when this timer's run was stopped from elsewhere (the server's
 * copy says so), or null. The server has already ended the pomodoro that was
 * running then; one begun here since, before hearing of it, ends now.
 */
export function stoppedElsewhere(f: Focus, server: Focus | undefined, now: number): Step | null {
  if (f.phase === 'idle' || !f.run || server?.stopped !== f.run) return null;
  const s = stop(f, now);
  return f.startedAt === server.startedAt ? { ...s, writes: [] } : s;
}

/**
 * Moves the timer past the end of its phase, if it has reached it. A
 * pomodoro that ran its length counts even if the laptop slept through its
 * end; but a timer found more than a minute late stops there rather than
 * running pomodoros nobody sat through.
 */
export function advance(f: Focus, now: number, s: Settings): Step | null {
  if (f.phase === 'idle' || f.paused || now < f.endsAt) return null;
  const late = now - f.endsAt > MINUTE;
  const at = f.endsAt;
  const writes: MorningWrite[] = [];
  let next: Focus;
  const lbl = s.label.trim() || undefined;
  if (f.phase === 'focus') {
    writes.push({ day: dayOf(f.startedAt), pomodoros: [{ start: f.startedAt, end: at, done: true, label: f.label?.trim() || undefined }] });
    if (s.breakMinutes > 0) {
      const length = s.breakMinutes * MINUTE;
      next = { ...f, phase: 'break', startedAt: at, endsAt: at + length, length, updatedAt: now };
    } else {
      next = { ...focusPhase(at, f.number + 1, s, f.run), updatedAt: now };
      writes.push({ day: dayOf(at), pomodoros: [{ start: at, label: lbl }], label: lbl });
    }
  } else {
    next = { ...focusPhase(at, f.number + 1, s, f.run), updatedAt: now };
    writes.push({ day: dayOf(at), pomodoros: [{ start: at, label: lbl }], label: lbl });
  }
  if (late) {
    // Undo the phase that would have started; keep the finished pomodoro.
    return { focus: { ...f, phase: 'idle', updatedAt: now }, writes: writes.slice(0, f.phase === 'focus' ? 1 : 0), sound: null };
  }
  // A finished pomodoro ends with the end sound, even straight into the
  // next one; the start sound marks a pomodoro that begins after a break.
  return { focus: next, writes, sound: f.phase === 'focus' ? 'end' : 'start' };
}

/** Time left in the phase, never more than its length (the 25:01 bug). */
export function remaining(f: Focus, now: number): number {
  const left = f.paused ? (f.left ?? 0) : f.endsAt - now;
  return Math.min(f.length, Math.max(0, left));
}

/** Whether a timer is running, here or on the phone. */
export function running(f: Focus, now: number): boolean {
  return f.phase !== 'idle' && (f.paused === true || f.endsAt > now - 2 * MINUTE);
}
