import { useEffect, useRef, useState } from 'react';
import { counts, type Morning } from './api.ts';
import { clock, label } from './days.ts';
import { w } from './words.ts';

/** A day's pomodoros, to delete ones that shouldn't be there. Nothing changes until Save. */
export function EditDay({ m, onSave, onClose }: { m: Morning; onSave: (deleted: number[]) => void; onClose: () => void }) {
  const [gone, setGone] = useState<number[]>([]);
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
        <h2 id="edit-title">{w.editDetails}</h2>
        <p className="dim">{label(m.day)}</p>
        <h3>{w.pomodoros}</h3>
        <ul>
          {m.pomodoros.filter(counts).map((p) => {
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
        <div className="acts">
          <button className="quiet" onClick={() => dialog.current?.close()}>
            {w.cancel}
          </button>
          <button className="quiet save" onClick={() => (onSave(gone), dialog.current?.close())}>
            {w.save}
          </button>
        </div>
      </div>
    </dialog>
  );
}
