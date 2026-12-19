import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import type { Focus } from './api.ts';
import { clock, countdown } from './days.ts';
import { HoldButton } from './Focusing.tsx';
import { Rolling } from './Rolling.tsx';
import { remaining } from './timer.ts';
import { w } from './words.ts';

type DocumentPiP = {
  requestWindow: (opts?: { width?: number; height?: number }) => Promise<Window>;
  window: Window | null;
};

export type PopoutHandle = { win: Window; container: HTMLElement };

export function canPopOut(): boolean {
  return typeof window !== 'undefined' && ('documentPictureInPicture' in window || matchMedia('(pointer: fine)').matches);
}

/**
 * Opens an always-on-top Document Picture-in-Picture window on supporting
 * browsers, falling back to a compact popup window on desktop. Must be called
 * directly from a user gesture.
 */
export async function openPopout(): Promise<PopoutHandle | null> {
  const pip = (window as unknown as { documentPictureInPicture?: DocumentPiP }).documentPictureInPicture;
  let win: Window | null = null;
  try {
    win = pip
      ? await pip.requestWindow({ width: 320, height: 176 })
      : window.open('', 'intent-timer', 'popup,width=320,height=176');
  } catch {
    return null;
  }
  if (!win) return null;

  const doc = win.document;
  doc.documentElement.lang = document.documentElement.lang;
  doc.head.innerHTML = '';
  doc.body.innerHTML = '';

  const theme = doc.createElement('meta');
  theme.name = 'theme-color';
  theme.content = '#0B1013';
  doc.head.appendChild(theme);

  for (const sheet of Array.from(document.styleSheets)) {
    if (sheet.href) {
      const link = doc.createElement('link');
      link.rel = 'stylesheet';
      link.href = sheet.href;
      doc.head.appendChild(link);
      continue;
    }
    try {
      const rules = Array.from(sheet.cssRules).map((r) => r.cssText).join('\n');
      if (rules) {
        const style = doc.createElement('style');
        style.textContent = rules;
        doc.head.appendChild(style);
      }
    } catch {
      // Ignore cross-origin stylesheets we cannot read.
    }
  }

  const container = doc.createElement('div');
  container.id = 'popout-root';
  doc.body.appendChild(container);
  return { win, container };
}

type Props = {
  win: Window;
  container: HTMLElement;
  focus: Focus;
  now: number;
  label: string;
  controls: boolean;
  onPause: () => void;
  onResume: () => void;
  onStop: () => void;
  onReturn: () => void;
};

const IDLE_MS = 3000;

/** Compact floating timer rendered into the pop-out window via a React portal. */
export function Popout({ win, container, focus: f, now, label, controls, onPause, onResume, onStop, onReturn }: Props) {
  const left = remaining(f, now);
  const done = f.length > 0 ? 1 - left / f.length : 0;
  const brk = f.phase === 'break';

  const [awake, setAwake] = useState(true);
  useEffect(() => {
    let t = setTimeout(() => setAwake(false), IDLE_MS);
    const wake = () => {
      setAwake(true);
      clearTimeout(t);
      t = setTimeout(() => setAwake(false), IDLE_MS);
    };
    const leave = () => {
      const active = win.document.activeElement;
      if (!active || active === win.document.body) {
        clearTimeout(t);
        setAwake(false);
      }
    };
    const events = ['mousemove', 'keydown', 'touchstart', 'focusin'];
    events.forEach((e) => win.addEventListener(e, wake));
    win.document.documentElement.addEventListener('mouseleave', leave);
    return () => {
      clearTimeout(t);
      events.forEach((e) => win.removeEventListener(e, wake));
      win.document.documentElement.removeEventListener('mouseleave', leave);
    };
  }, [win]);

  useEffect(() => {
    win.document.title = `${countdown(left)} · Intent`;
  }, [win, left]);

  useEffect(() => {
    if (!controls) return;
    const key = (e: KeyboardEvent) => {
      if (e.code !== 'Space' || (e.target as HTMLElement | null)?.closest('button, input')) return;
      e.preventDefault();
      (f.paused ? onResume : onPause)();
    };
    win.addEventListener('keydown', key);
    return () => win.removeEventListener('keydown', key);
  }, [win, controls, f.paused, onPause, onResume]);

  return createPortal(
    <main className={`popout${awake ? '' : ' still'}`}>
      <div className="phead">
        <span className="label swap" key={brk ? 'break' : `focus${f.number}`}>
          {brk ? w.focusBreak : label || w.pomodoro(f.number)}
        </span>
        <span className="dim swap" key={f.paused ? 'paused' : `ends${f.endsAt}`}>
          {f.paused ? w.paused : w.ends(clock(f.endsAt))}
        </span>
      </div>
      <Rolling className="ptime" role="timer" text={countdown(left)} />
      <div className="bar">
        <i className={brk ? 'break' : ''} style={{ width: `${done * 100}%` }} />
      </div>
      <div className="pfoot-wrap">
        <div>
          <div className="pfoot">
            {controls ? (
              <div className="buttons">
                <button onClick={f.paused ? onResume : onPause}>
                  <span className="swap" key={String(f.paused)}>
                    {f.paused ? w.resume : w.pause}
                  </span>
                </button>
                <HoldButton onDone={onStop}>{w.holdToStop}</HoldButton>
              </div>
            ) : (
              <span className="dim">{w.onYourPhone}</span>
            )}
            <button className="popbtn" onClick={onReturn} aria-label={w.returnToTab} title={w.returnToTab}>
              <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                <path d="M9 3h4v4M13 3L7.5 8.5M6.5 3.5H4a1.5 1.5 0 0 0-1.5 1.5v7A1.5 1.5 0 0 0 4 13.5h7a1.5 1.5 0 0 0 1.5-1.5V9.5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </button>
          </div>
        </div>
      </div>
    </main>,
    container,
  );
}
