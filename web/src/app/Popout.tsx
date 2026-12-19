import { useCallback, useEffect, useRef, useState } from 'react';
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
      ? await pip.requestWindow({ width: 256, height: 152 })
      : window.open('', 'intent-timer', 'popup,width=256,height=152');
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
};

const MIN_TIME_H = 40;

/** Compact floating timer rendered into the pop-out window via a React portal. */
export function Popout({ win, container, focus: f, now, label, controls, onPause, onResume, onStop }: Props) {
  const left = remaining(f, now);
  const done = f.length > 0 ? 1 - left / f.length : 0;
  const brk = f.phase === 'break';

  const [open, setOpen] = useState(false);
  const mainRef = useRef<HTMLElement>(null);
  const footRef = useRef<HTMLDivElement>(null);
  const savedSize = useRef<{ w: number; h: number } | null>(null);

  const restoreSize = useCallback(() => {
    const saved = savedSize.current;
    if (!saved || win.closed) return;
    // Document PiP requires transient user activation to resize; keep savedSize if inactive.
    const ua = (win.navigator as Navigator & { userActivation?: { isActive: boolean } }).userActivation;
    if (ua && !ua.isActive) return;
    savedSize.current = null;
    try {
      win.resizeTo(saved.w, saved.h);
    } catch {
      // Ignore browsers that restrict resizeTo.
    }
  }, [win]);

  const growToFit = useCallback(() => {
    const main = mainRef.current;
    const foot = footRef.current;
    if (!main || !foot || win.closed) return;
    const cs = win.getComputedStyle(main);
    const padX = (parseFloat(cs.paddingLeft) || 0) + (parseFloat(cs.paddingRight) || 0);
    const padY = (parseFloat(cs.paddingTop) || 0) + (parseFloat(cs.paddingBottom) || 0);
    const gap = parseFloat(cs.rowGap) || 6;
    const head = main.querySelector<HTMLElement>('.phead');
    const bar = main.querySelector<HTMLElement>('.bar');
    const neededW = Math.ceil(foot.scrollWidth + padX + 4);
    const neededH = Math.ceil(padY + (head?.offsetHeight ?? 18) + MIN_TIME_H + (bar?.offsetHeight ?? 4) + foot.offsetHeight + gap * 3 + 6);
    const dx = Math.max(0, neededW - win.innerWidth);
    const dy = Math.max(0, neededH - win.innerHeight);
    if (dx > 0 || dy > 0) {
      if (!savedSize.current) savedSize.current = { w: win.outerWidth, h: win.outerHeight };
      try {
        win.resizeTo(win.outerWidth + dx, win.outerHeight + dy);
      } catch {
        // Ignore browsers that restrict resizeTo.
      }
    }
  }, [win]);

  useEffect(() => {
    const hide = () => {
      setOpen(false);
      restoreSize();
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') hide();
    };
    win.addEventListener('blur', hide);
    win.addEventListener('keydown', onKey);
    return () => {
      win.removeEventListener('blur', hide);
      win.removeEventListener('keydown', onKey);
    };
  }, [win, restoreSize]);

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

  const onMainClick = (e: React.MouseEvent) => {
    if ((e.target as HTMLElement | null)?.closest('button')) return;
    if (open) {
      setOpen(false);
      restoreSize();
    } else {
      growToFit();
      setOpen(true);
    }
  };

  return createPortal(
    <main ref={mainRef} className={`popout${open ? '' : ' still'}`} onClick={onMainClick}>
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
          <div className="pfoot" ref={footRef}>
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
          </div>
        </div>
      </div>
    </main>,
    container,
  );
}
