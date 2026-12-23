import { useEffect, useRef, useState } from 'react';
import { allDone, type Morning, type RoutineItem } from './api.ts';
import {
  addRoutineItem,
  MAX_ROUTINE,
  MAX_ROUTINE_NAME,
  moveRoutineItem,
  removeRoutineItem,
  renameRoutineItem,
} from './routine.ts';
import { w } from './words.ts';

/** How long a finished list stays open before it folds, so the last tick is seen landing. */
const FOLD_AFTER_MS = 550;

type Props = {
  items: RoutineItem[];
  m?: Morning;
  onTick: (id: string, done: boolean) => void;
  onChange: (items: RoutineItem[]) => void;
};

/**
 * The morning checklist, as on the phone: a tick fills the circle, draws the mark and strikes
 * the name through; once everything is ticked the list folds to Routine · Done, and the tag
 * opens it again. Edit mode lets items be added, renamed, reordered, or removed in place.
 */
export function Routine({ items, m, onTick, onChange }: Props) {
  const done = allDone(items, m);
  const [editing, setEditing] = useState(false);
  const [folded, setFolded] = useState(done);
  const [focusAdd, setFocusAdd] = useState(false);

  const [dragOrder, setDragOrder] = useState<RoutineItem[]>(items);
  const [dragId, setDragId] = useState<string | null>(null);
  const [dragY, setDragY] = useState(0);

  const [draft, setDraft] = useState('');
  const addRef = useRef<HTMLInputElement>(null);
  const rowRefs = useRef(new Map<string, HTMLDivElement>());
  const gripRefs = useRef(new Map<string, HTMLButtonElement>());
  const dragOrderRef = useRef<RoutineItem[]>(items);

  useEffect(() => {
    if (dragId == null) {
      setDragOrder(items);
      dragOrderRef.current = items;
    }
  }, [items, dragId]);

  useEffect(() => {
    if (editing || !done) {
      setFolded(false);
      return;
    }
    const t = setTimeout(() => setFolded(true), FOLD_AFTER_MS);
    return () => clearTimeout(t);
  }, [done, editing]);

  useEffect(() => {
    if (editing && focusAdd) {
      addRef.current?.focus();
      setFocusAdd(false);
    }
  }, [editing, focusAdd]);

  const isFolded = !editing && folded;
  const shown = dragId != null ? dragOrder : items;

  const startDrag = (e: React.PointerEvent<HTMLButtonElement>, id: string) => {
    e.preventDefault();
    const target = e.currentTarget;
    target.setPointerCapture(e.pointerId);

    let startY = e.clientY;
    let currentOrder = [...items];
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
        currentOrder = moveRoutineItem(currentOrder, idx, idx + 1);
        dragOrderRef.current = currentOrder;
        setDragOrder(currentOrder);
        startY += nextH;
        dy = ev.clientY - startY;
      } else if (prev && prevH > 0 && dy < -prevH / 2) {
        currentOrder = moveRoutineItem(currentOrder, idx, idx - 1);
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
      const changed = moved.some((it, i) => it.id !== items[i]?.id);
      setDragId(null);
      setDragY(0);
      if (changed) onChange(moved);
    };

    const onCancel = () => {
      cleanup();
      dragOrderRef.current = items;
      setDragOrder(items);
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
      onChange(moveRoutineItem(items, idx, idx - 1));
      requestAnimationFrame(() => gripRefs.current.get(id)?.focus());
    } else if (e.key === 'ArrowDown' && idx < items.length - 1) {
      e.preventDefault();
      onChange(moveRoutineItem(items, idx, idx + 1));
      requestAnimationFrame(() => gripRefs.current.get(id)?.focus());
    }
  };

  return (
    <section className={`routine${isFolded ? ' folded' : ''}`}>
      <div className="rhead">
        <h2>{w.routine}</h2>
        <div className="rhead-actions">
          {!editing && done && (
            <button
              type="button"
              className="tag swap"
              aria-expanded={!folded}
              aria-label={folded ? w.routineDoneShowList : undefined}
              onClick={() => setFolded((f) => !f)}
            >
              {w.done}
            </button>
          )}
          {editing ? (
            <button
              type="button"
              className="rbtn accent"
              aria-label={w.doneEditingRoutine}
              onClick={() => setEditing(false)}
            >
              {w.done}
            </button>
          ) : items.length === 0 ? (
            <button
              type="button"
              className="rbtn"
              aria-label={w.addItem}
              onClick={() => {
                setEditing(true);
                setFocusAdd(true);
              }}
            >
              {w.add}
            </button>
          ) : (
            <button
              type="button"
              className="rbtn"
              aria-label={w.editRoutine}
              onClick={() => {
                setEditing(true);
                setFolded(false);
              }}
            >
              {w.edit}
            </button>
          )}
        </div>
      </div>

      {editing ? (
        <div>
          {shown.map((item, idx) => {
            const dragging = dragId === item.id;
            return (
              <div
                key={item.id}
                ref={(el) => {
                  if (el) rowRefs.current.set(item.id, el);
                  else rowRefs.current.delete(item.id);
                }}
                className={`erow${dragging ? ' dragging' : ''}`}
                style={dragging ? { transform: `translateY(${dragY}px)` } : undefined}
              >
                <button
                  type="button"
                  ref={(el) => {
                    if (el) gripRefs.current.set(item.id, el);
                    else gripRefs.current.delete(item.id);
                  }}
                  className="grip"
                  aria-label={`${w.dragToReorder}: ${item.name}`}
                  onPointerDown={(e) => startDrag(e, item.id)}
                  onKeyDown={(e) => handleGripKeyDown(e, idx, item.id)}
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
                <EditRowInput
                  name={item.name}
                  onCommit={(name) => onChange(renameRoutineItem(items, item.id, name))}
                />
                <button
                  type="button"
                  className="rmbtn"
                  aria-label={`${w.remove}: ${item.name}`}
                  onClick={() => onChange(removeRoutineItem(items, item.id))}
                >
                  <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                    <path d="M3.5 3.5l7 7M10.5 3.5l-7 7" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
                  </svg>
                </button>
              </div>
            );
          })}

          {items.length < MAX_ROUTINE && (
            <form
              className="addrow"
              onSubmit={(e) => {
                e.preventDefault();
                const next = addRoutineItem(items, draft);
                if (next === items) return;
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
              <input
                ref={addRef}
                className="einput"
                placeholder={w.addItem}
                aria-label={w.addItem}
                value={draft}
                maxLength={MAX_ROUTINE_NAME}
                onChange={(e) => setDraft(e.target.value)}
              />
              {draft.trim().length > 0 && (
                <button type="submit" className="addbtn">
                  {w.add}
                </button>
              )}
            </form>
          )}
        </div>
      ) : (
        items.length > 0 && (
          <div className="rbody" inert={isFolded || undefined}>
            <div>
              {items.map((i) => {
                const on = !!m?.routine?.[i.id]?.done;
                return (
                  <button
                    key={i.id}
                    type="button"
                    className={`ritem${on ? ' on' : ''}`}
                    role="checkbox"
                    aria-checked={on}
                    onClick={() => onTick(i.id, !on)}
                  >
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
        )
      )}
    </section>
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
      maxLength={MAX_ROUTINE_NAME}
      aria-label={w.routineItem}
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
