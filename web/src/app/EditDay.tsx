import { useEffect, useRef, useState } from 'react';
import { counts, type Morning, type RoutineItem, type Tick } from './api.ts';
import { clock, label } from './days.ts';
import { written } from './journal.ts';
import { Face } from './Mood.tsx';
import { RoutineTick } from './Routine.tsx';
import { w } from './words.ts';

type Props = {
  day: string;
  m?: Morning;
  items: RoutineItem[];
  onSave: (ticks: Record<string, Tick>, deleted: number[]) => void;
  /** Opens the day's journal page. */
  onJournal: () => void;
  onClose: () => void;
};

/** A day's details, as on the phone: its journal entry, pomodoros to delete, and the routine to fix. Nothing changes until Save. */
export function EditDay({ day, m, items, onSave, onJournal, onClose }: Props) {
  const [gone, setGone] = useState<number[]>([]);
  const [ticks, setTicks] = useState<Record<string, Tick>>({});
  const pomodoros = (m?.pomodoros ?? []).filter(counts);
  const j = m?.journal;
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
          <div className="sh">
            <h3>{w.journal}</h3>
            <button
              className="quiet"
              onClick={() => {
                // Ticks made so far are kept; pomodoros are only ever deleted by Save.
                onSave(ticks, []);
                onJournal();
              }}
            >
              {written(j) ? w.edit : w.write}
            </button>
          </div>
          {written(j) && (
            <>
              {j?.text.trim() && <p className="entry">{j.text.trim()}</p>}
              {j?.tomorrow?.trim() && (
                <p className="entry dim">
                  {w.firstTomorrow}: {j.tomorrow.trim()}
                </p>
              )}
              {!!j?.mood && (
                <p className="felt">
                  <Face mood={j.mood} on size={24} />
                  {w.moods[j.mood - 1]}
                </p>
              )}
            </>
          )}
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
          {items.length > 0 && <h3>{w.routine}</h3>}
          <div className="routine">
            {items.map((i) => (
              <RoutineTick
                key={i.id}
                name={i.name}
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
          <button className="quiet save" onClick={() => (onSave(ticks, gone), dialog.current?.close())}>
            {w.save}
          </button>
        </div>
      </div>
    </dialog>
  );
}
