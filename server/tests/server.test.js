import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { after, before, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { createBotolArusServer } from '../src/app.js';
import { b64, ed25519Generate, x25519Generate } from '../src/crypto.js';
import { canonicalForSignature, computeBundleId, minePow, recipientHashForPublicKey } from '../src/bundle.js';
import { ed25519Sign } from '../src/crypto.js';
import { buildPrivateBundle, buildReportBundle, createSigner, getMeta, uploadBundle } from '../scripts/demo-client.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverRoot = path.join(__dirname, '..');
const keyData = JSON.parse(fs.readFileSync(path.join(serverRoot, 'keys', 'server-key.json'), 'utf8'));
const ADMIN_TOKEN = 'test-admin-token';
const now = () => Math.floor(Date.now() / 1000);
const HOUR = 3600;

let app;
let baseUrl;
let meta;

function hopLog(corridors, createdAt) {
  return corridors.map((corridor, index) => ({ corridor, ts: createdAt + index * 6 * HOUR }));
}

async function post(pathname, body, headers = {}) {
  const response = await fetch(`${baseUrl}${pathname}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  });
  return { status: response.status, body: await response.json() };
}

before(async () => {
  app = createBotolArusServer({
    dbPath: ':memory:',
    serverPrivateKeyB64: keyData.private_key_b64,
    adminToken: ADMIN_TOKEN,
    rateLimitPerHour: 1000,
  });
  await new Promise((resolve) => app.server.listen(0, '127.0.0.1', resolve));
  const address = app.server.address();
  baseUrl = `http://127.0.0.1:${address.port}`;
  meta = await getMeta(baseUrl);
});

after(async () => {
  await new Promise((resolve) => app.server.close(resolve));
  app.close();
});

test('meta dan health mengumumkan kunci server yang benar', async () => {
  assert.equal(meta.server_public_key, keyData.public_key_b64);
  assert.equal(meta.server_recipient_hash, keyData.recipient_hash);
  assert.equal(meta.pow_difficulty_public, 4);
  assert.ok(meta.corridors.length > 30);
  const health = await (await fetch(`${baseUrl}/health`)).json();
  assert.equal(health.ok, true);
  assert.equal(health.protocol, 1);
});

test('laporan publik sah diterima, terbit, lalu salinan ganda hanya di-ACK', async () => {
  const signer = createSigner();
  const createdAt = now() - 3 * HOUR;
  const bundle = buildReportBundle({
    meta,
    signer,
    category: 'LOGISTIK',
    title: 'Air bersih tiba di dermaga',
    text: 'Dua tandon air bersih sudah dipasang dan siap dipakai warga tiga dusun.',
    action: 'Kirim jadwal kapal berikutnya.',
    alias: 'Warga Uji',
    hopLog: hopLog(['karimunjawa', 'jepara', 'semarang'], createdAt),
    now: createdAt,
  });
  const first = await uploadBundle(baseUrl, bundle);
  assert.equal(first.statusCode, 201);
  assert.equal(first.body.status, 'accepted');
  assert.equal(first.body.receipt.moderation, 'published');
  assert.equal(first.body.receipt.duplicate, false);

  const second = await uploadBundle(baseUrl, bundle);
  assert.equal(second.statusCode, 200);
  assert.equal(second.body.status, 'duplicate');
  assert.equal(second.body.receipt.duplicate, true);
  assert.equal(second.body.receipt.bundle_id, bundle.bundle_id);

  const feed = await (await fetch(`${baseUrl}/api/v1/reports`)).json();
  const report = feed.reports.find((item) => item.id === bundle.bundle_id);
  assert.ok(report);
  assert.equal(report.title, 'Air bersih tiba di dermaga');
  assert.equal(report.alias, 'Warga Uji');
  assert.equal(report.hop_count, 2);
  assert.ok(report.distance_km > 50);
  assert.equal(report.duplicate_count, 1);
  assert.equal(report.status, 'published');
  assert.equal(report.hop_log[0].name, 'Karimunjawa');
});

test('tanda tangan rusak dan bundle yang dimodifikasi ditolak', async () => {
  const signer = createSigner();
  const createdAt = now() - 2 * HOUR;
  const bundle = buildReportBundle({
    meta,
    signer,
    category: 'FASILITAS',
    title: 'Dermaga perlu perbaikan',
    text: 'Papan kayu di sisi timur dermaga patah dan berbahaya saat malam.',
    hopLog: hopLog(['natuna', 'batam', 'jakarta'], createdAt),
    now: createdAt,
  });
  const tampered = { ...bundle, priority_tier: 3 };
  const result = await uploadBundle(baseUrl, tampered);
  assert.equal(result.statusCode, 422);
  assert.equal(result.body.status, 'rejected');
  assert.ok(result.body.errors.includes('invalid_signature'));
});

test('payload publik yang diubah relay gagal didekripsi (AEAD)', async () => {
  const signer = createSigner();
  const createdAt = now() - 2 * HOUR;
  const bundle = buildReportBundle({
    meta,
    signer,
    category: 'KOMUNITAS',
    title: 'Kegiatan membaca akhir pekan',
    text: 'Anak-anak berkumpul membaca buku cerita di balai desa setiap Sabtu sore.',
    hopLog: hopLog(['wakatobi', 'bau-bau'], createdAt),
    now: createdAt,
  });
  // Ganti ciphertext dengan bundle lain, lalu hitung ulang bundle_id, PoW, dan tanda tangan.
  // Header tetap sah, tetapi kunci AEAD tidak cocok sehingga server harus menolak saat dekripsi.
  const other = buildReportBundle({
    meta,
    signer,
    category: 'KOMUNITAS',
    title: 'Kegiatan membaca akhir pekan',
    text: 'Anak-anak berkumpul membaca buku cerita di balai desa setiap Sabtu sore.',
    hopLog: hopLog(['wakatobi', 'bau-bau'], createdAt),
    now: createdAt,
  });
  bundle.ciphertext = other.ciphertext;
  bundle.bundle_id = computeBundleId({ nonce: bundle.nonce, ciphertext: bundle.ciphertext, signerPublicKey: bundle.signer_public_key });
  bundle.pow = minePow(bundle.bundle_id, 4);
  bundle.signature = b64(ed25519Sign(canonicalForSignature(bundle), Buffer.from(signer.privateKeyB64, 'base64')));
  const result = await uploadBundle(baseUrl, bundle);
  assert.equal(result.statusCode, 422);
  assert.ok(result.body.errors.includes('decrypt_failed'), JSON.stringify(result.body));
});

test('TTL kedaluwarsa dan PoW tidak sah ditolak', async () => {
  const signer = createSigner();
  const oldCreated = now() - 20 * 24 * HOUR;
  const expired = buildReportBundle({
    meta,
    signer,
    category: 'KOMUNITAS',
    title: 'Laporan lama yang sudah kedaluwarsa',
    text: 'Laporan ini dibuat dua puluh hari lalu sehingga TTL tujuh hari sudah lewat.',
    hopLog: hopLog(['biak', 'sorong'], oldCreated),
    now: oldCreated,
    ttlDays: 7,
  });
  const expiredResult = await uploadBundle(baseUrl, expired);
  assert.equal(expiredResult.statusCode, 422);
  assert.ok(expiredResult.body.errors.includes('bundle_expired'));

  const createdAt = now() - HOUR;
  const bundle = buildReportBundle({
    meta,
    signer,
    category: 'KOMUNITAS',
    title: 'Laporan dengan bukti kerja yang salah',
    text: 'Isi laporan ini benar tetapi nonce proof-of-work sengaja dirusak untuk pengujian.',
    hopLog: hopLog(['biak', 'sorong'], createdAt),
    now: createdAt,
  });
  bundle.pow = 'palsu';
  bundle.signature = b64(ed25519Sign(canonicalForSignature(bundle), Buffer.from(signer.privateKeyB64, 'base64')));
  const powResult = await uploadBundle(baseUrl, bundle);
  assert.equal(powResult.statusCode, 422);
  assert.ok(powResult.body.errors.includes('invalid_proof_of_work'));
});

test('laporan bertanda masuk antrean moderasi, lalu bisa diterbitkan admin', async () => {
  const signer = createSigner();
  const createdAt = now() - HOUR;
  const bundle = buildReportBundle({
    meta,
    signer,
    category: 'KOMUNITAS',
    title: 'Promo slot gacor dari akun asing',
    text: 'Ayo bergabung dan transfer administrasi lewat rekening pribadi kami untuk menang besar.',
    hopLog: hopLog(['kep-seribu', 'jakarta'], createdAt),
    now: createdAt,
  });
  const uploaded = await uploadBundle(baseUrl, bundle);
  assert.equal(uploaded.statusCode, 201);
  assert.equal(uploaded.body.receipt.moderation, 'pending_review');

  const feedBefore = await (await fetch(`${baseUrl}/api/v1/reports`)).json();
  assert.equal(feedBefore.reports.some((r) => r.id === bundle.bundle_id), false);

  const unauthorized = await fetch(`${baseUrl}/api/v1/admin/reports?status=pending`);
  assert.equal(unauthorized.status, 401);

  const headers = { Authorization: `Bearer ${ADMIN_TOKEN}` };
  const pending = await (await fetch(`${baseUrl}/api/v1/admin/reports?status=pending`, { headers })).json();
  assert.equal(pending.reports.length, 1);
  assert.ok(pending.reports[0].moderation_reasons.includes('judi_online'));

  const decision = await post(`/api/v1/admin/reports/${bundle.bundle_id}/moderate`, { decision: 'publish' }, headers);
  assert.equal(decision.status, 200);
  assert.equal(decision.body.report.status, 'published');
  const feedAfter = await (await fetch(`${baseUrl}/api/v1/reports`)).json();
  assert.equal(feedAfter.reports.some((r) => r.id === bundle.bundle_id), true);
});

test('pesan pribadi disimpan tanpa didekripsi server, lalu bisa diambil dan di-ACK', async () => {
  const signer = createSigner();
  const recipient = x25519Generate();
  const recipientHash = recipientHashForPublicKey(recipient.publicKeyRaw);
  const createdAt = now() - HOUR;
  const bundle = buildPrivateBundle({
    meta,
    signer,
    recipientPublicKeyB64: b64(recipient.publicKeyRaw),
    payload: { kind: 'text', title: 'Rahasia', text: 'Pesan ini hanya untuk penerima.' },
    hopLog: hopLog(['masalembu', 'surabaya'], createdAt),
    now: createdAt,
  });
  const uploaded = await uploadBundle(baseUrl, bundle);
  assert.equal(uploaded.statusCode, 201);
  assert.equal(uploaded.body.receipt.status, 'stored');
  assert.equal(uploaded.body.receipt.moderation, 'sealed_private');

  const inbox = await (await fetch(`${baseUrl}/api/v1/inbox/${recipientHash}`)).json();
  assert.equal(inbox.count, 1);
  assert.equal(inbox.bundles[0].bundle_id, bundle.bundle_id);
  assert.equal(inbox.bundles[0].ciphertext, bundle.ciphertext);

  const acked = await post(`/api/v1/inbox/${recipientHash}/ack`, { bundle_ids: [bundle.bundle_id] });
  assert.equal(acked.status, 200);
  assert.equal(acked.body.acknowledged, 1);
  const emptyInbox = await (await fetch(`${baseUrl}/api/v1/inbox/${recipientHash}`)).json();
  assert.equal(emptyInbox.count, 0);
});

test('rate limit per kunci pengirim menghentikan banjir laporan', async () => {
  const limited = createBotolArusServer({
    dbPath: ':memory:',
    serverPrivateKeyB64: keyData.private_key_b64,
    adminToken: ADMIN_TOKEN,
    rateLimitPerHour: 2,
  });
  await new Promise((resolve) => limited.server.listen(0, '127.0.0.1', resolve));
  const limitedUrl = `http://127.0.0.1:${limited.server.address().port}`;
  const limitedMeta = await getMeta(limitedUrl);
  const signer = createSigner();
  try {
    for (let i = 0; i < 2; i += 1) {
      const createdAt = now() - HOUR;
      const bundle = buildReportBundle({
        meta: limitedMeta,
        signer,
        category: 'KOMUNITAS',
        title: `Laporan uji rate limit ${i}`,
        text: 'Isi laporan ini sah dan dibuat untuk menguji pembatasan laju per pengirim.',
        hopLog: hopLog(['biak', 'sorong'], createdAt),
        now: createdAt,
      });
      const ok = await uploadBundle(limitedUrl, bundle);
      assert.equal(ok.statusCode, 201);
    }
    const createdAt = now() - HOUR;
    const third = buildReportBundle({
      meta: limitedMeta,
      signer,
      category: 'KOMUNITAS',
      title: 'Laporan uji rate limit ketiga',
      text: 'Laporan ketiga dalam satu jam harus ditolak oleh pembatas laju server.',
      hopLog: hopLog(['biak', 'sorong'], createdAt),
      now: createdAt,
    });
    const rejected = await uploadBundle(limitedUrl, third);
    assert.equal(rejected.statusCode, 429);
    assert.deepEqual(rejected.body.errors, ['rate_limit_exceeded']);
  } finally {
    await new Promise((resolve) => limited.server.close(resolve));
    limited.close();
  }
});

test('statistik menghitung bundle, duplikat, dan antrean', async () => {
  const stats = await (await fetch(`${baseUrl}/api/v1/stats`)).json();
  assert.ok(stats.bundles_received >= 3);
  assert.equal(stats.duplicates_blocked, 1);
  assert.ok(stats.reports_published >= 2);
  assert.equal(stats.reports_pending, 0);
});
