import { language, setLanguage } from '../language.ts';

// Landing page interactions: minimalist 2-step stage, the log timeline, and
// in-place English / Japanese switching.
const pom = (a: number): [number, number] => [a, a + 25];
const clock = (m: number) => `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}`;
const text = (en: string, jp: string) => (language() === 'ja' ? jp : en);

// 1. Minimalist stage tabs + keyboard navigation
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

// 2. Routine scene checklist
const routineScene = document.getElementById('scene-routine');
const routineBadge = document.getElementById('demo-routine-badge');
if (routineScene) {
  const items = Array.from(routineScene.querySelectorAll<HTMLButtonElement>('.ritem'));
  const syncBadge = () => {
    if (!routineBadge) return;
    const allDone = items.length > 0 && items.every((item) => item.classList.contains('on'));
    routineBadge.hidden = !allDone;
  };
  for (const item of items) {
    item.addEventListener('click', () => {
      const on = item.classList.toggle('on');
      item.setAttribute('aria-pressed', String(on));
      syncBadge();
    });
  }
  syncBadge();
}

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

// 4. The log timeline: made-up mornings drawn the same way the app's log draws them (5:00–7:30).
const renderRows = () => {
  const el = document.getElementById('rows');
  if (!el) return;
  const rows: [string, [number, number][]][] = [
    [text('We 16', '16(水)'), [pom(332), pom(362), pom(392)]],
    [text('Tu 15', '15(火)'), [pom(320), pom(350), pom(380), pom(410)]],
    [text('Mo 14', '14(月)'), [pom(330), pom(360)]],
    [text('Su 13', '13(日)'), []],
    [text('Sa 12', '12(土)'), [pom(400)]],
  ];

  el.replaceChildren();
  for (const [name, bars] of rows) {
    const row = document.createElement('div');
    row.className = 'row';
    const label = document.createElement('span');
    label.textContent = name;
    const track = document.createElement('div');
    track.className = 'track';

    if (bars.length === 0) {
      const dash = document.createElement('span');
      dash.className = 'empty-dash';
      dash.textContent = '—';
      dash.setAttribute('aria-label', text('No pomodoros', 'ポモドーロなし'));
      track.append(dash);
    } else {
      let n = 0;
      for (const [from, to] of bars) {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'pom';
        const tip = `${text('Pomodoro', 'ポモドーロ')} ${++n} · ${clock(from)}–${clock(to)}`;
        b.dataset.tip = tip;
        b.setAttribute('aria-label', tip);
        b.style.left = `${((from - 300) / 150) * 100}%`;
        b.style.width = `${((to - from) / 150) * 100}%`;
        track.append(b);
      }
    }

    row.append(label, track);
    el.append(row);
  }
};

// 5. In-place English / Japanese translation (the HTML is English; Japanese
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
  renderRows();
};

translate();
document.querySelector('#language-toggle')?.addEventListener('click', () => {
  setLanguage(language() === 'ja' ? 'en' : 'ja');
  translate();
});
