// Changes the server hasn't confirmed yet, kept in the browser so a pomodoro
// finished without a connection is sent once it's back, even after a reload.

import type { Alarm } from './alarm.ts';
import type { Focus, Settings } from './api.ts';
import type { MorningWrite } from './timer.ts';

export type Item =
  | { kind: 'morning'; body: MorningWrite }
  | { kind: 'focus'; body: Focus }
  | { kind: 'settings'; body: Settings }
  | { kind: 'alarm'; body: Alarm };

const key = (email: string) => `intent.outbox:${email}`;

export function load(email: string): Item[] {
  try {
    return JSON.parse(localStorage.getItem(key(email)) ?? '[]') as Item[];
  } catch {
    return [];
  }
}

export function save(email: string, items: Item[]) {
  if (items.length) localStorage.setItem(key(email), JSON.stringify(items));
  else localStorage.removeItem(key(email));
}

/** Adds an item; the running pomodoro, the settings and the alarm only need their newest value. */
export function add(items: Item[], item: Item): Item[] {
  return [...(item.kind === 'morning' ? items : items.filter((i) => i.kind !== item.kind)), item];
}
