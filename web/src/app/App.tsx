import { useCallback, useEffect, useState } from 'react';
import { api, type Settings } from './api.ts';
import { clock, countdown, dayOf } from './days.ts';
import { Connect } from './Connect.tsx';
import { Focusing } from './Focusing.tsx';
import { HabitPage } from './HabitPage.tsx';
import { Log } from './Log.tsx';
import { SignIn } from './SignIn.tsx';
import { useStore } from './store.ts';
import { advance, pause, remaining, resume, running, start, stop, stoppedElsewhere, type Step } from './timer.ts';
import { askToNotify, notify, play, prime } from './sound.ts';
import { Review } from './Review.tsx';
import { Today } from './Today.tsx';
import { w } from './words.ts';

type Route = 'today' | 'log' | 'review' | 'time' | 'habit' | 'connect';

function routeOf(path: string): Route {
  if (path.startsWith('/app/log')) return 'log';
  if (path.startsWith('/app/review')) return 'review';
  if (path.startsWith('/app/time')) return 'time';
  if (path.startsWith('/app/habit/')) return 'habit';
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
  // The day open in the Log.
  const [opened, setOpened] = useState<string>();

  useEffect(() => {
    const onPop = () => setRoute(routeOf(location.pathname));
    addEventListener('popstate', onPop);
    return () => removeEventListener('popstate', onPop);
  }, []);

  const go = useCallback((r: Route, id?: string) => {
    const path = r === 'today' ? '/app/' : `/app/${r}${id ? `/${encodeURIComponent(id)}` : ''}`;
    // The header stays put; the new screen just fades in (.enter).
    history.pushState(null, '', path);
    setRoute(r);
  }, []);

  const apply = useCallback(
    (s: Step) => {
      setFocus(s.focus);
      writeMornings(s.writes);
      if (s.sound) play(s.sound);
    },
    [setFocus, writeMornings],
  );

  // This tab runs a pomodoro it started: move it on when a phase ends, and
  // stop it when it was stopped from elsewhere.
  const f = data.focus;
  useEffect(() => {
    if (f.device !== 'web') return;
    const stopped = stoppedElsewhere(f, data.serverFocus, now);
    if (stopped) return apply(stopped);
    const step = advance(f, now, data.settings);
    if (!step) return;
    apply(step);
    if (step.sound === 'end') notify(w.pomodoroDone(f.number), step.focus.phase === 'break' ? w.breakUntil(clock(step.focus.endsAt)) : '');
    if (step.sound === 'start') notify(w.pomodoro(step.focus.number), w.until(clock(step.focus.endsAt)));
  }, [now, f, data.serverFocus, data.settings, apply]);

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
  const begin = (s: Settings) => {
    prime();
    askToNotify();
    apply(start(Date.now(), s));
  };
  const habit = route === 'habit' ? data.settings.routine?.find((h) => location.pathname === `/app/habit/${encodeURIComponent(h.id)}`) : undefined;
  return (
    <div className="shell">
      <header className="top">
        <div className="wrap">
          <span className="mark">Intent</span>
          <nav>
            <a href="/app/" aria-current={route === 'today' || route === 'habit' ? 'page' : undefined} onClick={(e) => (e.preventDefault(), go('today'))}>
              {w.today}
            </a>
            <a href="/app/log" aria-current={route === 'log' ? 'page' : undefined} onClick={(e) => (e.preventDefault(), setOpened(undefined), go('log'))}>
              {w.log}
            </a>
            <a href="/app/review" aria-current={route === 'review' || route === 'time' ? 'page' : undefined} onClick={(e) => (e.preventDefault(), go('review'))}>
              {w.review}
            </a>
          </nav>
          {store.offline && <span className="offline">{w.offline}</span>}
          <button className="quiet" onClick={() => api.signOut().finally(() => location.assign('/'))}>
            {w.signOut}
          </button>
        </div>
      </header>
      {habit ? (
        <HabitPage habit={habit} mornings={data.mornings} today={today} onBack={() => go('today')} />
      ) : route === 'review' || route === 'time' ? (
        <Review
          mornings={data.mornings}
          items={data.settings.routine ?? []}
          today={today}
          initialTab={route === 'time' ? 'focus' : 'habits'}
          onBack={route === 'time' ? () => go('log') : undefined}
        />
      ) : route === 'log' ? (
        <Log
          mornings={data.mornings}
          today={today}
          items={data.settings.routine ?? []}
          open={opened}
          onOpen={setOpened}
          onTimeSpent={() => go('review')}
          onSave={store.fixDay}
        />
      ) : (
        <Today
          today={today}
          data={data}
          onStart={() => begin(data.settings)}
          onStartHabit={(h) => {
            if (data.settings.label !== h.name) store.setSettings({ label: h.name });
            begin({ ...data.settings, label: h.name });
          }}
          onOpenHabit={(h) => go('habit', h.id)}
          onSettings={store.setSettings}
          onTick={(id, done) => store.tick(today, id, done)}
          onSkip={(day, skip) => store.fixDay(day, {}, [], skip)}
        />
      )}
    </div>
  );
}
