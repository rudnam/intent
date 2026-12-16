import { useRef } from 'react';

/**
 * Text whose characters change softly, as on the phone: a changed character
 * fades in, drifting a few pixels down as it settles. Characters that didn't
 * change stay put, and nothing moves on first show.
 */
export function Rolling({ text, className, role }: { text: string; className?: string; role?: string }) {
  const prev = useRef<string | null>(null);
  const gen = useRef<number[]>([]);
  const chars = [...text];
  chars.forEach((c, i) => {
    if (prev.current !== null && [...prev.current][i] !== c) gen.current[i] = (gen.current[i] ?? 0) + 1;
  });
  prev.current = text;
  return (
    <span className={className} aria-label={text} role={role ?? 'img'} aria-live="off">
      {chars.map((c, i) => (
        <span key={`${i}:${gen.current[i] ?? 0}`} className={gen.current[i] ? 'roll' : undefined} aria-hidden="true">
          {c}
        </span>
      ))}
    </span>
  );
}
