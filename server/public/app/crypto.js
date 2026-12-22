/**
 * BOTOL ARUS — browser cryptography for the web client.
 * Same wire format as Android (BundleFactory.kt) and the Node server (server/src/bundle.js):
 *   X25519 ephemeral + HKDF-SHA256 + AES-256-GCM (AEAD), Ed25519 signature, mini PoW.
 * Uses WebCrypto only. No dependencies.
 */
const encoder = new TextEncoder();

const PROTO = {
  VERSION: 1,
  PAYLOAD_ALG: 'X25519-HKDF-SHA256-AES-256-GCM',
  MAX_PAYLOAD_BYTES: 500 * 1024,
  SIGNATURE_FIELDS: [
    'v', 'bundle_id', 'channel_type', 'priority_tier', 'ttl_expiry', 'created_at',
    'recipient_hash', 'payload_alg', 'ephemeral_public_key', 'nonce', 'ciphertext',
    'payload_size', 'signer_public_key', 'pow',
  ],
  DOMAIN_BUNDLE_ID: 'BOTOLARUS:bundle:v1:',
  DOMAIN_RECIPIENT: 'BOTOLARUS:recipient:v1:',
  DOMAIN_SERVER: 'BOTOLARUS:server:v1:',
  KDF_INFO: 'BOTOLARUS:v1:AEAD',
  POW_DIFFICULTY_PUBLIC: 4,
  COPY_QUOTA: 8,
  MAX_TTL_DAYS: 14,
};

export function bytesToB64(bytes) {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

export function b64ToBytes(b64) {
  const binary = atob(String(b64 || '').replace(/\s+/g, ''));
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) out[i] = binary.charCodeAt(i);
  return out;
}

export function b64urlEncode(bytes) {
  return bytesToB64(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export function b64urlDecode(text) {
  const normalized = String(text || '').replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  return b64ToBytes(padded);
}

export function bytesToHex(bytes) {
  let out = '';
  for (const byte of bytes) out += byte.toString(16).padStart(2, '0');
  return out;
}

function concatBytes(...arrays) {
  const total = arrays.reduce((sum, part) => sum + part.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const part of arrays) {
    out.set(part, offset);
    offset += part.length;
  }
  return out;
}

async function sha256HexOfBytes(...parts) {
  const digest = await crypto.subtle.digest('SHA-256', concatBytes(...parts));
  return bytesToHex(new Uint8Array(digest));
}

const sha256HexOfText = (...parts) => sha256HexOfBytes(...parts.map((part) => encoder.encode(part)));

export function cryptoAvailable() {
  return typeof crypto !== 'undefined' && !!crypto.subtle && typeof crypto.subtle.generateKey === 'function';
}

export function recipientHashForServer(serverPublicKeyB64) {
  return sha256HexOfBytes(encoder.encode(PROTO.DOMAIN_SERVER), b64ToBytes(serverPublicKeyB64));
}

export function recipientHashForPublicKey(publicKeyB64) {
  return sha256HexOfBytes(encoder.encode(PROTO.DOMAIN_RECIPIENT), b64ToBytes(publicKeyB64));
}

/** "BA1" + raw 32-byte X25519 public key in unpadded Base64URL. Same as IdentityCodec.kt. */
export function encodeRecipientCode(publicKeyB64) {
  return `BA1${b64urlEncode(b64ToBytes(publicKeyB64))}`;
}

export function decodeRecipientCode(input) {
  if (!input) return null;
  const compact = String(input).replace(/\s+/g, '');
  if (!compact.startsWith('BA1') || compact.length < 6) return null;
  try {
    const raw = b64urlDecode(compact.slice(3));
    return raw.length === 32 ? bytesToB64(raw) : null;
  } catch {
    return null;
  }
}

/** Creates a local X25519 + Ed25519 identity. Keys stay in this browser (demo). */
export async function generateIdentity() {
  if (!cryptoAvailable()) throw new Error('Browser ini tidak mendukung WebCrypto.');
  const x = await crypto.subtle.generateKey({ name: 'X25519' }, true, ['deriveBits']);
  const xPubRaw = new Uint8Array(await crypto.subtle.exportKey('raw', x.publicKey));
  const xPrivJwk = await crypto.subtle.exportKey('jwk', x.privateKey);

  const ed = await crypto.subtle.generateKey({ name: 'Ed25519' }, true, ['sign', 'verify']);
  const edPubRaw = new Uint8Array(await crypto.subtle.exportKey('raw', ed.publicKey));
  const edPrivJwk = await crypto.subtle.exportKey('jwk', ed.privateKey);

  return {
    xPubB64: bytesToB64(xPubRaw),
    xPrivJwk,
    edPubB64: bytesToB64(edPubRaw),
    edPrivJwk,
    recipientCode: encodeRecipientCode(bytesToB64(xPubRaw)),
  };
}

async function minePow(bundleId, difficulty) {
  if (!difficulty) return '';
  const target = '0'.repeat(difficulty);
  const prefix = encoder.encode(`${bundleId}:`);
  for (let counter = 0; ; counter += 1) {
    const candidate = counter.toString(36);
    const digest = await sha256HexOfBytes(prefix, encoder.encode(candidate));
    if (digest.startsWith(target)) return candidate;
  }
}

/**
 * Seals one bundle exactly like the Android app and the Node demo client.
 * Returns the bundle object ready for POST /api/v1/bundles.
 */
export async function sealBundle({
  identity,
  meta,
  channelType,
  priorityTier,
  title = '',
  text = '',
  action = '',
  alias = 'Warga Nusantara',
  category = 'KOMUNITAS',
  recipientCode = '',
  originCorridor,
  ttlDays = 7,
  nowSec = Math.floor(Date.now() / 1000),
}) {
  if (!cryptoAvailable()) throw new Error('Browser ini tidak mendukung WebCrypto.');
  if (!identity?.edPrivJwk || !identity?.edPubB64 || !identity?.recipientCode) {
    throw new Error('Identitas lokal belum siap.');
  }
  const isPrivate = channelType === 'PRIVATE';
  const recipientB64 = isPrivate ? decodeRecipientCode(recipientCode) : meta?.server_public_key;
  if (!recipientB64) throw new Error(isPrivate ? 'Kode botol penerima tidak valid.' : 'Kunci publik server belum termuat.');
  const recipientRaw = b64ToBytes(recipientB64);
  if (recipientRaw.length !== 32) throw new Error('Kunci publik penerima harus 32 byte.');

  const recipientHash = isPrivate
    ? await recipientHashForPublicKey(recipientB64)
    : (meta.server_recipient_hash || await recipientHashForServer(meta.server_public_key));

  const payload = isPrivate
    ? {
      kind: 'text',
      ...(title.trim() ? { title: title.trim() } : {}),
      ...(text.trim() ? { text: text.trim() } : {}),
      alias,
      reply_to: identity.recipientCode,
    }
    : {
      kind: 'report',
      category,
      title: title.trim(),
      text: text.trim(),
      action: action.trim(),
      alias,
    };
  const plaintext = encoder.encode(JSON.stringify(payload));
  if (!plaintext.length) throw new Error('Payload kosong.');
  if (plaintext.length > PROTO.MAX_PAYLOAD_BYTES) throw new Error('Payload melebihi batas 500 KB.');

  const priority = channelType === 'ALERT' ? 1 : Math.min(3, Math.max(1, Number(priorityTier) || 2));
  const ttl = Math.min(PROTO.MAX_TTL_DAYS, Math.max(1, Number(ttlDays) || 7));
  const createdAt = Math.floor(nowSec);
  const ttlExpiry = createdAt + ttl * 86400;

  const ephemeral = await crypto.subtle.generateKey({ name: 'X25519' }, true, ['deriveBits']);
  const ephPubRaw = new Uint8Array(await crypto.subtle.exportKey('raw', ephemeral.publicKey));
  const ephPubB64 = bytesToB64(ephPubRaw);
  const nonce = crypto.getRandomValues(new Uint8Array(12));
  const nonceB64 = bytesToB64(nonce);
  const signerPublicB64 = identity.edPubB64;

  const aad = [
    String(PROTO.VERSION), channelType, String(priority), String(ttlExpiry), String(createdAt),
    recipientHash, PROTO.PAYLOAD_ALG, ephPubB64, nonceB64, signerPublicB64,
  ].join('|');

  const recipientKey = await crypto.subtle.importKey('raw', recipientRaw, { name: 'X25519' }, false, []);
  const sharedBits = await crypto.subtle.deriveBits({ name: 'X25519', public: recipientKey }, ephemeral.privateKey, 256);
  const salt = new Uint8Array(await crypto.subtle.digest('SHA-256', concatBytes(ephPubRaw, recipientRaw)));
  const hkdfKey = await crypto.subtle.importKey('raw', sharedBits, 'HKDF', false, ['deriveBits']);
  const keyBits = await crypto.subtle.deriveBits(
    { name: 'HKDF', hash: 'SHA-256', salt, info: encoder.encode(PROTO.KDF_INFO) },
    hkdfKey,
    256,
  );
  const aesKey = await crypto.subtle.importKey('raw', keyBits, { name: 'AES-GCM' }, false, ['encrypt']);
  const ciphertext = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: nonce, additionalData: encoder.encode(aad), tagLength: 128 },
    aesKey,
    plaintext,
  ));
  const ciphertextB64 = bytesToB64(ciphertext);
  const bundleId = await sha256HexOfText(PROTO.DOMAIN_BUNDLE_ID, nonceB64, ':', ciphertextB64, ':', signerPublicB64);
  const pow = await minePow(bundleId, isPrivate ? 0 : PROTO.POW_DIFFICULTY_PUBLIC);

  const fields = {
    v: PROTO.VERSION,
    bundle_id: bundleId,
    channel_type: channelType,
    priority_tier: priority,
    ttl_expiry: ttlExpiry,
    created_at: createdAt,
    recipient_hash: recipientHash,
    payload_alg: PROTO.PAYLOAD_ALG,
    ephemeral_public_key: ephPubB64,
    nonce: nonceB64,
    ciphertext: ciphertextB64,
    payload_size: plaintext.length,
    signer_public_key: signerPublicB64,
    pow,
  };
  const canonical = PROTO.SIGNATURE_FIELDS.map((field) => String(fields[field] ?? '')).join('|');
  const edKey = await crypto.subtle.importKey('jwk', identity.edPrivJwk, { name: 'Ed25519' }, false, ['sign']);
  const signature = new Uint8Array(await crypto.subtle.sign({ name: 'Ed25519' }, edKey, encoder.encode(canonical)));

  return {
    ...fields,
    signature: bytesToB64(signature),
    copy_quota: PROTO.COPY_QUOTA,
    hop_log: [{ corridor: originCorridor, ts: createdAt }],
  };
}
