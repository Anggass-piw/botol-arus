#!/usr/bin/env node
// Membuat pasangan kunci X25519 server baru. Jalankan: node scripts/generate-keys.js --force
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  b64,
  x25519Generate,
} from '../src/crypto.js';
import { recipientHashForServer } from '../src/bundle.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const keyFile = path.join(__dirname, '..', 'keys', 'server-key.json');
const force = process.argv.includes('--force');

if (fs.existsSync(keyFile) && !force) {
  console.error('keys/server-key.json sudah ada. Pakai --force untuk mengganti (hati-hati: semua bundle lama tidak bisa dibuka).');
  process.exit(1);
}

const keys = x25519Generate();
const record = {
  notice: 'Ganti kunci ini sebelum produksi. Jangan pernah commit kunci produksi.',
  algorithm: 'X25519',
  public_key_b64: b64(keys.publicKeyRaw),
  private_key_b64: b64(keys.privateKeyRaw),
  recipient_hash: recipientHashForServer(keys.publicKeyRaw),
  generated_at: new Date().toISOString(),
};

fs.mkdirSync(path.dirname(keyFile), { recursive: true });
fs.writeFileSync(keyFile, `${JSON.stringify(record, null, 2)}\n`, { mode: 0o600 });
console.log('Kunci server baru ditulis ke', keyFile);
console.log('public_key_b64   :', record.public_key_b64);
console.log('recipient_hash   :', record.recipient_hash);
console.log('\nTempel di android/app/build.gradle.kts (BuildConfig.SERVER_PUBLIC_KEY):');
console.log(`buildConfigField("String", "SERVER_PUBLIC_KEY", "\\"${record.public_key_b64}\\"")`);
