import { test } from 'node:test';
import assert from 'node:assert/strict';
import { add, type Item } from './outbox.ts';

test('keeps every morning write but only the newest focus', () => {
  const m = (day: string): Item => ({ kind: 'morning', body: { day, pomodoros: [] } });
  const f = (updatedAt: number) => ({ kind: 'focus', body: { updatedAt } }) as Item;
  const items = [m('a'), f(1), m('b'), f(2)].reduce(add, [] as Item[]);
  assert.deepEqual(items, [m('a'), m('b'), f(2)]);
});
