import { EditDay } from './EditDay.tsx';
import { counts, pomodoroLabel, type Morning, type RoutineItem, type Tick } from './api.ts';
import { addDays, clock, parseDay, short } from './days.ts';
import { Face } from './Mood.tsx';
import { Timeline, TimelineAxis } from './Timeline.tsx';
import { windowOf, type Window } from './timeline.ts';
import { w } from './words.ts';

type Row = { day: string; m?: Morning; label?: string; mood?: number };

/** One row per day from the first morning on record to today, newest first. */
function rows(mornings: Record<string, Morning>, today: string): Row[] {
  const days = Object.keys(mornings).sort();
  if (days.length === 0) return [];
  const out: Row[] = [];
  for (let d = days[0]; d <= today; d = addDays(d, 1)) {
    const m = mornings[d];
    const counted = (m?.pomodoros ?? []).filter(counts);
    const distinctLabels = [...new Set(counted.map((p) => pomodoroLabel(p, m)).filter((l): l is string => !!l))];
    const l = distinctLabels.length ? distinctLabels.join(' · ') : m?.pomodoros.length ? m.label : undefined;
    const mood = m?.journal?.mood && m.journal.mood >= 1 && m.journal.mood <= 5 ? m.journal.mood : undefined;
    out.push({ day: d, m, label: l || undefined, mood });
  }
  return out.reverse();
}

function focus(m?: Morning): string {
  const p = (m?.pomodoros ?? []).filter(counts);
  if (p.length === 0) return '—';
  const end = p[p.length - 1].end;
  return `${clock(p[0].start)}–${end ? clock(end) : '…'} · ${p.filter((x) => x.end).length}`;
}

type Props = {
  mornings: Record<string, Morning>;
  today: string;
  items: RoutineItem[];
  /** The day whose details are open. */
  open?: string;
  onOpen: (day?: string) => void;
  onTimeSpent: () => void;
  onSave: (day: string, ticks: Record<string, Tick>, deleted: number[]) => void;
  onJournal: (day: string) => void;
};

/** The columns of a row, which opens the day. */
function Day({ r, win, onOpen }: { r: Row; win: Window; onOpen: () => void }) {
  const text = focus(r.m);
  return (
    <button className="tr" aria-haspopup="dialog" onClick={onOpen}>
      <span className="day">{short(r.day)}</span>
      <Timeline m={r.m} window={win} />
      <span className={text === '—' ? 'faint' : ''}>{text}</span>
      <span className="accent label-col">{r.label}</span>
      <span className="mood-col">{r.mood ? <Face mood={r.mood} on size={18} /> : null}</span>
    </button>
  );
}

export function Log({ mornings, today, items, open, onOpen, onTimeSpent, onSave, onJournal }: Props) {
  const list = rows(mornings, today);
  if (list.length === 0) {
    return (
      <main className="wrap log enter">
        <p className="dim empty">{w.logEmpty}</p>
      </main>
    );
  }
  const groups: { name: string; rows: Row[] }[] = [];
  for (const r of list) {
    const d = parseDay(r.day);
    const name = w.month(d.getMonth(), d.getFullYear() !== parseDay(today).getFullYear() ? d.getFullYear() : null);
    if (groups.at(-1)?.name !== name) groups.push({ name, rows: [] });
    groups.at(-1)!.rows.push(r);
  }
  return (
    <main className="wrap log enter">
      {groups.map((g, i) => {
        const win = windowOf(g.rows.map((r) => r.m));
        return (
          <section key={g.name}>
            <div className="month">
              <h1>{g.name}</h1>
              {i === 0 && (
                <a className="back more" href="/app/review" onClick={(e) => (e.preventDefault(), onTimeSpent())}>
                  {w.review}
                  <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                    <path d="M5.6 3.5 9.1 7l-3.5 3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                  </svg>
                </a>
              )}
            </div>
            <div className="table">
              <div className="tr th">
                <span />
                <TimelineAxis window={win} />
                <span>{w.pomodoros}</span>
                <span>{w.focusOn}</span>
                <span />
              </div>
              {g.rows.map((r) => (
                <Day key={r.day} r={r} win={win} onOpen={() => onOpen(r.day)} />
              ))}
            </div>
          </section>
        );
      })}
      {open && (
        <EditDay
          day={open}
          m={mornings[open]}
          items={items}
          onSave={(ticks, deleted) => onSave(open, ticks, deleted)}
          onJournal={() => onJournal(open)}
          onClose={() => onOpen(undefined)}
        />
      )}
    </main>
  );
}
