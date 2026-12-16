// Every word the web app shows, in English and Japanese; the browser's language picks.

const en = {
  lang: 'en',
  weekdays: ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'],
  months: ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'],
  monthNames: ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'],
  /** "We 16" */
  short: (wd: string, d: number, _m: number) => `${wd} ${d}`,
  /** "We 16 Dec" */
  label: (wd: string, d: number, m: number) => `${wd} ${d} ${en.months[m]}`,
  month: (m: number, year: number | null) => en.monthNames[m] + (year ? ` ${year}` : ''),
  /** "9 h 05", "45 min" */
  minutesLong: (n: number) => (n < 60 ? `${n} min` : `${Math.floor(n / 60)} h ${String(n % 60).padStart(2, '0')}`),
  min: (n: number) => `${n} min`,

  today: 'Today',
  log: 'Log',
  offline: 'Offline',
  signOut: 'Sign out',
  signIn: 'Sign in',
  signInWithGoogle: 'Sign in with Google',
  signInErrors: {
    expired: 'That sign-in took too long. Try again.',
    cancelled: 'Sign-in was cancelled.',
    failed: "Google sign-in didn't work. Try again.",
    not_allowed: "This Google account can't use Intent.",
  } as Record<string, string>,

  whatAreYouOn: 'What are you working on?',
  focusOn: 'Focus on',
  focusOnExample: 'e.g. Full Stack Open',
  length: 'Length',
  other: 'Other',
  minutes: 'minutes',
  startFocus: 'Start focus',
  thisMorning: 'This morning',
  thisWeek: 'This week',
  nothingYet: 'Nothing yet.',
  walk: 'Walk',
  skipped: 'Skipped',
  noWalk: 'No walk',
  pomodoros: 'Pomodoros',
  pomodoro: (n: number) => `Pomodoro ${n}`,
  pomodoroDone: (n: number) => `Pomodoro ${n} done`,
  until: (t: string) => `Until ${t}`,
  breakUntil: (t: string) => `Break until ${t}`,
  focusBreak: 'Break',
  pause: 'Pause',
  resume: 'Resume',
  paused: 'Paused',
  ends: (t: string) => `Ends ${t}`,
  holdToStop: 'Hold to stop',
  onYourPhone: 'On your phone',
  walkTip: (from: string, to: string) => `Walk ${from}–${to}`,
  pomodoroTip: (n: number, from: string, to: string) => `Pomodoro ${n} · ${from}–${to}`,

  logEmpty: 'Each morning gets one row here, starting with your first walk or pomodoro.',
  timeSpent: 'Time spent',
  range: 'Range',
  thisMonth: 'This month',
  allTime: 'All time',
  noPomodorosYet: 'No pomodoros yet.',
  noLabel: 'No label',

  connect: (name: string) => `Connect ${name}?`,
  connectBody: (host: string) => `It will be able to read your mornings and change what you focus on. You'll go back to ${host}.`,
  allow: 'Allow',
  deny: 'Deny',
};

export type Words = typeof en;

const ja: Words = {
  lang: 'ja',
  weekdays: ['日', '月', '火', '水', '木', '金', '土'],
  months: en.months,
  monthNames: en.monthNames,
  short: (wd, d) => `${d}(${wd})`,
  label: (wd, d, m) => `${m + 1}月${d}日(${wd})`,
  month: (m, year) => (year ? `${year}年` : '') + `${m + 1}月`,
  minutesLong: (n) => (n < 60 ? `${n}分` : `${Math.floor(n / 60)}時間${String(n % 60).padStart(2, '0')}分`),
  min: (n) => `${n}分`,

  today: '今日',
  log: '記録',
  offline: 'オフライン',
  signOut: 'ログアウト',
  signIn: 'ログイン',
  signInWithGoogle: 'Googleでログイン',
  signInErrors: {
    expired: 'ログインに時間がかかりすぎました。もう一度お試しください。',
    cancelled: 'ログインはキャンセルされました。',
    failed: 'Googleでのログインに失敗しました。もう一度お試しください。',
    not_allowed: 'このGoogleアカウントではIntentを使えません。',
  },

  whatAreYouOn: '何に取り組みますか？',
  focusOn: '取り組むこと',
  focusOnExample: '例: Full Stack Open',
  length: '長さ',
  other: 'その他',
  minutes: '分',
  startFocus: '集中を始める',
  thisMorning: '今朝',
  thisWeek: '今週',
  nothingYet: 'まだ何もありません。',
  walk: '散歩',
  skipped: 'スキップ',
  noWalk: '散歩なし',
  pomodoros: 'ポモドーロ',
  pomodoro: (n) => `ポモドーロ ${n}`,
  pomodoroDone: (n) => `ポモドーロ ${n} 完了`,
  until: (t) => `${t} まで`,
  breakUntil: (t) => `${t} まで休憩`,
  focusBreak: '休憩',
  pause: '一時停止',
  resume: '再開',
  paused: '一時停止中',
  ends: (t) => `${t} 終了`,
  holdToStop: '長押しで停止',
  onYourPhone: 'スマホで実行中',
  walkTip: (from, to) => `散歩 ${from}–${to}`,
  pomodoroTip: (n, from, to) => `ポモドーロ ${n} · ${from}–${to}`,

  logEmpty: '最初の散歩かポモドーロから、毎朝ここに1行ずつ記録されます。',
  timeSpent: '使った時間',
  range: '期間',
  thisMonth: '今月',
  allTime: 'すべて',
  noPomodorosYet: 'まだポモドーロはありません。',
  noLabel: 'ラベルなし',

  connect: (name) => `${name} と連携しますか？`,
  connectBody: (host) => `朝の記録を読み、取り組むことを変更できるようになります。このあと ${host} に戻ります。`,
  allow: '許可',
  deny: '拒否',
};

const pick = (): Words => (typeof navigator !== 'undefined' && navigator.language?.toLowerCase().startsWith('ja') ? ja : en);

/** The words for the browser's language. */
export const w: Words = pick();
export { en, ja };
