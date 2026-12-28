import { useEffect, useRef, useState } from 'react';
import { counts, type Morning } from './api.ts';
import { clock, label } from './days.ts';
import { written } from './journal.ts';
import { Face } from './Mood.tsx';
import { w } from './words.ts';

/** A day's journal entry, and its pomodoros, to delete ones that shouldn't be there. Nothing changes until Save. */
export function EditDay({ m, onSave, onClose }: { m: Morning; onSave: (deleted: number[]) => void; onClose: () => void }) {
  const [gone, setGone] = useState<number[]>([]);
  const pomodoros = m.pomodoros.filter(counts);
  const j = m.journal;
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
        <h2 id="edit-title">{pomodoros.length ? w.editDetails : label(m.day)}</h2>
        {pomodoros.length > 0 && <p className="dim">{label(m.day)}</p>}
        <div className="body">
          {written(j) && (
            <>
              <h3>{w.journal}</h3>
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
        </div>
        <div className="acts">
          <button className="quiet" onClick={() => dialog.current?.close()}>
            {pomodoros.length ? w.cancel : w.close}
          </button>
          {pomodoros.length > 0 && (
            <button className="quiet save" onClick={() => (onSave(gone), dialog.current?.close())}>
              {w.save}
            </button>
          )}
        </div>
      </div>
    </dialog>
  );
}
