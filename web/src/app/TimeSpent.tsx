import { useState } from 'react';
import type { Morning } from './api.ts';
import { format, totals } from './timeSpent.ts';

/** How long went into each label: this month or all time. */
export function TimeSpent({ mornings, today, onBack }: { mornings: Record<string, Morning>; today: string; onBack: () => void }) {
  const [all, setAll] = useState(false);
  const list = totals(Object.values(mornings), all ? null : today.slice(0, 8) + '01');
  const max = list[0]?.minutes ?? 1;
  return (
    <main className="wrap spent enter">
      <a className="back" href="/app/log" onClick={(e) => (e.preventDefault(), onBack())}>
        Log
      </a>
      <div className="head">
        <h1>Time spent</h1>
        <div className="seg" role="group" aria-label="Range">
          <button aria-pressed={!all} onClick={() => setAll(false)}>
            This month
          </button>
          <button aria-pressed={all} onClick={() => setAll(true)}>
            All time
          </button>
        </div>
      </div>
      {list.length === 0 && <p className="dim empty">No pomodoros yet.</p>}
      {list.map((t) => (
        <div className="total" key={t.label ?? ''}>
          <div>
            <span className={t.label ? '' : 'dim'}>{t.label ?? 'No label'}</span>
            <span>{format(t.minutes)}</span>
          </div>
          <div className="bar">
            <i style={{ width: `${(t.minutes / max) * 100}%` }} />
          </div>
        </div>
      ))}
    </main>
  );
}
