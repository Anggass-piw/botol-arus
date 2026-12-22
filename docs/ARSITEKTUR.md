# Arsitektur Sistem BOTOL ARUS

## 1. Gambaran makro: empat lapisan node

```text
[ORIGIN NODE]                 [DATA MULE / RELAY]              [GATEWAY NODE]          [BACKEND & PUBLIK]
Warga / pelajar di     BLE /  Penumpang feri, ABK,       BLE /  HP dengan internet  Server GAMARASA
pulau blank spot  ──────────► kurir antar-pulau,  ──────────► stabil (pelabuhan   ──► • deduplikasi bundle_id
membuat "botol"    Wi-Fi      pelajar perantau.              transit, kota)         • verifikasi & moderasi
terenkripsi        Direct     Simpan amplop buta isi.        Unggah via HTTPS/TLS   • inbox pribadi
                                   ▲ │                                               • Peta Estafet publik
                                   │ ▼ hop antar-kapal (bila perlu)
                             [DATA MULE 2]
```

| Node | Tugas | Tidak boleh tahu | Kode |
|---|---|---|---|
| Origin | Menyusun payload, kompresi media, enkripsi, tanda tangan, TTL, L=8 | — | `ComposeScreen.kt`, `DtnEngine.submitBundle`, `BundleFactory`, `PayloadBuilder`, `MediaCompressor`, `AudioRecorder` |
| Relay / Mule | Menyimpan amplop di cache terisolasi, bertukar dengan peer, membawa lintas kapal | Isi pesan, nama pengirim, penerima asli, lokasi presisi | `DtnEngine.startSailing/handleSocket/enforcePolicies`, `BlePresence`, `WifiDirectTransport`, `ExchangeProtocol`, `BloomFilter`, `BotolDatabase` |
| Gateway | Mendeteksi internet, mengunggah antrean, menerima ACK, menghapus cache | Isi pesan pribadi | `GatewayUploader`, `SailingService` |
| GAMARASA | Deduplikasi, verifikasi, dekripsi laporan publik, moderasi, distribusi, peta | Isi pesan pribadi | `server/src/app.js`, `bundle.js`, `store.js`, `moderation.js`, `server/public/` |

## 2. Modul di dalam HP

```text
┌──────────────────────── Android app (id.botolarus.app) ────────────────────────┐
│  UI (Jetpack Compose)                                                          │
│  ├── ComposeScreen   : composer botol, prioritas, media, estimasi, ukuran      │
│  ├── EstafetScreen   : hop trace, peta skematis, inbox pribadi, umpan publik   │
│  └── KendaliScreen   : izin, mode berlayar, identitas, koridor, preferensi     │
│                                                                                │
│  DtnEngine (StateFlow) ── GatewayUploader ── HTTP/JSON ke server GAMARASA       │
│  ├── antrean prioritas + GC + drop policy + simulasi hop                       │
│  ├── BlePresence: advertise UUID layanan + scan filter UUID yang sama          │
│  └── WifiDirectTransport: discoverPeers → connect → socket → ExchangeProtocol   │
│                                                                                │
│  Core: CryptoBox · BundleFactory · PayloadBuilder · IdentityCodec · Corridors   │
│  Data: BotolDatabase (SQLite privat) · SecureStore (Android Keystore) · Settings│
│  Media: MediaCompressor (WebP) · AudioRecorder (Opus/Ogg, fallback AAC/MP4)     │
│  Service: SailingService (foreground service tipe connectedDevice)              │
└────────────────────────────────────────────────────────────────────────────────┘
```

Pemisahan ini membuat modul transport tidak mengetahui isi pesan. `ExchangeProtocol` hanya menerima `JSONObject` bundle; dekripsi hanya terjadi di `BundleFactory.decryptPayload` pada perangkat penerima atau di server untuk kanal publik.

## 3. Alur end-to-end

### Fase 1 — Origin
1. UI menyusun `ComposeRequest`; `PayloadBuilder` membentuk JSON plaintext.
2. Media dikompresi lebih dulu: foto → WebP ≤ 1280 px, target ≤ 340 KB; suara → Opus 24 kbps, mono 16 kHz, maks. 20 detik (fallback AAC/MP4).
3. `DtnEngine.submitBundle` memvalidasi ukuran plaintext ≤ 500 KiB dan field laporan.
4. `BundleFactory.seal`:
   - membuat pasangan X25519 ephemeral;
   - menghitung shared secret dengan kunci publik penerima/server;
   - menurunkan kunci AES-256 per bundle (HKDF-SHA256);
   - mengenkripsi plaintext dengan AES-256-GCM dan AAD header;
   - menghitung `bundle_id`;
   - menambang PoW 4 digit heksadesimal nol untuk kanal publik;
   - menandatangani field imutable dengan Ed25519.
5. Bundle disimpan di SQLite privat dengan state `active`, `source=local`, `copy_quota=8`.
6. Bila Mode Berlayar aktif, gateway otomatis dicoba ±1,2 detik kemudian.

### Fase 2 — Discovery
- **BLE**: setiap perangkat mengiklankan UUID layanan `0000ba01-0000-1000-8000-00805f9b34fb` tanpa nama perangkat, dan memindai UUID yang sama.
- Saat iklan ditemukan, engine memberi tahu transport Wi-Fi Direct (`triggerScan`) dengan cooldown 15 detik.
- **Wi-Fi Direct**: `discoverPeers` → `requestPeers` → `connect` ke kandidat `AVAILABLE` (WPS PBC, `groupOwnerIntent=0`).
- Setelah grup terbentuk: Group Owner membuka `ServerSocket(8988)`; client menyambung ke `groupOwnerAddress` dengan 8 percobaan. Socket mendapat timeout 45 detik.
- Handshake `HELLO` memuat magic `BOTOLARUS/1`. Peer yang bukan aplikasi ini ditolak dan grup dilepas.

### Fase 3 — Spray (Binary Spray-and-Wait)
1. Kedua node mengirim `HELLO` berisi Bloom filter 8192 bit (3 hash SHA-256) dari `bundle_id` yang mereka miliki.
2. `selectCandidates` memilih bundle dengan `copy_quota > 1`, belum kedaluwarsa, dan tidak ada di Bloom peer. Urutan: `priority_tier` naik, lalu `ttl_expiry` naik. Maksimal 4 bundle / 1,8 MB per sesi.
3. Setiap node mengirim `OFFER {ids}` dan membaca `OFFER` peer, lalu mengirim `WANT {ids}` untuk bundle yang belum dimiliki.
4. Untuk setiap bundle yang diminta peer:
   - `given = L - floor(L/2) = ceil(L/2)`;
   - `kept = floor(L/2)`;
   - salinan kirim memakai `copy_quota = given` dan `hop_log + koridor saat ini`;
   - salinan lokal memakai `copy_quota = kept` dan `hop_log + koridor saat ini`.
5. Total jatah salinan kekal: `L = kept + given`. Karena itu jumlah salinan hidup di laut tidak pernah melebihi 8.

| L awal | Pengirim menyimpan | Penerima mendapat | Mode pengirim berikutnya |
|---:|---:|---:|---|
| 8 | 4 | 4 | Spray |
| 7 | 3 | 4 | Spray |
| 4 | 2 | 2 | Spray |
| 3 | 1 | 2 | Wait |
| 2 | 1 | 1 | Wait |
| 1 | — | — | Wait (tidak menawarkan) |

6. Urutan pengiriman frame setelah `WANT`: Group Owner mengirim `BUNDLE…DONE` lalu membaca; client membaca sampai `DONE` lalu mengirim `BUNDLE…DONE`. Urutan ini mencegah deadlock buffer saat kedua sisi sama-sama mengirim payload besar.
7. Penerima memverifikasi tanda tangan, `bundle_id`, TTL, PoW, ukuran, `recipient_hash` server, dan katalog koridor. Jika sah dan belum ada, bundle disimpan dengan `source=relay`. Jika relay sedang dijeda atau kuota terlampaui, bundle ditolak.

### Fase 4 — Wait / Carry
- Node dengan `L=1` tidak menawarkan bundle lagi; bundle tetap di cache sampai node bertemu gateway atau penerima.
- Kebijakan dijalankan setiap 20 detik dan setelah perubahan pengaturan:
  1. Bundle dengan `ttl_expiry <= now` ditandai `expired`; ciphertext dihapus.
  2. Jika baterai < ambang: relay dijeda; P3 lalu P2 dibuang (urut TTL terdekat) sampai total ≤ 50% kuota. Jika total masih > 85% kuota, P1 boleh dibuang paling akhir sampai ≤ 60%.
  3. Jika baterai cukup tetapi total > kuota: P3 → P2 → P1 dibuang sampai ≤ 85% kuota.
  4. Relay tetap dijeda selama baterai di bawah ambang atau penyimpanan di atas kuota.

### Fase 5 — Gateway
- Foreground service / interval 30 detik / tombol Sinkron memanggil `GatewayUploader.sync`.
- Pemeriksaan berurutan: URL server → baterai (hanya mode otomatis) → jenis jaringan (`Wi-Fi/ethernet`, atau seluler bila diizinkan) → `GET /meta` → pinning `server_public_key` → unggah antrean.
- Antrean diurutkan prioritas lalu TTL. Sebelum unggah, koridor saat ini ditambahkan ke `hop_log` bila berbeda dari entri terakhir.
- Respons:
  - `201 accepted` / `200 duplicate`: ACK; `bundle_json` dihapus dari SQLite; state menjadi `uploaded`; ringkasan dan `hop_log` disimpan untuk Peta Estafet.
  - `422` dengan `bundle_expired`: state `expired`.
  - `422` lain: state `rejected`.
  - `429` atau error jaringan: sisa antrean dipertahankan untuk percobaan berikutnya.
- Setelah unggahan: `GET /inbox/{recipientHash}` → verifikasi → dekripsi lokal → simpan `plaintext_json` dan `hop_log` → `POST /inbox/{hash}/ack`. Lalu `GET /reports` untuk umpan publik.

### Fase 6 — Deduplikasi, moderasi, dampak
- Server memeriksa bentuk bundle, ukuran, TTL, `bundle_id`, PoW, dan tanda tangan sebelum menyentuh database.
- Jika `bundle_id` sudah ada: `duplicate_count += 1`, server membalas `200 duplicate` dengan ACK agar gateway menghapus salinannya. Hanya salinan pertama yang diproses.
- Kanal publik: server mendekripsi dengan kunci privat X25519, memvalidasi payload laporan, lalu menjalankan penyaring awal. Laporan bersih langsung `published`; laporan bertanda menjadi `pending` dan masuk antrean moderasi dashboard.
- Kanal pribadi: server menyimpan amplop apa adanya dengan state `stored`. Server tidak memiliki kunci privat penerima.
- Dashboard menggambar polyline hop log, menghitung jarak haversine antar pusat koridor, jumlah hop, dan lama perjalanan.

## 4. Protokol frame Wi-Fi Direct

Setiap frame: `int32 big-endian panjang` + `JSON UTF-8`, maksimum 2 MB.

```json
{"type":"HELLO","magic":"BOTOLARUS/1","node":"a1b2c3d4","bloom":"<base64 1024 byte>"}
{"type":"OFFER","ids":["<bundle_id>", "..."]}
{"type":"WANT","ids":["<bundle_id>"]}
{"type":"BUNDLE","bundle":{ "...": "..." }}
{"type":"DONE"}
```

## 5. Model data lokal (SQLite)

Tabel `bundles`:

| Kolom | Fungsi |
|---|---|
| `bundle_id` | primary key; deduplikasi lokal |
| `channel_type`, `priority_tier`, `ttl_expiry`, `created_at`, `recipient_hash` | kolom untuk pengurutan dan kebijakan, disalin dari bundle |
| `copy_quota` | jatah salinan lokal saat ini |
| `hop_log` | JSON array `{corridor, ts}` |
| `state` | `active`, `uploaded`, `inbox`, `expired`, `dropped`, `rejected` |
| `summary` | judul/ringkasan lokal untuk UI |
| `bundle_json` | amplop penuh; `NULL` setelah terunggah atau dibuang |
| `plaintext_json` | hanya untuk inbox pribadi yang sudah didekripsi di perangkat |
| `size_bytes`, `source`, `server_status`, `detail`, `uploaded_at`, `updated_at` | audit dan tampilan |

Tabel `contacts`: `code`, `alias`, `public_key_b64`, `added_at`.

## 6. Server GAMARASA

- `node:http` murni tanpa framework; `node:sqlite` (`DatabaseSync`) untuk penyimpanan.
- Satu tabel `bundles` menyimpan amplop, status, dan kolom laporan publik hasil dekripsi.
- Dashboard statis di `server/public/` memakai Leaflet 1.9.4 + tile OpenStreetMap; font Plus Jakarta Sans dan DM Serif Display dari Google Fonts (fallback ke font sistem bila offline).
- Aplikasi web BOTOL ARUS ada di `server/public/app/` dan dilayani di `/app/` oleh server yang sama (direktori dipetakan ke `index.html`). Klien ini memakai WebCrypto untuk menyegel bundle dengan format kabel yang sama seperti Android, lalu mengunggahnya ke `/api/v1/bundles`; antrean dan identitas disimpan di `localStorage`. Lihat `docs/UI-WEB.md`.
- Moderasi: otomatis untuk laporan bersih; antrean manual dilindungi `Authorization: Bearer <ADMIN_TOKEN>`.

## 7. Pilihan desain dan kompromi

- **AES-256-GCM, bukan XChaCha20-Poly1305.** Cetak biru mengizinkan keduanya. AES-GCM tersedia native di JCA (Android dan Node) sehingga tidak memerlukan implementasi nonce 24 byte khusus. Nonce 12 byte acak per bundle aman karena kunci diturunkan dari pasangan X25519 ephemeral per bundle.
- **Header imutable ditandatangani; state routing tidak.** Diperlukan agar relay dapat melakukan spray tanpa kunci pengirim. Validasi rentang dan katalog mencegah nilai ekstrem.
- **Bloom filter di setiap sesi, bukan daftar penuh.** Negosiasi tetap kecil dan tidak membocorkan semua ID ke peer yang tidak lolos handshake.
- **Foreground service `connectedDevice`.** Memberi tahu pengguna bahwa perangkat menjadi kurir pasif dan menjaga proses tetap hidup saat layar mati, tanpa meminta pengecualian baterai.
- **Simulator hop.** Untuk demo satu perangkat, `simulateRelayHop` hanya mengubah state lokal secara eksplisit berlabel "Simulasi"; ia tidak mengklaim ada peer nyata.
