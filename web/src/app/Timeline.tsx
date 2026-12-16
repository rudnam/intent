import { counts, type Morning } from './api.ts';
import { clock, minuteOfDay } from './days.ts';
import { w } from './words.ts';

/** A morning as a bar from 5:00 to 7:30: the walk in green, pomodoros in orange. */
export const FROM = 5 * 60;
export const SPAN = 150;

export function Timeline({ m }: { m?: Morning }) {
  // tip is what hovering a bar says.
  const bars: { from: number; to: number; kind: string; tip: string }[] = [];
  if (m?.walkStart && m.walkEnd) {
    bars.push({ from: minuteOfDay(m.walkStart), to: minuteOfDay(m.walkEnd), kind: 'walk', tip: w.walkTip(clock(m.walkStart), clock(m.walkEnd)) });
  }
  let n = 0;
  for (const p of m?.pomodoros ?? []) {
    if (p.end && counts(p)) bars.push({ from: minuteOfDay(p.start), to: minuteOfDay(p.end), kind: 'pom', tip: w.pomodoroTip(++n, clock(p.start), clock(p.end)) });
  }
  return (
    <div className="track" aria-hidden="true">
      {bars.map((b, i) => {
        const left = Math.max(0, (b.from - FROM) / SPAN);
        const right = Math.min(1, (b.to - FROM) / SPAN);
        if (right <= 0 || left >= 1) return null;
        return <i key={i} className={b.kind} data-tip={b.tip} style={{ left: `${left * 100}%`, width: `${Math.max(0.6, (right - left) * 100)}%` }} />;
      })}
    </div>
  );
}
