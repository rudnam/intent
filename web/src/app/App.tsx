import { useCallback, useEffect, useState } from 'react';
import { api } from './api.ts';
import { clock, countdown, dayOf } from './days.ts';
import { Connect } from './Connect.tsx';
import { Focusing } from './Focusing.tsx';
import { Log } from './Log.tsx';
import { SignIn } from './SignIn.tsx';
import { useStore } from './store.ts';
import { advance, pause, remaining, resume, running, start, stop, type Step } from './timer.ts';
import { askToNotify, notify, play, prime } from './sound.ts';
import { TimeSpent } from './TimeSpent.tsx';
import { Today } from './Today.tsx';

type Route = 'today' | 'log' | 'time' | 'connect';

function routeOf(path: string): Route {
  if (path.startsWith('/app/log')) return 'log';
  if (path.startsWith('/app/time')) return 'time';
  if (path.startsWith('/app/connect')) return 'connect';
  return 'today';
}

/** A clock for the screen: every quarter second, so the countdown is never late. */
function useNow(): number {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 250);
    return () => clearInterval(id);
  }, []);
  return now;
}

export function App() {
  const store = useStore();
  const { data, setFocus, writeMornings } = store;
  const [route, setRoute] = useState<Route>(routeOf(location.pathname));
  const now = useNow();

  useEffect(() => {
    const onPop = () => setRoute(routeOf(location.pathname));
    addEventListener('popstate', onPop);
    return () => removeEventListener('popstate', onPop);
  }, []);

  const go = useCallback((r: Route) => {
    const path = r === 'today' ? '/app/' : `/app/${r}`;
    const change = () => {
      history.pushState(null, '', path);
      setRoute(r);
    };
    // A soft cross-fade between screens where the browser offers one.
    if (document.startViewTransition && !matchMedia('(prefers-reduced-motion: reduce)').matches) document.startViewTransition(change);
    else change();
  }, []);

  const apply = useCallback(
    (s: Step) => {
      setFocus(s.focus);
      writeMornings(s.writes);
      if (s.sound) play(s.sound);
    },
    [setFocus, writeMornings],
  );

  // This tab runs a pomodoro it started: move it on when a phase ends.
  const f = data.focus;
  useEffect(() => {
    if (f.device !== 'web') return;
    const step = advance(f, now, data.settings);
    if (!step) return;
    apply(step);
    if (step.sound === 'end') notify(`Pomodoro ${f.number} done`, step.focus.phase === 'break' ? `Break until ${clock(step.focus.endsAt)}` : '');
    if (step.sound === 'start') notify(`Pomodoro ${step.focus.number}`, `Until ${clock(step.focus.endsAt)}`);
  }, [now, f, data.settings, apply]);

  const isRunning = running(f, now);
  const mine = isRunning && f.device === 'web';

  useEffect(() => {
    document.title = isRunning ? `${countdown(remaining(f, now))} · Intent` : 'Intent';
  }, [isRunning, f, now]);

  if (store.status === 'loading') return <div className="boot" />;
  if (store.status === 'signed-out') return <SignIn />;
  if (route === 'connect') return <Connect />;

  if (isRunning) {
    return (
      <Focusing
        focus={f}
        now={now}
        label={f.label ?? data.settings.label}
        controls={mine}
        onPause={() => setFocus(pause(f, Date.now()))}
        onResume={() => setFocus(resume(f, Date.now()))}
        onStop={() => apply(stop(f, Date.now()))}
      />
    );
  }

  const today = dayOf(now);
  return (
    <div className="shell">
      <header className="top">
        <div className="wrap">
          <span className="mark">Intent</span>
          <nav>
            <a href="/app/" aria-current={route === 'today' ? 'page' : undefined} onClick={(e) => (e.preventDefault(), go('today'))}>
              Today
            </a>
            <a href="/app/log" aria-current={route === 'log' || route === 'time' ? 'page' : undefined} onClick={(e) => (e.preventDefault(), go('log'))}>
              Log
            </a>
          </nav>
          {store.offline && <span className="offline">Offline</span>}
          <button className="quiet" onClick={() => api.signOut().finally(() => location.assign('/'))}>
            Sign out
          </button>
        </div>
      </header>
      {route === 'time' ? (
        <TimeSpent mornings={data.mornings} today={today} onBack={() => go('log')} />
      ) : route === 'log' ? (
        <Log mornings={data.mornings} today={today} onTimeSpent={() => go('time')} />
      ) : (
        <Today
          today={today}
          data={data}
          onStart={() => {
            prime();
            askToNotify();
            apply(start(Date.now(), data.settings));
          }}
          onSettings={store.setSettings}
        />
      )}
    </div>
  );
}
