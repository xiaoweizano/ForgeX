import test from 'node:test';
import assert from 'node:assert/strict';

import { greet } from './main.js';

test('greets a name', () => {
  assert.equal(greet('  ForgeX  '), 'Hello, ForgeX');
});

test('falls back to stranger for blank names', () => {
  assert.equal(greet('   '), 'Hello, stranger');
});
