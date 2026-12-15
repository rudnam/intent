// What the web app knows: the mornings, the shared settings and the running
// pomodoro, kept in step with the server. Changes show at once and are sent
// in the background; GET /api/sync brings in what the phone did.

import { useCallback, useEffect, useRef, useState } from 'react';
import { api, DEFAULT_SETTINGS, IDLE, Unauthorized, type Focus, type Morning, type Settings } from './api.ts';
import type { MorningWrite } from './timer.ts';

export type Data = {
  mornings: Record<string, Morning>;
  settings: Settings;
  focus: Focus;
};

export type Status = 'loading' | 'signed-out' | 'ready';

const POLL_MS = 15_000;

/** Merges pomodoros by start time, the way the server does. */
function mergeLocal(m: Morning | undefined, w: MorningWrite): Morning {
  const out: Morning = m ? { ...m, pomodoros: [...m.pomodoros] } : { day: w.day, pomodoros: [] };
  if (!out.label && w.label) out.label = w.label;
  for (const p of w.pomodoros) {
    const i = out.pomodoros.findIndex((q) => q.start === p.start);
    if (i < 0) out.pomodoros.push(p);
    else if (p.done || (p.end && !out.pomodoros[i].done)) out.pomodoros[i] = p;
  }
  out.pomodoros.sort((a, b) => a.start - b.start);
  return out;
}

export function useStore() {
  const [status, setStatus] = useState<Status>('loading');
  const [email, setEmail] = useState('');
  const [data, setData] = useState<Data>({ mornings: {}, settings: DEFAULT_SETTINGS, focus: IDLE });
  const [offline, setOffline] = useState(false);
  const rev = useRef(0);

  const pull = useCallback(async () => {
    try {
      const c = await api.sync(rev.current);
      rev.current = c.rev;
      setOffline(false);
      setData((d) => {
        const mornings = { ...d.mornings };
        for (const m of c.mornings) mornings[m.day] = m;
        const settings = c.settings && c.settings.updatedAt >= d.settings.updatedAt ? c.settings : d.settings;
        const focus = c.focus && c.focus.updatedAt >= d.focus.updatedAt ? c.focus : d.focus;
        return { mornings, settings, focus };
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
        await pull();
        setStatus('ready');
      })
      .catch((e) => setStatus(e instanceof Unauthorized ? 'signed-out' : 'ready'));
  }, [pull]);

  useEffect(() => {
    if (status !== 'ready') return;
    const id = setInterval(() => document.visibilityState === 'visible' && pull(), POLL_MS);
    const onVisible = () => document.visibilityState === 'visible' && pull();
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      clearInterval(id);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [status, pull]);

  const send = useCallback((p: Promise<unknown>) => {
    p.then(() => setOffline(false)).catch((e) => (e instanceof Unauthorized ? setStatus('signed-out') : setOffline(true)));
  }, []);

  const writeMornings = useCallback(
    (writes: MorningWrite[]) => {
      if (writes.length === 0) return;
      setData((d) => {
        const mornings = { ...d.mornings };
        for (const w of writes) mornings[w.day] = mergeLocal(mornings[w.day], w);
        return { ...d, mornings };
      });
      for (const w of writes) send(api.putMorning(w));
    },
    [send],
  );

  const setFocus = useCallback(
    (f: Focus) => {
      setData((d) => ({ ...d, focus: f }));
      send(api.putFocus(f));
    },
    [send],
  );

  const setSettings = useCallback(
    (change: Partial<Settings>) => {
      setData((d) => {
        const s = { ...d.settings, ...change, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone, updatedAt: Date.now() };
        send(api.putSettings(s));
        return { ...d, settings: s };
      });
    },
    [send],
  );

  return { status, email, data, offline, writeMornings, setFocus, setSettings };
}
