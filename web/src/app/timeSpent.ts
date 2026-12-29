import { counts, pomodoroLabel, type Morning } from './api.ts';
import { w } from './words.ts';

export type Total = { label: string | null; minutes: number };

/** Minutes of pomodoros that count (as long as they ran) per label from the day `from` on (all days when null), most first. */
export function totals(mornings: Morning[], from: string | null): Total[] {
  const by = new Map<string | null, number>();
  for (const m of mornings) {
    if (from && m.day < from) continue;
    for (const p of m.pomodoros) {
      if (!p.end || !counts(p)) continue;
      const ms = Math.max(0, p.end - p.start);
      const key = pomodoroLabel(p, m) ?? null;
      by.set(key, (by.get(key) ?? 0) + ms);
    }
  }
  return [...by]
    .map(([label, ms]) => ({ label, minutes: Math.floor(ms / 60_000) }))
    .filter((t) => t.minutes > 0)
    .sort((a, b) => b.minutes - a.minutes);
}

/** "9 h 05", "45 min" */
export function format(minutes: number): string {
  return w.minutesLong(minutes);
}
