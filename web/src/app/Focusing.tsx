import { useEffect, useRef, useState } from 'react';
import type { Focus } from './api.ts';
import { clock, countdown } from './days.ts';
import { canPopOut, openPopout, Popout, type PopoutHandle } from './Popout.tsx';
import { remaining } from './timer.ts';
import { w } from './words.ts';
import { Rolling } from './Rolling.tsx';

type Props = {
  focus: Focus;
  now: number;
  label: string;
  /** False when the phone runs this pomodoro: then it's only shown here. */
  controls: boolean;
  onPause: () => void;
  onResume: () => void;
  onStop: () => void;
};

const HOLD_MS = 900;
const IDLE_MS = 3000;

/** The running pomodoro, and nothing else: the label, the time, a thin bar. */
export function Focusing({ focus: f, now, label, controls, onPause, onResume, onStop }: Props) {
  const left = remaining(f, now);
  const done = f.length > 0 ? 1 - left / f.length : 0;
  const brk = f.phase === 'break';

  // The buttons fade out after a few still seconds and come back on any movement.
  const [awake, setAwake] = useState(true);
  useEffect(() => {
    let t = setTimeout(() => setAwake(false), IDLE_MS);
    const wake = () => {
      setAwake(true);
      clearTimeout(t);
      t = setTimeout(() => setAwake(false), IDLE_MS);
    };
    const events = ['mousemove', 'keydown', 'touchstart', 'focusin'];
    events.forEach((e) => addEventListener(e, wake));
    return () => {
      clearTimeout(t);
      events.forEach((e) => removeEventListener(e, wake));
    };
  }, []);

  // Space pauses and resumes.
  useEffect(() => {
    if (!controls) return;
    const key = (e: KeyboardEvent) => {
      if (e.code !== 'Space' || (e.target as HTMLElement).closest('button, input')) return;
      e.preventDefault();
      (f.paused ? onResume : onPause)();
    };
    addEventListener('keydown', key);
    return () => removeEventListener('keydown', key);
  }, [controls, f.paused, onPause, onResume]);

  const [popout, setPopout] = useState<PopoutHandle | null>(null);
  const popoutRef = useRef<PopoutHandle | null>(null);
  popoutRef.current = popout;
  const mounted = useRef(true);

  useEffect(() => {
    if (!popout) return;
    const onHide = () => setPopout(null);
    popout.win.addEventListener('pagehide', onHide);
    return () => popout.win.removeEventListener('pagehide', onHide);
  }, [popout]);

  useEffect(() => {
    mounted.current = true;
    const closePopout = () => {
      const win = popoutRef.current?.win;
      if (win && !win.closed) win.close();
    };
    addEventListener('pagehide', closePopout);
    return () => {
      mounted.current = false;
      removeEventListener('pagehide', closePopout);
      closePopout();
    };
  }, []);

  const togglePopout = async () => {
    if (popout) {
      if (!popout.win.closed) popout.win.close();
      setPopout(null);
      return;
    }
    const handle = await openPopout();
    if (!handle) return;
    if (!mounted.current) {
      if (!handle.win.closed) handle.win.close();
      return;
    }
    setPopout(handle);
  };

  const returnToTab = () => {
    if (popout && !popout.win.closed) popout.win.close();
    setPopout(null);
    window.focus();
  };

  return (
    <main className={`focusing enter${awake ? '' : ' still'}`}>
      <div className="inner">
        <div className="fhead">
          <span className="label swap" key={brk ? 'break' : `focus${f.number}`}>{brk ? w.focusBreak : label || w.pomodoro(f.number)}</span>
          {canPopOut() && (
            <button className="popbtn" onClick={togglePopout} aria-pressed={!!popout}>
              <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                {popout ? (
                  <path d="M9 3h4v4M13 3L7.5 8.5M6.5 3.5H4a1.5 1.5 0 0 0-1.5 1.5v7A1.5 1.5 0 0 0 4 13.5h7a1.5 1.5 0 0 0 1.5-1.5V9.5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
                ) : (
                  <path d="M3.5 5A1.5 1.5 0 0 1 5 3.5h6A1.5 1.5 0 0 1 12.5 5v6a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 11V5Zm4.5 3.5h3v3h-3v-3Z" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
                )}
              </svg>
              <span>{popout ? w.returnToTab : w.popOut}</span>
            </button>
          )}
        </div>
        <Rolling className="huge" role="timer" text={countdown(left)} />
        <div className="bar">
          <i className={brk ? 'break' : ''} style={{ width: `${done * 100}%` }} />
        </div>
        <div className="foot">
          {controls ? (
            <div className="buttons">
              <button onClick={f.paused ? onResume : onPause}>
                <span className="swap" key={String(f.paused)}>{f.paused ? w.resume : w.pause}</span>
              </button>
              <HoldButton onDone={onStop}>{w.holdToStop}</HoldButton>
            </div>
          ) : (
            <span className="dim">{w.onYourPhone}</span>
          )}
          <span className="dim swap" key={f.paused ? 'paused' : `ends${f.endsAt}`}>{f.paused ? w.paused : w.ends(clock(f.endsAt))}</span>
        </div>
      </div>
      {popout && (
        <Popout
          win={popout.win}
          container={popout.container}
          focus={f}
          now={now}
          label={label}
          controls={controls}
          onPause={onPause}
          onResume={onResume}
          onStop={onStop}
          onReturn={returnToTab}
        />
      )}
    </main>
  );
}

/** A button that acts only when held, filling as it goes, so a stray click can't end a pomodoro. */
export function HoldButton({ onDone, children }: { onDone: () => void; children: string }) {
  const [held, setHeld] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  useEffect(() => () => clearTimeout(timer.current), []);
  const down = () => {
    setHeld(true);
    timer.current = setTimeout(onDone, HOLD_MS);
  };
  const up = () => {
    setHeld(false);
    clearTimeout(timer.current);
  };
  return (
    <button
      className={`hold${held ? ' held' : ''}`}
      style={{ '--hold': `${HOLD_MS}ms` } as React.CSSProperties}
      onPointerDown={down}
      onPointerUp={up}
      onPointerLeave={up}
      onPointerCancel={up}
      onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && !e.repeat && (e.preventDefault(), down())}
      onKeyUp={up}
    >
      <i aria-hidden="true" />
      <span>{children}</span>
    </button>
  );
}
