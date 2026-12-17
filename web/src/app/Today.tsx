import { useEffect, useRef, useState } from 'react';
import { allDone, counts, type Morning, type RoutineItem, type Settings } from './api.ts';
import { addDays, clock, label, short, weekStart } from './days.ts';
import type { Data } from './store.ts';
import { Timeline, TimelineAxis } from './Timeline.tsx';
import { windowOf } from './timeline.ts';
import { w } from './words.ts';
import { Rolling } from './Rolling.tsx';

type Props = {
  today: string;
  data: Data;
  onStart: () => void;
  onSettings: (change: Partial<Settings>) => void;
  onTick: (id: string, done: boolean) => void;
};

export function Today({ today, data, onStart, onSettings, onTick }: Props) {
  const m = data.mornings[today];
  const s = data.settings;
  const [picking, setPicking] = useState(false);
  const week = Array.from({ length: 7 }, (_, i) => addDays(weekStart(today), i)).filter((d) => d <= today);
  const win = windowOf(week.map((d) => data.mornings[d]));

  return (
    <main className="wrap today enter">
      <section className="card focus">
        <div className="head">
          <h1>{label(today)}</h1>
          <div className="anchor">
            <button className="chip" aria-expanded={picking} onClick={() => setPicking((p) => !p)}>
              {s.label || w.whatAreYouOn}
              <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                <path d="M3.5 5.5l3.5 3.5 3.5-3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </button>
            {picking && <LabelPicker mornings={data.mornings} settings={s} onChange={onSettings} onClose={() => setPicking(false)} />}
          </div>
        </div>
        <Rolling className="big" text={`${String(s.focusMinutes).padStart(2, '0')}:00`} />
        <div className="bar" />
        <div className="actions">
          <button className="primary" onClick={onStart}>
            {w.startFocus}
          </button>
        </div>
      </section>

      <aside>
        {(s.routine?.length ?? 0) > 0 && <Routine key={today} items={s.routine!} m={m} onTick={onTick} />}
        <section>
          <h2>{w.thisMorning}</h2>
          <MorningRows m={m} />
        </section>
        <section>
          <h2>{w.thisWeek}</h2>
          <div className="weekaxis" aria-hidden="true">
            <span />
            <TimelineAxis window={win} />
          </div>
          {week.map((d) => (
            <div className="weekrow" key={d}>
              <span>{short(d)}</span>
              <Timeline m={data.mornings[d]} window={win} />
            </div>
          ))}
        </section>
      </aside>
    </main>
  );
}

function MorningRows({ m }: { m?: Morning }) {
  const rows: [string, string][] = [];
  m?.pomodoros.filter(counts).forEach((p, i) => rows.push([w.pomodoro(i + 1), `${clock(p.start)} – ${p.end ? clock(p.end) : '…'}`]));
  if (rows.length === 0) return <p className="dim empty">{w.nothingYet}</p>;
  return (
    <>
      {rows.map(([a, b], i) => (
        <div className="line" key={i}>
          <span>{a}</span>
          <span className="dim">{b}</span>
        </div>
      ))}
    </>
  );
}

/** How long a finished list stays open before it folds, so the last tick is seen landing. */
const FOLD_AFTER_MS = 550;

/**
 * The morning checklist, as on the phone: a tick fills the circle, draws the mark and strikes
 * the name through; once everything is ticked the list folds to Routine · Done, and the tag
 * opens it again. It never takes the orange: that stays on Start focus.
 */
function Routine({ items, m, onTick }: { items: RoutineItem[]; m?: Morning; onTick: (id: string, done: boolean) => void }) {
  const done = allDone(items, m);
  const [folded, setFolded] = useState(done);
  useEffect(() => {
    if (!done) return setFolded(false);
    const t = setTimeout(() => setFolded(true), FOLD_AFTER_MS);
    return () => clearTimeout(t);
  }, [done]);

  return (
    <section className={`routine${folded ? ' folded' : ''}`}>
      <div className="rhead">
        <h2>{w.routine}</h2>
        {done && (
          <button className="tag swap" aria-expanded={!folded} aria-label={folded ? w.routineDoneShowList : undefined} onClick={() => setFolded((f) => !f)}>
            {w.done}
          </button>
        )}
      </div>
      <div className="rbody" inert={folded || undefined}>
        <div>
          {items.map((i) => {
            const on = !!m?.routine?.[i.id]?.done;
            return (
              <button key={i.id} className={`ritem${on ? ' on' : ''}`} role="checkbox" aria-checked={on} onClick={() => onTick(i.id, !on)}>
                <svg className="check" width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
                  <circle className="ring" cx="10" cy="10" r="9.25" />
                  <circle className="fill" cx="10" cy="10" r="10" />
                  <path className="mark" d="M5.8 10.4l3 3 5.5-6" />
                </svg>
                <span className="name">{i.name}</span>
              </button>
            );
          })}
        </div>
      </div>
    </section>
  );
}

const LENGTHS = [25, 50];

function LabelPicker({ mornings, settings, onChange, onClose }: { mornings: Record<string, Morning>; settings: Settings; onChange: (c: Partial<Settings>) => void; onClose: () => void }) {
  const [text, setText] = useState(settings.label);
  const [other, setOther] = useState(!LENGTHS.includes(settings.focusMinutes));
  const ref = useRef<HTMLDivElement>(null);
  const recent = [...new Set(Object.values(mornings).sort((a, b) => b.day.localeCompare(a.day)).map((m) => m.label).filter((l): l is string => !!l))].slice(0, 6);

  const save = (l: string) => {
    if (l.trim() !== settings.label) onChange({ label: l.trim() });
  };

  useEffect(() => {
    const away = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) {
        save(text);
        onClose();
      }
    };
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('mousedown', away);
    document.addEventListener('keydown', esc);
    return () => {
      document.removeEventListener('mousedown', away);
      document.removeEventListener('keydown', esc);
    };
  });

  return (
    <div className="picker" ref={ref} role="dialog" aria-label={w.focusOn}>
      <label>
        <span className="dim">{w.focusOn}</span>
        <input
          id="focus-label"
          autoFocus
          value={text}
          maxLength={200}
          placeholder={w.focusOnExample}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              save(text);
              onClose();
            }
          }}
        />
      </label>
      {recent.length > 0 && (
        <div className="chips">
          {recent.map((l) => (
            <button
              key={l}
              className={l === text ? 'on' : ''}
              onClick={() => {
                setText(l);
                save(l);
                onClose();
              }}
            >
              {l}
            </button>
          ))}
        </div>
      )}
      <div className="seg" role="group" aria-label={w.length}>
        {LENGTHS.map((n) => (
          <button
            key={n}
            aria-pressed={!other && settings.focusMinutes === n}
            onClick={() => {
              setOther(false);
              onChange({ focusMinutes: n });
            }}
          >
            {w.min(n)}
          </button>
        ))}
        <button aria-pressed={other} onClick={() => setOther(true)}>
          {w.other}
        </button>
      </div>
      {other && (
        <label className="other">
          <input
            id="focus-minutes"
            type="number"
            min={1}
            max={180}
            defaultValue={settings.focusMinutes}
            onChange={(e) => {
              const n = Number(e.target.value);
              if (n >= 1 && n <= 180) onChange({ focusMinutes: n });
            }}
          />
          <span className="dim">{w.minutes}</span>
        </label>
      )}
    </div>
  );
}
