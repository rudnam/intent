import type { RoutineItem } from './api.ts';

export const MAX_ROUTINE = 50;
export const MAX_ROUTINE_NAME = 100;

const ID_CHARS = '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
const ID_LENGTH = 10;

/** Generates a 10-character alphanumeric routine item id, matching Android's RoutineItem.new. */
export function newRoutineId(existing?: ReadonlySet<string>): string {
  for (;;) {
    let id = '';
    if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
      const bytes = new Uint8Array(ID_LENGTH);
      crypto.getRandomValues(bytes);
      for (let i = 0; i < ID_LENGTH; i++) id += ID_CHARS[bytes[i] % ID_CHARS.length];
    } else {
      for (let i = 0; i < ID_LENGTH; i++) id += ID_CHARS[Math.floor(Math.random() * ID_CHARS.length)];
    }
    if (!existing?.has(id)) return id;
  }
}

function clampName(name: string): string {
  return name.trim().slice(0, MAX_ROUTINE_NAME);
}

/** Appends a new routine item, enforcing the server's count and name-length limits. */
export function addRoutineItem(items: RoutineItem[], name: string, id?: string): RoutineItem[] {
  const trimmed = clampName(name);
  if (!trimmed || items.length >= MAX_ROUTINE) return items;
  const itemId = id ?? newRoutineId(new Set(items.map((i) => i.id)));
  return [...items, { id: itemId, name: trimmed }];
}

/** Renames an existing routine item while preserving its id (and any ticks against it). */
export function renameRoutineItem(items: RoutineItem[], id: string, name: string): RoutineItem[] {
  const trimmed = clampName(name);
  if (!trimmed) return items;
  const idx = items.findIndex((i) => i.id === id);
  if (idx < 0 || items[idx].name === trimmed) return items;
  return items.map((i) => (i.id === id ? { ...i, name: trimmed } : i));
}

/** Removes a routine item by id. */
export function removeRoutineItem(items: RoutineItem[], id: string): RoutineItem[] {
  const next = items.filter((i) => i.id !== id);
  return next.length === items.length ? items : next;
}

/** Moves a routine item from one index to another, returning items unchanged if out of bounds. */
export function moveRoutineItem(items: RoutineItem[], from: number, to: number): RoutineItem[] {
  if (from === to || from < 0 || to < 0 || from >= items.length || to >= items.length) return items;
  const next = [...items];
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved);
  return next;
}
