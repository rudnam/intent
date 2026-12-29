import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  addRoutineItem,
  dueRoutine,
  isDueOn,
  MAX_ROUTINE,
  MAX_ROUTINE_NAME,
  moveRoutineItem,
  newRoutineId,
  partOf,
  removeRoutineItem,
  renameRoutineItem,
  updateRoutineItem,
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

test('isDueOn, dueRoutine, partOf, and updateRoutineItem handle parts and weekday cadence', () => {
  const items = [
    { id: 'm', name: 'Stretch' },
    { id: 'd', name: 'Strength', part: 'day' as const, days: [2, 4, 6] }, // Tue, Thu, Sat
    { id: 'e', name: 'Read', part: 'evening' as const },
  ];
  assert.equal(partOf(items[0]), 'morning');
  assert.equal(partOf(items[1]), 'day');
  assert.equal(partOf(items[2]), 'evening');
  // 2026-12-29 is Tuesday (2), 2026-12-28 is Monday (1)
  assert.equal(isDueOn(items[1], '2026-12-29'), true);
  assert.equal(isDueOn(items[1], '2026-12-28'), false);
  assert.deepEqual(dueRoutine(items, '2026-12-29').map((i) => i.id), ['m', 'd', 'e']);
  assert.deepEqual(dueRoutine(items, '2026-12-28').map((i) => i.id), ['m', 'e']);

  const updated = updateRoutineItem(items, 'm', { part: 'evening', days: [5, 1, 1] });
  assert.equal(updated[0].part, 'evening');
  assert.deepEqual(updated[0].days, [1, 5]);
  const cleared = updateRoutineItem(updated, 'm', { days: [0, 1, 2, 3, 4, 5, 6] });
  assert.equal(cleared[0].days, undefined);
});
