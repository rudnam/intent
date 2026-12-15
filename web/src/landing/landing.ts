// The log on the landing page: a few made-up mornings drawn as timelines,
// the same way the app's log draws them. Minutes after midnight, 5:00–7:30.
const walk = (a: number, b: number): [number, number, string] => [a, b, 'walk'];
const pom = (a: number): [number, number, string] => [a, a + 25, 'pom'];

const rows: [string, [number, number, string][]][] = [
  ['We 16', [walk(308, 341), pom(372), pom(402)]],
  ['Tu 15', [walk(305, 338), pom(350), pom(380), pom(410)]],
  ['Mo 14', [pom(330), pom(360)]],
  ['Su 13', []],
  ['Sa 12', [walk(370, 415)]],
];

const el = document.getElementById('rows')!;
for (const [day, bars] of rows) {
  const row = document.createElement('div');
  row.className = 'row';
  const label = document.createElement('span');
  label.textContent = day;
  const track = document.createElement('div');
  track.className = 'track';
  for (const [from, to, kind] of bars) {
    const b = document.createElement('i');
    b.className = kind;
    b.style.left = `${((from - 300) / 150) * 100}%`;
    b.style.width = `${((to - from) / 150) * 100}%`;
    track.append(b);
  }
  row.append(label, track);
  el.append(row);
}
