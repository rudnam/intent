import { w } from './words.ts';

/** Each mood's colour and how far its mouth bends, on a 24 grid: from the night's blue to the accent. */
const MOODS: [color: string, bend: number][] = [
  ['#8FA3DC', -2.5],
  ['#93B7CC', -1.2],
  ['#C9CCC4', 0],
  ['#F2C091', 1.5],
  ['#FF9473', 3.3],
];

/** One face, 1 (awful) to 5 (great): the same circle and eyes, only the mouth changes. */
export function Face({ mood, on, size }: { mood: number; on: boolean; size: number }) {
  const [color, bend] = MOODS[mood - 1];
  const half = 3.7 + Math.abs(bend) * 0.2;
  const y = 15.5 - bend * 0.5;
  const r = (half * half + bend * bend) / (2 * Math.abs(bend));
  const mouth = bend ? `A${r} ${r} 0 0 ${bend > 0 ? 0 : 1} ${12 + half} ${y}` : `H${12 + half}`;
  return (
    <svg className={on ? 'face on' : 'face'} style={{ '--mood': color } as React.CSSProperties} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
      <circle className="disc" cx="12" cy="12" r="10.3" />
      <circle className="eye" cx="8.9" cy="9.9" r="1.05" />
      <circle className="eye" cx="15.1" cy="9.9" r="1.05" />
      <path d={`M${12 - half} ${y}${mouth}`} />
    </svg>
  );
}

/** The five faces; choosing the chosen one again takes it back (0). */
export function MoodPicker({ mood, onChange }: { mood: number; onChange: (mood: number) => void }) {
  return (
    <div className="mood" role="group" aria-label={w.mood}>
      <span>{w.mood}</span>
      {w.moods.map((name, i) => (
        <button key={name} aria-label={name} title={name} aria-pressed={mood === i + 1} onClick={() => onChange(mood === i + 1 ? 0 : i + 1)}>
          <Face mood={i + 1} on={mood === i + 1} size={30} />
        </button>
      ))}
    </div>
  );
}
