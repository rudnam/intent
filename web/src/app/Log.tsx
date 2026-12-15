import type { Morning } from './api.ts';
import { addDays, clock, MONTH_NAMES, parseDay, short } from './days.ts';
import { Timeline } from './Timeline.tsx';

type Row = { day: string; m?: Morning; label?: string };

/** One row per day from the first morning on record to today, newest first. */
function rows(mornings: Record<string, Morning>, today: string): Row[] {
  const days = Object.keys(mornings).sort();
  if (days.length === 0) return [];
  const out: Row[] = [];
  let last: string | undefined;
  for (let d = days[0]; d <= today; d = addDays(d, 1)) {
    const m = mornings[d];
    const l = m?.pomodoros.length ? m.label : undefined;
    out.push({ day: d, m, label: l && l !== last ? l : undefined });
    if (l) last = l;
  }
  return out.reverse();
}

function walk(m?: Morning): string {
  if (!m) return '—';
  if (m.walkSkipped) return 'No walk';
  if (m.walkStart) return `${clock(m.walkStart)}–${m.walkEnd ? clock(m.walkEnd) : '…'}`;
  return m.pomodoros.some((x) => x.done || !x.end) ? '' : '—';
}

function focus(m?: Morning): string {
  const p = (m?.pomodoros ?? []).filter((x) => x.done || !x.end);
  if (p.length === 0) return '';
  const end = p[p.length - 1].end;
  return `${clock(p[0].start)}–${end ? clock(end) : '…'} · ${p.filter((x) => x.done).length}`;
}

export function Log({ mornings, today, onTimeSpent }: { mornings: Record<string, Morning>; today: string; onTimeSpent: () => void }) {
  const list = rows(mornings, today);
  if (list.length === 0) {
    return (
      <main className="wrap log enter">
        <p className="dim empty">Each morning gets one row here, starting with your first walk or pomodoro.</p>
      </main>
    );
  }
  const groups: { name: string; rows: Row[] }[] = [];
  for (const r of list) {
    const d = parseDay(r.day);
    const name = MONTH_NAMES[d.getMonth()] + (d.getFullYear() !== parseDay(today).getFullYear() ? ` ${d.getFullYear()}` : '');
    if (groups.at(-1)?.name !== name) groups.push({ name, rows: [] });
    groups.at(-1)!.rows.push(r);
  }
  return (
    <main className="wrap log enter">
      {groups.map((g, i) => (
        <section key={g.name}>
          <div className="month">
            <h1>{g.name}</h1>
            {i === 0 && (
              <a className="back more" href="/app/time" onClick={(e) => (e.preventDefault(), onTimeSpent())}>
                Time spent
                <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                  <path d="M5.6 3.5 9.1 7l-3.5 3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </a>
            )}
          </div>
          <div className="table">
            <div className="tr th">
              <span />
              <div className="axis">
                <span>5:00</span>
                <span>6:00</span>
                <span>7:00</span>
                <span>7:30</span>
              </div>
              <span>Walk</span>
              <span>Pomodoros</span>
              <span>Focus on</span>
            </div>
            {g.rows.map((r) => (
              <div className="tr" key={r.day}>
                <span className="day">{short(r.day)}</span>
                <Timeline m={r.m} />
                <span className={walk(r.m) === '—' ? 'faint' : ''}>{walk(r.m)}</span>
                <span>{focus(r.m)}</span>
                <span className="accent">{r.label}</span>
              </div>
            ))}
          </div>
        </section>
      ))}
    </main>
  );
}
