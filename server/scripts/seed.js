#!/usr/bin/env node
// Mengisi server dengan laporan demo realistis. Jalankan server lebih dulu, lalu:
//   npm run seed            (default http://localhost:8787)
//   BASE_URL=https://... npm run seed
import { b64, x25519Generate } from '../src/crypto.js';
import { recipientHashForPublicKey } from '../src/bundle.js';
import { buildPrivateBundle, buildReportBundle, createSigner, getMeta, uploadBundle } from './demo-client.js';

const baseUrl = (process.env.BASE_URL || 'http://localhost:8787').replace(/\/$/, '');
const now = Math.floor(Date.now() / 1000);
const DAY = 86400;
const HOUR = 3600;

function hops(corridorIds, createdAt, offsetsHours) {
  return corridorIds.map((corridor, index) => ({ corridor, ts: createdAt + Math.round((offsetsHours[index] || 0) * HOUR) }));
}

async function main() {
  const meta = await getMeta(baseUrl);
  const results = [];

  const samples = [
    {
      signer: createSigner(),
      alias: 'Nadia, guru SD',
      category: 'LOGISTIK',
      priorityTier: 2,
      channelType: 'PUBLIC_REPORT',
      title: 'Air bersih mulai mengalir di dermaga utara',
      text: 'Dua tandon bantuan sudah dipasang di dermaga utara. Warga tiga dusun masih bergiliran mengambil air karena satu pompa perlu diganti. Jadwal kapal logistik berikutnya diperkirakan empat hari lagi.',
      action: 'Kontak relawan yang bisa mengirim pompa air 1 inci ke dermaga utara.',
      corridors: ['karimunjawa', 'jepara', 'semarang'],
      offsets: [0, 42, 96],
      createdAt: now - 5 * DAY - 2 * HOUR,
    },
    {
      signer: createSigner(),
      alias: 'Pak Rahman, nakhoda perintis',
      category: 'LOGISTIK',
      priorityTier: 2,
      channelType: 'PUBLIC_REPORT',
      title: 'Jadwal kapal perintis Sapeken–Kangean bertambah',
      text: 'Mulai pekan depan kapal perintis menambah satu trip malam dari Sapeken menuju Kangean setiap Selasa dan Jumat. Tiket dapat dibeli langsung di dermaga. Informasi ini sudah dikonfirmasi petugas syahbandar setempat.',
      action: 'Sebarkan jadwal ini ke keluarga perantau asal Sapeken dan Kangean.',
      corridors: ['sapeken', 'kangean', 'surabaya'],
      offsets: [0, 18, 66],
      createdAt: now - 4 * DAY - 6 * HOUR,
    },
    {
      signer: createSigner(),
      alias: 'Kakak asuh Kampus Peduli',
      category: 'KESEHATAN',
      priorityTier: 2,
      channelType: 'PUBLIC_REPORT',
      title: 'Posyandu Pulau Rote butuh relawan bidan',
      text: 'Posyandu di dua desa pesisir kekurangan tenaga bidan selama sebulan ke depan. Vaksin dasar masih tersedia, tetapi pemeriksaan ibu hamil baru bisa dilakukan seminggu sekali. Mahasiswa kesehatan yang sedang KKN di Kupang sangat membantu jika bisa menyeberang.',
      action: 'Hubungi koordinator relawan kampus di Kupang untuk jadwal penyeberangan.',
      corridors: ['rote', 'sabu', 'kupang'],
      offsets: [0, 26, 54],
      createdAt: now - 3 * DAY - 4 * HOUR,
    },
    {
      signer: createSigner(),
      alias: 'Komunitas Baca Wakatobi',
      category: 'KOMUNITAS',
      priorityTier: 3,
      channelType: 'PUBLIC_REPORT',
      title: 'Perpustakaan keliling menyeberang ke tiga pulau',
      text: 'Sepuluh boks buku cerita anak akhirnya tiba di Wakatobi dan akan dibawa dengan perahu nelayan ke tiga pulau kecil. Kami masih mencari relawan untuk mendampingi kegiatan membaca setiap Sabtu sore.',
      action: 'Kirim buku cerita anak atau tawarkan diri sebagai pendamping membaca.',
      corridors: ['wakatobi', 'bau-bau', 'makassar'],
      offsets: [0, 30, 84],
      createdAt: now - 6 * DAY,
    },
    {
      signer: createSigner(),
      alias: 'Pemuda Dermaga Natuna',
      category: 'FASILITAS',
      priorityTier: 2,
      channelType: 'PUBLIC_REPORT',
      title: 'Jembatan kayu dermaga timur rusak diterjang ombak',
      text: 'Tiga papan jembatan kayu di dermaga timur patah sejak Senin. Perahu kecil masih bisa sandar di sisi barat, tetapi bongkar muat sayur dan beras jadi lebih lambat. Kami butuh bahan kayu ulin atau bantuan tukang.',
      action: 'Donasi material kayu atau bergabung kerja bakti hari Minggu pukul 07.00.',
      corridors: ['natuna', 'batam', 'jakarta'],
      offsets: [0, 34, 92],
      createdAt: now - 6 * DAY - 3 * HOUR,
    },
    {
      signer: createSigner(),
      alias: 'Perawat Puskesmas Sangihe',
      category: 'KESEHATAN',
      priorityTier: 1,
      channelType: 'ALERT',
      title: 'Stok insulin di Puskesmas Sangihe menipis',
      text: 'Persediaan insulin untuk delapan pasien diabetes tinggal cukup untuk lima hari. Kapal barang berikutnya dijadwalkan sepuluh hari lagi. Kami membutuhkan bantuan membawa satu kotak insulin dari Manado bila ada penumpang yang berangkat lebih cepat.',
      action: 'Hubungi puskesmas bila ada penumpang feri Manado–Sangihe yang bisa membawa kotak obat.',
      corridors: ['sangihe', 'manado', 'makassar'],
      offsets: [0, 20, 58],
      createdAt: now - 2 * DAY - 10 * HOUR,
    },
    {
      signer: createSigner(),
      alias: 'Akun promo',
      category: 'KOMUNITAS',
      priorityTier: 3,
      channelType: 'PUBLIC_REPORT',
      title: 'Info lowongan online terpercaya',
      text: 'Gabung sekarang dan raih penghasilan tambahan dari rumah. Slot gacor dijamin menang, cukup transfer administrasi lewat rekening pribadi kami. Klik tautan yang tersedia di profil.',
      action: 'Hubungi admin sekarang juga.',
      corridors: ['kep-seribu', 'jakarta'],
      offsets: [0, 5],
      createdAt: now - 1 * DAY - 3 * HOUR,
      expectPending: true,
    },
  ];

  let firstBundle = null;
  for (const sample of samples) {
    const hopLog = hops(sample.corridors, sample.createdAt, sample.offsets);
    const bundle = buildReportBundle({
      meta,
      signer: sample.signer,
      category: sample.category,
      title: sample.title,
      text: sample.text,
      action: sample.action,
      alias: sample.alias,
      channelType: sample.channelType,
      priorityTier: sample.priorityTier,
      hopLog,
      now: sample.createdAt,
    });
    if (!firstBundle) firstBundle = bundle;
    const result = await uploadBundle(baseUrl, bundle);
    results.push({ title: sample.title, ...result.body });
    if (sample.expectPending) {
      // Pastikan benar-benar masuk antrean moderasi.
      if (result.body?.receipt?.moderation !== 'pending_review') {
        console.warn('PERINGATAN: laporan yang ditandai tidak masuk antrean moderasi:', result.body);
      }
    }
  }

  // Salinan kedua dari bundle pertama: server harus membalas duplicate dan tetap ACK.
  if (firstBundle) {
    const duplicate = await uploadBundle(baseUrl, firstBundle);
    results.push({ title: 'Salinan ganda laporan pertama', ...duplicate.body });
  }

  // Dua pesan pribadi terenkripsi: satu masih ditahan, satu sudah diambil penerima.
  const recipient = x25519Generate();
  const recipientHash = recipientHashForPublicKey(recipient.publicKeyRaw);
  const privatePayloads = [
    {
      kind: 'text',
      title: 'Kabar dari kapal',
      text: 'Ma, aku sudah naik kapal dari pelabuhan. Doakan lancar sampai rumah. Tolong kabari Bu Sari bahwa titipannya sudah aku serahkan.',
      alias: 'Rani',
      reply_to: 'BA1-contoh-kode-pengirim',
    },
    {
      kind: 'text',
      title: 'Pesan untuk keluarga',
      text: 'Listrik di pulau sudah menyala kembali sejak kemarin malam. Jangan khawatir, stok beras masih cukup sampai akhir bulan.',
      alias: 'Adik',
      reply_to: 'BA1-contoh-kode-pengirim',
    },
  ];

  const privateBundles = [];
  for (let i = 0; i < privatePayloads.length; i += 1) {
    const createdAt = now - (i + 2) * DAY;
    const bundle = buildPrivateBundle({
      meta,
      signer: createSigner(),
      recipientPublicKeyB64: b64(recipient.publicKeyRaw),
      payload: privatePayloads[i],
      hopLog: hops(i === 0 ? ['sabu', 'kupang'] : ['masalembu', 'surabaya'], createdAt, [0, 30]),
      now: createdAt,
    });
    const result = await uploadBundle(baseUrl, bundle);
    privateBundles.push({ bundleId: bundle.bundle_id, result: result.body });
    results.push({ title: `Pribadi: ${privatePayloads[i].title}`, ...result.body });
  }

  if (privateBundles[0]) {
    await fetch(`${baseUrl}/api/v1/inbox/${recipientHash}/ack`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ bundle_ids: [privateBundles[0].bundleId] }),
    });
  }

  console.log(`Seed selesai untuk ${baseUrl}`);
  for (const item of results) console.log(`- [${item.status}] ${item.title} → ${item.receipt?.moderation || item.receipt?.status || '-'}`);
  console.log(`Total permintaan: ${results.length}. Laporan publik bersih terbit, 1 laporan masuk antrean moderasi, 2 bundle pribadi tersimpan.`);
}

main().catch((error) => {
  console.error('Seed gagal:', error.message);
  console.error('Pastikan server berjalan di', baseUrl, 'lalu jalankan ulang: npm run seed');
  process.exit(1);
});
