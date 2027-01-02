import { counts, pomodoroLabel, type Habit, type Morning } from './api.ts';
import { addDays, parseDay, weekStart } from './days.ts';

export const MAX_HABITS = 50;
export const MAX_HABIT_NAME = 100;
const MAX_WAS = 20;

/** Whether habit belongs on day's list: every day, its weekdays, or any day when it's a number of times a week. */
export function isDueOn(habit: Habit, day: string): boolean {
  return !!habit.times || !habit.days?.length || habit.days.includes(parseDay(day).getDay());
}

/** Whether not doing habit on day is a miss: never for one that is a number of times a week. */
export const isOwedOn = (habit: Habit, day: string): boolean => !habit.times && isDueOn(habit, day);

const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** Whether label is habit's name, or was. */
const isNamed = (habit: Habit, label?: string): boolean => [habit.name, ...(habit.was ?? [])].some((n) => same(n, label ?? ''));

/** Whether a pomodoro on habit ran its full length that day. */
export function finishedOn(habit: Habit, m?: Morning): boolean {
  if (!habit.pomodoro || !m) return false;
  return m.pomodoros.some((p) => !!p.done && !!p.end && isNamed(habit, pomodoroLabel(p, m)));
}

/** Whether habit was done that day: ticked, or by a full pomodoro on it. */
export const isDone = (habit: Habit, m?: Morning): boolean => !!m?.routine?.[habit.id]?.done || finishedOn(habit, m);

/** Whether the day was skipped, so nothing was due on it. */
export const isSkipped = (m?: Morning): boolean => !!m?.skip?.done;

/** The seven days of day's week, Su to Sa. */
export const weekOf = (day: string): string[] => Array.from({ length: 7 }, (_, i) => addDays(weekStart(day), i));

/** How one day of a habit shows: done, missed (or still to do today), to come, or off. */
export type Mark = 'done' | 'open' | 'later' | 'off';

export function markOn(habit: Habit, day: string, today: string, m?: Morning): Mark {
  if (isDone(habit, m)) return 'done';
  if (!isOwedOn(habit, day) || isSkipped(m)) return 'off';
  return day > today ? 'later' : 'open';
}

/** Whether a day goes into the count: one that was due, or that was skipped and had it done anyway. */
const isCounted = (habit: Habit, day: string, m?: Morning): boolean => isOwedOn(habit, day) && (!isSkipped(m) || isDone(habit, m));

export const WEEKS = 12;

export type History = {
  /** The last WEEKS weeks, oldest first, each Su to Sa. */
  weeks: { days: string[]; done: boolean[]; skipped: boolean[] }[];
  /** The figure on top: n of `of` days that were due, or of weeks that reached the number of times. */
  n: number;
  of: number;
  /** Days done in the last six weeks, and in the six before. */
  recent: number;
  before: number;
  thisWeek: number;
};

export function historyOf(habit: Habit, mornings: Record<string, Morning>, today: string): History {
  const first = addDays(weekStart(today), -7 * (WEEKS - 1));
  const weeks = Array.from({ length: WEEKS }, (_, w) => {
    const days = weekOf(addDays(first, 7 * w));
    return { days, done: days.map((d) => d <= today && isDone(habit, mornings[d])), skipped: days.map((d) => isSkipped(mornings[d])) };
  });
  const perWeek = weeks.map((w) => w.done.filter(Boolean).length);
  const sum = (a: number[]) => a.reduce((x, y) => x + y, 0);
  let n: number;
  let of: number;
  if (habit.times) {
    n = perWeek.filter((c) => c >= habit.times!).length;
    of = WEEKS;
  } else {
    const due = Array.from({ length: 30 }, (_, i) => addDays(today, -i)).filter((d) => isCounted(habit, d, mornings[d]));
    n = due.filter((d) => isDone(habit, mornings[d])).length;
    of = due.length;
  }
  return { weeks, n, of, recent: sum(perWeek.slice(WEEKS / 2)), before: sum(perWeek.slice(0, WEEKS / 2)), thisWeek: perWeek[WEEKS - 1] };
}

/** How many of day's habits were done, of those that were due or done anyway. */
export function dayShare(habits: Habit[], day: string, m?: Morning): { done: number; of: number } {
  const done = habits.filter((h) => isDone(h, m)).length;
  return { done, of: habits.filter((h) => isDone(h, m) || isOwedOn(h, day)).length };
}

/** Whole minutes of pomodoros on habit that day: those that count, for as long as they ran. */
export function minutesOn(habit: Habit, m?: Morning): number {
  const ms = (m?.pomodoros ?? []).filter((p) => p.end && counts(p) && isNamed(habit, pomodoroLabel(p, m))).reduce((sum, p) => sum + p.end! - p.start, 0);
  return Math.floor(ms / 60_000);
}

const ID_CHARS = '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
const ID_LENGTH = 10;

/** A new habit's id, 10 random letters and digits as the phone makes them. */
export function newHabitId(existing?: ReadonlySet<string>): string {
  for (;;) {
    let id = '';
    for (const b of crypto.getRandomValues(new Uint8Array(ID_LENGTH))) id += ID_CHARS[b % ID_CHARS.length];
    if (!existing?.has(id)) return id;
  }
}

const clampName = (name: string): string => name.trim().slice(0, MAX_HABIT_NAME);

/** Adds a habit last, within the server's limits. */
export function addHabit(habits: Habit[], name: string, id?: string): Habit[] {
  const trimmed = clampName(name);
  if (!trimmed || habits.length >= MAX_HABITS) return habits;
  return [...habits, { id: id ?? newHabitId(new Set(habits.map((h) => h.id))), name: trimmed }];
}

/** Changes a habit's name, how it's done or how often, keeping its id and so its ticks. */
export function updateHabit(habits: Habit[], id: string, patch: Partial<Pick<Habit, 'name' | 'days' | 'times' | 'pomodoro'>>): Habit[] {
  const cur = habits.find((h) => h.id === id);
  if (!cur) return habits;
  const next: Habit = { ...cur };
  if (patch.name !== undefined) {
    const name = clampName(patch.name);
    if (!name || name === cur.name) return habits;
    // Its pomodoros so far carry the old name.
    next.was = [...(cur.was ?? []).filter((w) => !same(w, name) && !same(w, cur.name)), cur.name].slice(-MAX_WAS);
    next.name = name;
  }
  if ('pomodoro' in patch) {
    if (patch.pomodoro) next.pomodoro = true;
    else delete next.pomodoro;
  }
  if ('days' in patch || 'times' in patch) {
    delete next.days;
    delete next.times;
    const days = [...new Set(patch.days)].filter((d) => d >= 0 && d <= 6).sort((a, b) => a - b);
    if (patch.times && patch.times < 7) next.times = patch.times;
    else if (days.length > 0 && days.length < 7) next.days = days;
  }
  return habits.map((h) => (h.id === id ? next : h));
}

export function removeHabit(habits: Habit[], id: string): Habit[] {
  const next = habits.filter((h) => h.id !== id);
  return next.length === habits.length ? habits : next;
}

/** Moves a habit from one place to another; unchanged if either is out of bounds. */
export function moveHabit(habits: Habit[], from: number, to: number): Habit[] {
  if (from === to || from < 0 || to < 0 || from >= habits.length || to >= habits.length) return habits;
  const next = [...habits];
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved);
  return next;
}
