# UI Web BOTOL ARUS — Sistem Desain & Komponen

Aplikasi web mobile-first ada di `server/public/app/` dan dilayani di **`/app/`** oleh server yang sama. Dashboard publik lama (`/`, `server/public/index.html`) tetap utuh; hanya ikon dan satu tautan "Buka aplikasi" yang ditambahkan.

| Berkas | Isi |
|---|---|
| `server/public/app/index.html` | Kerangka semantik: top bar, lima panel tampilan, dock navigasi, sheet info, toast. |
| `server/public/app/app.css` | Token warna (terang + gelap otomatis), komponen kaca, top bar, dock, kartu, form, radar, sheet, media query 380 px, `prefers-reduced-motion`. |
| `server/public/app/logo.js` | Komponen SVG inline logo + `hydrateLogos()`. |
| `server/public/app/icons.js` | Set ikon garis 24 px (gaya Lucide) + `icon()` / `hydrateIcons()`. |
| `server/public/app/crypto.js` | Segel bundle di browser: X25519 + HKDF-SHA256 + AES-256-GCM, Ed25519, PoW. Format kabel sama dengan Android dan server. |
| `server/public/app/app.js` | Status, routing hash, render lima tampilan, antrean `localStorage`, unggah ke `/api/v1/bundles`, form, aksesibilitas. |
| `assets/brand/*.svg` | Sumber logo: mark penuh dan foreground adaptive icon. |

## 1. Palet & token

| Token | Terang | Gelap (`prefers-color-scheme: dark`) | Pakai |
|---|---|---|---|
| `--navy` / `--ink` | `#0B192C` | `#F1F5F9` (teks) | Teks utama, kartu navy |
| `--teal` | `#14B8A6` | sama | Aksen, indikator, CTA |
| `--teal-bright` | `#2DD4BF` | sama | Gradien, glif radar |
| `--teal-deep` | `#0F766E` | `#5EEAD4` | Teks aksen yang lolos kontras |
| `--amber` | `#F59E0B` | sama | Sorotan pelabuhan/fajar, badge, P1 |
| `--amber-ink` | `#92400E` | `#FCD34D` | Teks di atas amber-soft |
| `--line` | `rgba(203,213,225,.7)` | `rgba(255,255,255,.1)` | Garis rambut 1 px |
| `--surface` | `rgba(255,255,255,.78)` | `rgba(15,29,48,.72)` | Kaca kartu |
| Latar | `#F3F6FA` + glow teal/amber | `#07111F` + glow | `body` |

Tidak ada gradien ungu. Semua teks isi memakai `--ink`/`--muted` di atas permukaan terang; aksi utama memakai teks navy `#04222B` di atas gradien teal (kontras tinggi).

## 2. Logo mark SVG

Bentuk: **botol geometris** (tutup, leher, bahu membulat) dengan **gelombang laut** di bagian bawah botol, **tiga titik relay** yang terhubung garis di dalam botol, dan satu garis gelombang di bawah botol. Latar kotak membulat `rx 17` dengan gradien diagonal `#0B192C → #0B2A3C → #0F766E`.

```js
import { botolArusMark, hydrateLogos } from './logo.js';

// 1) String SVG inline (id gradien unik per instans)
const svg = botolArusMark({ size: 32 });            // dekoratif
const svgA11y = botolArusMark({ size: 512, labelled: true });

// 2) Placeholder deklaratif: <span data-logo data-logo-size="32"></span>
hydrateLogos(document);
```

Mulai 24 px di top bar sampai 512 px sebagai ikon: tidak ada detail di bawah ±2 px pada kanvas 64. Untuk ukuran kecil, gelombang dan titik tetap terbaca karena memakai bidang tebal (r = 2,7 pada grid 64).

Turunan PNG dibuat dari SVG yang sama (render Kanvas Chromium 1024 px, lalu LANCZOS):

- `assets/icon/icon-{48,96,192,512,1024}.png` — mark kotak membulat.
- `assets/icon/icon-round-{192,512,1024}.png` — mark lingkaran (gelombang luar dilepas agar tidak terpotong mask).
- `assets/icon/ic_launcher_foreground-432.png` — botol transparan dalam zona aman adaptive icon.
- Android: `res/mipmap-*/ic_launcher[_round].png`, `res/drawable-nodpi/ic_launcher_foreground.png`, latar gradien `res/drawable/ic_launcher_background.xml`, `res/values/colors.xml` (`#0B192C`).
- Dashboard: `server/public/icon.png` (512 px).

## 3. Set ikon

Semua ikon adalah `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">`. Saat tab aktif, CSS menaikkan `stroke-width` menjadi `2.05`. Ikon: `map`, `inbox`, `bottlePlus`, `send`, `radar`, `user`, `bell`, `upload`, `trash`, `copy`, `x`, `refresh`, `arrowRight`, `info`, `check`, `wifi`, `wifiOff`, `shield`, `globe`, `ship`, `spinner`.

```js
import { icon, hydrateIcons } from './icons.js';
const svg = icon('radar');                   // string SVG
hydrateIcons(container);                     // isi semua [data-icon]
```

## 4. Top bar

- Sticky, `backdrop-filter: blur(20px) saturate(170%)`, latar `--topbar-bg` 74%, garis bawah 1 px `--line`, `padding-top: env(safe-area-inset-top)`.
- Kiri: logo 32 px (28 px di ≤380 px) + wordmark **BOTOL ARUS** dengan `letter-spacing: -.025em`; "ARUS" memakai `--teal-deep`.
- Kanan: pil status (tinggi 34 px, kaca, titik 8 px) + tombol ikon lonceng 38 px.
- Status pil (`#relayPill`, `role="status"`, `aria-live="polite"`):
  - `data-state="active"` → **Relay Aktif**, titik teal berdenyut.
  - `data-state="idle"` → **Siaga**, atau **Siaga • N** bila ada N botol di antrean.
  - `data-state="offline"` → **Offline**, atau **Offline • N**; titik amber.
- Lonceng membuka sheet info jaringan (`<dialog>` native). Titik amber kecil muncul bila ada laporan menunggu moderasi; `aria-label` menyebut jumlahnya.

## 5. Dock navigasi mengambang

- `position: fixed`, `bottom: calc(12px + env(safe-area-inset-bottom))`, lebar `min(440px, 100%)`, radius 30 px, kaca blur 22 px, garis 1 px, bayangan dalam.
- Lima item: **Peta** (map) · **Antrean** (inbox + titik badge amber) · **Buat Botol** (tombol bulat 56 px, terangkat 24 px, gradien teal, ikon botol-plus, glow) · **Radar** (radar) · **Profil** (user).
- Label 10,5 px (10 px di ≤380 px), `white-space: nowrap`; grid lima kolom `minmax(0, 1fr)`; diuji tanpa luapan pada 360 px (dock 329 px, label terlebar 50 px).
- Indikator aktif: pil `--teal-soft` yang meluncur (`transform` + `width`, 340 ms) dihitung dari posisi tombol; disembunyikan saat CTA tengah aktif dan diganti cincin glow.
- Tekan: ikon mengecil ke skala 0,88; lingkaran CTA ke 0,93; `:active` pada tombol.
- ARIA: `<nav aria-label="Navigasi utama">`, tiap tombol punya `aria-label`, tab aktif memakai `aria-current="page"`; `aria-label` Antrean menyebut jumlah botol. Routing hash (`#/peta`, `#/antrean`, `#/buat`, `#/radar`, `#/profil`) sehingga tombol Back browser bekerja.

## 6. Lima tampilan

1. **Peta** — statistik ringkas, peta Leaflet + OpenStreetMap (garis estafet teal, rute aktif amber), filter kategori, kartu laporan dengan hop, metrik, aksi. Ketuk kartu → rute disorot dan peta digulir ke tampilan.
2. **Antrean** — botol tersegel di `localStorage` (kunci `botol_arus.web.v2`), jumlah + ukuran, **Unggah sekarang** ke `POST /api/v1/bundles` (urut P1→P3, ACK/duplikat/429/422 ditangani), hapus per item, keadaan kosong.
3. **Buat Botol** — Pribadi / Laporan / Alert, kategori, kode penerima `BA1…` dengan validasi, judul, isi, ajakan aksi, prioritas P1–P3 (Alert terkunci P1), koridor asal dari `/api/v1/meta`, indikator ukuran 500 KB, estimasi sampai, validasi, lalu `sealBundle()` di browser dan masuk antrean.
4. **Radar** — piringan radar dengan sapuan dan blip; node gateway nyata dari status server. Tombol "Tampilkan contoh kapal" adalah **simulasi UI** yang diberi label; browser tidak dapat memindai BLE. Catatan jujur menjelaskan BLE + Wi-Fi Direct berjalan di aplikasi Android.
5. **Profil** — nama panggilan, identitas X25519 + Ed25519 lokal dan kode botol `BA1…` (Salin), kartu Mode Berlayar (mengubah pil menjadi "Relay Aktif"), metrik antrean/terkirim/cache, slider TTL 7–14 hari, cache 10–200 MB, baterai minimum 10–50%, sakelar unggah seluler, info server dan tautan ke peta publik.

Mode berlayar di web hanya mengatur status relay; pemindaian BLE dan Wi-Fi Direct tetap ada di aplikasi Android. Semua data web tersimpan lokal di browser (identitas, antrean, preferensi) — bukan pengganti penyimpanan Keystore/SQLite Android.

## 7. Aksesibilitas

- Tautan "Lewati ke konten"; fokus awal ke judul tampilan setelah pindah tab (tanpa cincin pada judul non-interaktif).
- `:focus-visible` 2 px `--focus` dengan offset 2 px pada semua kontrol.
- `aria-pressed` pada segmented control, chip kategori, filter, tombol prioritas; `aria-checked` + `role="switch"` pada sakelar; `aria-describedby` pada input kode penerima; `aria-invalid` saat kode salah.
- Dialog info memakai `<dialog>` native (Esc menutup, fokus kembali ke tombol), `aria-haspopup="dialog"`, `aria-expanded` disinkronkan.
- `role="status"` + `aria-live="polite"` pada pil relay dan toast; `role="alert"` pada pesan kesalahan form.
- Kartu laporan dapat difokuskan (Enter/Spasi), `aria-pressed`, dan `aria-label` deskriptif.
- `prefers-reduced-motion: reduce` mematikan sapuan radar, animasi masuk, dan transisi.
- Kontras: teks utama ≥ 7:1 di terang; teks aksen memakai `--teal-deep` (`#0F766E` di terang, `#5EEAD4` di gelap); ikon CTA memakai navy di atas teal.

## 8. Tangkapan layar

| Berkas | Isi |
|---|---|
| `docs/app-peta.png` | Peta estafet, statistik, top bar "Relay Aktif", dock aktif di Peta. |
| `docs/app-buat.png` | Form Buat Botol (kanal Pribadi, kode penerima valid). |
| `docs/app-antrean.png` | Antrean berisi 1 botol pribadi, badge amber, tombol unggah. |
| `docs/app-radar.png` | Radar dengan mode contoh kapal (simulasi). |
| `docs/app-profil.png` | Profil, kode botol, Mode Berlayar aktif. |
| `docs/app-info.png` | Sheet info jaringan. |
