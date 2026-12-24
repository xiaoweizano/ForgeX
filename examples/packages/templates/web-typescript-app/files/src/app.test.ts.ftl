import test from 'node:test';
import assert from 'node:assert/strict';

import { addItem, createState, remaining, toggleItem } from './app.js';

test('adds items with monotonically increasing ids', () => {
  const state = addItem(createState('Tasks'), 'Write tests');
  assert.equal(state.items.length, 1);
  assert.equal(state.items[0].id, 1);
  assert.equal(remaining(state), 1);
});

test('toggling an item updates remaining without mutating the previous state', () => {
  const initial = addItem(addItem(createState('Tasks'), 'One'), 'Two');
  const toggled = toggleItem(initial, 1);
  assert.equal(toggled.items[0].done, true);
  assert.equal(initial.items[0].done, false);
  assert.equal(remaining(toggled), 1);
});
