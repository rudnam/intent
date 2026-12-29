import { counts, pomodoroLabel, type Morning } from './api.ts';
import { clock, minuteOfDay, START_HOUR } from './days.ts';
import { w } from './words.ts';

export const DAY_FROM = START_HOUR * 60;
export const DAY_TO = DAY_FROM + 24 * 60;
export const DEFAULT_FROM = 5 * 60;
export const DEFAULT_TO = 7 * 60 + 30;
export const DEFAULT_TICKS = ['5:00', '6:00', '7:00', '7:30'] as const;

export type Window = {
  from: number;
  to: number;
  ticks: readonly string[];
};

export const DEFAULT_WINDOW: Window = {
  from: DEFAULT_FROM,
  to: DEFAULT_TO,
  ticks: DEFAULT_TICKS,
};

export type Bar = {
  left: number;
  width: number;
  tip: string;
};

type Span = { from: number; to: number; tip: string };

const pad = (n: number) => String(n).padStart(2, '0');

function fmtHour(m: number): string {
  return `${Math.floor(m / 60) % 24}:${pad(m % 60)}`;
}

function spansOf(m?: Morning): Span[] {
  const out: Span[] = [];
  let n = 0;
  for (const p of m?.pomodoros ?? []) {
    if (!p.end || !counts(p)) continue;
    const from = minuteOfDay(p.start);
    const toRaw = minuteOfDay(p.end);
    const to = Math.min(DAY_TO, p.end > p.start && toRaw < from ? toRaw + 24 * 60 : toRaw);
    if (to > from) {
      const tip = w.pomodoroTip(++n, clock(p.start), clock(p.end));
      const lbl = pomodoroLabel(p, m);
      out.push({ from, to, tip: lbl ? `${tip} · ${lbl}` : tip });
    }
  }
  return out;
}

export function windowOf(mornings: (Morning | undefined)[]): Window {
  const spans = mornings.flatMap(spansOf);
  if (spans.length === 0) return DEFAULT_WINDOW;

  const minStart = Math.min(...spans.map((s) => s.from));
  const maxEnd = Math.max(...spans.map((s) => s.to));
  if (minStart >= DEFAULT_FROM && maxEnd <= DEFAULT_TO) return DEFAULT_WINDOW;

  let from = Math.max(DAY_FROM, Math.floor(minStart / 60) * 60);
  let to = Math.min(DAY_TO, Math.ceil(maxEnd / 60) * 60);
  let span = Math.max(180, to - from);
  span = Math.min(24 * 60, Math.ceil(span / 180) * 180);
  to = Math.min(DAY_TO, from + span);
  from = Math.max(DAY_FROM, to - span);

  const step = (to - from) / 3;
  const ticks = [0, 1, 2, 3].map((i) => fmtHour(from + i * step));
  return { from, to, ticks };
}

export function barsOf(m?: Morning, win: Window = DEFAULT_WINDOW): Bar[] {
  const span = win.to - win.from;
  if (span <= 0) return [];
  const bars: Bar[] = [];
  for (const s of spansOf(m)) {
    const left = Math.max(0, (s.from - win.from) / span);
    const right = Math.min(1, (s.to - win.from) / span);
    if (right <= left) continue;
    bars.push({ left, width: right - left, tip: s.tip });
  }
  return bars;
}
