import {
  AAD_FIELDS,
  AEAD_TAG_BYTES,
  CHANNEL_TYPES,
  DEFAULT_TTL_DAYS,
  DOMAIN,
  INITIAL_COPY_QUOTA,
  MAX_CIPHERTEXT_BYTES,
  MAX_HOP_LOG,
  MAX_PAYLOAD_BYTES,
  MAX_TTL_DAYS,
  PAYLOAD_ALG,
  POW_DIFFICULTY_PRIVATE,
  POW_DIFFICULTY_PUBLIC,
  PROTOCOL_VERSION,
  REPORT_CATEGORIES,
  SIGNATURE_FIELDS,
  TTL_CLOCK_SKEW_SECONDS,
} from './constants.js';
import {
  aesGcmDecrypt,
  aesGcmEncrypt,
  b64,
  deriveBundleKey,
  ed25519Sign,
  ed25519Verify,
  fromB64,
  randomBytes,
  sha256Hex,
  x25519Generate,
  x25519SharedSecret,
} from './crypto.js';
import { CORRIDOR_IDS } from './corridors.js';

export function aadFor(bundle) {
  return AAD_FIELDS.map((field) => (field === 'aad_version' ? PROTOCOL_VERSION : String(bundle[field] ?? ''))).join('|');
}

export function canonicalForSignature(bundle) {
  return SIGNATURE_FIELDS.map((field) => String(bundle[field] ?? '')).join('|');
}

export function computeBundleId({ nonce, ciphertext, signerPublicKey }) {
  return sha256Hex(DOMAIN.bundleId, nonce, ':', ciphertext, ':', signerPublicKey);
}

export function recipientHashForPublicKey(publicKeyRaw) {
  return sha256Hex(DOMAIN.recipient, publicKeyRaw);
}

export function recipientHashForServer(serverPublicKeyRaw) {
  return sha256Hex(DOMAIN.server, serverPublicKeyRaw);
}

export function powDigest(bundleId, pow) {
  return sha256Hex(`${bundleId}:${pow}`);
}

export function hasValidPow(bundleId, pow, difficulty) {
  if (!difficulty) return true;
  if (typeof pow !== 'string' || !/^[0-9a-zA-Z]{1,32}$/.test(pow)) return false;
  return powDigest(bundleId, pow).startsWith('0'.repeat(difficulty));
}

export function minePow(bundleId, difficulty, startAt = 0) {
  if (!difficulty) return '';
  const target = '0'.repeat(difficulty);
  for (let counter = startAt; ; counter += 1) {
    const candidate = counter.toString(36);
    if (powDigest(bundleId, candidate).startsWith(target)) return candidate;
  }
}

/**
 * Enkripsi payload dengan X25519 ephemeral + HKDF-SHA256 + AES-256-GCM.
 * Mengembalikan field yang masuk ke header bundle.
 */
export function encryptPayload({ plaintext, recipientPublicKeyRaw, now, channelType, priorityTier, ttlExpiry, recipientHash, signerPublicKeyB64 }) {
  const ephemeral = x25519Generate();
  const ephemeralPublicB64 = b64(ephemeral.publicKeyRaw);
  const nonce = randomBytes(12);
  const base = {
    channel_type: channelType,
    priority_tier: priorityTier,
    ttl_expiry: ttlExpiry,
    created_at: now,
    recipient_hash: recipientHash,
    payload_alg: PAYLOAD_ALG,
    ephemeral_public_key: ephemeralPublicB64,
    nonce: b64(nonce),
    signer_public_key: signerPublicKeyB64,
  };
  const shared = x25519SharedSecret(ephemeral.privateKeyRaw, recipientPublicKeyRaw);
  const key = deriveBundleKey(shared, ephemeral.publicKeyRaw, recipientPublicKeyRaw, DOMAIN.kdfInfo);
  const ciphertext = aesGcmEncrypt(key, nonce, aadFor(base), Buffer.from(plaintext));
  return {
    ...base,
    ciphertext: b64(ciphertext),
    payload_size: Buffer.from(plaintext).length,
  };
}

export function decryptPayload(bundle, recipientPrivateKeyRaw, recipientPublicKeyRaw) {
  const ephemeralPublicRaw = fromB64(bundle.ephemeral_public_key);
  const nonce = fromB64(bundle.nonce);
  if (ephemeralPublicRaw.length !== 32 || nonce.length !== 12) throw new Error('invalid_encryption_header');
  const shared = x25519SharedSecret(recipientPrivateKeyRaw, ephemeralPublicRaw);
  const key = deriveBundleKey(shared, ephemeralPublicRaw, recipientPublicKeyRaw, DOMAIN.kdfInfo);
  return aesGcmDecrypt(key, nonce, aadFor(bundle), fromB64(bundle.ciphertext));
}

/**
 * Membuat bundle lengkap (dipakai klien demo, seed, dan pengujian).
 * Di aplikasi Android, langkah yang sama dilakukan oleh CryptoBox + BundleFactory.
 */
export function sealBundle({
  channelType,
  priorityTier,
  plaintext,
  recipientPublicKeyB64,
  serverPublicKeyB64,
  recipientHash,
  signerPrivateKeyB64,
  signerPublicKeyB64,
  corridor,
  hopLog,
  ttlDays = DEFAULT_TTL_DAYS,
  copyQuota = INITIAL_COPY_QUOTA,
  now = Math.floor(Date.now() / 1000),
  powDifficulty,
}) {
  if (!CHANNEL_TYPES.includes(channelType)) throw new Error('invalid_channel_type');
  const isPublic = channelType !== 'PRIVATE';
  const recipientB64 = isPublic ? serverPublicKeyB64 : recipientPublicKeyB64;
  if (!recipientB64) throw new Error('recipient_public_key_missing');
  const recipientRaw = fromB64(recipientB64);
  const targetHash = isPublic ? recipientHashForServer(recipientRaw) : recipientHash || recipientHashForPublicKey(recipientRaw);
  const nowSec = Math.floor(now);
  const ttlExpiry = nowSec + ttlDays * 86400;
  const plain = Buffer.isBuffer(plaintext) ? plaintext : Buffer.from(typeof plaintext === 'string' ? plaintext : JSON.stringify(plaintext), 'utf8');
  if (plain.length > MAX_PAYLOAD_BYTES) throw new Error('payload_too_large');

  const encrypted = encryptPayload({
    plaintext: plain,
    recipientPublicKeyRaw: recipientRaw,
    now: nowSec,
    channelType,
    priorityTier,
    ttlExpiry,
    recipientHash: targetHash,
    signerPublicKeyB64,
  });

  const bundleId = computeBundleId({
    nonce: encrypted.nonce,
    ciphertext: encrypted.ciphertext,
    signerPublicKey: signerPublicKeyB64,
  });
  const difficulty = powDifficulty ?? (isPublic ? POW_DIFFICULTY_PUBLIC : POW_DIFFICULTY_PRIVATE);
  const pow = minePow(bundleId, difficulty);

  const bundle = {
    v: PROTOCOL_VERSION,
    bundle_id: bundleId,
    ...encrypted,
    pow,
  };
  bundle.signature = b64(ed25519Sign(canonicalForSignature(bundle), fromB64(signerPrivateKeyB64)));
  bundle.copy_quota = Math.max(1, Number(copyQuota) || 1);
  bundle.hop_log = hopLog || [{ corridor, ts: nowSec }];
  return bundle;
}

/**
 * Memverifikasi bagian yang tidak boleh diubah oleh relay:
 * bentuk field, ukuran, TTL, PoW, bundle_id, dan tanda tangan Ed25519.
 * copy_quota dan hop_log adalah state routing yang boleh berubah di relay.
 */
export function verifyBundle(bundle, { serverRecipientHash, now = Math.floor(Date.now() / 1000), checkPow = true } = {}) {
  const errors = [];
  if (!bundle || typeof bundle !== 'object' || Array.isArray(bundle)) return { ok: false, errors: ['bundle_not_object'] };

  const reqString = (field) => {
    if (typeof bundle[field] !== 'string' || bundle[field].length === 0) errors.push(`missing_${field}`);
  };

  if (bundle.v !== PROTOCOL_VERSION) errors.push('unsupported_version');
  [
    'bundle_id', 'channel_type', 'recipient_hash', 'payload_alg', 'ephemeral_public_key',
    'nonce', 'ciphertext', 'signer_public_key', 'signature',
  ].forEach(reqString);
  if (bundle.pow !== undefined && typeof bundle.pow !== 'string') errors.push('invalid_pow_type');
  if (!Number.isInteger(bundle.priority_tier) || bundle.priority_tier < 1 || bundle.priority_tier > 3) errors.push('invalid_priority_tier');
  if (!Number.isInteger(bundle.ttl_expiry)) errors.push('invalid_ttl_expiry');
  if (!Number.isInteger(bundle.created_at)) errors.push('invalid_created_at');
  if (!Number.isInteger(bundle.payload_size)) errors.push('invalid_payload_size');
  if (!CHANNEL_TYPES.includes(bundle.channel_type)) errors.push('invalid_channel_type');
  if (bundle.payload_alg !== PAYLOAD_ALG) errors.push('unsupported_payload_alg');
  if (errors.length) return { ok: false, errors };

  const nowSec = Math.floor(now);
  if (bundle.ttl_expiry <= nowSec) errors.push('bundle_expired');
  if (bundle.ttl_expiry > nowSec + MAX_TTL_DAYS * 86400 + TTL_CLOCK_SKEW_SECONDS) errors.push('ttl_too_long');
  if (bundle.created_at > nowSec + TTL_CLOCK_SKEW_SECONDS) errors.push('created_in_future');
  if (bundle.created_at < nowSec - 30 * 86400) errors.push('created_too_old');
  if (bundle.ttl_expiry - bundle.created_at > MAX_TTL_DAYS * 86400 + TTL_CLOCK_SKEW_SECONDS) errors.push('ttl_window_too_long');
  if (!/^[0-9a-f]{64}$/.test(bundle.bundle_id)) errors.push('invalid_bundle_id');
  if (!/^[0-9a-f]{64}$/.test(bundle.recipient_hash)) errors.push('invalid_recipient_hash');
  if (bundle.payload_size < 1 || bundle.payload_size > MAX_PAYLOAD_BYTES) errors.push('payload_too_large');
  if (bundle.channel_type === 'ALERT' && bundle.priority_tier !== 1) errors.push('alert_must_be_priority_1');
  if (bundle.channel_type !== 'PRIVATE' && serverRecipientHash && bundle.recipient_hash !== serverRecipientHash) {
    errors.push('wrong_server_recipient_hash');
  }

  const ephemeralRaw = fromB64(bundle.ephemeral_public_key);
  const nonceRaw = fromB64(bundle.nonce);
  const ciphertextRaw = fromB64(bundle.ciphertext);
  const signerRaw = fromB64(bundle.signer_public_key);
  const signatureRaw = fromB64(bundle.signature);
  if (ephemeralRaw.length !== 32) errors.push('invalid_ephemeral_public_key');
  if (nonceRaw.length !== 12) errors.push('invalid_nonce');
  if (ciphertextRaw.length !== bundle.payload_size + AEAD_TAG_BYTES || ciphertextRaw.length > MAX_CIPHERTEXT_BYTES) {
    errors.push('ciphertext_size_mismatch');
  }
  if (signerRaw.length !== 32) errors.push('invalid_signer_public_key');
  if (signatureRaw.length !== 64) errors.push('invalid_signature_length');

  const expectedId = computeBundleId({
    nonce: bundle.nonce,
    ciphertext: bundle.ciphertext,
    signerPublicKey: bundle.signer_public_key,
  });
  if (expectedId !== bundle.bundle_id) errors.push('bundle_id_mismatch');

  // Validasi state routing yang boleh diubah relay.
  if (!Number.isInteger(bundle.copy_quota) || bundle.copy_quota < 1 || bundle.copy_quota > INITIAL_COPY_QUOTA) errors.push('invalid_copy_quota');
  if (!Array.isArray(bundle.hop_log) || bundle.hop_log.length < 1 || bundle.hop_log.length > MAX_HOP_LOG) {
    errors.push('invalid_hop_log');
  } else {
    for (const hop of bundle.hop_log) {
      if (!hop || typeof hop !== 'object' || !CORRIDOR_IDS.includes(hop.corridor) || !Number.isInteger(hop.ts)) {
        errors.push('invalid_hop_entry');
        break;
      }
    }
  }

  if (checkPow) {
    const difficulty = bundle.channel_type === 'PRIVATE' ? POW_DIFFICULTY_PRIVATE : POW_DIFFICULTY_PUBLIC;
    if (!hasValidPow(bundle.bundle_id, bundle.pow, difficulty)) errors.push('invalid_proof_of_work');
  }

  if (signerRaw.length === 32 && signatureRaw.length === 64) {
    if (!ed25519Verify(canonicalForSignature(bundle), signatureRaw, signerRaw)) errors.push('invalid_signature');
  }

  return { ok: errors.length === 0, errors };
}

/** Validasi payload laporan publik setelah didekripsi server. */
export function normalizeReportPayload(bundle) {
  let payload;
  try {
    payload = JSON.parse(bundle.toString('utf8'));
  } catch {
    return { ok: false, error: 'payload_not_json' };
  }
  if (!payload || typeof payload !== 'object') return { ok: false, error: 'payload_not_object' };
  const category = String(payload.category || '').toUpperCase();
  const title = String(payload.title || '').trim();
  const body = String(payload.text || '').trim();
  const action = String(payload.action || '').trim();
  const alias = String(payload.alias || '').trim();
  if (!REPORT_CATEGORIES.includes(category)) return { ok: false, error: 'invalid_report_category' };
  if (title.length < 4 || title.length > 90) return { ok: false, error: 'invalid_report_title' };
  if (body.length < 10 || body.length > 3000) return { ok: false, error: 'invalid_report_body' };
  if (action.length > 240) return { ok: false, error: 'invalid_report_action' };
  if (alias.length > 40) return { ok: false, error: 'invalid_report_alias' };
  const media = payload.media && typeof payload.media === 'object' ? payload.media : null;
  const mediaMime = media ? String(media.mime || '') : '';
  const mediaB64 = media ? String(media.data_b64 || '') : '';
  if (media && !/^(image\/(webp|jpeg|png)|audio\/(ogg|opus|mp4|m4a|aac))$/.test(mediaMime)) {
    return { ok: false, error: 'invalid_media_mime' };
  }
  if (mediaB64 && Buffer.from(mediaB64, 'base64').length > 420 * 1024) return { ok: false, error: 'media_too_large' };
  return {
    ok: true,
    report: {
      category,
      title,
      body,
      action: action || null,
      alias: alias || 'Warga Nusantara',
      mediaMime: mediaMime || null,
      mediaB64: mediaB64 || null,
      mediaDurationMs: Number.isInteger(media?.duration_ms) ? media.duration_ms : null,
    },
  };
}
