import { useEffect } from 'react';
import { counts, pomodoroLabel, type Habit, type Morning } from './api.ts';
import { parseDay } from './days.ts';
import { historyOf } from './habits.ts';
import { format } from './timeSpent.ts';
import { w } from './words.ts';

/** A habit's last twelve weeks, a column each, and how the last six compare with the six before. */
export function HabitPage({ habit, mornings, today, onBack }: { habit: Habit; mornings: Record<string, Morning>; today: string; onBack: () => void }) {
  const h = historyOf(habit, mornings, today);
  useEffect(() => {
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onBack();
    addEventListener('keydown', esc);
    return () => removeEventListener('keydown', esc);
  });
  const names = [habit.name, ...(habit.was ?? [])].map((n) => n.trim().toLowerCase());
  const minutes = Object.values(mornings)
    .flatMap((m) => m.pomodoros.filter((p) => p.end && counts(p) && names.includes((pomodoroLabel(p, m) ?? '').toLowerCase())))
    .reduce((sum, p) => sum + (p.end! - p.start) / 60_000, 0);
  // A month is named over the first column that starts in it, unless the next one is too close.
  const month = (i: number) => parseDay(h.weeks[i].days[0]).getMonth();
  const named = h.weeks.map((_, i) => (i === 0 ? month(0) === month(2) : month(i) !== month(i - 1)));
  const rows: [string, string][] = [
    [w.last6Weeks, w.nDays(h.recent)],
    [w.the6Before, w.nDays(h.before)],
    habit.times ? [w.thisWeek, w.nOf(h.thisWeek, habit.times)] : [w.thisWeek, w.nDays(h.thisWeek)],
  ];
  if (habit.pomodoro) rows.push([w.focusTime, format(Math.floor(minutes))]);

  return (
    <main className="wrap habit enter">
      <a className="back" href="/app/" onClick={(e) => (e.preventDefault(), onBack())}>
        <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
          <path d="M8.4 3.5 4.9 7l3.5 3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
        {w.today}
      </a>
      <h1>{habit.name}</h1>
      <p className="hbig">
        {h.n} <span className="dim">{habit.times ? w.ofWeeksWith(h.of, habit.times) : habit.days ? w.ofSetDays(h.of) : h.of < 30 ? w.ofDays(h.of) : w.ofLastDays(h.of)}</span>
      </p>
      <div className="grid12" role="img" aria-label={`${w.last6Weeks}: ${w.nDays(h.recent)}`}>
        <div className="gdays">
          <span />
          {w.weekdays.map((d) => (
            <span key={d}>{d}</span>
          ))}
        </div>
        {h.weeks.map((wk, i) => (
          <div className="gweek" key={wk.days[0]} style={{ animationDelay: `${i * 14}ms` }}>
            <span>{named[i] && w.monthShort(month(i))}</span>
            {wk.days.map((d, j) => (
              <i key={d} className={d > today ? 'later' : wk.done[j] ? 'done' : wk.skipped[j] ? 'skip' : ''} />
            ))}
          </div>
        ))}
      </div>
      {rows.map(([a, b]) => (
        <div className="line" key={a}>
          <span className="dim">{a}</span>
          <span>{b}</span>
        </div>
      ))}
    </main>
  );
}
