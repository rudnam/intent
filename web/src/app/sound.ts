// The two sounds (sounds/make.py): start when a pomodoro begins, end when
// one finishes. Browsers only let a page play sound after the person has
// clicked something, so prime() runs on the Start click.

const files = { start: '/sounds/start.wav', end: '/sounds/end.wav' } as const;
const players: Partial<Record<keyof typeof files, HTMLAudioElement>> = {};

function player(name: keyof typeof files): HTMLAudioElement {
  return (players[name] ??= Object.assign(new Audio(files[name]), { preload: 'auto' }));
}

export function prime() {
  for (const name of Object.keys(files) as (keyof typeof files)[]) player(name).load();
}

export function play(name: keyof typeof files) {
  const a = player(name);
  a.currentTime = 0;
  a.play().catch(() => {}); // blocked until the first click; nothing to do
}

/** A notification when the tab is in the background, if allowed. */
export function notify(title: string, body: string) {
  if (document.visibilityState === 'visible' || !('Notification' in window) || Notification.permission !== 'granted') return;
  new Notification(title, { body, icon: '/icon.svg', silent: true });
}

export function askToNotify() {
  if ('Notification' in window && Notification.permission === 'default') Notification.requestPermission();
}
