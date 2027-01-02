import { useEffect, useRef, useState } from 'react';
import type { Habit, Morning } from './api.ts';
import { addHabit, finishedOn, isDone, isDueOn, isSkipped, markOn, MAX_HABIT_NAME, MAX_HABITS, moveHabit, removeHabit, updateHabit, weekOf } from './habits.ts';
import { Rolling } from './Rolling.tsx';
import { w } from './words.ts';

type Props = {
  habits: Habit[];
  today: string;
  mornings: Record<string, Morning>;
  onTick: (id: string, done: boolean) => void;
  /** Starts a pomodoro on a habit that is done by one. */
  onStart: (habit: Habit) => void;
  /** Opens a habit's history. */
  onOpen: (habit: Habit) => void;
  onChange: (habits: Habit[]) => void;
};

/**
 * Today's habits, each with its week beside it: tick one, start its pomodoro, or open its
 * history by its name. Edit turns the rows into fields to add, change, reorder and remove.
 */
export function Habits({ habits, today, mornings, onTick, onStart, onOpen, onChange }: Props) {
  const week = weekOf(today);
  const m = mornings[today];
  const [editing, setEditing] = useState(false);

  return (
    <section className="habits">
      <div className="rhead">
        <h2>
          {w.habits}
          {isSkipped(m) && <span className="tag"> · {w.skipped}</span>}
        </h2>
        <div className="rhead-actions">
          <button type="button" className={`rbtn${editing ? ' accent' : ''}`} aria-label={editing ? w.doneEditing : w.editHabits} onClick={() => setEditing((e) => !e)}>
            {editing ? w.done : habits.length ? w.edit : w.add}
          </button>
        </div>
      </div>
      {editing ? (
        <EditHabits habits={habits} onChange={onChange} />
      ) : habits.length === 0 ? (
        <p className="dim empty">{w.noHabitsYet}</p>
      ) : (
        <>
          <div className="wk wkhead" aria-hidden="true">
            {week.map((d, i) => (
              <span key={d} className={d === today ? 'now' : ''}>
                {w.weekdays[i]}
              </span>
            ))}
          </div>
          {habits
            .filter((h) => isDueOn(h, today))
            .map((h) => {
              const on = isDone(h, m);
              const byTimer = finishedOn(h, m);
              const n = week.filter((d) => isDone(h, mornings[d])).length;
              return (
                <div className="hrow" key={h.id}>
                  {h.pomodoro ? (
                    <button type="button" className={`hcheck play${on ? ' on' : ''}`} aria-label={on ? `${h.name}: ${w.done}` : w.startOn(h.name)} disabled={on} onClick={() => onStart(h)}>
                      <CheckMark play />
                    </button>
                  ) : (
                    <button type="button" className={`hcheck${on ? ' on' : ''}`} role="checkbox" aria-checked={on} aria-label={h.name} disabled={byTimer} onClick={() => onTick(h.id, !on)}>
                      <CheckMark />
                    </button>
                  )}
                  <button type="button" className="hname" onClick={() => onOpen(h)}>
                    <span>{h.name}</span>
                    {!!h.times && <Rolling className="dim" text={w.nOf(n, h.times)} />}
                  </button>
                  <div className="wk" role="img" aria-label={`${w.thisWeek}: ${n}`}>
                    {week.map((d) => (
                      <i key={d} className={`hdot ${markOn(h, d, today, mornings[d])}`} />
                    ))}
                  </div>
                </div>
              );
            })}
        </>
      )}
    </section>
  );
}

/** The circle that fills and draws its mark when done; with play, a start button until then. */
function CheckMark({ play }: { play?: boolean }) {
  return (
    <svg className="check" width="22" height="22" viewBox="0 0 20 20" aria-hidden="true">
      <circle className="ring" cx="10" cy="10" r="9.25" />
      {play && <path className="tri" d="M8 6.6v6.8l5.4-3.4z" />}
      <circle className="fill" cx="10" cy="10" r="10" />
      <path className="mark" d="M5.8 10.4l3 3 5.5-6" />
    </svg>
  );
}

/** A habit to tick in a day's details; fixed when a finished pomodoro did it. */
export function HabitTick({ name, on, fixed, onTick }: { name: string; on: boolean; fixed?: boolean; onTick: (on: boolean) => void }) {
  const done = on || !!fixed;
  return (
    <button type="button" className={`ritem hcheck${done ? ' on' : ''}`} role="checkbox" aria-checked={done} disabled={fixed} onClick={() => onTick(!on)}>
      <CheckMark />
      <span className="name">{name}</span>
    </button>
  );
}

function EditHabits({ habits, onChange }: { habits: Habit[]; onChange: (habits: Habit[]) => void }) {
  const [dragOrder, setDragOrder] = useState<Habit[]>(habits);
  const [dragId, setDragId] = useState<string | null>(null);
  const [dragY, setDragY] = useState(0);
  const [draft, setDraft] = useState('');
  const addRef = useRef<HTMLInputElement>(null);
  const rowRefs = useRef(new Map<string, HTMLDivElement>());
  const gripRefs = useRef(new Map<string, HTMLButtonElement>());
  const dragOrderRef = useRef<Habit[]>(habits);
  const shown = dragId != null ? dragOrder : habits;

  useEffect(() => {
    if (habits.length === 0) addRef.current?.focus();
  }, []);

  const startDrag = (e: React.PointerEvent<HTMLButtonElement>, id: string) => {
    e.preventDefault();
    const target = e.currentTarget;
    target.setPointerCapture(e.pointerId);

    let startY = e.clientY;
    let currentOrder = [...habits];
    dragOrderRef.current = currentOrder;
    setDragId(id);
    setDragY(0);
    setDragOrder(currentOrder);

    const onMove = (ev: PointerEvent) => {
      let dy = ev.clientY - startY;
      const idx = currentOrder.findIndex((x) => x.id === id);
      if (idx < 0) return;

      const next = currentOrder[idx + 1];
      const prev = currentOrder[idx - 1];
      const nextH = next ? (rowRefs.current.get(next.id)?.offsetHeight ?? 0) : 0;
      const prevH = prev ? (rowRefs.current.get(prev.id)?.offsetHeight ?? 0) : 0;

      if (next && nextH > 0 && dy > nextH / 2) {
        currentOrder = moveHabit(currentOrder, idx, idx + 1);
        dragOrderRef.current = currentOrder;
        setDragOrder(currentOrder);
        startY += nextH;
        dy = ev.clientY - startY;
      } else if (prev && prevH > 0 && dy < -prevH / 2) {
        currentOrder = moveHabit(currentOrder, idx, idx - 1);
        dragOrderRef.current = currentOrder;
        setDragOrder(currentOrder);
        startY -= prevH;
        dy = ev.clientY - startY;
      }
      setDragY(dy);
    };

    const cleanup = () => {
      target.removeEventListener('pointermove', onMove);
      target.removeEventListener('pointerup', onUp);
      target.removeEventListener('pointercancel', onCancel);
    };

    const onUp = () => {
      cleanup();
      const moved = dragOrderRef.current;
      const changed = moved.some((it, i) => it.id !== habits[i]?.id);
      setDragId(null);
      setDragY(0);
      if (changed) onChange(moved);
    };

    const onCancel = () => {
      cleanup();
      dragOrderRef.current = habits;
      setDragOrder(habits);
      setDragId(null);
      setDragY(0);
    };

    target.addEventListener('pointermove', onMove);
    target.addEventListener('pointerup', onUp);
    target.addEventListener('pointercancel', onCancel);
  };

  const handleGripKeyDown = (e: React.KeyboardEvent<HTMLButtonElement>, idx: number, id: string) => {
    if (e.key === 'ArrowUp' && idx > 0) {
      e.preventDefault();
      onChange(moveHabit(habits, idx, idx - 1));
      requestAnimationFrame(() => gripRefs.current.get(id)?.focus());
    } else if (e.key === 'ArrowDown' && idx < habits.length - 1) {
      e.preventDefault();
      onChange(moveHabit(habits, idx, idx + 1));
      requestAnimationFrame(() => gripRefs.current.get(id)?.focus());
    }
  };

  return (
    <div>
      {shown.map((h, idx) => {
        const dragging = dragId === h.id;
        const often = h.times ? String(h.times) : h.days?.length ? 'days' : 'daily';
        return (
          <div
            key={h.id}
            ref={(el) => {
              if (el) rowRefs.current.set(h.id, el);
              else rowRefs.current.delete(h.id);
            }}
            className={`erow-wrap${dragging ? ' dragging' : ''}`}
            style={dragging ? { transform: `translateY(${dragY}px)` } : undefined}
          >
            <div className="erow">
              <button
                type="button"
                ref={(el) => {
                  if (el) gripRefs.current.set(h.id, el);
                  else gripRefs.current.delete(h.id);
                }}
                className="grip"
                aria-label={`${w.dragToReorder}: ${h.name}`}
                onPointerDown={(e) => startDrag(e, h.id)}
                onKeyDown={(e) => handleGripKeyDown(e, idx, h.id)}
              >
                  <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                    <circle cx="5" cy="3.5" r="1.15" fill="currentColor" />
                    <circle cx="9" cy="3.5" r="1.15" fill="currentColor" />
                    <circle cx="5" cy="7" r="1.15" fill="currentColor" />
                    <circle cx="9" cy="7" r="1.15" fill="currentColor" />
                    <circle cx="5" cy="10.5" r="1.15" fill="currentColor" />
                    <circle cx="9" cy="10.5" r="1.15" fill="currentColor" />
                  </svg>
              </button>
              <EditRowInput name={h.name} onCommit={(name) => onChange(updateHabit(habits, h.id, { name }))} />
              <button type="button" className="rmbtn" aria-label={`${w.remove}: ${h.name}`} onClick={() => onChange(removeHabit(habits, h.id))}>
                <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                  <path d="M3.5 3.5l7 7M10.5 3.5l-7 7" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
                </svg>
              </button>
            </div>
            <div className="ehow">
              <select
                className="epart"
                aria-label={`${w.doneWhen}: ${h.name}`}
                value={h.pomodoro ? 'pomodoro' : 'tick'}
                onChange={(e) => onChange(updateHabit(habits, h.id, { pomodoro: e.target.value === 'pomodoro' }))}
              >
                <option value="tick">{w.iTickIt}</option>
                <option value="pomodoro">{w.aPomodoroEnds}</option>
              </select>
              <select
                className="epart"
                aria-label={`${w.howOften}: ${h.name}`}
                value={often}
                onChange={(e) => {
                  const v = e.target.value;
                  onChange(updateHabit(habits, h.id, v === 'daily' ? { days: [] } : v === 'days' ? { days: [1, 2, 3, 4, 5] } : { times: Number(v) }));
                }}
              >
                <option value="daily">{w.everyDay}</option>
                <option value="days">{w.setDays}</option>
                {[1, 2, 3, 4, 5, 6].map((n) => (
                  <option key={n} value={n}>
                    {w.timesAWeek(n)}
                  </option>
                ))}
              </select>
            </div>
            {often === 'days' && (
              <div className="edays" role="group" aria-label={`${w.setDays}: ${h.name}`}>
                {w.weekdays.map((name, wd) => {
                  const on = !!h.days?.includes(wd);
                  return (
                    <button
                      key={wd}
                      type="button"
                      className={on ? 'on' : ''}
                      aria-pressed={on}
                      onClick={() => {
                        const days = on ? h.days!.filter((d) => d !== wd) : [...h.days!, wd];
                        if (days.length > 0) onChange(updateHabit(habits, h.id, { days }));
                      }}
                    >
                      {name}
                    </button>
                  );
                })}
              </div>
            )}
          </div>
        );
      })}

      {habits.length < MAX_HABITS && (
        <form
          className="addrow"
          onSubmit={(e) => {
            e.preventDefault();
            const next = addHabit(habits, draft);
            if (next === habits) return;
            onChange(next);
            setDraft('');
            addRef.current?.focus();
          }}
        >
          <span className="plus" aria-hidden="true">
            <svg width="14" height="14" viewBox="0 0 14 14">
              <path d="M7 2.5v9M2.5 7h9" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
            </svg>
          </span>
          <input ref={addRef} className="einput" placeholder={w.addHabit} aria-label={w.addHabit} value={draft} maxLength={MAX_HABIT_NAME} onChange={(e) => setDraft(e.target.value)} />
          {draft.trim().length > 0 && (
            <button type="submit" className="addbtn">
              {w.add}
            </button>
          )}
        </form>
      )}
    </div>
  );
}

function EditRowInput({ name, onCommit }: { name: string; onCommit: (name: string) => void }) {
  const [value, setValue] = useState(name);

  useEffect(() => {
    setValue(name);
  }, [name]);

  const commit = () => {
    const trimmed = value.trim();
    if (!trimmed) {
      setValue(name);
      return;
    }
    setValue(trimmed);
    if (trimmed !== name) onCommit(trimmed);
  };

  return (
    <input
      className="einput"
      value={value}
      maxLength={MAX_HABIT_NAME}
      aria-label={w.name}
      onChange={(e) => setValue(e.target.value)}
      onBlur={commit}
      onKeyDown={(e) => {
        if (e.key === 'Enter') e.currentTarget.blur();
        else if (e.key === 'Escape') {
          setValue(name);
          e.currentTarget.blur();
        }
      }}
    />
  );
}
