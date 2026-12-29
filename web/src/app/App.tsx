import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { api } from './api.ts';
import { clock, countdown, dayOf } from './days.ts';
import { Connect } from './Connect.tsx';
import { Focusing } from './Focusing.tsx';
import { JournalPage } from './JournalPage.tsx';
import { Log } from './Log.tsx';
import { SignIn } from './SignIn.tsx';
import { useStore } from './store.ts';
import { advance, pause, remaining, resume, running, start, stop, stoppedElsewhere, type Step } from './timer.ts';
import { askToNotify, notify, play, prime } from './sound.ts';
import { Review } from './Review.tsx';
import { Today } from './Today.tsx';
import { w } from './words.ts';

type Route = 'today' | 'log' | 'review' | 'time' | 'journal' | 'connect';

function routeOf(path: string): Route {
  if (path.startsWith('/app/log')) return 'log';
  if (path.startsWith('/app/review')) return 'review';
  if (path.startsWith('/app/time')) return 'time';
  if (path.startsWith('/app/journal')) return 'journal';
  if (path.startsWith('/app/connect')) return 'connect';
  return 'today';
}

/** The day in /app/journal/2026-12-27; none for today's page, or a day that isn't one yet. */
function journalDay(path: string, today: string): string | undefined {
  const day = /^\/app\/journal\/(\d{4}-\d\d-\d\d)$/.exec(path)?.[1];
  return day && day < today && !Number.isNaN(Date.parse(day)) ? day : undefined;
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
  // The day open in the Log, still open on the way back from its journal page, with the Log where it was.
  const [opened, setOpened] = useState<string>();
  const logScroll = useRef(0);
  useLayoutEffect(() => {
    if (route !== 'log' || !logScroll.current) return;
    scrollTo(0, logScroll.current);
    logScroll.current = 0;
  }, [route]);

  useEffect(() => {
    const onPop = () => setRoute(routeOf(location.pathname));
    addEventListener('popstate', onPop);
    return () => removeEventListener('popstate', onPop);
  }, []);

  const go = useCallback((r: Route, day?: string) => {
    const path = r === 'today' ? '/app/' : `/app/${r}${day ? `/${day}` : ''}`;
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

  // Before the timer: a pomodoro started on the phone doesn't take the page away.
  if (route === 'journal') {
    const past = journalDay(location.pathname, dayOf(now));
    const close = () => {
      setOpened(past);
      go(past ? 'log' : 'today');
    };
    return <DayJournal key={past ?? ''} store={store} day={past ?? dayOf(now)} onClose={close} />;
  }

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
      {route === 'review' || route === 'time' ? (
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
          onJournal={(day) => {
            logScroll.current = scrollY;
            go('journal', day);
          }}
        />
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
          onTick={(id, done) => store.tick(today, id, done)}
          onJournal={() => go('journal')}
        />
      )}
    </div>
  );
}

/** The entry of the day it was opened on, even when 04:00 passes while writing. */
function DayJournal({ store, day: openedOn, onClose }: { store: ReturnType<typeof useStore>; day: string; onClose: () => void }) {
  const [day] = useState(openedOn);
  const m = store.data.mornings[day];
  return (
    <JournalPage
      day={day}
      journal={m?.journal}
      m={m}
      routineItems={store.data.settings.routine ?? []}
      onWrite={(e) => store.writeJournal(day, e)}
      onClose={onClose}
    />
  );
}
