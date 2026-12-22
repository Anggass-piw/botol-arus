import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { decryptPayload, normalizeReportPayload, verifyBundle } from '../src/bundle.js';
import { b64, x25519Generate, x25519PrivateKeyObject, x25519PublicRawFromPrivate } from '../src/crypto.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverRoot = path.join(__dirname, '..');
const generatedFixture = path.join(serverRoot, '..', 'android', 'app', 'build', 'interop', 'kotlin_bundle.json');
const shippedFixture = path.join(__dirname, 'fixtures', 'kotlin_bundle.json');
// Pakai fixture yang baru dibuat Gradle bila ada; jika belum, pakai salinan yang ikut di paket.
const kotlinFixture = fs.existsSync(generatedFixture) ? generatedFixture : shippedFixture;

test('bundle buatan Kotlin (BundleFactoryTest) dapat didekripsi dan lolos verifikasi Node', (t) => {
  if (!fs.existsSync(kotlinFixture)) {
    t.skip('Fixture Kotlin belum ada. Jalankan `./gradlew testDebugUnitTest` lalu ulangi `npm test`.');
    return;
  }
  const fixture = JSON.parse(fs.readFileSync(kotlinFixture, 'utf8'));
  const keyData = JSON.parse(fs.readFileSync(path.join(serverRoot, 'keys', 'server-key.json'), 'utf8'));
  const serverKeys = x25519GenerateFromPrivate(keyData.private_key_b64);
  const serverPublic = b64(serverKeys.publicRaw);
  const serverHash = verifyServerHash(serverPublic);

  const bundle = fixture.bundle;
  // Verifikasi terhadap waktu pembuatan fixture agar pengujian tidak kedaluwarsa seiring kalender.
  const now = Number(bundle.created_at) + 30;
  const verification = verifyBundle(bundle, { serverRecipientHash: serverHash, now });
  assert.deepEqual(verification.errors, []);
  assert.equal(fixture.server_public_key, serverPublic);
  assert.equal(bundle.recipient_hash, serverHash);

  const plaintext = decryptPayload(bundle, serverKeys.privateRaw, serverKeys.publicRaw);
  const normalized = normalizeReportPayload(plaintext);
  assert.equal(normalized.ok, true);
  assert.equal(normalized.report.category, 'KESEHATAN');
  assert.equal(normalized.report.title, 'Fixture Kotlin untuk Node');
  assert.equal(normalized.report.alias, 'Penguji Kotlin');
  assert.equal(bundle.hop_log.length, 2);
  assert.equal(bundle.hop_log[0].corridor, 'biak');
});

function x25519GenerateFromPrivate(privateKeyB64) {
  const privateRaw = Buffer.from(privateKeyB64, 'base64');
  const keyObject = x25519PrivateKeyObject(privateRaw);
  return { privateRaw, publicRaw: x25519PublicRawFromPrivate(keyObject) };
}

function verifyServerHash(serverPublicB64) {
  const expected = '39c5c83a2523ca3693c9a81aab990331245f4a52f9384c3febdbefbc0dfe7d95';
  // Hash dihitung ulang oleh bundle.js saat verifikasi; nilai ini memastikan kunci dev tidak berubah.
  assert.equal(serverPublicB64, 'FsdxpRsbf+OgVUwSvOncBM8dI+h8Qi15trFm2ShKeDI=');
  return expected;
}

// Pastikan helper X25519 di atas sama dengan yang dipakai server saat menghasilkan kunci.
test('turunan kunci publik dari kunci privat dev cocok dengan kunci publik di meta', () => {
  const keyData = JSON.parse(fs.readFileSync(path.join(serverRoot, 'keys', 'server-key.json'), 'utf8'));
  const derived = x25519GenerateFromPrivate(keyData.private_key_b64);
  assert.equal(b64(derived.publicRaw), keyData.public_key_b64);
});

// Impor yang tidak terpakai sengaja dihindari; x25519Generate dipertahankan untuk tes cepat kunci acak.
test('pasangan X25519 acak selalu 32 byte', () => {
  const keys = x25519Generate();
  assert.equal(keys.publicKeyRaw.length, 32);
  assert.equal(keys.privateKeyRaw.length, 32);
});
