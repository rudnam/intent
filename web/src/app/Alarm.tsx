import { useEffect, useRef, useState } from 'react';
import { dateOf, hhmm, hm, minutesOf, nextAlarm, skipNext, skipping, soundFile, SOUNDS, type Alarm, type Sound } from './alarm.ts';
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
  const [choosing, setChoosing] = useState(false);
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
              // As on the phone: changing a day undoes a skip.
              onChange((a) => ({ ...a, alarms: a.alarms.map((x, i) => (i === day ? m : x)), skip: undefined }));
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
        <div className="anchor">
          <button className="line" aria-expanded={choosing} onClick={() => setChoosing((c) => !c)}>
            <span>{w.alarmSound}</span>
            <span className="dim">{w.soundName(alarm.sound ?? 'phone')}</span>
          </button>
          {choosing && <SoundPicker sound={alarm.sound ?? 'phone'} onPick={(sound) => onChange((a) => ({ ...a, sound }))} onClose={() => setChoosing(false)} />}
        </div>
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

/** The sounds, one per row; picking one loops it until it's picked again or the picker closes (the phone's own can only play there). */
function SoundPicker({ sound, onPick, onClose }: { sound: Sound; onPick: (s: Sound) => void; onClose: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  const audio = useRef<HTMLAudioElement | null>(null);
  const [playing, setPlaying] = useState<Sound | null>(null);

  const stop = () => {
    audio.current?.pause();
    audio.current = null;
    setPlaying(null);
  };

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
  useEffect(() => stop, []);

  const pick = (s: Sound) => {
    const again = playing === s;
    stop();
    const file = soundFile(s);
    if (file && !again) {
      const a = new Audio(file);
      a.loop = true;
      a.volume = 0.6;
      void a.play().catch(() => {});
      audio.current = a;
      setPlaying(s);
    }
    if (s !== sound) onPick(s);
  };

  return (
    <div className="picker sounds" ref={ref} role="dialog" aria-label={w.alarmSound}>
      <span className="dim">{w.alarmSoundHint}</span>
      <div role="radiogroup" aria-label={w.alarmSound}>
        {SOUNDS.map((s) => (
          <button key={s} role="radio" aria-checked={s === sound} className={s === playing ? 'playing' : ''} onClick={() => pick(s)}>
            <span>{w.soundName(s)}</span>
            <i />
          </button>
        ))}
      </div>
    </div>
  );
}
