// Klien demo BOTOL ARUS. Dipakai oleh scripts/seed.js dan tests.
// Algoritma di sini identik dengan CryptoBox + BundleFactory di aplikasi Android.
import { b64, ed25519Generate } from '../src/crypto.js';
import { recipientHashForPublicKey, sealBundle } from '../src/bundle.js';

export async function getMeta(baseUrl) {
  const response = await fetch(`${baseUrl.replace(/\/$/, '')}/api/v1/meta`);
  if (!response.ok) throw new Error(`meta_failed_${response.status}`);
  return response.json();
}

export function createSigner() {
  const keys = ed25519Generate();
  return {
    publicKeyB64: b64(keys.publicKeyRaw),
    privateKeyB64: b64(keys.privateKeyRaw),
  };
}

export function buildReportBundle({
  meta,
  signer,
  category,
  title,
  text,
  action = '',
  alias = 'Warga Nusantara',
  channelType = 'PUBLIC_REPORT',
  priorityTier = 2,
  corridor,
  hopLog,
  media = null,
  now = Math.floor(Date.now() / 1000),
  ttlDays = 7,
  copyQuota = 8,
}) {
  const payload = {
    kind: 'report',
    category,
    title,
    text,
    action,
    alias,
  };
  if (media) payload.media = media;
  return sealBundle({
    channelType,
    priorityTier: channelType === 'ALERT' ? 1 : priorityTier,
    plaintext: payload,
    serverPublicKeyB64: meta.server_public_key,
    signerPrivateKeyB64: signer.privateKeyB64,
    signerPublicKeyB64: signer.publicKeyB64,
    corridor: corridor || hopLog?.[0]?.corridor,
    hopLog,
    now,
    ttlDays,
    copyQuota,
  });
}

export function buildPrivateBundle({
  meta,
  signer,
  recipientPublicKeyB64,
  payload,
  corridor,
  hopLog,
  priorityTier = 2,
  now = Math.floor(Date.now() / 1000),
  ttlDays = 7,
}) {
  return sealBundle({
    channelType: 'PRIVATE',
    priorityTier,
    plaintext: payload,
    recipientPublicKeyB64,
    recipientHash: recipientHashForPublicKey(Buffer.from(recipientPublicKeyB64, 'base64')),
    serverPublicKeyB64: meta.server_public_key,
    signerPrivateKeyB64: signer.privateKeyB64,
    signerPublicKeyB64: signer.publicKeyB64,
    corridor: corridor || hopLog?.[0]?.corridor,
    hopLog,
    now,
    ttlDays,
  });
}

export async function uploadBundle(baseUrl, bundle) {
  const response = await fetch(`${baseUrl.replace(/\/$/, '')}/api/v1/bundles`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ bundle }),
  });
  let body = null;
  try { body = await response.json(); } catch { body = null; }
  return { statusCode: response.status, body };
}
