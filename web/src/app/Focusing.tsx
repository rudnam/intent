import { useEffect, useRef, useState } from 'react';
import type { Focus } from './api.ts';
import { clock, countdown } from './days.ts';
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

  return (
    <main className={`focusing enter${awake ? '' : ' still'}`}>
      <div className="inner">
        <span className="label swap" key={brk ? 'break' : `focus${f.number}`}>{brk ? w.focusBreak : label || w.pomodoro(f.number)}</span>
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
    </main>
  );
}

/** A button that acts only when held, filling as it goes, so a stray click can't end a pomodoro. */
function HoldButton({ onDone, children }: { onDone: () => void; children: string }) {
  const [held, setHeld] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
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
      onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && !e.repeat && (e.preventDefault(), down())}
      onKeyUp={up}
    >
      <i aria-hidden="true" />
      <span>{children}</span>
    </button>
  );
}
