import crypto from 'node:crypto';

// Prefix DER untuk membungkus kunci mentah 32 byte menjadi objek Key Node.js.
const X25519_SPKI_PREFIX = Buffer.from('302a300506032b656e032100', 'hex');
const X25519_PKCS8_PREFIX = Buffer.from('302e020100300506032b656e04220420', 'hex');
const ED25519_SPKI_PREFIX = Buffer.from('302a300506032b6570032100', 'hex');
const ED25519_PKCS8_PREFIX = Buffer.from('302e020100300506032b657004220420', 'hex');

export function b64(buf) {
  return Buffer.from(buf).toString('base64');
}

export function fromB64(text) {
  return Buffer.from(String(text || ''), 'base64');
}

export function sha256Hex(...parts) {
  const hash = crypto.createHash('sha256');
  for (const part of parts) hash.update(part);
  return hash.digest('hex');
}

export function randomBytes(length) {
  return crypto.randomBytes(length);
}

export function x25519PublicKeyObject(raw32) {
  return crypto.createPublicKey({
    key: Buffer.concat([X25519_SPKI_PREFIX, raw32]),
    format: 'der',
    type: 'spki',
  });
}

export function x25519PrivateKeyObject(raw32) {
  return crypto.createPrivateKey({
    key: Buffer.concat([X25519_PKCS8_PREFIX, raw32]),
    format: 'der',
    type: 'pkcs8',
  });
}

export function x25519PublicRawFromPrivate(privateKeyObject) {
  const der = crypto.createPublicKey(privateKeyObject).export({ format: 'der', type: 'spki' });
  return der.subarray(-32);
}

export function x25519Generate() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('x25519');
  return {
    publicKeyRaw: publicKey.export({ format: 'der', type: 'spki' }).subarray(-32),
    privateKeyRaw: privateKey.export({ format: 'der', type: 'pkcs8' }).subarray(-32),
  };
}

export function x25519SharedSecret(privateKeyRaw, peerPublicKeyRaw) {
  return crypto.diffieHellman({
    privateKey: x25519PrivateKeyObject(privateKeyRaw),
    publicKey: x25519PublicKeyObject(peerPublicKeyRaw),
  });
}

/** HKDF-SHA256: extract lalu expand satu blok 32 byte. */
export function hkdfSha256(ikm, salt, info, length = 32) {
  return Buffer.from(crypto.hkdfSync('sha256', ikm, salt, info, length));
}

export function deriveBundleKey(sharedSecret, ephemeralPublicRaw, recipientPublicRaw, info) {
  const salt = crypto.createHash('sha256').update(ephemeralPublicRaw).update(recipientPublicRaw).digest();
  return hkdfSha256(sharedSecret, salt, Buffer.from(info, 'utf8'), 32);
}

export function aesGcmEncrypt(key, nonce, aad, plaintext) {
  const cipher = crypto.createCipheriv('aes-256-gcm', key, nonce);
  cipher.setAAD(Buffer.from(aad, 'utf8'));
  const body = Buffer.concat([cipher.update(plaintext), cipher.final()]);
  const tag = cipher.getAuthTag();
  return Buffer.concat([body, tag]);
}

export function aesGcmDecrypt(key, nonce, aad, ciphertextWithTag) {
  if (ciphertextWithTag.length < 16) throw new Error('ciphertext_too_short');
  const body = ciphertextWithTag.subarray(0, -16);
  const tag = ciphertextWithTag.subarray(-16);
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, nonce);
  decipher.setAAD(Buffer.from(aad, 'utf8'));
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(body), decipher.final()]);
}

export function ed25519Generate() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ed25519');
  return {
    publicKeyRaw: publicKey.export({ format: 'der', type: 'spki' }).subarray(-32),
    privateKeyRaw: privateKey.export({ format: 'der', type: 'pkcs8' }).subarray(-32),
  };
}

export function ed25519PublicKeyObject(raw32) {
  return crypto.createPublicKey({
    key: Buffer.concat([ED25519_SPKI_PREFIX, raw32]),
    format: 'der',
    type: 'spki',
  });
}

export function ed25519PrivateKeyObject(raw32) {
  return crypto.createPrivateKey({
    key: Buffer.concat([ED25519_PKCS8_PREFIX, raw32]),
    format: 'der',
    type: 'pkcs8',
  });
}

export function ed25519Sign(message, privateKeyRaw) {
  return crypto.sign(null, Buffer.from(message), ed25519PrivateKeyObject(privateKeyRaw));
}

export function ed25519Verify(message, signature, publicKeyRaw) {
  try {
    return crypto.verify(null, Buffer.from(message), ed25519PublicKeyObject(publicKeyRaw), signature);
  } catch {
    return false;
  }
}
