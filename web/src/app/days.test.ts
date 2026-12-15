import { test } from 'node:test';
import assert from 'node:assert/strict';
import { addDays, countdown, dayOf, weekStart } from './days.ts';

test('a pomodoro at 00:30 belongs to the day before', () => {
  assert.equal(dayOf(new Date(2026, 11, 17, 0, 30).getTime()), '2026-12-16');
  assert.equal(dayOf(new Date(2026, 11, 17, 4, 0).getTime()), '2026-12-17');
});

test('countdown never shows more than the length', () => {
  assert.equal(countdown(25 * 60_000), '25:00');
  assert.equal(countdown(25 * 60_000 - 1), '24:59');
  assert.equal(countdown(-5), '00:00');
});

test('weeks start on Sunday', () => {
  assert.equal(weekStart('2026-12-16'), '2026-12-13');
  assert.equal(weekStart('2026-12-13'), '2026-12-13');
  assert.equal(addDays('2026-12-31', 1), '2027-01-01');
});
