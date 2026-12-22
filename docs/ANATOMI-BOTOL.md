# Anatomi Botol & Spesifikasi Protokol

Protokol versi 1. Implementasi acuan ada di dua tempat yang harus tetap sinkron:

- Kotlin: `android/app/src/main/java/id/botolarus/app/core/BundleFactory.kt`, `CryptoBox.kt`, `Constants.kt`
- Node.js: `server/src/bundle.js`, `crypto.js`, `constants.js`

## 1. Field bundle

| Field | Tipe | Ditandatangani | Aturan validasi |
|---|---|---:|---|
| `v` | integer | ya | harus `1` |
| `bundle_id` | string hex 64 | ya | harus sama dengan hasil turunan (lihat §3) |
| `channel_type` | string | ya | `PRIVATE`, `PUBLIC_REPORT`, `ALERT` |
| `priority_tier` | integer | ya | `1..3`; `ALERT` wajib `1` |
| `ttl_expiry` | integer epoch detik | ya | `> now`; `≤ now + 14 hari + 300 dtk` |
| `created_at` | integer epoch detik | ya | tidak lebih dari 300 dtk di masa depan; jendela TTL ≤ 14 hari + 300 dtk |
| `recipient_hash` | string hex 64 | ya | `PRIVATE`: hash kunci publik penerima; publik: hash kunci server |
| `payload_alg` | string | ya | `X25519-HKDF-SHA256-AES-256-GCM` |
| `ephemeral_public_key` | base64 32 byte | ya | kunci publik X25519 ephemeral |
| `nonce` | base64 12 byte | ya | nonce AES-GCM acak per bundle |
| `ciphertext` | base64 | ya | panjang byte = `payload_size + 16`; total ≤ 512.016 byte |
| `payload_size` | integer | ya | `1..512000` (500 KiB) |
| `signer_public_key` | base64 32 byte | ya | kunci publik Ed25519 pengirim |
| `pow` | string base36/alfanumerik | ya | kanal publik: SHA-256(`bundle_id:pow`) diawali `0000`; privat: `""` |
| `signature` | base64 64 byte | — | Ed25519 atas string kanonik |
| `copy_quota` | integer | tidak | `1..64`; jatah salinan node saat ini |
| `hop_log` | array objek | tidak | 1..24 entri `{corridor, ts}`; `corridor` wajib ada di katalog |

## 2. Batas ukuran

- Payload plaintext: **≤ 500 KiB** (`512.000` byte). UI menampilkan meter dan memblokir tombol sebelum melewati batas.
- Ciphertext: `payload_size + 16` byte (tag GCM 128 bit).
- Foto: kompresi WebP bertahap (kualitas turun lalu dimensi turun) hingga ≤ 340 KB.
- Suara: Opus 24 kbps maks. 20 detik (fallback AAC/MP4).
- Satu lampiran per botol (suara atau foto; teks tetap bisa menyertai).
- Request body server: maks. 1,6 MB.
- Frame pertukaran Wi-Fi Direct: maks. 2 MB; maks. 4 bundle / 1,8 MB per sesi.

## 3. Turunan kriptografi

Notasi: `b64(x)` = Base64 standar, `hex(x)` = huruf kecil; `||` = konkatenasi byte.

```text
bundle_id       = hex( SHA-256( "BOTOLARUS:bundle:v1:" || nonce_b64 || ":" || ciphertext_b64 || ":" || signer_public_key_b64 ) )

recipient_hash  = hex( SHA-256( "BOTOLARUS:recipient:v1:" || raw_x25519_public_penerima ) )        # PRIVATE
server_hash     = hex( SHA-256( "BOTOLARUS:server:v1:"    || raw_x25519_public_server ) )          # PUBLIC_REPORT / ALERT

shared          = X25519( ephemeral_private, recipient_public_raw )
salt            = SHA-256( ephemeral_public_raw || recipient_public_raw )
key             = HKDF-SHA256( ikm = shared, salt = salt, info = "BOTOLARUS:v1:AEAD", L = 32 )

aad             = "1" || "|" || channel_type || "|" || priority_tier || "|" || ttl_expiry || "|" ||
                  created_at || "|" || recipient_hash || "|" || payload_alg || "|" ||
                  ephemeral_public_key_b64 || "|" || nonce_b64 || "|" || signer_public_key_b64
ciphertext      = AES-256-GCM( key, nonce, plaintext, aad )          # output = ciphertext || tag 16 byte

canonical       = v || "|" || bundle_id || "|" || channel_type || "|" || priority_tier || "|" ||
                  ttl_expiry || "|" || created_at || "|" || recipient_hash || "|" || payload_alg || "|" ||
                  ephemeral_public_key || "|" || nonce || "|" || ciphertext || "|" || payload_size || "|" ||
                  signer_public_key || "|" || pow
signature       = Ed25519_sign( signer_private, UTF-8(canonical) )

pow_digest      = hex( SHA-256( bundle_id || ":" || pow ) )
```

Catatan:
- `aad` memakai versi protokol `1` di posisi pertama, bukan field JSON `aad_version`.
- `bundle_id` tidak masuk AAD karena `bundle_id` dihitung dari ciphertext (saling bergantung). Keaslian `bundle_id` dijamin tanda tangan.
- `copy_quota` dan `hop_log` sengaja tidak masuk string kanonik sehingga dapat diubah relay tanpa memutus tanda tangan.

## 4. Kode botol (alamat penerima)

```text
kode = "BA1" || Base64URL_tanpa_padding( raw_x25519_public_32_byte )
```

- Panjang total 46 karakter.
- `IdentityCodec.decodeRecipientCode` hanya membuang spasi/baris baru; tanda `-` dan `_` adalah bagian sah Base64URL.
- Kode ini setara alamat publik, bukan rahasia. Siapa pun yang memegangnya dapat mengirim botol pribadi, tetapi tidak dapat membacanya.
- Di produksi, pengirim sebaiknya memverifikasi kode melalui jalur tepercaya (tatap muka/kontak yang dikenal) untuk mencegah penggantian kunci.

## 5. Skema plaintext

### 5.1 Pesan pribadi

```json
{
  "kind": "text | audio | photo",
  "title": "Kabar dari kapal",
  "text": "Ma, aku sudah naik kapal…",
  "alias": "Rani",
  "reply_to": "BA1…kode-pengirim",
  "media": {
    "mime": "audio/ogg",
    "data_b64": "<base64>",
    "duration_ms": 8300
  }
}
```

`media` hanya ada jika ada lampiran. `title` dan `text` boleh kosong selama ada media.

### 5.2 Laporan publik / alert

```json
{
  "kind": "report",
  "category": "LOGISTIK | KESEHATAN | FASILITAS | KOMUNITAS",
  "title": "Air bersih mulai mengalir di dermaga utara",
  "text": "Dua tandon bantuan sudah dipasang…",
  "action": "Kontak relawan yang bisa mengirim pompa air 1 inci…",
  "alias": "Nadia, guru SD",
  "media": { "mime": "image/webp", "data_b64": "<base64>" }
}
```

Validasi server: judul 4–90 karakter, isi 10–3000 karakter, aksi ≤ 240, alias ≤ 40, kategori valid, MIME media salah satu `image/webp|jpeg|png` atau `audio/ogg|opus|mp4|m4a|aac`, media ≤ 420 KB. Pelanggaran → `422 payload_not_json` / `invalid_report_*`.

## 6. Hop log

```json
[
  {"corridor": "karimunjawa", "ts": 1760000000},
  {"corridor": "jepara",     "ts": 1760003600},
  {"corridor": "semarang",   "ts": 1760007200}
]
```

- Hanya ID koridor dari katalog 52 entri (24 pulau/wilayah asal, 28 pelabuhan transit/gateway). Tidak ada koordinat GPS atau ID perangkat.
- `appendHop` tidak menambah entri jika koridor sama dengan entri terakhir.
- Jika sudah 24 entri, entri tertua setelah origin dihapus untuk memberi ruang entri baru; origin dipertahankan.
- Server menghitung jarak haversine antar pusat koridor dan lama perjalanan dari selisih timestamp.

## 7. Contoh bundle (dipotong)

```json
{
  "v": 1,
  "bundle_id": "93f72a6859be8f5b6a9ef4652dff9947b1cb3e966fcc61fa7835f012384e8396",
  "channel_type": "PUBLIC_REPORT",
  "priority_tier": 2,
  "ttl_expiry": 1760604800,
  "created_at": 1760000000,
  "recipient_hash": "39c5c83a2523ca3693c9a81aab990331245f4a52f9384c3febdbefbc0dfe7d95",
  "payload_alg": "X25519-HKDF-SHA256-AES-256-GCM",
  "ephemeral_public_key": "<base64 32 byte>",
  "nonce": "<base64 12 byte>",
  "ciphertext": "<base64>",
  "payload_size": 172,
  "signer_public_key": "<base64 32 byte>",
  "pow": "3x9k",
  "signature": "<base64 64 byte>",
  "copy_quota": 8,
  "hop_log": [{"corridor": "karimunjawa", "ts": 1760000000}]
}
```

Fixture nyata yang dibuat Node dan didekripsi Kotlin (serta sebaliknya): `android/app/src/test/resources/node_bundles_fixture.json` dan `android/app/build/interop/kotlin_bundle.json` (dibuat saat unit test dijalankan).

## 8. Negosiasi dan pertukaran

Lihat [ARSITEKTUR.md §4](ARSITEKTUR.md#4-protokol-frame-wi-fi-direct). Ringkas:

```text
A → HELLO(bloom A)                 B → HELLO(bloom B)
A → OFFER(id yang tidak ada di B)  B → OFFER(id yang tidak ada di A)
A → WANT(id dari OFFER B)          B → WANT(id dari OFFER A)
Group Owner → BUNDLE... DONE       Client membaca sampai DONE
Client → BUNDLE... DONE            Group Owner membaca sampai DONE
```

Aturan spray:

```text
given = L - floor(L / 2)      # ceil(L/2)
kept  = floor(L / 2)
L_baru_pengirim = kept
L_baru_penerima = given
```

Node dengan `L = 1` tidak pernah masuk kandidat `OFFER`.

## 9. Kompatibilitas

- Protokol JSON dipilih agar mudah diperiksa dan diuji lintas bahasa. Untuk produksi skala besar, CBOR/Protobuf dapat menggantikan JSON tanpa mengubah konstruksi kriptografi.
- Semua waktu memakai detik epoch UTC.
- Perbandingan tanda tangan dilakukan terhadap string kanonik persis; urutan field pada JSON tidak penting.
