import { useState } from 'react';
import { counts, type Morning, type Habit } from './api.ts';
import { addDays, parseDay } from './days.ts';
import { markOn, tally } from './habits.ts';
import { format, totals } from './timeSpent.ts';
import { w } from './words.ts';

type Range = 'week' | 'month';
type Tab = 'focus' | 'habits';

const LABEL_COLORS = ['#FF9473', '#E3B08E', '#9CC9B4', '#8DA7B8', '#5E727C'];

type Props = {
  mornings: Record<string, Morning>;
  items: Habit[];
  today: string;
  initialTab?: Tab;
  onBack?: () => void;
};

/**
 * Unmixed Review: one timeframe (This week | This month) and one concept at a time (Focus | Habits).
 */
export function Review({ mornings, items, today, initialTab = 'habits', onBack }: Props) {
  const [range, setRange] = useState<Range>('week');
  const [tab, setTab] = useState<Tab>(initialTab);
  const [selectedLabel, setSelectedLabel] = useState<string | null>(null);

  const isMonth = range === 'month';
  const from = isMonth ? today.slice(0, 8) + '01' : addDays(today, -6);

  const rangeDays: string[] = [];
  for (let d = from; d <= today; d = addDays(d, 1)) rangeDays.push(d);

  const list = Object.values(mornings);
  const spent = totals(list, from);
  const totalMinutes = spent.reduce((s, t) => s + t.minutes, 0);
  const activeDays = rangeDays.filter((d) => (mornings[d]?.pomodoros ?? []).some((p) => p.end && counts(p))).length;

  return (
    <main className="wrap review enter">
      {onBack && (
        <a className="back" href="/app/log" onClick={(e) => (e.preventDefault(), onBack())}>
          <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
            <path d="M8.4 3.5 4.9 7l3.5 3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          {w.log}
        </a>
      )}

      <div className="rev-head">
        <h1>{w.review}</h1>
        <div className="seg rev-seg" role="group" aria-label={w.range}>
          <button type="button" aria-pressed={!isMonth} onClick={() => setRange('week')}>
            {w.thisWeekRange}
          </button>
          <button type="button" aria-pressed={isMonth} onClick={() => setRange('month')}>
            {w.thisMonth}
          </button>
        </div>
      </div>

      <div className="rev-tabs" role="tablist">
        {(['focus', 'habits'] as Tab[]).map((t) => (
          <button key={t} type="button" role="tab" aria-selected={tab === t} onClick={() => setTab(t)}>
            {t === 'focus' ? w.focus : w.habits}
          </button>
        ))}
      </div>

      {tab === 'focus' && (
        <section className="rev-section">
          <div className="rev-total">
            <div className="rev-big">{format(totalMinutes)}</div>
            <div className="faint">{w.activeDaysOf(activeDays, rangeDays.length)}</div>
          </div>

          {spent.length === 0 ? (
            <p className="dim empty">{w.noPomodorosYet}</p>
          ) : (
            <>
              <div className="horizon-bar" role="presentation">
                {spent.map((t, i) => {
                  const pct = totalMinutes > 0 ? (t.minutes / totalMinutes) * 100 : 0;
                  const key = t.label ?? '';
                  const dimmed = selectedLabel !== null && selectedLabel !== key;
                  return (
                    <button
                      key={key}
                      type="button"
                      title={`${t.label ?? w.noLabel}: ${format(t.minutes)}`}
                      style={{
                        width: `${pct}%`,
                        background: LABEL_COLORS[i % LABEL_COLORS.length],
                        opacity: dimmed ? 0.2 : 1,
                      }}
                      onClick={() => setSelectedLabel(selectedLabel === key ? null : key)}
                    />
                  );
                })}
              </div>

              <div className="rev-list">
                {spent.map((t, i) => {
                  const key = t.label ?? '';
                  const active = selectedLabel === key;
                  const dimmed = selectedLabel !== null && !active;
                  return (
                    <button
                      key={key}
                      type="button"
                      className="rev-label-row"
                      style={{ opacity: dimmed ? 0.45 : 1 }}
                      onClick={() => setSelectedLabel(selectedLabel === key ? null : key)}
                    >
                      <span className="rev-label-name">
                        <i className="rev-dot" style={{ background: LABEL_COLORS[i % LABEL_COLORS.length] }} />
                        <span className={t.label ? '' : 'dim'}>{t.label ?? w.noLabel}</span>
                      </span>
                      <span className="dim">{format(t.minutes)}</span>
                    </button>
                  );
                })}
              </div>
            </>
          )}
        </section>
      )}

      {tab === 'habits' && (
        <section className="rev-section">
          {items.length === 0 ? (
            <p className="dim empty">{w.noHabitsYet}</p>
          ) : !isMonth ? (
            <div>
              <div className="habit-week-head">
                <span />
                <div className="habit-dots">
                  {rangeDays.map((d, i) => (
                    <span key={d} className={i === rangeDays.length - 1 ? 'today-col' : ''}>
                      {w.weekdays[parseDay(d).getDay()]}
                    </span>
                  ))}
                </div>
                <span />
              </div>
              {items.map((it) => {
                const { done, of } = tally(it, mornings, rangeDays);
                return (
                  <div className="habit-week-row" key={it.id}>
                    <span className="habit-name">{it.name}</span>
                    <div className="habit-dots">
                      {rangeDays.map((d) => (
                        <i key={d} className={`hdot ${markOn(it, d, today, mornings[d])}`} />
                      ))}
                    </div>
                    <span className="habit-frac dim">
                      {done}/{of}
                    </span>
                  </div>
                );
              })}
            </div>
          ) : (
            <div>
              {items.map((it) => {
                const { done, of } = tally(it, mornings, rangeDays);
                const pct = of > 0 ? Math.min(100, Math.round((done / of) * 100)) : 0;
                return (
                  <div className="habit-month-row" key={it.id}>
                    <div>
                      <span>{it.name}</span>
                      <span className="dim">
                        {done}/{of}
                      </span>
                    </div>
                    <div className="bar">
                      <i className="break" style={{ width: `${pct}%` }} />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      )}

    </main>
  );
}
