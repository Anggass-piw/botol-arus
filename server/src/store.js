import { DatabaseSync } from 'node:sqlite';
import { CORRIDORS, corridorName } from './corridors.js';

function haversineKm(a, b) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(b.lat - a.lat);
  const dLon = toRad(b.lon - a.lon);
  const s = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLon / 2) ** 2;
  return 6371 * 2 * Math.atan2(Math.sqrt(s), Math.sqrt(1 - s));
}

export function pathStats(hopLog) {
  const hops = Array.isArray(hopLog) ? hopLog : [];
  let distanceKm = 0;
  let previous = null;
  let minTs = Infinity;
  let maxTs = -Infinity;
  for (const hop of hops) {
    const point = CORRIDORS[hop?.corridor];
    if (point) {
      if (previous) distanceKm += haversineKm(previous, point);
      previous = point;
    }
    if (Number.isFinite(hop?.ts)) {
      minTs = Math.min(minTs, hop.ts);
      maxTs = Math.max(maxTs, hop.ts);
    }
  }
  const transitHours = Number.isFinite(minTs) && Number.isFinite(maxTs) ? Math.max(0, (maxTs - minTs) / 3600) : 0;
  return {
    hop_count: Math.max(0, hops.length - 1),
    distance_km: Math.round(distanceKm),
    transit_hours: Math.round(transitHours * 10) / 10,
    transit_days: Math.round((transitHours / 24) * 10) / 10,
    origin_corridor: hops[0]?.corridor || null,
  };
}

const SCHEMA = `
CREATE TABLE IF NOT EXISTS bundles (
  bundle_id TEXT PRIMARY KEY,
  channel_type TEXT NOT NULL,
  priority_tier INTEGER NOT NULL,
  ttl_expiry INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  recipient_hash TEXT NOT NULL,
  payload_alg TEXT NOT NULL,
  ephemeral_public_key TEXT NOT NULL,
  nonce TEXT NOT NULL,
  ciphertext TEXT NOT NULL,
  payload_size INTEGER NOT NULL,
  signer_public_key TEXT NOT NULL,
  signature TEXT NOT NULL,
  pow TEXT NOT NULL DEFAULT '',
  copy_quota INTEGER NOT NULL,
  hop_log TEXT NOT NULL,
  status TEXT NOT NULL,
  duplicate_count INTEGER NOT NULL DEFAULT 0,
  received_at INTEGER NOT NULL,
  decided_at INTEGER,
  published_at INTEGER,
  report_category TEXT,
  title TEXT,
  body TEXT,
  action TEXT,
  reporter_alias TEXT,
  media_mime TEXT,
  media_b64 TEXT,
  media_duration_ms INTEGER,
  origin_corridor TEXT,
  hop_count INTEGER NOT NULL DEFAULT 0,
  distance_km INTEGER NOT NULL DEFAULT 0,
  transit_hours REAL NOT NULL DEFAULT 0,
  moderation_reasons TEXT
);
CREATE INDEX IF NOT EXISTS idx_bundles_recipient ON bundles(recipient_hash, status);
CREATE INDEX IF NOT EXISTS idx_bundles_status ON bundles(status, published_at);
CREATE INDEX IF NOT EXISTS idx_bundles_signer ON bundles(signer_public_key, received_at);
`;

function parseJson(text, fallback) {
  try {
    return JSON.parse(text);
  } catch {
    return fallback;
  }
}

export function createStore(dbPath) {
  const db = new DatabaseSync(dbPath);
  db.exec('PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL;');
  db.exec(SCHEMA);

  const stmt = {
    insert: db.prepare(`
      INSERT INTO bundles (
        bundle_id, channel_type, priority_tier, ttl_expiry, created_at, recipient_hash, payload_alg,
        ephemeral_public_key, nonce, ciphertext, payload_size, signer_public_key, signature, pow,
        copy_quota, hop_log, status, received_at, decided_at, published_at, report_category, title, body,
        action, reporter_alias, media_mime, media_b64, media_duration_ms, origin_corridor, hop_count,
        distance_km, transit_hours, moderation_reasons
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `),
    find: db.prepare('SELECT * FROM bundles WHERE bundle_id = ?'),
    duplicate: db.prepare('UPDATE bundles SET duplicate_count = duplicate_count + 1 WHERE bundle_id = ?'),
    countBySignerSince: db.prepare('SELECT COUNT(*) AS total FROM bundles WHERE signer_public_key = ? AND received_at >= ?'),
    listPublished: db.prepare("SELECT * FROM bundles WHERE status = 'published' ORDER BY published_at DESC, received_at DESC LIMIT ?"),
    listByStatus: db.prepare('SELECT * FROM bundles WHERE status = ? ORDER BY received_at DESC LIMIT ?'),
    getReport: db.prepare('SELECT * FROM bundles WHERE bundle_id = ?'),
    setDecision: db.prepare('UPDATE bundles SET status = $status, decided_at = $decided_at, published_at = $published_at WHERE bundle_id = $id'),
    listInbox: db.prepare("SELECT * FROM bundles WHERE recipient_hash = ? AND status = 'stored' ORDER BY priority_tier ASC, created_at DESC LIMIT 100"),
    markDelivered: db.prepare("UPDATE bundles SET status = 'delivered', decided_at = ? WHERE bundle_id = ? AND recipient_hash = ? AND status = 'stored'"),
    stats: db.prepare(`
      SELECT
        COUNT(*) AS bundles_received,
        COALESCE(SUM(duplicate_count), 0) AS duplicates_blocked,
        SUM(CASE WHEN status = 'published' THEN 1 ELSE 0 END) AS reports_published,
        SUM(CASE WHEN status = 'pending' THEN 1 ELSE 0 END) AS reports_pending,
        SUM(CASE WHEN status = 'rejected' THEN 1 ELSE 0 END) AS reports_rejected,
        SUM(CASE WHEN status = 'stored' THEN 1 ELSE 0 END) AS private_holding,
        SUM(CASE WHEN status = 'delivered' THEN 1 ELSE 0 END) AS private_delivered
      FROM bundles
    `),
    purgeExpiredPrivate: db.prepare("DELETE FROM bundles WHERE channel_type = 'PRIVATE' AND status = 'stored' AND ttl_expiry < ?"),
  };

  function rowToBundle(row) {
    return {
      v: 1,
      bundle_id: row.bundle_id,
      channel_type: row.channel_type,
      priority_tier: row.priority_tier,
      ttl_expiry: row.ttl_expiry,
      created_at: row.created_at,
      recipient_hash: row.recipient_hash,
      payload_alg: row.payload_alg,
      ephemeral_public_key: row.ephemeral_public_key,
      nonce: row.nonce,
      ciphertext: row.ciphertext,
      payload_size: row.payload_size,
      signer_public_key: row.signer_public_key,
      pow: row.pow,
      signature: row.signature,
      copy_quota: row.copy_quota,
      hop_log: parseJson(row.hop_log, []),
    };
  }

  function rowToReport(row) {
    const hopLog = parseJson(row.hop_log, []).map((hop) => ({
      ...hop,
      name: corridorName(hop.corridor),
    }));
    return {
      id: row.bundle_id,
      status: row.status,
      channel_type: row.channel_type,
      priority_tier: row.priority_tier,
      category: row.report_category,
      title: row.title,
      body: row.body,
      action: row.action,
      alias: row.reporter_alias,
      media_mime: row.media_mime,
      media_b64: row.media_b64,
      media_duration_ms: row.media_duration_ms,
      signer_public_key: row.signer_public_key,
      signature_verified: true,
      received_at: row.received_at,
      published_at: row.published_at,
      created_at: row.created_at,
      duplicate_count: row.duplicate_count,
      moderation_reasons: parseJson(row.moderation_reasons, []),
      origin_corridor: row.origin_corridor,
      hop_count: row.hop_count,
      distance_km: row.distance_km,
      transit_hours: row.transit_hours,
      transit_days: Math.round((row.transit_hours / 24) * 10) / 10,
      hop_log: hopLog,
    };
  }

  return {
    db,

    insertBundle(bundle, extras) {
      const stats = pathStats(bundle.hop_log);
      stmt.insert.run(
        bundle.bundle_id,
        bundle.channel_type,
        bundle.priority_tier,
        bundle.ttl_expiry,
        bundle.created_at,
        bundle.recipient_hash,
        bundle.payload_alg,
        bundle.ephemeral_public_key,
        bundle.nonce,
        bundle.ciphertext,
        bundle.payload_size,
        bundle.signer_public_key,
        bundle.signature,
        bundle.pow || '',
        bundle.copy_quota,
        JSON.stringify(bundle.hop_log),
        extras.status,
        extras.receivedAt,
        extras.decidedAt ?? null,
        extras.publishedAt ?? null,
        extras.report?.category ?? null,
        extras.report?.title ?? null,
        extras.report?.body ?? null,
        extras.report?.action ?? null,
        extras.report?.alias ?? null,
        extras.report?.mediaMime ?? null,
        extras.report?.mediaB64 ?? null,
        extras.report?.mediaDurationMs ?? null,
        stats.origin_corridor,
        stats.hop_count,
        stats.distance_km,
        stats.transit_hours,
        extras.reasons ? JSON.stringify(extras.reasons) : null,
      );
      return stmt.find.get(bundle.bundle_id);
    },

    findBundleRow(bundleId) {
      return stmt.find.get(bundleId) || null;
    },

    incrementDuplicate(bundleId) {
      stmt.duplicate.run(bundleId);
      return stmt.find.get(bundleId);
    },

    countRecentBySigner(signerPublicKey, sinceEpoch) {
      return Number(stmt.countBySignerSince.get(signerPublicKey, sinceEpoch)?.total || 0);
    },

    listPublished(limit = 200) {
      return stmt.listPublished.all(limit).map(rowToReport);
    },

    listByStatus(status, limit = 200) {
      return stmt.listByStatus.all(status, limit).map(rowToReport);
    },

    getReport(bundleId) {
      const row = stmt.getReport.get(bundleId);
      return row ? rowToReport(row) : null;
    },

    setDecision(bundleId, status, nowEpoch) {
      stmt.setDecision.run({
        id: bundleId,
        status,
        decided_at: nowEpoch,
        published_at: status === 'published' ? nowEpoch : null,
      });
      return this.getReport(bundleId);
    },

    listInbox(recipientHash) {
      return stmt.listInbox.all(recipientHash).map(rowToBundle);
    },

    markDelivered(bundleId, recipientHash, nowEpoch) {
      return stmt.markDelivered.run(nowEpoch, bundleId, recipientHash).changes > 0;
    },

    stats() {
      return stmt.stats.get();
    },

    purgeExpiredPrivate(nowEpoch) {
      return stmt.purgeExpiredPrivate.run(nowEpoch).changes;
    },

    close() {
      db.close();
    },
  };
}
