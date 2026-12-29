import { test } from 'node:test';
import assert from 'node:assert/strict';
import type { Morning } from './api.ts';
import { barsOf, DEFAULT_WINDOW, windowOf } from './timeline.ts';

const t = (day: number, h: number, m: number, s = 0) => new Date(2026, 11, day, h, m, s).getTime();

const approx = (actual: number, expected: number, eps = 1e-9) => {
  assert.ok(Math.abs(actual - expected) < eps, `expected ${actual} to be within ${eps} of ${expected}`);
};

test('empty or morning-only sessions keep the default 5:00–7:30 window', () => {
  assert.deepEqual(windowOf([]), DEFAULT_WINDOW);
  assert.deepEqual(
    windowOf([
      {
        day: '2026-12-16',
        pomodoros: [
          { start: t(16, 5, 10), end: t(16, 5, 35), done: true },
          { start: t(16, 7, 0), end: t(16, 7, 25), done: true },
        ],
      },
    ]),
    DEFAULT_WINDOW,
  );
});

test('afternoon-only sessions fit a 3-hour aligned window', () => {
  const m: Morning = {
    day: '2026-12-16',
    pomodoros: [
      { start: t(16, 14, 10), end: t(16, 14, 35), done: true },
      { start: t(16, 16, 0), end: t(16, 16, 25), done: true },
    ],
  };
  const win = windowOf([m]);
  assert.deepEqual(win, {
    from: 14 * 60,
    to: 17 * 60,
    ticks: ['14:00', '15:00', '16:00', '17:00'],
  });
  const bars = barsOf(m, win);
  assert.equal(bars.length, 2);
  approx(bars[0].left, 10 / 180);
  approx(bars[0].width, 25 / 180);
  approx(bars[1].left, 120 / 180);
  approx(bars[1].width, 25 / 180);
});

test('mixed morning and evening sessions expand cleanly to 3-hour multiples', () => {
  const m: Morning = {
    day: '2026-12-16',
    pomodoros: [
      { start: t(16, 5, 30), end: t(16, 5, 55), done: true },
      { start: t(16, 21, 0), end: t(16, 21, 25), done: true },
    ],
  };
  const win = windowOf([m]);
  assert.deepEqual(win, {
    from: 5 * 60,
    to: 23 * 60,
    ticks: ['5:00', '11:00', '17:00', '23:00'],
  });
});

test('post-midnight and 4:00-crossing sessions fit within the 4:00–4:00 day', () => {
  const postMidnight: Morning = {
    day: '2026-12-16',
    pomodoros: [{ start: t(17, 0, 30), end: t(17, 0, 55), done: true }],
  };
  const winMidnight = windowOf([postMidnight]);
  assert.deepEqual(winMidnight, {
    from: 24 * 60,
    to: 27 * 60,
    ticks: ['0:00', '1:00', '2:00', '3:00'],
  });

  const crossing: Morning = {
    day: '2026-12-16',
    pomodoros: [{ start: t(17, 3, 50), end: t(17, 4, 15), done: true }],
  };
  const winCrossing = windowOf([crossing]);
  assert.equal(winCrossing.to, 28 * 60);
  const bars = barsOf(crossing, winCrossing);
  assert.equal(bars.length, 1);
  approx(bars[0].left + bars[0].width, 1);
});

test('excludes unfinished and under-1-minute pomodoros', () => {
  const m: Morning = {
    day: '2026-12-16',
    pomodoros: [
      { start: t(16, 15, 0) },
      { start: t(16, 16, 0), end: t(16, 16, 0, 30) },
    ],
  };
  assert.deepEqual(windowOf([m]), DEFAULT_WINDOW);
  assert.deepEqual(barsOf(m, DEFAULT_WINDOW), []);
});

test('tooltip includes pomodoro label when present', () => {
  const m: Morning = {
    day: '2026-12-29',
    label: 'Fallback',
    pomodoros: [
      { start: t(29, 5, 10), end: t(29, 5, 35), done: true, label: 'Japanese study' },
      { start: t(29, 6, 0), end: t(29, 6, 25), done: true },
    ],
  };
  const bars = barsOf(m, DEFAULT_WINDOW);
  assert.equal(bars.length, 2);
  assert.ok(bars[0].tip.includes('Japanese study'), bars[0].tip);
  assert.ok(bars[1].tip.includes('Fallback'), bars[1].tip);
});
