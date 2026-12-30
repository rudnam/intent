import type { RoutineItem, RoutinePart } from './api.ts';
import { parseDay } from './days.ts';

export const MAX_ROUTINE = 50;
export const MAX_ROUTINE_NAME = 100;
export const ROUTINE_PARTS: readonly RoutinePart[] = ['morning', 'day', 'evening'];

export const partOf = (item: RoutineItem): RoutinePart => item.part ?? 'morning';

/** Whether item is scheduled on day (YYYY-MM-DD); empty days means every day. */
export function isDueOn(item: RoutineItem, day: string): boolean {
  if (!item.days || item.days.length === 0) return true;
  return item.days.includes(parseDay(day).getDay());
}

/** Items scheduled on day (YYYY-MM-DD). */
export function dueRoutine(items: RoutineItem[], day: string): RoutineItem[] {
  return items.filter((it) => isDueOn(it, day));
}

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

/** Updates an existing routine item's name, part, or weekday cadence while keeping its id. */
export function updateRoutineItem(
  items: RoutineItem[],
  id: string,
  patch: Partial<Pick<RoutineItem, 'name' | 'part' | 'days'>>,
): RoutineItem[] {
  const idx = items.findIndex((i) => i.id === id);
  if (idx < 0) return items;
  const cur = items[idx];
  const next: RoutineItem = { ...cur };
  if (patch.name !== undefined) {
    const trimmed = clampName(patch.name);
    if (!trimmed) return items;
    next.name = trimmed;
  }
  if ('part' in patch) {
    if (patch.part) next.part = patch.part;
    else delete next.part;
  }
  if ('days' in patch) {
    if (patch.days && patch.days.length > 0 && patch.days.length < 7) {
      next.days = [...new Set(patch.days)].filter((d) => d >= 0 && d <= 6).sort((a, b) => a - b);
    } else {
      delete next.days;
    }
  }
  return items.map((i) => (i.id === id ? next : i));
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
