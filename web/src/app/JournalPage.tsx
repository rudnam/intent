import { useEffect, useRef, useState } from 'react';
import { counts, pomodoroLabel, type Journal, type Morning, type RoutineItem } from './api.ts';
import { label } from './days.ts';
import { MAX_TEXT, rebase } from './journal.ts';
import { MoodPicker } from './Mood.tsx';
import { dueRoutine } from './routine.ts';
import { w } from './words.ts';

const SAVE_MS = 600;

type Entry = { text: string; mood: number };
const entryOf = (j?: Journal): Entry => ({ text: j?.text ?? '', mood: j?.mood ?? 0 });

/** The day's entry on a blank page. It saves as you type; there is nothing to press. */
export function JournalPage({
  day,
  journal,
  m,
  routineItems = [],
  onWrite,
  onClose,
}: {
  day: string;
  journal?: Journal;
  m?: Morning;
  routineItems?: RoutineItem[];
  onWrite: (e: Entry) => void;
  onClose: () => void;
}) {
  const [entry, setEntry] = useState(entryOf(journal));
  // What the store has, to tell a change made elsewhere from our own.
  const saved = useRef(entryOf(journal));
  const latest = useRef(entry);
  latest.current = entry;
  const write = useRef(onWrite);
  write.current = onWrite;

  const save = useRef(() => {
    const e = latest.current;
    if (e.text === saved.current.text && e.mood === saved.current.mood) return;
    saved.current = e;
    write.current(e);
  }).current;

  const theirs = entryOf(journal);
  useEffect(() => {
    const was = saved.current;
    if (theirs.text === was.text && theirs.mood === was.mood) return;
    saved.current = theirs;
    setEntry((e) => ({ text: rebase(was.text, theirs.text, e.text, '\n\n'), mood: e.mood === was.mood ? theirs.mood : e.mood }));
  }, [theirs.text, theirs.mood]);

  useEffect(() => {
    const id = setTimeout(save, SAVE_MS);
    return () => clearTimeout(id);
  }, [entry, save]);

  useEffect(() => {
    const onHide = () => save();
    addEventListener('pagehide', onHide);
    document.addEventListener('visibilitychange', onHide);
    return () => {
      removeEventListener('pagehide', onHide);
      document.removeEventListener('visibilitychange', onHide);
      save();
    };
  }, [save]);

  const counted = (m?.pomodoros ?? []).filter(counts);
  const labels = [...new Set(counted.map((p) => pomodoroLabel(p, m)).filter((l): l is string => !!l))];
  const due = dueRoutine(routineItems, day);
  const routineDone = due.filter((it) => m?.routine?.[it.id]?.done).length;
  const hasSummary = counted.length > 0 || routineDone > 0;

  return (
    <main className="journal enter" onKeyDown={(e) => e.key === 'Escape' && !e.nativeEvent.isComposing && onClose()}>
      <div className="head">
        <h1>{label(day)}</h1>
        <button className="quiet" onClick={onClose}>
          {w.close}
        </button>
      </div>
      {hasSummary && (
        <div className="jsummary faint">
          {counted.length > 0 && (
            <span>
              {counted.length} {w.pomodoros.toLowerCase()}
              {labels.length > 0 ? ` · ${labels.join(', ')}` : ''}
            </span>
          )}
          {due.length > 0 && <span>{w.routineDoneCount(routineDone, due.length)}</span>}
        </div>
      )}
      <textarea
        aria-label={w.journal}
        autoFocus
        maxLength={MAX_TEXT}
        value={entry.text}
        onFocus={(e) => e.currentTarget.setSelectionRange(e.currentTarget.value.length, e.currentTarget.value.length)}
        onChange={(e) => setEntry({ ...entry, text: e.target.value })}
      />
      <MoodPicker mood={entry.mood} onChange={(mood) => setEntry({ ...entry, mood })} />
    </main>
  );
}
