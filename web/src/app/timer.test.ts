import { test } from 'node:test';
import assert from 'node:assert/strict';
import { advance, remaining, start, stop } from './timer.ts';

const s = { label: 'CS50x', focusMinutes: 25, breakMinutes: 5, updatedAt: 0 };
const t0 = new Date(2026, 11, 16, 6, 12).getTime();
const M = 60_000;

test('a pomodoro runs into a break, then the next pomodoro', () => {
  const a = start(t0, s);
  assert.equal(a.writes[0].label, 'CS50x');
  assert.equal(advance(a.focus, t0 + 10 * M, s), null);
  const b = advance(a.focus, t0 + 25 * M, s)!;
  assert.equal(b.focus.phase, 'break');
  assert.equal(b.sound, 'end');
  assert.deepEqual(b.writes[0].pomodoros[0], { start: t0, end: t0 + 25 * M, done: true });
  const c = advance(b.focus, t0 + 30 * M, s)!;
  assert.equal(c.focus.phase, 'focus');
  assert.equal(c.focus.number, 2);
  assert.equal(c.sound, 'start');
});

test('the countdown starts at 25:00, not 25:01', () => {
  const a = start(t0, s);
  assert.equal(remaining(a.focus, t0 - 900), 25 * M);
});

test('a laptop that slept through the end keeps the pomodoro and stops', () => {
  const a = start(t0, s);
  const b = advance(a.focus, t0 + 90 * M, s)!;
  assert.equal(b.focus.phase, 'idle');
  assert.equal(b.writes.length, 1);
  assert.equal(b.writes[0].pomodoros[0].done, true);
  assert.equal(b.sound, null);
});

test('stopping early keeps an unfinished pomodoro', () => {
  const a = start(t0, s);
  const b = stop(a.focus, t0 + 5 * M);
  assert.equal(b.focus.phase, 'idle');
  assert.deepEqual(b.writes[0].pomodoros[0], { start: t0, end: t0 + 5 * M });
});
