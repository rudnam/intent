import { language, setLanguage } from '../language.ts';

// Landing page interactions: the stage's three scenes, the widgets, and
// in-place English / Japanese switching.
const text = (en: string, jp: string) => (language() === 'ja' ? jp : en);

// 1. Stage tabs + keyboard navigation
const tabs = Array.from(document.querySelectorAll<HTMLButtonElement>('.stage-tab'));
const scenes = Array.from(document.querySelectorAll<HTMLElement>('.scene'));
const focusChip = document.getElementById('demo-focus-chip') as HTMLButtonElement | null;
const focusPicker = document.getElementById('demo-focus-picker');

const closePicker = () => {
  if (!focusChip || !focusPicker || focusPicker.hidden) return;
  focusPicker.hidden = true;
  focusChip.setAttribute('aria-expanded', 'false');
};

const activateTab = (tab: HTMLButtonElement) => {
  const targetId = tab.getAttribute('aria-controls');
  for (const t of tabs) {
    t.setAttribute('aria-selected', String(t === tab));
  }
  for (const s of scenes) {
    const active = s.id === targetId;
    s.hidden = !active;
    s.classList.toggle('is-active', active);
  }
  if (targetId !== 'scene-focus') closePicker();
};

for (const [index, tab] of tabs.entries()) {
  tab.addEventListener('click', () => activateTab(tab));
  tab.addEventListener('keydown', (e) => {
    let next = -1;
    if (e.key === 'ArrowDown' || e.key === 'ArrowRight') next = (index + 1) % tabs.length;
    else if (e.key === 'ArrowUp' || e.key === 'ArrowLeft') next = (index - 1 + tabs.length) % tabs.length;
    else if (e.key === 'Home') next = 0;
    else if (e.key === 'End') next = tabs.length - 1;
    if (next >= 0) {
      e.preventDefault();
      tabs[next].focus();
      activateTab(tabs[next]);
    }
  });
}

// 2. Habits and their weeks, as the app shows them. Made up; it is Wednesday. The widgets show the same ones.
const TODAY = 3;
const weekdays = () => (language() === 'ja' ? ['日', '月', '火', '水', '木', '金', '土'] : ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa']);
type DemoHabit = { done: boolean[]; days?: number[]; times?: number };
const habits: Record<string, DemoHabit> = {
  stretch: { done: [true, true, true, true] },
  reading: { done: [true, false, true, false] },
  gym: { done: [false, true, false, false], times: 3 },
  guitar: { done: [false, true, false, false], days: [1, 3, 5] },
};
let startFocusOn = (_label: string) => {};
// What the demo timer is on and shows, once it has been started.
let running: { label: string; time: string } | undefined;

const dueToday = (h: DemoHabit) => !h.days || h.days.includes(TODAY);

/** The small widget: the next habit, or the timer while it runs. */
const renderNext = () => {
  const due = Object.entries(habits).filter(([, h]) => dueToday(h));
  const next = due.find(([, h]) => !h.done[TODAY]);
  const part = (id: string) => document.getElementById(id)!;
  const name = next && document.querySelector(`[data-habit=${next[0]}] .name > span`)?.textContent;
  part('demo-next-meta').textContent = running ? text('Focus', '集中') : `${text('Habits', '習慣')} · ${due.filter(([, h]) => h.done[TODAY]).length}/${due.length}`;
  part('demo-next-name').textContent = running?.label ?? name ?? text('Done', '完了');
  const time = part('demo-next-time');
  time.hidden = !running;
  time.textContent = running?.time ?? '';
  part('demo-next-icon').classList.toggle('gone', !!running || !next);
  part('demo-next-icon').classList.toggle('play', next?.[0] === 'reading');
};

const renderHabits = () => {
  document.querySelectorAll('.week.names').forEach((names) => names.replaceChildren(
    ...weekdays().map((d, i) => {
      const el = document.createElement('span');
      el.textContent = d;
      if (i === TODAY) el.className = 'now';
      return el;
    }),
  ));
  document.querySelectorAll<HTMLButtonElement>('[data-habit]').forEach((row) => {
    const h = habits[row.dataset.habit!];
    const on = h.done[TODAY];
    const play = row.classList.contains('play');
    row.classList.toggle('on', on);
    if (!play) row.setAttribute('aria-pressed', String(on));
    const week = row.querySelector('.week')!;
    for (let i = 0; i < 7; i++) {
      const dot = week.children[i] ?? week.appendChild(document.createElement('i'));
      const due = !h.times && (!h.days || h.days.includes(i));
      dot.className = `hdot ${h.done[i] ? 'done' : !due ? 'off' : i > TODAY ? 'later' : ''}`;
    }
    const often = row.querySelector('[data-often]');
    if (often) {
      const n = h.done.filter(Boolean).length;
      often.textContent = text(`${n} of ${h.times}`, `${n}/${h.times}`);
    }
  });
  renderNext();
  renderProgress();
};
const act = (id: string) => {
  if (id === 'reading') {
    startFocusOn(text('Reading', '読書'));
    return;
  }
  habits[id].done[TODAY] = !habits[id].done[TODAY];
  renderHabits();
};
document.querySelectorAll<HTMLButtonElement>('[data-habit]').forEach((row) =>
  row.addEventListener('click', () => {
    const focus = tabs.find((t) => t.dataset.stage === 'focus');
    if (focus && row.classList.contains('play') && row.closest('.scene')) activateTab(focus);
    act(row.dataset.habit!);
  }),
);
document.getElementById('demo-next')?.addEventListener('click', () => {
  const next = Object.entries(habits).find(([, h]) => dueToday(h) && !h.done[TODAY]);
  if (next && !running) act(next[0]);
});

// The month as rings, each filled by the share of its habits done: the 1st is a Tuesday, and this
// week's days are the ones above.
const FIRST = 2;
const DAYS = 31;
const TODAY_DATE = 16;
const SKIPPED = [5, 6];
const EARLIER = [0.5, 1, 0.5, 0.75, 0, 0, 0.5, 1, 0.67, 1, 0.75, 1];
const AROUND = 2 * Math.PI * 17;
const share = (i: number) => {
  const due = Object.values(habits).filter((h) => h.done[i] || (!h.times && (!h.days || h.days.includes(i))));
  return due.filter((h) => h.done[i]).length / due.length;
};
const ring = (d: number, full: number) => {
  const cell = document.createElement('div');
  cell.className = `day${full === 1 ? ' all' : ''}${d === TODAY_DATE ? ' now' : ''}`;
  cell.innerHTML = `<svg width="38" height="38" viewBox="0 0 40 40"><circle cx="20" cy="20" r="17"/><circle class="arc" cx="20" cy="20" r="17" stroke-dasharray="${AROUND}" stroke-dashoffset="${AROUND * (1 - full)}" opacity="${full ? 1 : 0}"/></svg><b>${d}</b>`;
  return cell;
};
const renderProgress = () => {
  const names = weekdays().map((name) => {
    const el = document.createElement('span');
    el.textContent = name;
    return el;
  });
  const days = Array.from({ length: DAYS }, (_, i) => {
    const d = i + 1;
    if (d <= TODAY_DATE && !SKIPPED.includes(d)) return ring(d, d <= EARLIER.length ? EARLIER[i] : share(TODAY - TODAY_DATE + d));
    const el = document.createElement('div');
    el.className = `day none${d > TODAY_DATE ? ' later' : ''}`;
    el.textContent = String(d);
    return el;
  });
  days[0].style.gridColumnStart = String(FIRST + 1);
  document.getElementById('demo-cal')?.replaceChildren(...names, ...days);
};

// 3. Focus scene timer + category/length picker
const focusBtn = document.getElementById('demo-focus-btn') as HTMLButtonElement | null;
const focusResetBtn = document.getElementById('demo-focus-reset') as HTMLButtonElement | null;
const focusTime = document.getElementById('demo-focus-time');
const focusBar = document.getElementById('demo-focus-bar');
const focusLabel = document.getElementById('demo-focus-label');
const focusInput = document.getElementById('demo-focus-input') as HTMLInputElement | null;
const focusAnchor = document.querySelector<HTMLElement>('.focus-anchor');

let syncFocusLanguage = () => {};

if (focusBtn && focusResetBtn && focusTime && focusBar) {
  let total = 25 * 60;
  let remaining = total;
  let timer: number | undefined;

  const renderFocus = () => {
    const mins = Math.floor(remaining / 60);
    const secs = remaining % 60;
    focusTime.textContent = `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
    focusBar.style.transform = `scaleX(${(total - remaining) / total})`;
    focusResetBtn.hidden = remaining === total;
    running = timer === undefined ? undefined : { label: focusLabel?.textContent ?? '', time: focusTime.textContent };
    renderNext();
  };

  const syncFocusBtn = () => {
    focusBtn.textContent = timer !== undefined ? text('Pause', '一時停止') : text('Start', '開始');
  };

  const stopTimer = () => {
    if (timer !== undefined) {
      window.clearInterval(timer);
      timer = undefined;
    }
    syncFocusBtn();
    renderFocus();
  };

  focusBtn.addEventListener('click', () => {
    if (timer !== undefined) {
      stopTimer();
      return;
    }
    if (remaining === 0) remaining = total;
    timer = window.setInterval(() => {
      remaining = Math.max(0, remaining - 1);
      renderFocus();
      if (remaining === 0) stopTimer();
    }, 1000);
    syncFocusBtn();
    renderFocus();
  });

  focusResetBtn.addEventListener('click', () => {
    stopTimer();
    remaining = total;
    renderFocus();
  });

  let syncChipLabel = () => {};
  if (focusChip && focusPicker && focusLabel && focusInput && focusAnchor) {
    const chipButtons = Array.from(focusPicker.querySelectorAll<HTMLButtonElement>('.chips button'));
    const lengthButtons = Array.from(focusPicker.querySelectorAll<HTMLButtonElement>('.seg button[data-minutes]'));

    const applyLabel = (raw: string) => {
      const next = raw.trim() || focusLabel.textContent || text('Writing', '執筆');
      focusLabel.textContent = next;
      focusInput.value = next;
      for (const c of chipButtons) {
        c.classList.toggle('on', c.textContent === next);
      }
    };

    syncChipLabel = () => {
      const active = chipButtons.find((c) => c.classList.contains('on'));
      if (!active) return;
      const next = active.textContent ?? '';
      focusLabel.textContent = next;
      focusInput.value = next;
    };

    startFocusOn = (label) => {
      applyLabel(label);
      if (timer === undefined) focusBtn.click();
    };

    const openPicker = () => {
      focusPicker.hidden = false;
      focusChip.setAttribute('aria-expanded', 'true');
      focusInput.focus();
      focusInput.select();
    };

    focusChip.addEventListener('click', () => {
      if (focusPicker.hidden) openPicker();
      else {
        applyLabel(focusInput.value);
        closePicker();
      }
    });

    focusInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        applyLabel(focusInput.value);
        closePicker();
      }
    });

    for (const c of chipButtons) {
      c.addEventListener('click', () => {
        applyLabel(c.textContent ?? '');
        closePicker();
      });
    }

    for (const segBtn of lengthButtons) {
      segBtn.addEventListener('click', () => {
        const mins = Number(segBtn.dataset.minutes);
        if (!Number.isFinite(mins) || mins <= 0) return;
        for (const b of lengthButtons) {
          b.setAttribute('aria-pressed', String(b === segBtn));
        }
        stopTimer();
        total = mins * 60;
        remaining = total;
        renderFocus();
      });
    }

    document.addEventListener('mousedown', (e) => {
      if (!focusPicker.hidden && !focusAnchor.contains(e.target as Node)) {
        applyLabel(focusInput.value);
        closePicker();
      }
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && !focusPicker.hidden) {
        closePicker();
        focusChip.focus();
      }
    });
  }

  syncFocusLanguage = () => {
    syncFocusBtn();
    syncChipLabel();
  };

  renderFocus();
}

// 4. In-place English / Japanese translation (the HTML is English; Japanese
// lives in data-ja* attributes, and English is cached in data-en* to switch back).
const translate = () => {
  const ja = language() === 'ja';
  document.querySelectorAll<HTMLElement>('[data-ja]').forEach((el) => {
    el.dataset.en ??= el.textContent ?? '';
    el.textContent = ja ? el.dataset.ja! : el.dataset.en;
  });
  const description = document.querySelector<HTMLMetaElement>('meta[data-ja-content]');
  if (description) {
    description.dataset.en ??= description.content;
    description.content = ja ? description.dataset.jaContent! : description.dataset.en;
  }
  document.querySelectorAll<HTMLElement>('[data-ja-aria-label]').forEach((el) => {
    el.dataset.enAriaLabel ??= el.getAttribute('aria-label') ?? '';
    el.setAttribute('aria-label', ja ? el.dataset.jaAriaLabel! : el.dataset.enAriaLabel);
  });
  document.querySelectorAll<HTMLInputElement>('[data-ja-placeholder]').forEach((el) => {
    el.dataset.enPlaceholder ??= el.placeholder;
    el.placeholder = ja ? el.dataset.jaPlaceholder! : el.dataset.enPlaceholder;
  });
  // The switch names the other language, in that language.
  const toggle = document.querySelector<HTMLElement>('#language-toggle');
  if (toggle) toggle.lang = ja ? 'en' : 'ja';
  syncFocusLanguage();
  renderHabits();
};

translate();
document.querySelector('#language-toggle')?.addEventListener('click', () => {
  setLanguage(language() === 'ja' ? 'en' : 'ja');
  translate();
});
