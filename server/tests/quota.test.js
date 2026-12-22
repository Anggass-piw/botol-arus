import assert from 'node:assert/strict';
import fs from 'node:fs';
import { test } from 'node:test';
import { verifyBundle } from '../src/bundle.js';

const { bundle } = JSON.parse(fs.readFileSync(new URL('./fixtures/kotlin_bundle.json', import.meta.url)));
const check = (q) => verifyBundle({ ...bundle, copy_quota: q }, { now: bundle.ttl_expiry - 60, checkPow: false });

test('kuota di atas L=8 ditolak', () => {
  for (const q of [9, 64]) assert.match(JSON.stringify(check(q)), /invalid_copy_quota/);
  assert.doesNotMatch(JSON.stringify(check(8)), /invalid_copy_quota/);
});
