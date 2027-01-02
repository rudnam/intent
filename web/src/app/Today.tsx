import { useEffect, useRef, useState } from 'react';
import { counts, pomodoroLabel, type Habit, type Morning, type Settings, type Tick } from './api.ts';
import { addDays, clock, label, short, weekStart } from './days.ts';
import { Habits } from './Habits.tsx';
import { isSkipped } from './habits.ts';
import type { Data } from './store.ts';
import { Ask } from './Progress.tsx';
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
  /** Skips day, or takes that back. */
  onSkip: (day: string, skip: Tick) => void;
  /** Starts a pomodoro on a habit. */
  onStartHabit: (habit: Habit) => void;
  /** Opens a habit's history. */
  onOpenHabit: (habit: Habit) => void;
};

export function Today({ today, data, onStart, onSettings, onTick, onSkip, onStartHabit, onOpenHabit }: Props) {
  const m = data.mornings[today];
  const s = data.settings;
  // The day asked about skipping.
  const [skipping, setSkipping] = useState<string>();
  const [picking, setPicking] = useState(false);
  const week = Array.from({ length: 7 }, (_, i) => addDays(weekStart(today), i)).filter((d) => d <= today);
  const win = windowOf(week.map((d) => data.mornings[d]));

  return (
    <main className="wrap today enter">
      <section className="card focus">
        <div className="head">
          <h1>
            <button aria-haspopup="dialog" onClick={() => setSkipping(today)}>
              {label(today)}
            </button>
          </h1>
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
        <Habits
          key={today}
          today={today}
          habits={s.routine ?? []}
          mornings={data.mornings}
          onTick={onTick}
          onStart={onStartHabit}
          onOpen={onOpenHabit}
          onChange={(routine) => onSettings({ routine })}
        />
        <section>
          <h2>{w.pomodoros}</h2>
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
      {skipping && (
        <Ask
          title={label(skipping)}
          body={isSkipped(data.mornings[skipping]) ? w.skipped : undefined}
          action={isSkipped(data.mornings[skipping]) ? w.undoSkip : w.skipDay}
          onYes={() => onSkip(skipping, { done: !isSkipped(data.mornings[skipping]), at: Date.now() })}
          onClose={() => setSkipping(undefined)}
        />
      )}
    </main>
  );
}

function MorningRows({ m }: { m?: Morning }) {
  const rows: [string, string][] = [];
  m?.pomodoros.filter(counts).forEach((p, i) => rows.push([pomodoroLabel(p, m) ?? w.pomodoro(i + 1), `${clock(p.start)} – ${p.end ? clock(p.end) : '…'}`]));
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
