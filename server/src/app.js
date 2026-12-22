import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  MAX_REQUEST_BYTES,
  POW_DIFFICULTY_PRIVATE,
  POW_DIFFICULTY_PUBLIC,
  PROTOCOL_VERSION,
  REPORT_CATEGORIES,
} from './constants.js';
import { catalogForClient, corridorName } from './corridors.js';
import {
  ed25519Sign,
  fromB64,
  b64,
  x25519PublicRawFromPrivate,
  x25519PrivateKeyObject,
} from './crypto.js';
import {
  canonicalForSignature,
  decryptPayload,
  normalizeReportPayload,
  recipientHashForServer,
  verifyBundle,
} from './bundle.js';
import { moderateReport } from './moderation.js';
import { createStore } from './store.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const DEFAULT_PUBLIC_DIR = path.join(__dirname, '..', 'public');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.webp': 'image/webp',
};

class HttpError extends Error {
  constructor(statusCode, code, details) {
    super(code);
    this.statusCode = statusCode;
    this.code = code;
    this.details = details;
  }
}

function readBody(req, limit) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > limit) {
        reject(new HttpError(413, 'request_too_large'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

async function readJson(req, limit = MAX_REQUEST_BYTES) {
  const raw = await readBody(req, limit);
  if (!raw.length) throw new HttpError(400, 'empty_body');
  try {
    return JSON.parse(raw.toString('utf8'));
  } catch {
    throw new HttpError(400, 'invalid_json');
  }
}

function sendJson(res, statusCode, payload) {
  const body = Buffer.from(JSON.stringify(payload));
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': body.length,
    'Cache-Control': 'no-store',
    'Access-Control-Allow-Origin': '*',
  });
  res.end(body);
}

function normalizePrivateKey(serverPrivateKeyB64) {
  const raw = fromB64(serverPrivateKeyB64);
  if (raw.length !== 32) throw new Error('Server private key must be 32 raw bytes (base64).');
  const keyObject = x25519PrivateKeyObject(raw);
  return { privateRaw: raw, keyObject, publicRaw: x25519PublicRawFromPrivate(keyObject) };
}

export function createBotolArusServer(options = {}) {
  const now = options.now || (() => Math.floor(Date.now() / 1000));
  const adminToken = options.adminToken || process.env.ADMIN_TOKEN || 'gamarsa-dev-admin';
  const rateLimitPerHour = options.rateLimitPerHour ?? Number(process.env.RATE_LIMIT_PER_HOUR || 40);
  const publicDir = options.publicDir || DEFAULT_PUBLIC_DIR;
  const keyPath = options.keyFile || process.env.KEYS_FILE || path.join(__dirname, '..', 'keys', 'server-key.json');
  let serverPrivateKeyB64 = options.serverPrivateKeyB64 || process.env.SERVER_PRIVATE_KEY;
  if (!serverPrivateKeyB64) {
    const keyJson = JSON.parse(fs.readFileSync(keyPath, 'utf8'));
    serverPrivateKeyB64 = keyJson.private_key_b64;
  }
  const serverKeys = normalizePrivateKey(serverPrivateKeyB64);
  const serverPublicKeyB64 = b64(serverKeys.publicRaw);
  const serverRecipientHash = recipientHashForServer(serverKeys.publicRaw);
  const store = createStore(options.dbPath || ':memory:');
  const startedAt = now();
  let duplicatesBlockedThisRun = 0;
  let uploadsThisRun = 0;

  function requireAdmin(req) {
    const header = req.headers.authorization || '';
    const supplied = header.startsWith('Bearer ') ? header.slice(7) : '';
    if (!supplied || supplied !== adminToken) throw new HttpError(401, 'admin_unauthorized');
  }

  function ackFor(row) {
    return {
      bundle_id: row.bundle_id,
      status: row.status,
      duplicate: row.duplicate_count > 0,
      report_id: row.channel_type === 'PRIVATE' ? null : row.bundle_id,
      server_time: now(),
      dedup_ack: true,
    };
  }

  function processBundle(bundle) {
    const nowSec = now();
    const verification = verifyBundle(bundle, { serverRecipientHash, now: nowSec });
    if (!verification.ok) {
      return { statusCode: 422, body: { status: 'rejected', errors: verification.errors, receipt: null } };
    }

    const existing = store.findBundleRow(bundle.bundle_id);
    if (existing) {
      const updated = store.incrementDuplicate(bundle.bundle_id);
      duplicatesBlockedThisRun += 1;
      return {
        statusCode: 200,
        body: { status: 'duplicate', receipt: ackFor(updated) },
      };
    }

    if (rateLimitPerHour > 0) {
      const recent = store.countRecentBySigner(bundle.signer_public_key, nowSec - 3600);
      if (recent >= rateLimitPerHour) {
        return { statusCode: 429, body: { status: 'rejected', errors: ['rate_limit_exceeded'], receipt: null } };
      }
    }

    const isPublic = bundle.channel_type !== 'PRIVATE';
    let report = null;
    let reasons = [];
    let status;

    if (isPublic) {
      let plaintext;
      try {
        plaintext = decryptPayload(bundle, serverKeys.privateRaw, serverKeys.publicRaw);
      } catch {
        return { statusCode: 422, body: { status: 'rejected', errors: ['decrypt_failed'], receipt: null } };
      }
      if (plaintext.length !== bundle.payload_size) {
        return { statusCode: 422, body: { status: 'rejected', errors: ['payload_size_mismatch'], receipt: null } };
      }
      const normalized = normalizeReportPayload(plaintext);
      if (!normalized.ok) {
        return { statusCode: 422, body: { status: 'rejected', errors: [normalized.error], receipt: null } };
      }
      report = normalized.report;
      const moderation = moderateReport(report);
      reasons = moderation.reasons;
      status = moderation.flagged ? 'pending' : 'published';
    } else {
      status = 'stored';
    }

    const row = store.insertBundle(bundle, {
      status,
      receivedAt: nowSec,
      decidedAt: isPublic && status === 'published' ? nowSec : null,
      publishedAt: isPublic && status === 'published' ? nowSec : null,
      report,
      reasons,
    });
    uploadsThisRun += 1;
    return {
      statusCode: 201,
      body: {
        status: 'accepted',
        receipt: {
          ...ackFor(row),
          moderation: isPublic ? (status === 'pending' ? 'pending_review' : 'published') : 'sealed_private',
        },
      },
    };
  }

  function handleApi(req, res, url) {
    const method = req.method || 'GET';
    const pathname = url.pathname;

    if (method === 'GET' && (pathname === '/health' || pathname === '/api/v1/health')) {
      return sendJson(res, 200, { ok: true, service: 'gamarsa-botol-arus', protocol: PROTOCOL_VERSION, time: now() });
    }

    if (method === 'GET' && pathname === '/api/v1/meta') {
      return sendJson(res, 200, {
        protocol: PROTOCOL_VERSION,
        server_public_key: serverPublicKeyB64,
        server_recipient_hash: serverRecipientHash,
        server_key_fingerprint: serverRecipientHash.slice(0, 16),
        pow_difficulty_public: POW_DIFFICULTY_PUBLIC,
        pow_difficulty_private: POW_DIFFICULTY_PRIVATE,
        report_categories: REPORT_CATEGORIES,
        corridors: catalogForClient(),
        profile: path.basename(keyPath) === 'server-key.json' ? 'development_shipped_key' : 'custom_key',
      });
    }

    if (method === 'GET' && pathname === '/api/v1/stats') {
      const stats = store.stats();
      return sendJson(res, 200, {
        ...stats,
        reports_published: Number(stats.reports_published || 0),
        reports_pending: Number(stats.reports_pending || 0),
        reports_rejected: Number(stats.reports_rejected || 0),
        bundles_received: Number(stats.bundles_received || 0),
        duplicates_blocked: Number(stats.duplicates_blocked || 0),
        private_holding: Number(stats.private_holding || 0),
        private_delivered: Number(stats.private_delivered || 0),
        corridors_total: catalogForClient().length,
        server_time: now(),
      });
    }

    if (method === 'POST' && pathname === '/api/v1/bundles') {
      return readJson(req).then((body) => {
        if (!body || typeof body !== 'object' || !body.bundle) throw new HttpError(400, 'bundle_missing');
        const result = processBundle(body.bundle);
        sendJson(res, result.statusCode, result.body);
      });
    }

    const inboxMatch = pathname.match(/^\/api\/v1\/inbox\/([0-9a-f]{64})$/);
    if (method === 'GET' && inboxMatch) {
      const bundles = store.listInbox(inboxMatch[1]);
      return sendJson(res, 200, { recipient_hash: inboxMatch[1], count: bundles.length, bundles });
    }

    const inboxAckMatch = pathname.match(/^\/api\/v1\/inbox\/([0-9a-f]{64})\/ack$/);
    if (method === 'POST' && inboxAckMatch) {
      return readJson(req, 64 * 1024).then((body) => {
        const ids = Array.isArray(body?.bundle_ids) ? body.bundle_ids.filter((id) => typeof id === 'string').slice(0, 100) : [];
        let acknowledged = 0;
        for (const id of ids) {
          if (store.markDelivered(id, inboxAckMatch[1], now())) acknowledged += 1;
        }
        sendJson(res, 200, { acknowledged });
      });
    }

    if (method === 'GET' && pathname === '/api/v1/reports') {
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 100)));
      const reports = store.listPublished(limit);
      return sendJson(res, 200, { count: reports.length, reports });
    }

    const reportMatch = pathname.match(/^\/api\/v1\/reports\/([0-9a-f]{64})$/);
    if (method === 'GET' && reportMatch) {
      const report = store.getReport(reportMatch[1]);
      if (!report || report.status !== 'published') throw new HttpError(404, 'report_not_found');
      return sendJson(res, 200, { report });
    }

    if (pathname.startsWith('/api/v1/admin/')) {
      requireAdmin(req);
      if (method === 'GET' && pathname === '/api/v1/admin/reports') {
        const status = url.searchParams.get('status') || 'pending';
        if (!['pending', 'published', 'rejected'].includes(status)) throw new HttpError(400, 'invalid_status');
        const reports = store.listByStatus(status, 200);
        return sendJson(res, 200, { count: reports.length, reports });
      }
      const moderateMatch = pathname.match(/^\/api\/v1\/admin\/reports\/([0-9a-f]{64})\/moderate$/);
      if (method === 'POST' && moderateMatch) {
        return readJson(req, 16 * 1024).then((body) => {
          const decision = body?.decision;
          if (!['publish', 'reject'].includes(decision)) throw new HttpError(400, 'invalid_decision');
          const existing = store.getReport(moderateMatch[1]);
          if (!existing) throw new HttpError(404, 'report_not_found');
          const updated = store.setDecision(moderateMatch[1], decision === 'publish' ? 'published' : 'rejected', now());
          sendJson(res, 200, { report: updated });
        });
      }
    }

    throw new HttpError(404, 'not_found');
  }

  function serveStatic(req, res, url) {
    if (req.method !== 'GET' && req.method !== 'HEAD') throw new HttpError(405, 'method_not_allowed');
    const requested = url.pathname === '/' ? '/index.html' : decodeURIComponent(url.pathname);
    const root = path.resolve(publicDir);
    let filePath = path.resolve(root, `.${requested}`);
    if (filePath !== root && !filePath.startsWith(root + path.sep)) throw new HttpError(403, 'forbidden');
    // Direktori (mis. /app/ atau /app) dilayani lewat index.html di dalamnya.
    if (fs.existsSync(filePath) && fs.statSync(filePath).isDirectory()) {
      filePath = path.join(filePath, 'index.html');
      if (!filePath.startsWith(root + path.sep)) throw new HttpError(403, 'forbidden');
    }
    if (!fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) throw new HttpError(404, 'not_found');
    const ext = path.extname(filePath).toLowerCase();
    const data = fs.readFileSync(filePath);
    res.writeHead(200, {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Content-Length': data.length,
      'Cache-Control': (ext === '.html' || ext === '.js' || ext === '.css') ? 'no-cache' : 'public, max-age=300',
    });
    if (req.method === 'HEAD') res.end();
    else res.end(data);
  }

  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
    try {
      if (req.method === 'OPTIONS') {
        res.writeHead(204, {
          'Access-Control-Allow-Origin': '*',
          'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
          'Access-Control-Allow-Headers': 'Content-Type,Authorization',
          'Access-Control-Max-Age': '600',
        });
        res.end();
        return;
      }
      if (url.pathname.startsWith('/api/') || url.pathname === '/health') {
        await handleApi(req, res, url);
      } else {
        serveStatic(req, res, url);
      }
    } catch (error) {
      if (error instanceof HttpError) {
        sendJson(res, error.statusCode, { error: error.code, details: error.details });
        return;
      }
      console.error('[botol-arus] request error:', error);
      sendJson(res, 500, { error: 'internal_error' });
    }
  });

  return {
    server,
    store,
    config: {
      serverPublicKeyB64,
      serverRecipientHash,
      adminToken,
      rateLimitPerHour,
      time: now,
      startedAt,
    },
    close() {
      store.close();
    },
  };
}

export { corridorName, canonicalForSignature, ed25519Sign };
