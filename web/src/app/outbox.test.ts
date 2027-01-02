import { test } from 'node:test';
import assert from 'node:assert/strict';
import { add, load, type Item } from './outbox.ts';

test('keeps every morning write but only the newest focus', () => {
  const m = (day: string): Item => ({ kind: 'morning', body: { day, pomodoros: [] } });
  const f = (updatedAt: number) => ({ kind: 'focus', body: { updatedAt } }) as Item;
  const items = [m('a'), f(1), m('b'), f(2)].reduce(add, [] as Item[]);
  assert.deepEqual(items, [m('a'), m('b'), f(2)]);
});

test('still sends a journal entry an earlier version left unsent', () => {
  const entry = { kind: 'morning', body: { day: 'a', pomodoros: [], journal: { text: 'x', at: 1, base: 0 } } };
  Object.assign(globalThis, { localStorage: { getItem: () => JSON.stringify([entry]) } });
  assert.deepEqual(add(load('me@example.com'), { kind: 'morning', body: { day: 'a', pomodoros: [] } })[0], entry);
});

test('drops what this version no longer sends, such as an alarm change', () => {
  const m: Item = { kind: 'morning', body: { day: 'a', pomodoros: [] } };
  const kept = JSON.stringify([{ kind: 'alarm', body: { alarms: [], updatedAt: 1 } }, m]);
  Object.assign(globalThis, { localStorage: { getItem: () => kept } });
  assert.deepEqual(load('me@example.com'), [m]);
});
