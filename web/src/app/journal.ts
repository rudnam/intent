// A day's journal entry and how versions of it come together, as on the
// server (internal/sync/journal.go).

import type { Journal } from './api.ts';

export const MAX_TEXT = 20_000;
export const MAX_TOMORROW = 200;

/** This page load, so the server knows two quick edits in a row for one writer's. */
const ME = Math.random().toString(36).slice(2, 12);

/** The entry with something changed. `base` stays the server's version until it has this one. */
export function edit(j: Journal | undefined, change: { text: string; tomorrow: string }, now: number): Journal {
  return { ...change, at: Math.max(now, (j?.at ?? 0) + 1), base: j?.base ?? j?.at ?? 0, by: ME };
}

export const written = (j?: Journal): boolean => !!(j?.text.trim() || j?.tomorrow?.trim());

/**
 * What to show when a text that was `was` is now `is` elsewhere, and `mine` here:
 * the change from there, with what was typed here since kept.
 */
export function rebase(was: string, is: string, mine: string, sep: string): string {
  if (mine === was) return is;
  if (is === was) return mine;
  if (is.includes(mine)) return is;
  if (mine.includes(is)) return mine;
  if (was && is.includes(was)) return is.replace(was, () => mine);
  return is + sep + mine;
}

/** `mine`, edited from `sent` while the server was answering it with `kept`. */
export function onto(kept: Journal, sent: Journal, mine: Journal): Journal {
  return {
    ...mine,
    text: rebase(sent.text, kept.text, mine.text, '\n\n'),
    tomorrow: rebase(sent.tomorrow ?? '', kept.tomorrow ?? '', mine.tomorrow ?? '', ' / '),
    at: Math.max(mine.at, kept.at + 1),
    base: kept.at,
  };
}
