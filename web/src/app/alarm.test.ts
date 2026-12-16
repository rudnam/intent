import { test } from 'node:test';
import assert from 'node:assert/strict';
import { hhmm, hm, minutesOf, nextAlarm, skipNext, skipping, type Alarm } from './alarm.ts';

// Weekdays at 5:00, weekends off.
const week: Alarm = { alarms: [null, 300, 300, 300, 300, 300, null], updatedAt: 1 };

test('the next alarm is the next day that has one', () => {
  // Wednesday 16 Dec 2026, 22:00 → Thursday 5:00.
  assert.deepEqual(nextAlarm(week, new Date(2026, 11, 16, 22)), new Date(2026, 11, 17, 5));
  // Friday at 5:00 exactly → Monday.
  assert.deepEqual(nextAlarm(week, new Date(2026, 11, 18, 5)), new Date(2026, 11, 21, 5));
  assert.equal(nextAlarm({ alarms: Array(7).fill(null), updatedAt: 1 }, new Date(2026, 11, 16)), null);
});

test('skipping the next alarm skips that one day only', () => {
  const now = new Date(2026, 11, 16, 22);
  const skipped = skipNext(week, now, true);
  assert.equal(skipped.skip, '2026-12-17');
  assert.deepEqual(nextAlarm(skipped, now), new Date(2026, 11, 18, 5));
  assert.equal(skipNext(skipped, now, false).skip, undefined);
  assert.equal(skipping(skipped, now), '2026-12-17');
  assert.equal(skipping(skipped, new Date(2026, 11, 18, 6)), undefined);
});

test('times read and write both ways', () => {
  assert.equal(hm(300), '5:00');
  assert.equal(hhmm(450), '07:30');
  assert.equal(minutesOf('07:30'), 450);
  assert.equal(minutesOf('24:00'), null);
  assert.equal(minutesOf(''), null);
});
