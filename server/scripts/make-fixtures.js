#!/usr/bin/env node
// Membuat fixture lintas-bahasa Node -> Kotlin untuk pengujian interoperabilitas.
// Jalankan: node scripts/make-fixtures.js
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { b64, ed25519Generate, x25519Generate } from '../src/crypto.js';
import { recipientHashForPublicKey, sealBundle } from '../src/bundle.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverRoot = path.join(__dirname, '..');
const keyData = JSON.parse(fs.readFileSync(path.join(serverRoot, 'keys', 'server-key.json'), 'utf8'));
const fixtureNow = 1760000000;
const HOUR = 3600;

const signer = ed25519Generate();
const signerPublicKeyB64 = b64(signer.publicKeyRaw);
const signerPrivateKeyB64 = b64(signer.privateKeyRaw);
const serverPublicKeyB64 = keyData.public_key_b64;

const publicPlain = {
  kind: 'report',
  category: 'LOGISTIK',
  title: 'Fixture lintas bahasa dari Node',
  text: 'Laporan ini dibuat oleh skrip Node.js dan harus bisa diverifikasi oleh BundleFactory di Kotlin.',
  action: 'Tidak ada aksi. Ini data uji.',
  alias: 'Penguji Node',
};
const publicBundle = sealBundle({
  channelType: 'PUBLIC_REPORT',
  priorityTier: 2,
  plaintext: publicPlain,
  serverPublicKeyB64,
  signerPrivateKeyB64,
  signerPublicKeyB64,
  hopLog: [
    { corridor: 'karimunjawa', ts: fixtureNow },
    { corridor: 'jepara', ts: fixtureNow + 12 * HOUR },
    { corridor: 'semarang', ts: fixtureNow + 36 * HOUR },
  ],
  now: fixtureNow,
  ttlDays: 7,
});

const recipient = x25519Generate();
const recipientPrivateKeyB64 = b64(recipient.privateKeyRaw);
const recipientPublicKeyB64 = b64(recipient.publicKeyRaw);
const privatePlain = JSON.stringify({
  kind: 'text',
  title: 'Fixture pribadi dari Node',
  text: 'Hanya kunci privat penerima yang bisa membuka pesan ini.',
  alias: 'Pengirim Node',
  reply_to: 'BA1fixture',
});
const privateBundle = sealBundle({
  channelType: 'PRIVATE',
  priorityTier: 2,
  plaintext: privatePlain,
  recipientPublicKeyB64,
  recipientHash: recipientHashForPublicKey(recipient.publicKeyRaw),
  serverPublicKeyB64,
  signerPrivateKeyB64,
  signerPublicKeyB64,
  hopLog: [
    { corridor: 'sabu', ts: fixtureNow },
    { corridor: 'kupang', ts: fixtureNow + 9 * HOUR },
  ],
  now: fixtureNow,
  ttlDays: 7,
});

const fixture = {
  notice: 'Dibuat oleh server/scripts/make-fixtures.js untuk menguji interoperabilitas Node -> Kotlin.',
  now: fixtureNow,
  server_public_key: serverPublicKeyB64,
  signer_public_key: signerPublicKeyB64,
  public_bundle: publicBundle,
  public_plaintext: publicPlain,
  private: {
    recipient_public_key: recipientPublicKeyB64,
    recipient_private_key: recipientPrivateKeyB64,
    recipient_hash: recipientHashForPublicKey(recipient.publicKeyRaw),
    plaintext: privatePlain,
    bundle: privateBundle,
  },
};

const outDir = path.join(serverRoot, '..', 'android', 'app', 'src', 'test', 'resources');
fs.mkdirSync(outDir, { recursive: true });
const outFile = path.join(outDir, 'node_bundles_fixture.json');
fs.writeFileSync(outFile, `${JSON.stringify(fixture, null, 2)}\n`);
console.log('Fixture ditulis:', outFile);
console.log('public bundle :', publicBundle.bundle_id);
console.log('private bundle:', privateBundle.bundle_id);
