// Katalog koridor kasar. Aplikasi hanya mengirim ID koridor dan timestamp,
// bukan koordinat GPS presisi. Server memakai pusat koridor untuk peta publik.
export const CORRIDORS = {
  // Pulau / wilayah asal (blank spot)
  'kep-seribu': { name: 'Kepulauan Seribu', lat: -5.85, lon: 106.55, kind: 'island' },
  karimunjawa: { name: 'Karimunjawa', lat: -5.87, lon: 110.43, kind: 'island' },
  bawean: { name: 'Pulau Bawean', lat: -5.78, lon: 112.65, kind: 'island' },
  masalembu: { name: 'Masalembu', lat: -5.55, lon: 114.43, kind: 'island' },
  kangean: { name: 'Kangean', lat: -6.9, lon: 115.35, kind: 'island' },
  sapeken: { name: 'Sapeken', lat: -6.98, lon: 115.9, kind: 'island' },
  'nusa-penida': { name: 'Nusa Penida', lat: -8.73, lon: 115.54, kind: 'island' },
  'lombok-utara': { name: 'Lombok Utara', lat: -8.3, lon: 116.45, kind: 'island' },
  wakatobi: { name: 'Wakatobi', lat: -5.55, lon: 123.95, kind: 'island' },
  banggai: { name: 'Kepulauan Banggai', lat: -1.6, lon: 123.5, kind: 'island' },
  sula: { name: 'Kepulauan Sula', lat: -2.0, lon: 125.5, kind: 'island' },
  tanimbar: { name: 'Kepulauan Tanimbar', lat: -7.8, lon: 131.0, kind: 'island' },
  aru: { name: 'Kepulauan Aru', lat: -6.2, lon: 134.5, kind: 'island' },
  'raja-ampat': { name: 'Raja Ampat', lat: -0.9, lon: 131.3, kind: 'island' },
  biak: { name: 'Biak', lat: -1.1, lon: 136.0, kind: 'island' },
  natuna: { name: 'Natuna', lat: 3.9, lon: 108.2, kind: 'island' },
  simeulue: { name: 'Simeulue', lat: 2.6, lon: 96.1, kind: 'island' },
  mentawai: { name: 'Kepulauan Mentawai', lat: -2.0, lon: 99.6, kind: 'island' },
  engggano: { name: 'Enggano', lat: -5.4, lon: 102.3, kind: 'island' },
  rote: { name: 'Pulau Rote', lat: -10.7, lon: 123.1, kind: 'island' },
  sabu: { name: 'Sabu Raijua', lat: -10.5, lon: 121.85, kind: 'island' },
  alor: { name: 'Alor', lat: -8.25, lon: 124.7, kind: 'island' },
  sangihe: { name: 'Sangihe', lat: 3.55, lon: 125.55, kind: 'island' },
  talaud: { name: 'Talaud', lat: 4.3, lon: 126.8, kind: 'island' },

  // Pelabuhan transit / simpul Estafet
  jakarta: { name: 'Pelabuhan Jakarta', lat: -6.1, lon: 106.85, kind: 'gateway' },
  semarang: { name: 'Pelabuhan Semarang', lat: -6.95, lon: 110.42, kind: 'gateway' },
  jepara: { name: 'Pelabuhan Jepara', lat: -6.58, lon: 110.66, kind: 'transit' },
  surabaya: { name: 'Pelabuhan Surabaya', lat: -7.2, lon: 112.73, kind: 'gateway' },
  denpasar: { name: 'Pelabuhan Benoa / Denpasar', lat: -8.65, lon: 115.22, kind: 'gateway' },
  makassar: { name: 'Pelabuhan Makassar', lat: -5.13, lon: 119.43, kind: 'gateway' },
  parepare: { name: 'Pelabuhan Parepare', lat: -4.01, lon: 119.63, kind: 'transit' },
  'bau-bau': { name: 'Pelabuhan Bau-Bau', lat: -5.47, lon: 122.63, kind: 'transit' },
  kendari: { name: 'Pelabuhan Kendari', lat: -3.99, lon: 122.51, kind: 'transit' },
  kupang: { name: 'Pelabuhan Kupang', lat: -10.17, lon: 123.6, kind: 'gateway' },
  ambon: { name: 'Pelabuhan Ambon', lat: -3.7, lon: 128.18, kind: 'gateway' },
  ternate: { name: 'Pelabuhan Ternate', lat: 0.79, lon: 127.38, kind: 'transit' },
  manado: { name: 'Pelabuhan Manado', lat: 1.49, lon: 124.84, kind: 'transit' },
  sorong: { name: 'Pelabuhan Sorong', lat: -0.88, lon: 131.26, kind: 'gateway' },
  jayapura: { name: 'Pelabuhan Jayapura', lat: -2.53, lon: 140.72, kind: 'gateway' },
  merauke: { name: 'Pelabuhan Merauke', lat: -8.49, lon: 140.4, kind: 'gateway' },
  batam: { name: 'Pelabuhan Batam', lat: 1.12, lon: 104.05, kind: 'gateway' },
  medan: { name: 'Pelabuhan Belawan / Medan', lat: 3.6, lon: 98.68, kind: 'gateway' },
  sibolga: { name: 'Pelabuhan Sibolga', lat: 1.74, lon: 98.78, kind: 'transit' },
  padang: { name: 'Pelabuhan Teluk Bayur / Padang', lat: -0.95, lon: 100.35, kind: 'gateway' },
  bengkulu: { name: 'Pelabuhan Bengkulu', lat: -3.79, lon: 102.26, kind: 'transit' },
  'banda-aceh': { name: 'Pelabuhan Banda Aceh', lat: 5.55, lon: 95.32, kind: 'gateway' },
  sabang: { name: 'Pelabuhan Sabang', lat: 5.89, lon: 95.32, kind: 'transit' },
  tarakan: { name: 'Pelabuhan Tarakan', lat: 3.33, lon: 117.59, kind: 'transit' },
  nunukan: { name: 'Pelabuhan Nunukan', lat: 4.14, lon: 117.66, kind: 'transit' },
  banjarmasin: { name: 'Pelabuhan Banjarmasin', lat: -3.32, lon: 114.59, kind: 'transit' },
  sampit: { name: 'Pelabuhan Sampit', lat: -2.53, lon: 112.95, kind: 'transit' },
  kumai: { name: 'Pelabuhan Kumai', lat: -2.74, lon: 111.73, kind: 'transit' },
};

export const CORRIDOR_IDS = Object.keys(CORRIDORS);

export function corridorById(id) {
  return CORRIDORS[id] || null;
}

export function corridorName(id) {
  return CORRIDORS[id]?.name || id;
}

export function catalogForClient() {
  return Object.entries(CORRIDORS).map(([id, value]) => ({ id, ...value }));
}
