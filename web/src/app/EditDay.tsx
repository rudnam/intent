import { useEffect, useRef, useState } from 'react';
import { counts, type Morning, type Habit, type Tick } from './api.ts';
import { clock, label } from './days.ts';
import { HabitTick } from './Habits.tsx';
import { finishedOn, isSkipped } from './habits.ts';
import { w } from './words.ts';

type Props = {
  day: string;
  m?: Morning;
  items: Habit[];
  onSave: (ticks: Record<string, Tick>, deleted: number[], skip?: Tick) => void;
  onClose: () => void;
};

/** A day's details, as on the phone: whether it's skipped, pomodoros to delete and the habits to fix. Nothing changes until Save. */
export function EditDay({ day, m, items, onSave, onClose }: Props) {
  const [gone, setGone] = useState<number[]>([]);
  const [ticks, setTicks] = useState<Record<string, Tick>>({});
  const [skip, setSkip] = useState(isSkipped(m));
  const pomodoros = (m?.pomodoros ?? []).filter(counts);
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => dialog.current?.showModal(), []);
  return (
    <dialog
      ref={dialog}
      className="edit"
      aria-labelledby="edit-title"
      onClose={onClose}
      onClick={(e) => e.target === e.currentTarget && dialog.current?.close()}
    >
      <div className="sheet">
        <h2 id="edit-title">{label(day)}</h2>
        <div className="body">
          <button type="button" className="skip" role="switch" aria-checked={skip} onClick={() => setSkip(!skip)}>
            {w.skipDay}
            <i className="switch" />
          </button>
          {pomodoros.length > 0 && <h3>{w.pomodoros}</h3>}
          <ul>
            {pomodoros.map((p) => {
              const out = gone.includes(p.start);
              const span = `${clock(p.start)}–${p.end ? clock(p.end) : '…'}`;
              return (
                <li key={p.start} className={out ? 'gone' : ''}>
                  <span>{span}</span>
                  {p.end && <span className="len">{w.minutesLong(Math.round((p.end - p.start) / 60_000))}</span>}
                  <button
                    className="quiet"
                    aria-label={`${out ? w.undo : w.delete} ${span}`}
                    onClick={() => setGone(out ? gone.filter((s) => s !== p.start) : [...gone, p.start])}
                  >
                    {out ? w.undo : w.delete}
                  </button>
                </li>
              );
            })}
          </ul>
          {items.length > 0 && <h3>{w.habits}</h3>}
          <div className="habits">
            {items.map((i) => (
              <HabitTick
                key={i.id}
                name={i.name}
                // A finished pomodoro did it: deleting that is how to take it back.
                fixed={finishedOn(i, m && { ...m, pomodoros: m.pomodoros.filter((p) => !gone.includes(p.start)) })}
                on={!!(ticks[i.id] ?? m?.routine?.[i.id])?.done}
                onTick={(done) => setTicks({ ...ticks, [i.id]: { done, at: Date.now() } })}
              />
            ))}
          </div>
        </div>
        <div className="acts">
          <button className="quiet" onClick={() => dialog.current?.close()}>
            {w.cancel}
          </button>
          <button className="quiet save" onClick={() => (onSave(ticks, gone, skip === isSkipped(m) ? undefined : { done: skip, at: Date.now() }), dialog.current?.close())}>
            {w.save}
          </button>
        </div>
      </div>
    </dialog>
  );
}
