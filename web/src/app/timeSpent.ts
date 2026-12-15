import type { Morning } from './api.ts';

export type Total = { label: string | null; minutes: number };

/** Minutes of finished pomodoros per label from the day `from` on (all days when null), most first. */
export function totals(mornings: Morning[], from: string | null): Total[] {
  const by = new Map<string | null, number>();
  for (const m of mornings) {
    if (from && m.day < from) continue;
    const ms = m.pomodoros.reduce((s, p) => s + (p.done && p.end ? Math.max(0, p.end - p.start) : 0), 0);
    const key = m.label?.trim() || null;
    by.set(key, (by.get(key) ?? 0) + ms);
  }
  return [...by]
    .map(([label, ms]) => ({ label, minutes: Math.floor(ms / 60_000) }))
    .filter((t) => t.minutes > 0)
    .sort((a, b) => b.minutes - a.minutes);
}

/** "9 h 05", "45 min" */
export function format(minutes: number): string {
  return minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
}
