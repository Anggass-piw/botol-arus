# Model Keamanan BOTOL ARUS

## 1. Aset yang dilindungi

1. Isi pesan pribadi (teks, suara, foto).
2. Identitas pengirim dan penerima asli.
3. Lokasi presisi pengguna.
4. Kunci privat identitas perangkat (X25519 dan Ed25519).
5. Integritas laporan publik yang terbit di GAMARASA.

## 2. Siapa melihat apa

| Pihak | Bisa melihat | Tidak bisa melihat |
|---|---|---|
| Data mule / relay | `bundle_id`, kanal, prioritas, ukuran, waktu, `recipient_hash`, `signer_public_key`, `hop_log`, ciphertext | Isi pesan, nama alias (ada di dalam ciphertext), arah tujuan spesifik, lokasi presisi |
| Gateway (perangkat peserta) | Semua yang dilihat relay + kunci publik server + kunci publik penerima yang dikirimi | Isi pesan pribadi; isi laporan publik (hanya server yang bisa mendekripsi) |
| Server GAMARASA | Isi laporan publik/alert setelah dekripsi, alias, metadata hop, `signer_public_key`, hash penerima pribadi, ciphertext pribadi | Isi pesan pribadi; kunci privat penerima |
| Penerima pribadi | Isi pesan, alias pengirim, `reply_to` di dalam payload | — |
| Penyerang pasif di Wi-Fi Direct | Frame terenkripsi dan header publik | Isi pesan; tidak dapat memalsukan bundle tanpa kunci privat pengirim |

## 3. Konstruksi keamanan

- **Kerahasiaan payload:** X25519 ephemeral per bundle → HKDF-SHA256 → AES-256-GCM. Kunci berbeda untuk setiap bundle; kompromi satu bundle tidak membuka bundle lain.
- **Integritas payload dan header:** GCM AAD mengikat kanal, prioritas, TTL, waktu, `recipient_hash`, algoritma, kunci ephemeral, nonce, dan kunci penanda tangan. Perubahan satu bit menggagalkan dekripsi.
- **Keaslian dan integritas penuh:** Ed25519 atas string kanonik yang mencakup `bundle_id`, ciphertext, ukuran, PoW, dan seluruh field kebijakan.
- **Anti-replay / deduplikasi:** `bundle_id` unik; server hanya memproses salinan pertama; TTL membatasi masa simpan.
- **Anti-spam:** payload ≤ 500 KiB; Bloom filter mencegah pengiriman ulang; server membatasi laju per `signer_public_key` (default 40 per jam); laporan publik memerlukan mini PoW 4 digit heksadesimal nol; cache relay dibatasi kuota dan kebijakan drop.
- **Pinning server:** aplikasi menanamkan kunci publik server X25519. `GET /meta` harus mengumumkan kunci yang sama; jika berbeda, gateway menolak mengunggah.
- **Penyimpanan lokal:** identitas dibungkus AES-256-GCM dengan kunci Android Keystore (alias `botol_arus_identity_wrap_v1`). Cache berada di SQLite privat aplikasi. Setelah ACK, ciphertext dihapus.
- **Zero-knowledge relay:** relay tidak memiliki jalur kode untuk mendekripsi payload; ia hanya memverifikasi tanda tangan dan meneruskan amplop. Untuk pesan pribadi, server juga tidak dapat mendekripsi.

## 4. Ancaman dan mitigasi

| Ancaman | Mitigasi | Sisa risiko |
|---|---|---|
| Relay mengintip isi | Payload AEAD untuk penerima/server | — |
| Relay memodifikasi prioritas/TTL/kanal | Field ditandatangani Ed25519; server dan penerima memverifikasi | — |
| Relay mengganti ciphertext | GCM gagal didekripsi; `bundle_id` dan tanda tangan tidak cocok | — |
| Relay memalsukan `hop_log` atau `copy_quota` | Divalidasi rentang/katalog; tidak memengaruhi keaslian isi | Rute di peta bisa dikelabui relay; bukan bukti kriptografis |
| Replay bundle | `bundle_id` unik, deduplikasi, TTL | — |
| Banjir sampah di memori kapal | Batas ukuran, kuota cache, Bloom filter, drop policy, rate limit server, PoW | Penyerang dengan banyak kunci (Sybil) masih bisa memperlambat; belum ada reputasi |
| Penyerang menyadap Wi-Fi Direct | AES-GCM + X25519; header publik memang terbuka | Metadata (waktu, ukuran) tetap terlihat |
| Server palsu / MITM | Pinning kunci publik server; HTTPS untuk produksi | Build pengembangan mengizinkan HTTP lokal; MITM bisa memblokir atau melihat metadata |
| Pencurian file database aplikasi | Kunci privat dibungkus Android Keystore; cache berisi ciphertext | `plaintext_json` inbox tersimpan di sandbox SQLite; perangkat yang sudah di-root dapat membacanya |
| Penerima salah kunci | Kode `BA1…` adalah kunci publik; perlu verifikasi jalur tepercaya | Belum ada QR/tanda tangan kontak bawaan |
| Server menyalahgunakan laporan publik | Wajar: laporan publik memang ditujukan untuk server | Pengirim laporan publik harus paham server dapat membacanya |
| Kunci server demo bocor | Kunci demo hanya untuk pengembangan; prosedur rotasi di README | Jika tidak diganti, siapa pun dapat mendekripsi laporan publik yang dienkripsi ke kunci demo |

## 5. Batasan yang harus disebut di esai

1. **`hop_log` tidak diautentikasi per hop.** Rute di peta adalah catatan routing, bukan bukti kriptografis perjalanan. Menandatangani tiap hop akan menambah biaya dan membutuhkan identitas relay.
2. **Metadata tidak dilindungi.** Ukuran, waktu, kanal, dan koridor kasar terlihat oleh relay. Ini disengaja karena relay butuh header untuk routing.
3. **Tidak ada forward secrecy lintas bundle.** Setiap bundle memakai kunci ephemeral sendiri, tetapi kunci identitas jangka panjang penerima tetap ada. Kompromi kunci privat penerima membuka bundle lama yang ditujukan kepadanya.
4. **PoW ringan hanya menaikkan biaya awal.** PoW 4 digit heksadesimal nol setara rata-rata ±65.536 hash; mudah dilewati penyerang berdaya besar. Ini pelengkap rate limit, bukan pengganti.
5. **Moderasi otomatis tidak sempurna.** Penyaring kata kunci dapat melewatkan atau salah menandai laporan. Laporan bertanda ditinjau manusia; laporan bersih terbit otomatis. Untuk produksi, pertimbangkan moderasi manusia untuk semua laporan publik.
6. **Belum ada audit keamanan independen.** Kode telah diuji vektor dan interoperabilitas, tetapi belum diaudit pihak ketiga.
7. **Kerahasiaan bergantung pada keamanan perangkat penerima dan server.** Jika server atau HP penerima disusupi, pesan untuk pihak tersebut terbuka.

## 6. Manajemen kunci

- **Identitas pengguna:** dibuat sekali di perangkat, disimpan terbungkus Android Keystore. Tidak ada backup otomatis (`allowBackup=false`). Kehilangan perangkat berarti kehilangan identitas dan isi inbox lokal.
- **Kunci server:** disimpan di `server/keys/server-key.json` (mode 0600) atau env `SERVER_PRIVATE_KEY` (base64 32 byte). Kunci publik ditanam di aplikasi saat build.
- **Rotasi:** jalankan `node scripts/generate-keys.js --force`, perbarui `BuildConfig.SERVER_PUBLIC_KEY`, fixture, dan pengujian. Bundle lama yang dienkripsi ke kunci lama tidak dapat dibuka kunci baru.

## 7. Kesesuaian dengan klaim esai

Klaim yang aman:
- "Relay tidak dapat membaca atau memodifikasi isi botol tanpa terdeteksi."
- "Pesan pribadi tidak dapat dibaca server."
- "Laporan publik dienkripsi ke kunci server sehingga kurir tetap buta isi."
- "Salinan ganda dibuang berdasarkan `bundle_id`."
- "Jumlah salinan dibatasi secara matematis oleh Binary Spray-and-Wait."

Klaim yang sebaiknya dihindari:
- "Anonim sepenuhnya" — `signer_public_key` tetap pseudonim yang dapat dikorelasikan; hop log bisa menunjukkan asal.
- "Kebal sensor" — gateway masih bisa diblokir; server bisa offline.
- "Pengganti radio maritim" — bukan.
- "Sudah teruji di laut" — belum; ini prototipe dan rencana pilot.
