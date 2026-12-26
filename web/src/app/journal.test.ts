import { test } from 'node:test';
import assert from 'node:assert/strict';
import { edit, onto, rebase, written } from './journal.ts';

test('an edit keeps the version it was made from until it is sent', () => {
  const first = edit(undefined, { text: 'a', tomorrow: '' }, 10);
  assert.deepEqual([first.at, first.base], [10, 0]);
  const more = edit(first, { text: 'ab', tomorrow: '' }, 5); // a clock that went back
  assert.deepEqual([more.at, more.base], [11, 0]);
  assert.equal(edit({ text: 'ab', at: 11 }, { text: 'abc', tomorrow: '' }, 20).base, 11);
});

test('a change from elsewhere keeps what was typed here', () => {
  assert.equal(rebase('a', 'b', 'a', '|'), 'b');
  assert.equal(rebase('a', 'a', 'a more', '|'), 'a more');
  assert.equal(rebase('mine', "phone's|mine", 'mine $& more', '|'), "phone's|mine $& more");
  assert.equal(rebase('', "phone's", 'mine', '|'), "phone's|mine");
  assert.equal(rebase('old', 'other', 'old more', '|'), 'other|old more');
  // Cleared here while nothing changed there.
  assert.equal(rebase('a', 'a', '', '|'), '');
});

test('typing on while the server answers', () => {
  const sent = edit(undefined, { text: 'web', tomorrow: '' }, 10);
  const mine = edit(sent, { text: 'web, more', tomorrow: 'x' }, 12);
  const kept = { text: 'phone\n\nweb', tomorrow: '', at: 11 };
  const j = onto(kept, sent, mine);
  assert.deepEqual([j.text, j.tomorrow, j.at, j.base], ['phone\n\nweb, more', 'x', 12, 11]);
});

test('an entry with nothing in it is not one', () => {
  assert.equal(written(undefined), false);
  assert.equal(written({ text: ' \n', tomorrow: '', at: 1 }), false);
  assert.equal(written({ text: '', tomorrow: 'x', at: 1 }), true);
});
