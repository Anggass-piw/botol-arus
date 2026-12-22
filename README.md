<p align="center">
  <img src="assets/icon/icon-192.png" width="132" alt="Ikon BOTOL ARUS">
</p>

<h1 align="center">BOTOL ARUS</h1>
<p align="center"><strong>Lapisan komunikasi asinkron toleran tunda untuk pulau tanpa sinyal.</strong><br>
DTN Store–Carry–Forward · Binary Spray-and-Wait · Zero-Knowledge Relay · Backend GAMARASA</p>

<table>
<tr>
<td><img src="docs/app-peta.png" width="230" alt="Aplikasi BOTOL ARUS — Peta"></td>
<td><img src="docs/app-buat.png" width="230" alt="Aplikasi BOTOL ARUS — Buat Botol"></td>
<td><img src="docs/app-antrean.png" width="230" alt="Aplikasi BOTOL ARUS — Antrean"></td>
<td><img src="docs/app-radar.png" width="230" alt="Aplikasi BOTOL ARUS — Radar"></td>
</tr>
</table>

> Aplikasi web BOTOL ARUS di `/app/`: top bar kaca, dock mengambang 5 tab (Peta, Antrean, Buat Botol, Radar, Profil), peta estafet hidup, dan antrean botol yang benar-benar tersegel di browser. Tangkapan layar diambil dari server dengan data seed. Detail sistem desain: [docs/UI-WEB.md](docs/UI-WEB.md).

## Status proyek

Purwarupa portofolio, belum untuk pemakaian nyata.

- BLE dan Wi-Fi Direct belum diuji pada ponsel fisik.
- Tampilan Android terbaru (5 menu, mengikuti versi web) belum di-compile. Peta dan radar Android masih disederhanakan.
- Tangkapan layar di atas adalah aplikasi web dengan data contoh.
- Kunci server tidak disertakan. Buat sendiri dengan `node server/scripts/generate-keys.js`, lalu cocokkan kunci publiknya di aplikasi.

## 1. Isi paket

| Bagian | Lokasi | Keterangan |
|---|---|---|
| Aplikasi Android | `android/` | Kotlin + Jetpack Compose, minSdk 26, targetSdk 35. Modul DTN, kriptografi, BLE, Wi-Fi Direct, gateway, media, UI. |
| Server GAMARASA | `server/` | Node.js murni tanpa dependensi npm (Node ≥ 22.5 untuk `node:sqlite`). API bundel, deduplikasi, moderasi, peta publik. |
| Dashboard publik | `server/public/` | Peta Estafet Nusantara (Leaflet + OpenStreetMap), daftar laporan, panel moderasi relawan. Tetap utuh; hanya ikon dan tautan "Buka aplikasi" yang ditambahkan. |
| Aplikasi web BOTOL ARUS | `server/public/app/` | Klien mobile-first di `/app/`: Peta, Antrean, Buat Botol, Radar, Profil. Logo SVG inline, dock mengambang, enkripsi + antrean di browser. |
| Logo & ikon | `assets/brand/`, `assets/icon/` | Mark SVG (botol + gelombang + 3 titik relay), foreground adaptive icon, PNG 48–1024, ikon bulat. Salinan Android ada di `android/app/src/main/res/`. |
| Dokumentasi | `docs/` | Arsitektur, anatomi botol, keamanan, API, UI web, laporan pengujian, tangkapan layar. |
| Pengujian | `android/app/src/test/`, `server/tests/` | 18 unit test Android + 12 pengujian server, termasuk interoperabilitas kriptografi Kotlin ↔ Node. |

## 2. Jalankan cepat (server + dashboard)

Butuh **Node.js 22.5 atau lebih baru**. Tidak perlu `npm install` karena server memakai modul bawaan Node.

```bash
cd server
npm start            # http://localhost:8787
```

Di terminal lain, isi data demo:

```bash
cd server
npm run seed         # 6 laporan terbit, 1 antrean moderasi, 1 duplikat, 2 pesan pribadi
```

Buka `http://localhost:8787` untuk dashboard publik GAMARASA, atau `http://localhost:8787/app/` untuk **aplikasi BOTOL ARUS**. Token admin pengembangan untuk panel **Moderasi**: `gamarsa-dev-admin`.

### Aplikasi web BOTOL ARUS (`/app/`)

Tampilan baru yang mobile-first, dengan palet maritime minimal: navy `#0B192C`, teal `#14B8A6`/`#2DD4BF`, aksen amber `#F59E0B`, permukaan slate lembut, kaca buram, dan garis rambut 1 px. Tema gelap mengikuti `prefers-color-scheme`.

- **Logo mark SVG inline** (`logo.js`): botol geometris + gelombang laut + tiga titik relay yang terhubung, gradien diagonal navy→teal. Satu komponen untuk 24 px di top bar sampai 512 px sebagai ikon aplikasi. Sumber: `assets/brand/botol-arus-mark.svg`.
- **Top bar kaca**: logo + wordmark "BOTOL ARUS", pil status relay (`Relay Aktif`, `Siaga • N`, `Offline • N`), tombol lonceng yang membuka sheet info jaringan.
- **Dock mengambang**: Peta · Antrean (titik badge) · **Buat Botol** (tombol bulat terangkat, gradien teal, glow) · Radar · Profil. Indikator aktif meluncur, umpan balik tekan, label 10–11 px, aman untuk layar 360 px dan `env(safe-area-inset-bottom)`.
- **Peta**: Leaflet + OpenStreetMap, garis estafet teal, rute aktif amber, filter kategori, kartu laporan dengan hop.
- **Antrean**: botol yang disegel di browser menunggu di sini, lalu diunggah ke `POST /api/v1/bundles` dengan tombol **Unggah sekarang**.
- **Buat Botol**: kanal Pribadi / Laporan / Alert, kategori, kode penerima `BA1…`, prioritas, koridor asal, indikator 500 KB, estimasi sampai. Penyegelan memakai WebCrypto di browser dengan format kabel yang sama seperti Android: X25519 + HKDF-SHA256 + AES-256-GCM, Ed25519, dan mini PoW 4 nol untuk kanal publik.
- **Radar**: piringan radar dengan sapuan; node gateway mengikuti status server nyata. Tombol "Tampilkan contoh kapal" adalah simulasi UI berlabel — browser tidak dapat memindai BLE.
- **Profil**: nama panggilan, identitas X25519 + Ed25519 lokal dengan kode botol `BA1…`, Mode Berlayar, slider TTL/cache/baterai, sakelar unggah seluler, info server.

```bash
cd server
npm start
# buka http://localhost:8787/app/
```

Aksesibilitas: tautan lewati ke konten, `aria-label`/`aria-pressed`/`aria-checked`/`aria-current`, fokus `:focus-visible`, dialog native, `role="status"` untuk pil relay dan toast, serta `prefers-reduced-motion`. Detail: [docs/UI-WEB.md](docs/UI-WEB.md).

> Catatan: mode berlayar di web hanya mengatur status relay; BLE dan Wi-Fi Direct tetap berjalan di aplikasi Android. Layar Compose native Android (Kirim/Estafet/Kendali) tidak diubah pada redesign ini — hanya ikon peluncur Android yang diperbarui dari mark yang sama.

Konfigurasi opsional ada di `server/.env.example` (`PORT`, `DB_PATH`, `ADMIN_TOKEN`, `SERVER_PRIVATE_KEY`, `RATE_LIMIT_PER_HOUR`). Database default: `server/data/botol-arus.sqlite` (dibuat otomatis).

## 3. Jalankan aplikasi Android

### Dari Android Studio
1. Buka folder `android/` (JDK 17, Android SDK 35).
2. Sinkronkan Gradle, lalu jalankan konfigurasi `app` pada emulator atau HP.

### Dari terminal
```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Alamat server di aplikasi
- **Emulator**: default `http://10.0.2.2:8787` sudah mengarah ke komputer host.
- **HP fisik**: di tab **Kendali → Server GAMARASA**, ganti URL ke `http://<IP-LAN-komputer>:8787`; HP dan komputer harus satu jaringan, dan firewall mengizinkan port 8787.
- **Produksi**: gunakan URL `https://…`. Build ini mengizinkan HTTP cleartext hanya untuk kemudahan pengembangan lokal.

### Alur demo satu emulator (tanpa dua HP)
1. Jalankan server dan `npm run seed`.
2. Pasang APK. Di tab **Kendali**, izinkan Bluetooth, Wi-Fi Direct, dan notifikasi.
3. Pastikan **URL server** benar. Atur **Koridor asal (tempat botol baru dibuat)** (misal `Kepulauan Seribu`) dan **Koridor saat ini (posisi kapalmu)** (misal `Pelabuhan Jakarta`). Koridor saat ini adalah tempat botol akan diunggah.
4. Di tab **Kirim**, pilih **Laporan** atau **Alert**, isi judul dan cerita, lalu tekan **Segel & Kirim Laporan** (untuk kanal **Pribadi**, tombolnya **Segel & Titipkan Botol**). Aplikasi menghitung mini proof-of-work dan membuat bundle dengan `L=8`.
5. Tab **Estafet** langsung menampilkan kartu botol dengan peta skematis dan jatah `L=8`.
6. Untuk meniru perjalanan laut sebelum unggah: di **Kendali → ALAT DEMO · EMULATOR SATU PERANGKAT**, tekan **Simulasi 1 hop estafet**. Jatah menjadi `L=4` dan satu koridor transit ditambahkan. Tekan sekali lagi untuk `L=2`, lalu `L=1`.
7. Tekan **Sinkron** di tab **Estafet** (atau aktifkan **Mulai Mode Berlayar** dengan Wi-Fi menyala). Gateway mengunggah bundle, menerima ACK, menghapus ciphertext dari cache, dan laporan muncul di dashboard GAMARASA.
8. Di **Kendali**, tombol **Salin** pada **Kode botolmu** menghasilkan kode `BA1…`. Kode ini bisa dipakai pengirim lain untuk mengirim **Pribadi** kepadamu. Pesan pribadi diambil gateway dari `/inbox`, didekripsi lokal, lalu tampil di bagian **Botol untukmu**.
9. Jika emulator memakai jaringan seluler, aktifkan **Izinkan unggah via kuota seluler** di **Kendali**.

> Catatan: jika `Koridor saat ini` sama dengan koridor terakhir di hop log, gateway tidak menambah hop baru. Ubah dulu ke pelabuhan transit agar rute bertambah.

### Uji dua HP (belum diuji di perangkat fisik dalam paket ini)
1. Pasang APK di dua HP Android, nyalakan Bluetooth dan Wi-Fi, lalu isi URL server yang sama.
2. Di kedua HP, buka **Kendali → Mulai Mode Berlayar**.
3. Di HP A, buat botol. Dekatkan kedua HP selama beberapa menit. BLE mendeteksi beacon; Wi-Fi Direct mencoba membuka kanal; Bloom filter dinegosiasikan; HP A menyerahkan separuh jatah (`L=8 → 4`) dan HP B menyimpan amplop terenkripsi dengan `L=4`.
4. Ulangi dengan HP ketiga untuk melihat `4 → 2 → 1`. Node dengan `L=1` masuk mode tunggu dan tidak menyalin lagi.
5. Saat salah satu HP mendapat internet, gateway mengunggah dan server melakukan deduplikasi berdasarkan `bundle_id`.

> **Kejujuran teknis:** alur BLE + Wi-Fi Direct sudah dikompilasi di APK, tetapi belum diuji pada dua perangkat fisik di lingkungan pembuatan paket ini. Perangkat juga bisa melihat kandidat Wi-Fi Direct lain yang bukan pengguna aplikasi; handshake `BOTOLARUS/1` menolaknya dan grup dilepas. Lihat bagian 8 untuk batasan.

## 4. Arsitektur: empat lapisan node

| Lapisan | Peran | Implementasi utama |
|---|---|---|
| **Origin Node** | Warga/pelajar di pulau blank spot membuat botol | `ui/screens/ComposeScreen.kt`, `dtn/DtnEngine.kt` (`submitBundle`), `core/BundleFactory.kt`, `core/PayloadBuilder.kt`, `media/MediaCompressor.kt`, `media/AudioRecorder.kt` |
| **Data Mule / Relay** | Penumpang kapal, ABK, pelajar perantau menyimpan dan membawa amplop terenkripsi tanpa bisa membaca | `dtn/DtnEngine.kt` (`startSailing`, `handleSocket`, `enforcePolicies`), `transport/BlePresence.kt`, `transport/WifiDirectTransport.kt`, `transport/ExchangeProtocol.kt`, `transport/BloomFilter.kt`, `data/BotolDatabase.kt` |
| **Gateway Node** | Perangkat yang mendapat sinyal stabil mengunggah otomatis | `dtn/GatewayUploader.kt`, `service/SailingService.kt` (foreground service) |
| **Backend & Publik GAMARASA** | Deduplikasi, verifikasi, moderasi, peta estafet | `server/src/app.js`, `server/src/bundle.js`, `server/src/store.js`, `server/src/moderation.js`, `server/public/` |

Detail lengkap: [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md).

## 5. Modul di dalam HP

1. **Presentation & Empathy Layer**
   - **Kirim**: pemilih kanal (Pribadi / Laporan / Alert), kategori, prioritas P1–P3, teks, pesan suara Opus maks. 20 detik (fallback AAC), foto WebP ≤ 340 KB, indikator ukuran terhadap batas 500 KB, estimasi waktu sampai.
   - **Estafet**: peta skematis koridor, chip hop, jatah salinan `L`, sisa TTL, status unggah, kotak masuk pribadi, dan umpan laporan publik.
   - **Kendali**: batas cache 10–200 MB, ambang baterai 10–50%, TTL 7–14 hari, izin unggah Wi-Fi saja atau seluler, koridor asal/saat ini, URL server, identitas dan kode botol.
2. **DTN Routing & Buffer Manager** — antrean prioritas P1→P2→P3, Binary Spray-and-Wait, deduplikasi lokal, garbage collection TTL, drop policy saat baterai rendah/kuota penuh.
3. **Opportunistic Discovery & Transport** — BLE beacon + scan untuk kehadiran; Wi-Fi Direct dinyalakan sesaat setelah beacon terdeteksi; frame `HELLO → OFFER → WANT → BUNDLE → DONE`.
4. **Cryptographic & Trust Layer** — X25519 + HKDF-SHA256 + AES-256-GCM, Ed25519, PoW, pinning kunci publik server, pembungkusan identitas dengan Android Keystore.

## 6. Anatomi botol (ringkas)

| Field | Isi | Ditandatangani? |
|---|---|---|
| `v`, `bundle_id` | versi protokol, SHA-256 unik untuk deduplikasi | ya |
| `channel_type` | `PRIVATE`, `PUBLIC_REPORT`, `ALERT` | ya |
| `priority_tier` | 1–3; `ALERT` wajib 1 | ya |
| `ttl_expiry`, `created_at` | masa hidup 7–14 hari | ya |
| `recipient_hash` | hash pseudonim penerima atau kanal server | ya |
| `payload_alg`, `ephemeral_public_key`, `nonce`, `ciphertext`, `payload_size` | amplop AEAD; payload ≤ 500 KiB | ya |
| `signer_public_key`, `signature` | kunci verifikasi Ed25519 + tanda tangan | ya |
| `pow` | mini proof-of-work untuk kanal publik (4 digit heksadesimal nol) | ya |
| `copy_quota` | sisa jatah salinan milik node saat ini | tidak (state routing) |
| `hop_log` | daftar `{corridor, ts}` koridor kasar | tidak (state routing) |

**Mengapa `copy_quota` dan `hop_log` tidak ditandatangani?** Karena relay harus dapat membelah kuota dan menambahkan koridor tanpa memegang kunci pengirim. Keduanya adalah state routing yang divalidasi ulang (rentang 1–64 dan maksimal 24 hop dari katalog). Semua field yang menentukan identitas, kebijakan, dan isi pesan tetap diautentikasi.

Detail kanonik, AAD, dan contoh JSON: [docs/ANATOMI-BOTOL.md](docs/ANATOMI-BOTOL.md).

## 7. Enam tahap end-to-end

1. **Origin** — payload JSON (teks + media terkompresi) dienkripsi, diberi `L=8`, TTL, PoW bila publik, lalu ditandatangani.
2. **Discovery** — BLE menemukan beacon; Wi-Fi Direct memindai peer; kedua node bertukar Bloom filter 8192 bit berisi `bundle_id` yang sudah dimiliki.
3. **Spray** — Binary Spray-and-Wait: pengirim dengan `L>1` menawarkan bundle yang tidak ada di Bloom peer; `L` dibelah menjadi `floor(L/2)` untuk pengirim dan `ceil(L/2)` untuk penerima. Total salinan di laut dibatasi 8.
4. **Wait / Carry** — node dengan `L=1` tidak menyalin lagi. Jika baterai < ambang atau cache > kuota, relay dijeda; P3 lalu P2 dibuang lebih dulu, P1 paling akhir. TTL habis → baris dihapus otomatis.
5. **Gateway** — perangkat dengan internet (sesuai preferensi Wi-Fi/seluler) mengunggah via HTTPS/TLS atau HTTP lokal. Server membalas ACK; perangkat menghapus ciphertext dan menyisakan jejak hop.
6. **Impact** — server memverifikasi tanda tangan, `bundle_id`, TTL, PoW, dan AEAD; duplikat di-ACK tanpa diproses ulang; laporan publik didekripsi, dimoderasi, lalu tampil di peta. Penerima pribadi mengambil dan mendekripsi sendiri pesannya.

## 8. Keamanan, keterbatasan, dan kesiapan diuji juri

**Yang sudah kuat**
- Relay tidak dapat membaca isi pesan: payload selalu terenkripsi AEAD untuk penerima atau server. Data mule tidak memegang kunci privat yang sesuai.
- Modifikasi header atau ciphertext oleh relay menyebabkan verifikasi `bundle_id`, PoW, atau tanda tangan Ed25519 gagal.
- Server tidak dapat membaca pesan pribadi; ia hanya menyimpan amplop sampai penerima mengambilnya.
- Kunci publik server di-pin di aplikasi; jika `/meta` mengumumkan kunci berbeda, gateway membatalkan unggahan.
- Server membatasi laju per kunci pengirim, ukuran payload, panjang hop log, dan katalog koridor. Laporan publik memerlukan PoW.
- Identitas lokal (X25519 + Ed25519) dibungkus AES-256-GCM dengan kunci Android Keystore yang tidak dapat diekspor.

**Yang harus jujur disebut**
- **Cold-start:** skema pilot yang masuk akal adalah satu koridor pelayaran, bermitra dengan komunitas pelajar perantau, relawan kampus, atau kru kapal perintis sebagai seed mule. Aplikasi belum punya pengguna.
- **Keterbatasan OS & baterai:** di Android, mode berlayar memakai foreground service tipe `connectedDevice` ringan; pemindaian tetap bergantung pada kebijakan Doze dan vendor. Di iOS, pemindaian BLE latar belakang dibatasi sistem; aplikasi ini hanya menargetkan Android, dan esai dapat menyebut iOS optimal saat layar terbuka.
- **Bukan pengganti radio maritim/satelit:** untuk kapal karam atau darurat real-time, jalur utama tetap radio maritim dan satelit. BOTOL ARUS adalah pelengkap asinkron.
- **Belum diuji di perangkat fisik:** BLE, Wi-Fi Direct, foreground service, kamera/mikrofon, dan Android Keystore sudah dikompilasi serta ditinjau, tetapi belum dijalankan pada HP/emulator dalam lingkungan ini. Uji dua HP adalah langkah verifikasi berikutnya.
- **Kandidat peer Wi-Fi Direct:** Wi-Fi Direct tidak menyediakan nama aplikasi saat pemindaian, sehingga aplikasi mencoba kandidat lalu menolak peer non-BOTOL ARUS lewat magic handshake. Ini bisa terasa lambat di area ramai perangkat.
- **Metadata & kepercayaan:** ukuran, waktu, dan koridor kasar masih terlihat oleh relay (sesuai desain). `hop_log` dapat dipalsukan relay karena tidak ditandatangani per hop; ini memengaruhi tampilan rute, bukan keaslian isi. Belum ada reputasi/Sybil resistance selain rate limit dan PoW. Penerima pribadi belum memiliki verifikasi out-of-band wajib untuk kunci pengirim.
- **Kunci pengembangan:** `server/keys/server-key.json` dan `BuildConfig.SERVER_PUBLIC_KEY` adalah pasangan kunci demo yang ikut di paket. Ganti sebelum produksi (lihat bagian 9).

Detail ancaman dan mitigasi: [docs/KEAMANAN.md](docs/KEAMANAN.md).

## 9. Mengganti kunci server

```bash
cd server
node scripts/generate-keys.js --force
```

Salin `public_key_b64` ke `android/app/build.gradle.kts`:

```kotlin
buildConfigField("String", "SERVER_PUBLIC_KEY", "\"<public_key_b64-baru>\"")
```

Lalu ubah `serverPublicKey` di `BundleFactoryTest.kt` dan nilai yang diharapkan di `server/tests/interop.test.js`, buat ulang fixture (`node server/scripts/make-fixtures.js`), dan bangun ulang APK. Jangan pernah memakai kunci privat produksi di repositori.

## 10. Pengujian

| Pemeriksaan | Perintah | Hasil |
|---|---|---|
| Server | `cd server && npm test` | **12 lulus, 0 gagal** (9 API + 3 interoperabilitas) |
| Android unit test | `cd android && ./gradlew testDebugUnitTest` | **18 lulus, 0 gagal** |
| Build APK | `cd android && ./gradlew assembleDebug` | **BUILD SUCCESSFUL**, APK debug ±13 MB |
| Dashboard di browser | dibuka di 1024 px dengan data seed | 6 kartu laporan, 15 tile peta termuat, tanpa error konsol; modal moderasi menampilkan 1 laporan bertanda |
| Aplikasi web `/app/` di browser | Chromium via preview, 409 px + iframe 360/390 px | **lulus**: tanpa luapan horizontal, tanpa error konsol; laporan publik dan pesan pribadi disegel di browser lalu diterima server; ikon & APK dibangun ulang |
| Aplikasi di HP/emulator | — | **belum dijalankan**; hanya build + unit test |

Rincian: [docs/PENGUJIAN.md](docs/PENGUJIAN.md).

## 11. Struktur folder

```text
botol-arus/
├── README.md
├── assets/
│   ├── brand/                    # sumber SVG: mark penuh + foreground adaptive icon
│   └── icon/                     # ikon PNG (1024, 512, 192, 96, 48, bulat, foreground)
├── docs/                         # arsitektur, anatomi, keamanan, API, UI web, pengujian, tangkapan layar
├── server/
│   ├── package.json              # tanpa dependensi eksternal
│   ├── src/                      # app.js, bundle.js, crypto.js, store.js, moderation.js, corridors.js
│   ├── public/                   # dashboard GAMARASA (/) + aplikasi web BOTOL ARUS (/app/)
│   ├── scripts/                  # seed.js, demo-client.js, generate-keys.js, make-fixtures.js
│   ├── keys/server-key.json      # KUNCI DEMO — ganti untuk produksi
│   └── tests/                    # server.test.js, interop.test.js
└── android/
    ├── app/src/main/java/id/botolarus/app/
    │   ├── core/                 # protokol, kripto, bundle, payload, identitas, koridor
    │   ├── data/                 # SQLite cache, SecureStore (Keystore), pengaturan
    │   ├── dtn/                  # DtnEngine, GatewayUploader
    │   ├── transport/            # BLE, Wi-Fi Direct, ExchangeProtocol, BloomFilter
    │   ├── media/                # AudioRecorder (Opus/AAC), MediaCompressor (WebP)
    │   ├── service/              # SailingService
    │   └── ui/                   # tema, komponen, tiga layar
    └── app/src/test/             # unit test + fixture Node
```

## 12. Dokumen lain

- [Arsitektur sistem](docs/ARSITEKTUR.md)
- [Anatomi botol & spesifikasi protokol](docs/ANATOMI-BOTOL.md)
- [Model keamanan](docs/KEAMANAN.md)
- [Referensi API](docs/API.md)
- [UI web & sistem desain](docs/UI-WEB.md)
- [Laporan pengujian](docs/PENGUJIAN.md)
