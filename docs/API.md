# Referensi API GAMARASA

Base URL pengembangan: `http://localhost:8787`. Semua body JSON UTF-8. Kecuali endpoint admin, API bersifat publik tanpa autentikasi.

## Ringkasan endpoint

| Metode | Path | Fungsi |
|---|---|---|
| GET | `/health` | status layanan |
| GET | `/api/v1/meta` | kunci publik server, hash penerima, kesulitan PoW, katalog koridor |
| GET | `/api/v1/stats` | ringkasan angka untuk dashboard |
| POST | `/api/v1/bundles` | unggah bundle; verifikasi, deduplikasi, moderasi, ACK |
| GET | `/api/v1/inbox/{recipient_hash}` | amplop pribadi yang masih ditahan |
| POST | `/api/v1/inbox/{recipient_hash}/ack` | tandai pesan pribadi sudah diambil |
| GET | `/api/v1/reports` | laporan publik berstatus `published` |
| GET | `/api/v1/reports/{bundle_id}` | satu laporan publik |
| GET | `/api/v1/admin/reports?status=pending` | antrean moderasi (Bearer token) |
| POST | `/api/v1/admin/reports/{bundle_id}/moderate` | terbitkan/tolak laporan (Bearer token) |

## GET /api/v1/meta

```json
{
  "protocol": 1,
  "server_public_key": "FsdxpRsbf+OgVUwSvOncBM8dI+h8Qi15trFm2ShKeDI=",
  "server_recipient_hash": "39c5c83a2523ca3693c9a81aab990331245f4a52f9384c3febdbefbc0dfe7d95",
  "server_key_fingerprint": "39c5c83a2523ca36",
  "pow_difficulty_public": 4,
  "pow_difficulty_private": 0,
  "report_categories": ["LOGISTIK", "KESEHATAN", "FASILITAS", "KOMUNITAS"],
  "corridors": [{"id": "karimunjawa", "name": "Karimunjawa", "lat": -5.87, "lon": 110.43, "kind": "island"}],
  "profile": "development_shipped_key"
}
```

## POST /api/v1/bundles

Request:

```json
{ "bundle": { "v": 1, "bundle_id": "…", "channel_type": "PUBLIC_REPORT", "…": "…" } }
```

Respons sukses laporan publik bersih — `201`:

```json
{
  "status": "accepted",
  "receipt": {
    "bundle_id": "…",
    "status": "published",
    "duplicate": false,
    "report_id": "…",
    "server_time": 1797886477,
    "dedup_ack": true,
    "moderation": "published"
  }
}
```

Respons laporan bertanda — `201`, `receipt.status = "pending"`, `receipt.moderation = "pending_review"`.

Respons pesan pribadi — `201`, `receipt.status = "stored"`, `receipt.moderation = "sealed_private"`.

Respons salinan ganda — `200`:

```json
{
  "status": "duplicate",
  "receipt": { "bundle_id": "…", "status": "published", "duplicate": true, "report_id": "…", "server_time": 1797886477, "dedup_ack": true }
}
```

Kode kesalahan:

| HTTP | `error` / `errors` | Arti |
|---|---|---|
| 400 | `bundle_missing`, `invalid_json`, `empty_body` | body tidak sah |
| 401 | `admin_unauthorized` | token admin salah (endpoint admin) |
| 413 | `request_too_large` | body > 1,6 MB |
| 422 | `rejected` + daftar errors | lihat daftar di bawah |
| 429 | `rate_limit_exceeded` | > batas per kunci pengirim per jam |

Daftar `errors` yang mungkin: `bundle_not_object`, `unsupported_version`, `missing_<field>`, `invalid_priority_tier`, `invalid_ttl_expiry`, `invalid_created_at`, `invalid_payload_size`, `invalid_channel_type`, `unsupported_payload_alg`, `bundle_expired`, `ttl_too_long`, `created_in_future`, `created_too_old`, `ttl_window_too_long`, `invalid_bundle_id`, `invalid_recipient_hash`, `payload_too_large`, `alert_must_be_priority_1`, `wrong_server_recipient_hash`, `invalid_ephemeral_public_key`, `invalid_nonce`, `ciphertext_size_mismatch`, `invalid_signer_public_key`, `invalid_signature_length`, `bundle_id_mismatch`, `invalid_copy_quota`, `invalid_hop_log`, `invalid_hop_entry`, `invalid_proof_of_work`, `invalid_signature`, `decrypt_failed`, `payload_size_mismatch`, `payload_not_json`, `invalid_report_category`, `invalid_report_title`, `invalid_report_body`, `invalid_report_action`, `invalid_report_alias`, `invalid_media_mime`, `media_too_large`.

## GET /api/v1/reports

```json
{
  "count": 6,
  "reports": [
    {
      "id": "<bundle_id>",
      "status": "published",
      "channel_type": "PUBLIC_REPORT",
      "priority_tier": 2,
      "category": "LOGISTIK",
      "title": "Air bersih mulai mengalir di dermaga utara",
      "body": "…",
      "action": "…",
      "alias": "Nadia, guru SD",
      "media_mime": null,
      "media_b64": null,
      "media_duration_ms": null,
      "signer_public_key": "…",
      "signature_verified": true,
      "received_at": 1797886477,
      "published_at": 1797886477,
      "created_at": 1797454320,
      "duplicate_count": 1,
      "moderation_reasons": [],
      "origin_corridor": "karimunjawa",
      "hop_count": 2,
      "distance_km": 132,
      "transit_hours": 96,
      "transit_days": 4,
      "hop_log": [{"corridor": "karimunjawa", "ts": 1797454320, "name": "Karimunjawa"}]
    }
  ]
}
```

## Inbox pribadi

`GET /api/v1/inbox/{recipient_hash}` → `200`:

```json
{ "recipient_hash": "<hex64>", "count": 1, "bundles": [ { "v": 1, "bundle_id": "…", "ciphertext": "…", "copy_quota": 1, "hop_log": [] } ] }
```

`POST /api/v1/inbox/{recipient_hash}/ack`:

```json
{ "bundle_ids": ["<bundle_id>"] }
```

Respons: `{ "acknowledged": 1 }`. Hanya bundle milik hash tersebut yang berstatus `stored` yang berubah menjadi `delivered`.

## Admin

Header: `Authorization: Bearer <ADMIN_TOKEN>`.

`GET /api/v1/admin/reports?status=pending|published|rejected` → daftar laporan pada status tersebut, termasuk `moderation_reasons`.

`POST /api/v1/admin/reports/{bundle_id}/moderate`:

```json
{ "decision": "publish" }
```

atau `{ "decision": "reject" }`. Respons berisi `report` yang sudah diperbarui.

## GET /api/v1/stats

```json
{
  "bundles_received": 9,
  "duplicates_blocked": 1,
  "reports_published": 6,
  "reports_pending": 1,
  "reports_rejected": 0,
  "private_holding": 1,
  "private_delivered": 1,
  "corridors_total": 52,
  "server_time": 1797886477
}
```

## Lingkungan

| Variabel | Default | Keterangan |
|---|---|---|
| `PORT` | `8787` | port HTTP |
| `HOST` | `0.0.0.0` | alamat bind |
| `DB_PATH` | `server/data/botol-arus.sqlite` | lokasi SQLite |
| `ADMIN_TOKEN` | `gamarsa-dev-admin` (non-produksi) | token panel moderasi |
| `RATE_LIMIT_PER_HOUR` | `40` | batas bundle baru per kunci penanda tangan per jam; `0` menonaktifkan |
| `SERVER_PRIVATE_KEY` | dari `keys/server-key.json` | kunci privat X25519 base64 32 byte |
| `KEYS_FILE` | `server/keys/server-key.json` | alternatif file kunci |
