// The log on the landing page: a few made-up mornings drawn as timelines,
// the same way the app's log draws them. Minutes after midnight, 5:00–7:30.
const walk = (a: number, b: number): [number, number, string] => [a, b, 'walk'];
const pom = (a: number): [number, number, string] => [a, a + 25, 'pom'];
const clock = (m: number) => `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}`;

// Day names follow the page's language (ja/index.html is lang="ja").
const ja = document.documentElement.lang === 'ja';
const day = (en: string, jp: string) => (ja ? jp : en);
const rows: [string, [number, number, string][]][] = [
  [day('We 16', '16(水)'), [walk(308, 341), pom(372), pom(402)]],
  [day('Tu 15', '15(火)'), [walk(305, 338), pom(350), pom(380), pom(410)]],
  [day('Mo 14', '14(月)'), [pom(330), pom(360)]],
  [day('Su 13', '13(日)'), []],
  [day('Sa 12', '12(土)'), [walk(370, 415)]],
];

const el = document.getElementById('rows')!;
for (const [name, bars] of rows) {
  const row = document.createElement('div');
  row.className = 'row';
  const label = document.createElement('span');
  label.textContent = name;
  const track = document.createElement('div');
  track.className = 'track';
  let n = 0;
  for (const [from, to, kind] of bars) {
    const b = document.createElement('i');
    b.className = kind;
    b.dataset.tip = kind === 'walk' ? `Walk ${clock(from)}–${clock(to)}` : `Pomodoro ${++n} · ${clock(from)}–${clock(to)}`;
    b.style.left = `${((from - 300) / 150) * 100}%`;
    b.style.width = `${((to - from) / 150) * 100}%`;
    track.append(b);
  }
  row.append(label, track);
  el.append(row);
}
