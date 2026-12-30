// What the web app knows: the mornings, the shared settings and the running
// pomodoro, kept in step with the server. Changes show at once and are sent
// in the background (kept in the outbox until the server has them, so nothing
// is lost offline); GET /api/sync brings in what the phone did.

import { useCallback, useEffect, useRef, useState } from 'react';
import { api, DEFAULT_SETTINGS, IDLE, Unauthorized, type Focus, type Morning, type Settings, type Tick } from './api.ts';
import { edit, onto } from './journal.ts';
import { running, type MorningWrite } from './timer.ts';
import * as outbox from './outbox.ts';

export type Data = {
  mornings: Record<string, Morning>;
  settings: Settings;
  focus: Focus;
  /** The running pomodoro as the server last had it. */
  serverFocus?: Focus;
};

export type Status = 'loading' | 'signed-out' | 'ready';

const POLL_MS = 15_000;

/** Merges pomodoros by start time, less the deleted ones, and routine ticks by item, the way the server does. */
export function mergeLocal(m: Morning | undefined, w: MorningWrite): Morning {
  const out: Morning = m ? { ...m, pomodoros: [...m.pomodoros] } : { day: w.day, pomodoros: [] };
  if (!out.label && w.label) out.label = w.label;
  if (w.routine) {
    out.routine = { ...out.routine };
    for (const [id, t] of Object.entries(w.routine)) if (t.at > (out.routine[id]?.at ?? 0)) out.routine[id] = t;
  }
  if (w.journal && w.journal.at > (out.journal?.at ?? 0)) out.journal = w.journal;
  if (w.deleted?.length) out.deleted = [...new Set([...(out.deleted ?? []), ...w.deleted])];
  for (const p of w.pomodoros) {
    const i = out.pomodoros.findIndex((q) => q.start === p.start);
    if (i < 0) out.pomodoros.push(p);
    else if (p.done || (p.end && !out.pomodoros[i].done)) out.pomodoros[i] = p.label || !out.pomodoros[i].label ? p : { ...p, label: out.pomodoros[i].label };
    else if (!out.pomodoros[i].label && p.label) out.pomodoros[i] = { ...out.pomodoros[i], label: p.label };
  }
  out.pomodoros = out.pomodoros.filter((p) => !out.deleted?.includes(p.start));
  out.pomodoros.sort((a, b) => a.start - b.start);
  return out;
}

export function useStore() {
  const [status, setStatus] = useState<Status>('loading');
  const [email, setEmail] = useState('');
  const [data, setData] = useState<Data>({ mornings: {}, settings: DEFAULT_SETTINGS, focus: IDLE });
  const [offline, setOffline] = useState(false);
  const rev = useRef(0);
  const pending = useRef<outbox.Item[]>([]);
  const flushing = useRef(false);
  const owner = useRef('');
  const focus = useRef(data.focus);
  focus.current = data.focus;
  const current = useRef(data);
  current.current = data;

  const pull = useCallback(async () => {
    try {
      const c = await api.sync(rev.current);
      rev.current = c.rev;
      setOffline(false);
      setData((d) => {
        const mornings = { ...d.mornings };
        for (const m of c.mornings) {
          // An answer that left before a write landed has the older entry.
          const mine = mornings[m.day]?.journal;
          mornings[m.day] = mine && mine.at > (m.journal?.at ?? 0) ? { ...m, journal: mine } : m;
        }
        let settings = c.settings && c.settings.updatedAt >= d.settings.updatedAt ? c.settings : d.settings;
        let focus = c.focus && c.focus.updatedAt >= d.focus.updatedAt ? c.focus : d.focus;
        // What hasn't reached the server yet still shows.
        for (const i of pending.current) {
          if (i.kind === 'morning') mornings[i.body.day] = mergeLocal(mornings[i.body.day], i.body);
          else if (i.kind === 'focus' && i.body.updatedAt >= focus.updatedAt) focus = i.body;
          else if (i.kind === 'settings' && i.body.updatedAt >= settings.updatedAt) settings = i.body;
        }
        return { mornings, settings, focus, serverFocus: c.focus ?? d.serverFocus };
      });
    } catch (e) {
      if (e instanceof Unauthorized) setStatus('signed-out');
      else setOffline(true);
    }
  }, []);

  useEffect(() => {
    api
      .me()
      .then(async (me) => {
        setEmail(me.email);
        owner.current = me.email;
        pending.current = outbox.load(me.email);
        await pull();
        setStatus('ready');
      })
      .catch((e) => setStatus(e instanceof Unauthorized ? 'signed-out' : 'ready'));
  }, [pull]);

  useEffect(() => {
    if (status !== 'ready') return;
    // A hidden tab keeps asking while it runs a pomodoro, so it can be stopped from elsewhere.
    const wanted = () => document.visibilityState === 'visible' || (focus.current.device === 'web' && running(focus.current, Date.now()));
    const id = setInterval(() => wanted() && pull(), POLL_MS);
    const onVisible = () => document.visibilityState === 'visible' && pull();
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      clearInterval(id);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [status, pull]);

  /** Takes in the entry the server kept, under anything typed since it was sent. */
  const journalSent = useCallback((sent: MorningWrite, kept: Morning) => {
    const j = kept.journal;
    if (!sent.journal || !j) return;
    let mine = j;
    pending.current = pending.current.map((i) => {
      if (i.kind !== 'morning' || !i.body.journal || i.body.day !== sent.day || i.body === sent) return i;
      mine = onto(j, sent.journal!, i.body.journal);
      return { ...i, body: { ...i.body, journal: mine } };
    });
    setData((d) => ({ ...d, mornings: { ...d.mornings, [sent.day]: { ...(d.mornings[sent.day] ?? kept), journal: mine } } }));
  }, []);

  /** Sends the outbox in order; stops at the first failure and tries again later. */
  const flush = useCallback(async () => {
    if (flushing.current) return;
    flushing.current = true;
    try {
      while (pending.current.length) {
        const item = pending.current[0];
        try {
          if (item.kind === 'morning') journalSent(item.body, await api.putMorning(item.body));
          else if (item.kind === 'focus') await api.putFocus(item.body);
          else await api.putSettings(item.body);
        } catch (e) {
          if (e instanceof Unauthorized) setStatus('signed-out');
          else setOffline(true);
          return;
        }
        // Not simply the first: a newer change may have taken its place meanwhile.
        pending.current = pending.current.filter((i) => i !== item);
        outbox.save(owner.current, pending.current);
        setOffline(false);
      }
    } finally {
      flushing.current = false;
    }
  }, [journalSent]);

  const send = useCallback(
    (item: outbox.Item) => {
      pending.current = outbox.add(pending.current, item);
      outbox.save(owner.current, pending.current);
      void flush();
    },
    [flush],
  );

  useEffect(() => {
    if (status !== 'ready') return;
    void flush();
    const onOnline = () => void pull().then(flush);
    window.addEventListener('online', onOnline);
    return () => window.removeEventListener('online', onOnline);
  }, [status, flush, pull]);

  const writeMornings = useCallback(
    (writes: MorningWrite[]) => {
      if (writes.length === 0) return;
      setData((d) => {
        const mornings = { ...d.mornings };
        for (const w of writes) mornings[w.day] = mergeLocal(mornings[w.day], w);
        return { ...d, mornings };
      });
      for (const w of writes) send({ kind: 'morning', body: w });
    },
    [send],
  );

  const setFocus = useCallback(
    (f: Focus) => {
      setData((d) => ({ ...d, focus: f }));
      send({ kind: 'focus', body: f });
    },
    [send],
  );

  const setSettings = useCallback(
    (change: Partial<Settings>) => {
      setData((d) => {
        const s = {
          ...d.settings,
          ...change,
          timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
          updatedAt: Math.max(Date.now(), d.settings.updatedAt + 1),
        };
        send({ kind: 'settings', body: s });
        return { ...d, settings: s };
      });
    },
    [send],
  );

  /** Ticks or unticks a routine item. */
  const tick = useCallback(
    (day: string, id: string, done: boolean) => writeMornings([{ day, pomodoros: [], routine: { [id]: { done, at: Date.now() } } }]),
    [writeMornings],
  );

  /** Changes day's journal entry. */
  const writeJournal = useCallback(
    (day: string, change: { text: string; mood: number }) =>
      writeMornings([{ day, pomodoros: [], journal: edit(current.current.mornings[day]?.journal, change, Date.now()) }]),
    [writeMornings],
  );

  /** Changes ticks of day, and deletes its pomodoros that started at deleted, everywhere and for good. */
  const fixDay = useCallback(
    (day: string, routine: Record<string, Tick>, deleted: number[]) => {
      if (Object.keys(routine).length || deleted.length) writeMornings([{ day, pomodoros: [], routine, deleted }]);
    },
    [writeMornings],
  );

  return { status, email, data, offline, writeMornings, setFocus, setSettings, tick, writeJournal, fixDay };
}
