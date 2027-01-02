// Changes the server hasn't confirmed yet, kept in the browser so a pomodoro
// finished without a connection is sent once it's back, even after a reload.

import type { Focus, Settings } from './api.ts';
import type { MorningWrite } from './timer.ts';

export type Item =
  | { kind: 'morning'; body: MorningWrite }
  | { kind: 'focus'; body: Focus }
  | { kind: 'settings'; body: Settings };

const KINDS: string[] = ['morning', 'focus', 'settings'];

const key = (email: string) => `intent.outbox:${email}`;

/** What was left to send, less anything this version can't: an item that never sends would hold up the rest. */
export function load(email: string): Item[] {
  try {
    return (JSON.parse(localStorage.getItem(key(email)) ?? '[]') as Item[]).filter((i) => KINDS.includes(i.kind));
  } catch {
    return [];
  }
}

export function save(email: string, items: Item[]) {
  if (items.length) localStorage.setItem(key(email), JSON.stringify(items));
  else localStorage.removeItem(key(email));
}

/** Whether newer makes older pointless to send: the running pomodoro and the settings only need their newest value. */
const replaces = (newer: Item, older: Item): boolean => newer.kind !== 'morning' && newer.kind === older.kind;

export function add(items: Item[], item: Item): Item[] {
  return [...items.filter((i) => !replaces(item, i)), item];
}
