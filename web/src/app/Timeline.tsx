import type { Morning } from './api.ts';
import { barsOf, DEFAULT_WINDOW, type Window } from './timeline.ts';

export function Timeline({ m, window = DEFAULT_WINDOW }: { m?: Morning; window?: Window }) {
  const bars = barsOf(m, window);
  return (
    <div className="track" aria-hidden="true">
      {bars.map((b, i) => (
        <i key={i} className="pom" data-tip={b.tip} style={{ left: `${b.left * 100}%`, width: `${Math.max(0.6, b.width * 100)}%` }} />
      ))}
    </div>
  );
}

export function TimelineAxis({ window }: { window: Window }) {
  return (
    <div className="axis">
      {window.ticks.map((t, i) => (
        <span key={i}>{t}</span>
      ))}
    </div>
  );
}
