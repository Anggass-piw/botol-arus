# Laporan Pengujian

Tanggal pengujian: 21–22 Desember 2026. Lingkungan: Linux x86_64, Node.js v24.22.1, OpenJDK 17.0.21, Android SDK Platform 35, Build-Tools 35.0.0, Gradle 8.9, Kotlin 2.0.21, AGP 8.7.3.

## 1. Ringkasan hasil

| Pemeriksaan | Hasil | Bukti |
|---|---|---|
| Pengujian server (`node --test tests/*.test.js`) | **12 lulus, 0 gagal, 0 dilewati** (diulang 22 Des setelah perubahan penyajian statis) | Keluaran terminal; laporan ini |
| Unit test Android (`./gradlew testDebugUnitTest`) | **18 lulus, 0 gagal** | `BundleFactoryTest` 8, `CryptoBoxTest` 4, `TransportPolicyTest` 6 |
| Build APK debug (`./gradlew assembleDebug`) | **BUILD SUCCESSFUL** (dibangun ulang 22 Des dengan ikon baru) | `prebuilt/botol-arus-v1.0.0-debug.apk`, SHA-256 di berkas `.sha256` |
| Dashboard di browser (Chromium via preview) | **Lulus pemeriksaan visual dan fungsional terbatas** | `docs/dashboard-preview.png`, `docs/moderation-preview.png` |
| Aplikasi web `/app/` di browser (Chromium via preview) | **Lulus**: tata letak 360/390/409 px, segel + unggah laporan & pesan pribadi ke server | `docs/app-*.png`, bagian 6 |
| Aplikasi Android di HP/emulator | **Belum dijalankan** | Hanya build + unit test JVM |
| Transfer BLE + Wi-Fi Direct pada dua HP fisik | **Belum diuji** | Perlu perangkat nyata |

## 2. Pengujian server

Perintah:

```bash
cd server
npm test
```

Cakupan `tests/server.test.js`:
1. `/meta` dan `/health` mengumumkan kunci server yang benar; katalog koridor > 30.
2. Laporan publik sah → `201 accepted`, terbit; unggahan ulang → `200 duplicate`, `duplicate_count=1`; jarak dan jumlah hop dihitung.
3. Field bertanda tangan diubah → `422 invalid_signature`.
4. Ciphertext diganti dan ditandatangani ulang → header lolos tetapi `422 decrypt_failed` (AEAD).
5. TTL kedaluwarsa → `bundle_expired`; PoW salah → `invalid_proof_of_work`.
6. Laporan bertanda → `pending_review`, tidak muncul di `/reports`; tanpa token → `401`; dengan token admin → terbit.
7. Pesan pribadi → disimpan tanpa dekripsi server; muncul di inbox; ACK → inbox kosong.
8. Rate limit 2/jam → unggahan ketiga `429 rate_limit_exceeded`.
9. Statistik menghitung bundle, duplikat, terbit, antrean.

Cakupan `tests/interop.test.js`:
1. Bundle publik yang dibuat `BundleFactoryTest` Kotlin (file `android/app/build/interop/kotlin_bundle.json`) lolos `verifyBundle` Node dan berhasil didekripsi serta dinormalisasi sebagai laporan.
2. Kunci publik turunan dari kunci privat dev cocok dengan kunci di `/meta`.
3. Pasangan X25519 acak selalu 32 byte.

Catatan: pengujian interoperabilitas pertama memakai fixture terbaru hasil Gradle test bila ada; jika belum ada, ia memakai salinan yang ikut di paket (`server/tests/fixtures/kotlin_bundle.json`). Waktu verifikasi diset ke `created_at + 30` agar fixture tidak kedaluwarsa seiring kalender.

## 3. Pengujian Android (JVM)

Perintah:

```bash
cd android
./gradlew testDebugUnitTest
```

### `CryptoBoxTest` (4)
- X25519: shared secret dua arah sama.
- HKDF-SHA256 cocok dengan RFC 5869 Test Case 1.
- AES-256-GCM: round-trip, deteksi bit ciphertext berubah, deteksi AAD salah.
- Ed25519: verifikasi benar, pesan berubah gagal, tanda tangan berubah gagal.

### `BundleFactoryTest` (8)
- Bundle publik tersegel dengan kunci server, `recipient_hash` server, PoW 4 nol, ukuran ciphertext = payload + 16, semua field wajib ada.
- Bundle pribadi: hanya kunci privat penerima yang bisa mendekripsi; kunci lain gagal; `pow` kosong.
- Modifikasi `priority_tier` → `invalid_signature`.
- Bundle kedaluwarsa dan PoW palsu ditolak.
- Menambah hop dan mengubah `copy_quota` tidak memutus tanda tangan.
- Kode penerima `BA1…` round-trip, tahan spasi/baris baru, menolak kode tidak valid.
- Mendekripsi dan memverifikasi fixture buatan Node (`node_bundles_fixture.json`): satu laporan publik dan satu pesan pribadi.
- Menulis fixture Kotlin untuk diuji Node.

> Pengujian sempat menemukan bug nyata: decoder kode botol membuang karakter `-` yang sah di Base64URL. Bug diperbaiki di `IdentityCodec.decodeRecipientCode` dan seluruh 18 test lulus setelahnya.

### `TransportPolicyTest` (6)
- Bloom filter: 80 anggota dikenali; false positive < 30 dari 1000 non-anggota; round-trip Base64.
- Binary Spray-and-Wait: `8→(4,4)`, `7→(3,4)`, `4→(2,2)`, `3→(1,2)`, `2→(1,1)`; jumlah kekal.
- Node `L=1` tidak menawarkan bundle.
- Bundle yang sudah ada di Bloom peer atau kedaluwarsa tidak ditawarkan.
- Urutan prioritas lalu TTL; maksimal 4 kandidat; koridor ditambahkan ke `hop_log`.
- Dua node bertukar lewat socket loopback nyata: Group Owner mengirim, client membaca lalu membalas; client menerima bundle A dengan kuota 4 dan hop `jepara`; owner menerima bundle B dengan kuota 2 dan hop `surabaya`.

## 4. Build APK

```bash
cd android
./gradlew assembleDebug
```

Hasil: `BUILD SUCCESSFUL`; `app/build/outputs/apk/debug/app-debug.apk` ±13 MB, disalin ke `prebuilt/botol-arus-v1.0.0-debug.apk`.

Yang diverifikasi oleh build: kompilasi Kotlin, resource Android (ikon adaptive + legacy, manifest, izin, foreground service), dexing, pengemasan APK. **Tidak** memverifikasi perilaku runtime.

## 5. Verifikasi dashboard di browser

Server dijalankan di port preview (3001) dengan database yang sudah diisi `npm run seed`. Browser Chromium (lebar 1024 px) membuka dashboard.

Hasil yang diamati:
- Judul halaman: `GAMARASA · Peta Estafet Nusantara BOTOL ARUS`.
- Statistik: 9 bundle diterima, 6 laporan terbit, 1 salinan ganda dicegah, 1 menunggu moderasi.
- 6 kartu laporan tampil; filter kategori tersedia.
- Leaflet termuat; 15 tile OpenStreetMap berhasil dimuat (`naturalWidth=256`, 0 gagal); polyline dan marker rute tampil.
- Tidak ada error konsol. Satu pesan verbose DOM tentang form password tanpa username (dari input token admin) muncul; ini tidak memengaruhi fungsi.
- Modal **Moderasi** dibuka, token pengembangan dimasukkan, antrean menampilkan 1 item: "Info lowongan online terpercaya" dengan alasan `judi_online` dan `pinjol_penipuan`. Tombol **Terbitkan** dan **Tolak** tersedia. Tidak ada laporan yang diterbitkan/ditolak saat pengujian agar data demo tetap utuh.
- Tangkapan layar: `docs/dashboard-preview.png` (halaman penuh) dan `docs/moderation-preview.png` (modal).

Catatan: tile OpenStreetMap dan font Google memerlukan internet. Tanpa internet, peta menampilkan pesan fallback dan daftar laporan tetap dapat dibaca.

## 6. Verifikasi aplikasi web `/app/` (redesign UI)

Server dijalankan di port 3001 dengan database berisi data seed. Browser Chromium (lebar viewport 409 px) membuka `/app/`.

**Tata letak dan aksesibilitas**
- `/app/`, `/app` (tanpa garis miring), dan `/app/index.html` semuanya melayani aplikasi; `/` tetap melayani dashboard lama.
- Di dalam iframe 360×800 px (Peta, Buat Botol, Profil) dan 390×800 px (Profil): `scrollWidth` 345 px ≤ 360 px, tidak ada elemen yang melewati tepi; `documentElement.scrollWidth - clientWidth = 0` di 409 px. Lebar dock 329–351 px; label terlebar "Buat Botol" 50 px.
- Tidak ada error konsol di `/app/` (satu pesan verbose DOM tentang form password berasal dari dashboard lama).
- Peta: 7 laporan (6 seed + 1 laporan uji web), Leaflet + tile OpenStreetMap termuat, filter kategori dan kartu laporan tampil.
- Fokus keyboard terlihat pada kontrol (`:focus-visible`); judul tampilan tidak menampilkan cincin setelah pindah tab.

**Segel & unggah nyata dari browser (WebCrypto)**
- Laporan publik "Uji botol dari klien web": disegel di browser (X25519 + HKDF-SHA256 + AES-256-GCM, Ed25519, PoW `1vx7`), masuk Antrean; pil berubah menjadi `Siaga • 1`, badge amber muncul di tab Antrean. Setelah **Unggah sekarang**: server membalas `201 accepted` dan laporan terbit (`Terkirim dan terbit di peta GAMARASA.`), statistik server 10 bundle / 7 laporan, antrean kosong, pil kembali `Siaga`.
- Pesan pribadi "Kabar dari kapal": disegel ke kode `BA1…` milik identitas sendiri; `pow` kosong, `hop_log` berisi `kep-seribu`, tanda tangan ada. Setelah unggah: toast `Botol pribadi tersimpan di gateway GAMARASA.`, `private_holding` naik dari 1 menjadi 2, antrean kosong. Ini membuktikan format kabel browser → server cocok untuk kedua kanal.
- Identitas X25519 + Ed25519 dibuat sekali di browser dan disimpan di `localStorage`; kode botol tampil di Profil dan dapat disalin.
- Mode Berlayar: pil berubah menjadi `Relay Aktif` (`data-state="active"`), tombol menjadi "Hentikan Mode Berlayar", tersimpan setelah muat ulang.
- Sheet info menampilkan data nyata: gateway terhubung, 11 bundle, 7 terbit, 1 menunggu moderasi, antrean 0 botol, fingerprint kunci server, protokol v1.
- Radar: blip gateway mengikuti status server; sakelar contoh kapal menambah 3 node berlabel simulasi.

**Ikon & build**
- Ikon PNG dibuat dari SVG mark: ukuran 1024/512/192/96/48, bulat 1024/512/192, foreground 432; sudut transparan diverifikasi, foreground berada dalam zona aman (bbox 135–295 × 111–327 pada kanvas 432).
- `./gradlew :app:assembleDebug --offline` → **BUILD SUCCESSFUL** (31 dtk); APK memuat `res/drawable/ic_launcher_background.xml`, `res/drawable-nodpi/ic_launcher_foreground.png`, dan mipmap baru. APK disalin ke `prebuilt/` dengan SHA-256 baru.
- `node --test tests/*.test.js` → **12 lulus, 0 gagal** setelah perubahan penyajian direktori statis.
- Tangkapan layar: `docs/app-peta.png`, `app-buat.png`, `app-antrean.png`, `app-radar.png`, `app-profil.png`, `app-info.png`.

**Catatan jujur**
- Tema gelap (`prefers-color-scheme: dark`) ditulis dengan token terpisah, tetapi **belum diverifikasi visual** di browser.
- Hanya Chromium yang diuji. X25519/Ed25519 WebCrypto belum tentu ada di semua browser; bila tidak ada, aplikasi menampilkan pesan dan menonaktifkan tombol segel.
- Mode berlayar dan Radar di web adalah status UI/simulasi; BLE dan Wi-Fi Direct tetap hanya di aplikasi Android. Layar Compose native Android (Kirim/Estafet/Kendali) tidak diubah pada redesign ini; hanya ikon peluncur yang diperbarui.
- Antrean dan identitas web tersimpan tanpa enkripsi di `localStorage` (demo). Untuk produksi, gunakan backend/penyimpanan aman.

## 7. Yang belum diuji

1. Menjalankan APK di emulator atau HP: alur UI nyata, izin runtime, foreground service, notifikasi.
2. Android Keystore pada perangkat: pembungkusan dan pembukaan identitas.
3. Rekaman suara Opus/AAC dan pemutaran ulang di perangkat.
4. Pemilihan foto, kompresi WebP, dan tampilan gambar di inbox.
5. BLE advertise + scan bersamaan pada perangkat nyata.
6. Wi-Fi Direct: pembentukan grup, pertukaran socket, penolakan peer non-BOTOL ARUS.
7. Gateway dari perangkat ke server melalui `10.0.2.2` atau IP LAN.
8. Pengujian beban, daya tahan baterai, dan skenario laut nyata.
9. Tampilan tema gelap aplikasi web di browser.
10. Aplikasi web di Firefox/Safari atau browser tanpa X25519/Ed25519 WebCrypto.

Item 1–7 adalah langkah verifikasi berikutnya sebelum demo lapangan; jangan menyatakan sudah teruji di perangkat sampai langkah tersebut dijalankan.
