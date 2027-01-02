import { useEffect, useRef, useState } from 'react';
import { counts, pomodoroLabel, type Habit, type Morning, type Tick } from './api.ts';
import { addDays, clock, label, parseDay } from './days.ts';
import { HabitTick } from './Habits.tsx';
import { dayShare, finishedOn, isDone, isDueOn, isSkipped, minutesOn } from './habits.ts';
import { w } from './words.ts';

const R = 17;
const AROUND = 2 * Math.PI * R;

type Props = {
  mornings: Record<string, Morning>;
  today: string;
  habits: Habit[];
  onSave: (day: string, ticks: Record<string, Tick>, deleted: number[], skip?: Tick) => void;
};

/** A month of days, each a ring that fills with the share of its habits done, and the chosen day under it. */
export function Progress({ mornings, today, habits, onSave }: Props) {
  const [day, setDay] = useState(today);
  const month = day.slice(0, 7);
  const first = `${month}-01`;
  const before = addDays(first, -1);
  const after = addDays(first, 32).slice(0, 7);
  // Nothing was asked before the first day on record.
  const start = Object.keys(mornings).reduce((a, b) => (b < a ? b : a), today);
  const days: string[] = [];
  for (let d = first; d.startsWith(month); d = addDays(d, 1)) days.push(d);
  const lastOf = (m: string) => (m === today.slice(0, 7) ? today : addDays(`${addDays(`${m}-01`, 32).slice(0, 7)}-01`, -1));
  const year = parseDay(day).getFullYear();

  return (
    <main className="wrap progress enter">
      <section>
        <div className="month">
          <h1>{w.month(parseDay(day).getMonth(), year !== parseDay(today).getFullYear() ? year : null)}</h1>
          <button aria-label={w.earlier} disabled={before < start} onClick={() => setDay(before)}>
            <Arrow d="M8.4 3.5 4.9 7l3.5 3.5" />
          </button>
          <button aria-label={w.nextMonth} disabled={after > today.slice(0, 7)} onClick={() => setDay(lastOf(after))}>
            <Arrow d="M5.6 3.5 9.1 7l-3.5 3.5" />
          </button>
        </div>
        <div className="cal" key={month}>
          {w.weekdays.map((d) => (
            <span key={d} aria-hidden="true">
              {d}
            </span>
          ))}
          {days.map((d, i) => {
            const m = mornings[d];
            const { done, of } = dayShare(habits, d, m);
            const skipped = isSkipped(m);
            const asked = d >= start && d <= today && !skipped;
            return (
              <button
                key={d}
                className={`day${asked && of > 0 && done === of ? ' all' : ''}${asked ? '' : ' none'}`}
                style={i === 0 ? { gridColumnStart: parseDay(d).getDay() + 1 } : undefined}
                disabled={d > today}
                aria-pressed={d === day}
                aria-label={`${label(d)}${skipped ? `, ${w.skipped}` : asked && of > 0 ? `, ${w.nOf(done, of)}` : ''}`}
                onClick={() => setDay(d)}
              >
                {asked && (
                  <svg width="40" height="40" viewBox="0 0 40 40" aria-hidden="true">
                    <circle cx="20" cy="20" r={R} />
                    <circle className="arc" cx="20" cy="20" r={R} strokeDasharray={AROUND} style={{ strokeDashoffset: AROUND * (1 - (of && done / of)), opacity: done ? 1 : 0 }} />
                  </svg>
                )}
                <b>{i + 1}</b>
              </button>
            );
          })}
        </div>
      </section>
      <Day key={day} day={day} m={mornings[day]} habits={habits} onSave={(...change) => onSave(day, ...change)} />
    </main>
  );
}

/** What was done on a day, to put right: its habits, its pomodoros, and whether it's skipped. */
function Day({ day, m, habits, onSave }: { day: string; m?: Morning; habits: Habit[]; onSave: (ticks: Record<string, Tick>, deleted: number[], skip?: Tick) => void }) {
  // The pomodoro asked about deleting.
  const [asking, setAsking] = useState<number>();
  const skipped = isSkipped(m);
  const pomodoros = (m?.pomodoros ?? []).filter(counts);
  const span = (start: number, end?: number) => `${clock(start)}–${end ? clock(end) : '…'}`;
  const asked = pomodoros.find((p) => p.start === asking);
  return (
    <section className="chosen">
      <div className="month">
        <h2>{label(day)}</h2>
        <button className="quiet" onClick={() => onSave({}, [], { done: !skipped, at: Date.now() })}>
          {skipped ? w.undoSkip : w.skipDay}
        </button>
      </div>
      {skipped && <p className="dim">{w.skipped}</p>}
      {habits.length === 0 && !skipped && <p className="dim">{w.noHabitsYet}</p>}
      {habits
        .filter((h) => (skipped ? isDone(h, m) : isDueOn(h, day) || isDone(h, m)))
        .map((h) => {
          const minutes = minutesOn(h, m);
          return (
            <div className="done-row" key={h.id}>
              {/* A finished pomodoro did it: deleting that is how to take it back. */}
              <HabitTick name={h.name} fixed={finishedOn(h, m)} on={isDone(h, m)} onTick={(done) => onSave({ [h.id]: { done, at: Date.now() } }, [])} />
              {minutes > 0 && <span className="dim">{w.minutesLong(minutes)}</span>}
            </div>
          );
        })}
      {pomodoros.length > 0 && <h3>{w.pomodoros}</h3>}
      {pomodoros.map((p) => (
        <button className="pom-row" key={p.start} aria-haspopup="dialog" onClick={() => setAsking(p.start)}>
          <span>{span(p.start, p.end)}</span>
          <span className="dim">{m && pomodoroLabel(p, m)}</span>
        </button>
      ))}
      {asked && (
        <Ask
          title={w.deletePomodoro}
          body={span(asked.start, asked.end)}
          action={w.delete}
          onYes={() => onSave({}, [asked.start])}
          onClose={() => setAsking(undefined)}
        />
      )}
    </section>
  );
}

/** A question with one thing to do, or not. */
export function Ask({ title, body, action, onYes, onClose }: { title: string; body?: string; action: string; onYes: () => void; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => dialog.current?.showModal(), []);
  const close = () => dialog.current?.close();
  return (
    <dialog ref={dialog} className="edit" aria-labelledby="ask-title" onClose={onClose} onClick={(e) => e.target === e.currentTarget && close()}>
      <div className="sheet">
        <h2 id="ask-title">{title}</h2>
        {body && <p className="dim">{body}</p>}
        <div className="acts">
          <button className="quiet" onClick={close}>
            {w.cancel}
          </button>
          <button className="quiet save" onClick={() => (onYes(), close())}>
            {action}
          </button>
        </div>
      </div>
    </dialog>
  );
}

const Arrow = ({ d }: { d: string }) => (
  <svg width="18" height="18" viewBox="0 0 14 14" aria-hidden="true">
    <path d={d} fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
);
