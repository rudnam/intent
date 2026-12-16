import { test } from 'node:test';
import assert from 'node:assert/strict';
import { format, totals } from './timeSpent.ts';

const M = 60_000;
test('totals per label, most first, from a day on', () => {
  const ms = [
    { day: '2026-11-30', label: 'CS50x', pomodoros: [{ start: 0, end: 25 * M, done: true }] },
    { day: '2026-12-01', label: 'Full Stack Open', pomodoros: [{ start: 0, end: 25 * M, done: true }, { start: 0, end: 10 * M }] },
    { day: '2026-12-02', label: 'Full Stack Open', pomodoros: [{ start: 0, end: 25 * M, done: true }, { start: 5 }, { start: 90 * M, end: 90 * M + 30_000 }] },
  ];
  // The pomodoro stopped at 10 minutes counts; the 30-second slip and the running one don't.
  assert.deepEqual(totals(ms, null), [{ label: 'Full Stack Open', minutes: 60 }, { label: 'CS50x', minutes: 25 }]);
  assert.deepEqual(totals(ms, '2026-12-01'), [{ label: 'Full Stack Open', minutes: 60 }]);
  assert.equal(format(545), '9 h 05');
  assert.equal(format(45), '45 min');
});
