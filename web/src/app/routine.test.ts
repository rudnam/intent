import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  addRoutineItem,
  MAX_ROUTINE,
  MAX_ROUTINE_NAME,
  moveRoutineItem,
  newRoutineId,
  removeRoutineItem,
  renameRoutineItem,
} from './routine.ts';

test('newRoutineId generates 10 alphanumeric chars and avoids collisions', () => {
  const id = newRoutineId();
  assert.match(id, /^[0-9a-zA-Z]{10}$/);
  const existing = new Set([id]);
  const other = newRoutineId(existing);
  assert.match(other, /^[0-9a-zA-Z]{10}$/);
  assert.notEqual(other, id);
});

test('addRoutineItem trims, truncates, and enforces MAX_ROUTINE', () => {
  const initial = addRoutineItem([], '  Drink water  ', 'id1');
  assert.deepEqual(initial, [{ id: 'id1', name: 'Drink water' }]);

  assert.equal(addRoutineItem(initial, '   '), initial);

  const long = 'a'.repeat(MAX_ROUTINE_NAME + 20);
  const withLong = addRoutineItem([], long, 'id2');
  assert.equal(withLong[0].name.length, MAX_ROUTINE_NAME);

  const full = Array.from({ length: MAX_ROUTINE }, (_, i) => ({ id: `r${i}`, name: `Item ${i}` }));
  assert.equal(addRoutineItem(full, 'One more'), full);
});

test('renameRoutineItem preserves id, trims, and ignores blank or unchanged names', () => {
  const items = [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch' },
  ];
  const renamed = renameRoutineItem(items, 'r2', '  Stretch for 5 min  ');
  assert.deepEqual(renamed, [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch for 5 min' },
  ]);
  assert.equal(renameRoutineItem(items, 'r2', '   '), items);
  assert.equal(renameRoutineItem(items, 'r2', 'Stretch'), items);
  assert.equal(renameRoutineItem(items, 'missing', 'New'), items);
});

test('removeRoutineItem removes by id and can clear to []', () => {
  const items = [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch' },
  ];
  assert.equal(removeRoutineItem(items, 'missing'), items);
  const one = removeRoutineItem(items, 'r1');
  assert.deepEqual(one, [{ id: 'r2', name: 'Stretch' }]);
  assert.deepEqual(removeRoutineItem(one, 'r2'), []);
});

test('moveRoutineItem reorders within bounds', () => {
  const items = [
    { id: 'r1', name: 'One' },
    { id: 'r2', name: 'Two' },
    { id: 'r3', name: 'Three' },
  ];
  assert.deepEqual(
    moveRoutineItem(items, 0, 2).map((i) => i.id),
    ['r2', 'r3', 'r1'],
  );
  assert.deepEqual(
    moveRoutineItem(items, 2, 0).map((i) => i.id),
    ['r3', 'r1', 'r2'],
  );
  assert.equal(moveRoutineItem(items, 1, 1), items);
  assert.equal(moveRoutineItem(items, -1, 1), items);
  assert.equal(moveRoutineItem(items, 0, 3), items);
});
