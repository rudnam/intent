import { useEffect, useRef, useState } from 'react';
import { dateOf, hhmm, hm, minutesOf, nextAlarm, skipNext, skipping, type Alarm } from './alarm.ts';
import { label, WEEKDAYS } from './days.ts';
import { w } from './words.ts';

type Props = {
  alarm?: Alarm;
  now: number;
  onChange: (change: (a: Alarm) => Alarm) => void;
};

/** The week's alarms as seven tiles, when it rings next, and skipping it once. The phone rings it. */
export function AlarmScreen({ alarm, now, onChange }: Props) {
  const [day, setDay] = useState<number | null>(null);
  if (!alarm) {
    return (
      <main className="wrap alarm enter">
        <h1>{w.alarm}</h1>
        <p className="dim empty">{w.alarmFromPhone}</p>
      </main>
    );
  }
  const at = new Date(now);
  const next = nextAlarm(alarm, at);
  const skipped = skipping(alarm, at);

  return (
    <main className="wrap alarm enter">
      <h1>{w.alarm}</h1>
      <div className="anchor">
        <div className="days">
          {alarm.alarms.map((m, i) => (
            <button key={i} className={m == null ? 'off' : ''} aria-expanded={day === i} onClick={() => setDay((d) => (d === i ? null : i))}>
              <b>{WEEKDAYS[i]}</b>
              <span>{m == null ? w.off : hm(m)}</span>
            </button>
          ))}
        </div>
        {day != null && (
          <EditDay
            key={day}
            day={day}
            minutes={alarm.alarms[day]}
            onSave={(m) => {
              onChange((a) => ({ ...a, alarms: a.alarms.map((x, i) => (i === day ? m : x)) }));
              setDay(null);
            }}
            onClose={() => setDay(null)}
          />
        )}
      </div>
      <p className="dim next">{next ? w.next(`${label(dateOf(next))}, ${hm(next.getHours() * 60 + next.getMinutes())}`) : w.noAlarmSet}</p>
      <div className="rows">
        <button className="line" aria-pressed={!!skipped} onClick={() => onChange((a) => skipNext(a, new Date(), !skipped))}>
          <span>{w.skipNextAlarm}</span>
          <span className={skipped ? 'accent' : 'dim'}>{skipped ? w.offOn(label(skipped)) : w.no}</span>
        </button>
      </div>
      {!alarm.onPhone && <p className="dim pending swap">{w.waitingForPhone}</p>}
    </main>
  );
}

/** One weekday's time, or off, dropping in under the tiles. */
function EditDay({ day, minutes, onSave, onClose }: { day: number; minutes: number | null; onSave: (m: number | null) => void; onClose: () => void }) {
  const [value, setValue] = useState(hhmm(minutes ?? 5 * 60));
  const ref = useRef<HTMLDivElement>(null);
  const valid = minutesOf(value) != null;

  useEffect(() => {
    const away = (e: MouseEvent) => !ref.current?.parentElement?.contains(e.target as Node) && onClose();
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('mousedown', away);
    document.addEventListener('keydown', esc);
    return () => {
      document.removeEventListener('mousedown', away);
      document.removeEventListener('keydown', esc);
    };
  });

  return (
    <div className="picker" ref={ref} role="dialog" aria-label={w.weekdayAlarm(WEEKDAYS[day])}>
      <label>
        <span className="dim">{w.weekdayAlarm(WEEKDAYS[day])}</span>
        <input
          id="alarm-time"
          type="time"
          autoFocus
          required
          value={value}
          onChange={(e) => setValue(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && valid && onSave(minutesOf(value))}
        />
      </label>
      <div className="buttons">
        <button className="primary" disabled={!valid} onClick={() => onSave(minutesOf(value))}>
          {w.save}
        </button>
        {minutes != null && <button onClick={() => onSave(null)}>{w.turnOff}</button>}
      </div>
    </div>
  );
}
