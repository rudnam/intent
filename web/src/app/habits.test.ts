import { test } from 'node:test';
import assert from 'node:assert/strict';
import type { Habit, Morning } from './api.ts';
import {
  addHabit,
  finishedOn,
  historyOf,
  isDone,
  isDueOn,
  isOwedOn,
  markOn,
  MAX_HABITS,
  MAX_HABIT_NAME,
  moveHabit,
  newHabitId,
  removeHabit,
  dayShare,
  minutesOn,
  updateHabit,
} from './habits.ts';
import { mergeLocal } from './store.ts';
import { en } from './words.ts';

test('newHabitId generates 10 alphanumeric chars and avoids collisions', () => {
  const id = newHabitId();
  assert.match(id, /^[0-9a-zA-Z]{10}$/);
  const existing = new Set([id]);
  const other = newHabitId(existing);
  assert.match(other, /^[0-9a-zA-Z]{10}$/);
  assert.notEqual(other, id);
});

test('addHabit trims, truncates, and enforces MAX_HABITS', () => {
  const initial = addHabit([], '  Drink water  ', 'id1');
  assert.deepEqual(initial, [{ id: 'id1', name: 'Drink water' }]);

  assert.equal(addHabit(initial, '   '), initial);

  const long = 'a'.repeat(MAX_HABIT_NAME + 20);
  const withLong = addHabit([], long, 'id2');
  assert.equal(withLong[0].name.length, MAX_HABIT_NAME);

  const full = Array.from({ length: MAX_HABITS }, (_, i) => ({ id: `r${i}`, name: `Item ${i}` }));
  assert.equal(addHabit(full, 'One more'), full);
});

test('renaming keeps the id, trims, and ignores blank or unchanged names', () => {
  const items = [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch' },
  ];
  const renamed = updateHabit(items, 'r2', { name: '  Stretch for 5 min  ' });
  assert.deepEqual(renamed, [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch for 5 min', was: ['Stretch'] },
  ]);
  assert.equal(updateHabit(items, 'r2', { name: '   ' }), items);
  assert.equal(updateHabit(items, 'r2', { name: 'Stretch' }), items);
  assert.equal(updateHabit(items, 'missing', { name: 'New' }), items);
});

test('removeHabit removes by id and can clear to []', () => {
  const items = [
    { id: 'r1', name: 'Drink water' },
    { id: 'r2', name: 'Stretch' },
  ];
  assert.equal(removeHabit(items, 'missing'), items);
  const one = removeHabit(items, 'r1');
  assert.deepEqual(one, [{ id: 'r2', name: 'Stretch' }]);
  assert.deepEqual(removeHabit(one, 'r2'), []);
});

test('moveHabit reorders within bounds', () => {
  const items = [
    { id: 'r1', name: 'One' },
    { id: 'r2', name: 'Two' },
    { id: 'r3', name: 'Three' },
  ];
  assert.deepEqual(
    moveHabit(items, 0, 2).map((i) => i.id),
    ['r2', 'r3', 'r1'],
  );
  assert.deepEqual(
    moveHabit(items, 2, 0).map((i) => i.id),
    ['r3', 'r1', 'r2'],
  );
  assert.equal(moveHabit(items, 1, 1), items);
  assert.equal(moveHabit(items, -1, 1), items);
  assert.equal(moveHabit(items, 0, 3), items);
});

const M = 60_000;
const full = (label: string) => ({ start: 0, end: 25 * M, done: true, label });

test('a habit is due every day, on its weekdays, or some times a week', () => {
  const daily: Habit = { id: 'm', name: 'Anki' };
  const set: Habit = { id: 'd', name: 'Strength', days: [2, 4, 6] }; // Tue, Thu, Sat
  const weekly: Habit = { id: 'g', name: 'Gym', times: 3 };
  // 2026-12-29 is a Tuesday, 2026-12-28 a Monday.
  assert.deepEqual([daily, set, weekly].map((h) => isDueOn(h, '2026-12-29')), [true, true, true]);
  assert.deepEqual([daily, set, weekly].map((h) => isDueOn(h, '2026-12-28')), [true, false, true]);
  assert.deepEqual([daily, set, weekly].map((h) => isOwedOn(h, '2026-12-29')), [true, true, false]);

  const days = updateHabit([daily], 'm', { days: [5, 1, 1] });
  assert.deepEqual(days[0].days, [1, 5]);
  assert.equal(updateHabit(days, 'm', { days: [0, 1, 2, 3, 4, 5, 6] })[0].days, undefined);
  assert.deepEqual(updateHabit(days, 'm', { times: 3 })[0], { id: 'm', name: 'Anki', times: 3 });
});

test('a full pomodoro on a habit does it, under its former names too', () => {
  const h: Habit = { id: 'e', name: 'FE exam', pomodoro: true, was: ['Exam'] };
  const on = (...pomodoros: Morning['pomodoros']): Morning => ({ day: '2026-12-29', pomodoros });
  assert.equal(finishedOn(h, on(full(' fe EXAM '))), true);
  assert.equal(finishedOn(h, on(full('Exam'))), true);
  assert.equal(finishedOn(h, on(full('Reading'))), false);
  // One stopped early, or still running, doesn't.
  assert.equal(finishedOn(h, on({ start: 0, end: 24 * M, label: 'Exam' }, { start: 30 * M, label: 'Exam' })), false);
  // A habit that is ticked isn't done by its name on a pomodoro; ticks count either way.
  assert.equal(isDone({ id: 'e', name: 'Exam' }, on(full('Exam'))), false);
  assert.equal(isDone(h, { day: '2026-12-29', pomodoros: [], routine: { e: { done: true, at: 1 } } }), true);
});

test('a skipped day asks for nothing and leaves the count, but what was done on it counts', () => {
  const today = '2026-12-30'; // a Wednesday
  const skip = { done: true, at: 1 };
  const day = (d: string, done: boolean): Morning => ({ day: d, pomodoros: [], skip, routine: { a: { done, at: 1 } } });
  const mornings = { '2026-12-27': day('2026-12-27', true), '2026-12-28': day('2026-12-28', false), '2026-12-31': day('2026-12-31', false) };
  const anki: Habit = { id: 'a', name: 'Anki' };
  assert.deepEqual(Object.values(mornings).map((m) => markOn(anki, m.day, today, m)), ['done', 'off', 'off']);
  const h = historyOf(anki, mornings, today);
  assert.deepEqual([h.n, h.of], [1, 29]);
  assert.deepEqual(h.weeks[11].skipped.slice(0, 3), [true, true, false]);
  // Taken back, it's due again; the later change wins.
  const back = mergeLocal(mornings['2026-12-28'], { day: '2026-12-28', pomodoros: [], skip: { done: false, at: 2 } });
  assert.equal(markOn(anki, back.day, today, back), 'open');
  assert.equal(mergeLocal(back, { day: back.day, pomodoros: [], skip }).skip?.done, false);
});

test('marks, history and tallies', () => {
  const today = '2026-12-30'; // a Wednesday
  const tick = (day: string, ...ids: string[]): [string, Morning] => [day, { day, pomodoros: [], routine: Object.fromEntries(ids.map((i) => [i, { done: true, at: 1 }])) }];
  const mornings = Object.fromEntries([tick('2026-12-28', 'a', 'g'), tick('2026-12-29', 'g'), tick('2026-12-30', 'g'), tick('2026-11-01', 'a')]);
  const anki: Habit = { id: 'a', name: 'Anki' };
  const gym: Habit = { id: 'g', name: 'Gym', times: 3 };
  const marks = (h: Habit) => ['2026-12-27', '2026-12-28', '2026-12-31'].map((d) => markOn(h, d, today, mornings[d]));
  assert.deepEqual(marks(anki), ['open', 'done', 'later']);
  assert.deepEqual(marks(gym), ['off', 'done', 'off']);

  const a = historyOf(anki, mornings, today);
  assert.equal(a.weeks.length, 12);
  assert.equal(a.weeks[0].days[0], '2026-10-11');
  assert.deepEqual([a.n, a.of, a.recent, a.before, a.thisWeek], [1, 30, 1, 1, 1]);
  const g = historyOf(gym, mornings, today);
  assert.deepEqual([g.n, g.of, g.thisWeek], [1, 12, 3]);

  const week = ['2026-12-24', '2026-12-25', '2026-12-26', '2026-12-27', '2026-12-28', '2026-12-29', '2026-12-30'];
});

test("a day's share counts what was due or done anyway", () => {
  const habits: Habit[] = [{ id: 'a', name: 'Anki' }, { id: 'g', name: 'Gym', times: 3 }, { id: 'm', name: 'Guitar', days: [1] }];
  const on = (...ids: string[]): Morning => ({ day: '2026-12-29', pomodoros: [], routine: Object.fromEntries(ids.map((id) => [id, { done: true, at: 1 }])) });
  // A Tuesday: Guitar isn't due, and Gym never is.
  assert.deepEqual(dayShare(habits, '2026-12-29', undefined), { done: 0, of: 1 });
  assert.deepEqual(dayShare(habits, '2026-12-29', on('g')), { done: 1, of: 2 });
  assert.deepEqual(dayShare(habits, '2026-12-29', on('a', 'g', 'm')), { done: 3, of: 3 });
  assert.deepEqual(dayShare(habits, '2026-12-28', on('a')), { done: 1, of: 2 });
});

test('minutes on a habit: pomodoros that count, under its names or the day\'s label', () => {
  const M = 60_000;
  const exam: Habit = { id: 'e', name: 'FE exam', was: ['Exam'] };
  const m: Morning = {
    day: '2026-12-29',
    label: 'exam',
    pomodoros: [
      { start: 0, end: 25 * M, done: true },
      { start: 30 * M, end: 40 * M, label: 'FE exam' },
      { start: 50 * M, end: 75 * M, done: true, label: 'Japanese' },
      // A slip and the one running.
      { start: 80 * M, end: 80 * M + 30_000 },
      { start: 90 * M },
    ],
  };
  assert.equal(minutesOn(exam, m), 35);
  assert.equal(minutesOn(exam, undefined), 0);
});

test('minutes read as hours and minutes', () => {
  assert.equal(en.minutesLong(545), '9 h 05');
  assert.equal(en.minutesLong(45), '45 min');
});
