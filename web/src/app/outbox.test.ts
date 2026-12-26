import { test } from 'node:test';
import assert from 'node:assert/strict';
import { add, load, type Item } from './outbox.ts';

test('keeps every morning write but only the newest focus', () => {
  const m = (day: string): Item => ({ kind: 'morning', body: { day, pomodoros: [] } });
  const f = (updatedAt: number) => ({ kind: 'focus', body: { updatedAt } }) as Item;
  const items = [m('a'), f(1), m('b'), f(2)].reduce(add, [] as Item[]);
  assert.deepEqual(items, [m('a'), m('b'), f(2)]);
});

test("keeps only the newest of a day's journal", () => {
  const j = (day: string, text: string, at: number): Item => ({ kind: 'morning', body: { day, pomodoros: [], journal: { text, at, base: 0 } } });
  const tick: Item = { kind: 'morning', body: { day: 'a', pomodoros: [], routine: { r: { done: true, at: 1 } } } };
  const items = [j('a', 'x', 1), tick, j('b', 'y', 2), j('a', 'xx', 3)].reduce(add, [] as Item[]);
  assert.deepEqual(items, [tick, j('b', 'y', 2), j('a', 'xx', 3)]);
});

test('drops what this version no longer sends, such as an alarm change', () => {
  const m: Item = { kind: 'morning', body: { day: 'a', pomodoros: [] } };
  const kept = JSON.stringify([{ kind: 'alarm', body: { alarms: [], updatedAt: 1 } }, m]);
  Object.assign(globalThis, { localStorage: { getItem: () => kept } });
  assert.deepEqual(load('me@example.com'), [m]);
});
