// Which language the app and the landing page speak: the one the person
// picked (kept in this browser, so / and /app/ share it), or else the
// device's. English unless the device prefers Japanese.
export type Language = 'en' | 'ja';

const storageKey = 'intent:language';

function saved(): Language | null {
  try {
    if (typeof localStorage === 'undefined') return null;
    const v = localStorage.getItem(storageKey);
    return v === 'en' || v === 'ja' ? v : null;
  } catch {
    return null; // storage blocked: follow the device
  }
}

/** The device's language, if it is one the app speaks; English otherwise. */
export function deviceLanguage(): Language {
  if (typeof navigator === 'undefined') return 'en';
  const list = navigator.languages?.length ? navigator.languages : [navigator.language];
  for (const l of list) {
    if (l && /^ja\b/i.test(l)) return 'ja';
    if (l && /^en\b/i.test(l)) return 'en';
  }
  return 'en';
}

let current: Language = saved() ?? deviceLanguage();
if (typeof document !== 'undefined') document.documentElement.lang = current;

/** The language in use now. */
export function language(): Language {
  return current;
}

/** Picks a language (null: follow the device). */
export function setLanguage(l: Language | null) {
  try {
    if (typeof localStorage !== 'undefined') {
      if (l) localStorage.setItem(storageKey, l);
      else localStorage.removeItem(storageKey);
    }
  } catch {
    // Not kept, but still used until the page is closed.
  }
  const next = l ?? deviceLanguage();
  if (next === current) return;
  current = next;
  if (typeof document !== 'undefined') document.documentElement.lang = next;
}
