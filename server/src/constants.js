// Konstanta protokol BOTOL ARUS. Nilai yang sama dipakai di aplikasi Android.
export const PROTOCOL_VERSION = 1;
export const PAYLOAD_ALG = 'X25519-HKDF-SHA256-AES-256-GCM';

export const MAX_PAYLOAD_BYTES = 500 * 1024; // 500 KiB sebelum enkripsi
export const AEAD_TAG_BYTES = 16;
export const MAX_CIPHERTEXT_BYTES = MAX_PAYLOAD_BYTES + AEAD_TAG_BYTES;
export const MAX_REQUEST_BYTES = 1600 * 1024;

export const INITIAL_COPY_QUOTA = 8;
export const MAX_HOP_LOG = 24;
export const DEFAULT_TTL_DAYS = 7;
export const MAX_TTL_DAYS = 14;
export const TTL_CLOCK_SKEW_SECONDS = 300;

export const POW_DIFFICULTY_PUBLIC = 4; // 4 digit heksadesimal nol pertama
export const POW_DIFFICULTY_PRIVATE = 0;

export const CHANNEL_TYPES = ['PRIVATE', 'PUBLIC_REPORT', 'ALERT'];
export const PRIORITY_TIERS = [1, 2, 3];
export const REPORT_CATEGORIES = ['LOGISTIK', 'KESEHATAN', 'FASILITAS', 'KOMUNITAS'];

export const SIGNATURE_FIELDS = [
  'v',
  'bundle_id',
  'channel_type',
  'priority_tier',
  'ttl_expiry',
  'created_at',
  'recipient_hash',
  'payload_alg',
  'ephemeral_public_key',
  'nonce',
  'ciphertext',
  'payload_size',
  'signer_public_key',
  'pow',
];

export const AAD_FIELDS = [
  'aad_version',
  'channel_type',
  'priority_tier',
  'ttl_expiry',
  'created_at',
  'recipient_hash',
  'payload_alg',
  'ephemeral_public_key',
  'nonce',
  'signer_public_key',
];

export const DOMAIN = {
  bundleId: 'BOTOLARUS:bundle:v1:',
  recipient: 'BOTOLARUS:recipient:v1:',
  server: 'BOTOLARUS:server:v1:',
  aad: 'BOTOLARUS:aad:v1',
  kdfInfo: 'BOTOLARUS:v1:AEAD',
};
