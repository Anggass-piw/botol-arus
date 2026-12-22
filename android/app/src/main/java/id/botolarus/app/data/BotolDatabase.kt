package id.botolarus.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.BundleSources
import id.botolarus.app.core.BundleStates
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.Contact
import id.botolarus.app.core.Hop
import id.botolarus.app.core.LocalBundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cache lokal terisolasi (SQLite di penyimpanan privat aplikasi).
 * bundle_json berisi amplop terenkripsi; baris yang sudah terunggah kehilangan bundle_json
 * tetapi menyisakan ringkasan dan hop_log untuk Peta Estafet.
 */
class BotolDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE bundles (
                bundle_id TEXT PRIMARY KEY,
                channel_type TEXT NOT NULL,
                priority_tier INTEGER NOT NULL,
                ttl_expiry INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                recipient_hash TEXT NOT NULL,
                copy_quota INTEGER NOT NULL,
                hop_log TEXT NOT NULL,
                state TEXT NOT NULL,
                summary TEXT NOT NULL,
                bundle_json TEXT,
                plaintext_json TEXT,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL,
                server_status TEXT,
                detail TEXT,
                uploaded_at INTEGER,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_bundles_state ON bundles(state)")
        db.execSQL(
            """
            CREATE TABLE contacts (
                code TEXT PRIMARY KEY,
                alias TEXT NOT NULL,
                public_key_b64 TEXT NOT NULL,
                added_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versi pertama; tidak ada migrasi.
    }

    fun insertOutgoing(bundle: JSONObject, summary: String, source: String, state: String = BundleStates.ACTIVE) {
        val values = baseValues(bundle, state, summary, source).apply {
            put("bundle_json", bundle.toString())
            put("size_bytes", bundle.toString().toByteArray(Charsets.UTF_8).size)
        }
        writableDatabase.insertWithOnConflict(TABLE_BUNDLES, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Menyimpan bundle yang diterima dari relay. Mengembalikan false jika sudah ada (deduplikasi lokal). */
    fun insertIncomingIfAbsent(bundle: JSONObject, summary: String = "Botol titipan"): Boolean {
        val id = bundle.getString("bundle_id")
        if (exists(id)) return false
        val json = bundle.toString()
        val values = baseValues(bundle, BundleStates.ACTIVE, summary, BundleSources.RELAY).apply {
            put("bundle_json", json)
            put("size_bytes", json.toByteArray(Charsets.UTF_8).size)
        }
        return writableDatabase.insertWithOnConflict(TABLE_BUNDLES, null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun insertInbox(bundle: JSONObject, plaintextJson: String, summary: String) {
        val values = baseValues(bundle, BundleStates.INBOX, summary, BundleSources.INBOX).apply {
            put("bundle_json", null as String?)
            put("plaintext_json", plaintextJson)
            put("size_bytes", plaintextJson.toByteArray(Charsets.UTF_8).size)
        }
        writableDatabase.insertWithOnConflict(TABLE_BUNDLES, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun baseValues(bundle: JSONObject, state: String, summary: String, source: String): ContentValues {
        val hopLog = BundleFactory.parseHopLog(bundle)
        return ContentValues().apply {
            put("bundle_id", bundle.getString("bundle_id"))
            put("channel_type", bundle.optString("channel_type", ChannelType.PRIVATE.name))
            put("priority_tier", bundle.optInt("priority_tier", 2))
            put("ttl_expiry", bundle.optLong("ttl_expiry", 0L))
            put("created_at", bundle.optLong("created_at", 0L))
            put("recipient_hash", bundle.optString("recipient_hash", ""))
            put("copy_quota", bundle.optInt("copy_quota", 1))
            put("hop_log", BundleFactory.hopLogToJson(hopLog).toString())
            put("state", state)
            put("summary", summary.take(90))
            put("source", source)
            put("updated_at", System.currentTimeMillis() / 1000)
        }
    }

    /** Menyimpan perubahan copy_quota/hop_log pada salinan lokal setelah pertukaran atau simulasi. */
    fun updateRouting(bundleId: String, bundle: JSONObject, detail: String? = null) {
        val json = bundle.toString()
        val values = ContentValues().apply {
            put("bundle_json", json)
            put("copy_quota", bundle.optInt("copy_quota", 1))
            put("hop_log", BundleFactory.hopLogToJson(BundleFactory.parseHopLog(bundle)).toString())
            put("size_bytes", json.toByteArray(Charsets.UTF_8).size)
            put("updated_at", System.currentTimeMillis() / 1000)
            if (detail != null) put("detail", detail)
        }
        writableDatabase.update(TABLE_BUNDLES, values, "bundle_id = ?", arrayOf(bundleId))
    }

    /** ACK gateway: hapus ciphertext dari cache, sisakan jejak hop untuk UI. */
    fun markUploaded(bundleId: String, finalBundle: JSONObject, serverStatus: String, detail: String?, nowSec: Long) {
        val values = ContentValues().apply {
            put("bundle_json", null as String?)
            put("state", BundleStates.UPLOADED)
            put("hop_log", BundleFactory.hopLogToJson(BundleFactory.parseHopLog(finalBundle)).toString())
            put("copy_quota", finalBundle.optInt("copy_quota", 1))
            put("server_status", serverStatus)
            put("detail", detail)
            put("uploaded_at", nowSec)
            put("updated_at", nowSec)
        }
        writableDatabase.update(TABLE_BUNDLES, values, "bundle_id = ?", arrayOf(bundleId))
    }

    fun markState(bundleId: String, state: String, detail: String?, nowSec: Long, clearCiphertext: Boolean = true) {
        val values = ContentValues().apply {
            put("state", state)
            put("detail", detail)
            put("updated_at", nowSec)
            if (clearCiphertext) putNull("bundle_json")
        }
        writableDatabase.update(TABLE_BUNDLES, values, "bundle_id = ?", arrayOf(bundleId))
    }

    fun bundleJson(bundleId: String): String? =
        readableDatabase.rawQuery("SELECT bundle_json FROM bundles WHERE bundle_id = ?", arrayOf(bundleId)).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        }

    fun exists(bundleId: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM bundles WHERE bundle_id = ? LIMIT 1", arrayOf(bundleId)).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun listAll(): List<LocalBundle> {
        val result = ArrayList<LocalBundle>()
        readableDatabase.rawQuery(
            """
            SELECT * FROM bundles
            ORDER BY
                CASE WHEN state = 'inbox' THEN 0 WHEN state = 'active' THEN 1 ELSE 2 END,
                CASE WHEN state = 'active' THEN priority_tier ELSE 9 END ASC,
                updated_at DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) result.add(readBundle(cursor))
        }
        return result
    }

    fun listActive(): List<LocalBundle> = listAll().filter { it.isActive }

    fun storageBytes(): Long {
        readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(LENGTH(CAST(bundle_json AS BLOB))), 0) AS total FROM bundles WHERE bundle_json IS NOT NULL",
            null,
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
    }

    fun contacts(): List<Contact> {
        val list = ArrayList<Contact>()
        readableDatabase.rawQuery("SELECT * FROM contacts ORDER BY added_at DESC", null).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Contact(
                        code = cursor.getString(cursor.getColumnIndexOrThrow("code")),
                        alias = cursor.getString(cursor.getColumnIndexOrThrow("alias")),
                        publicKeyB64 = cursor.getString(cursor.getColumnIndexOrThrow("public_key_b64")),
                        addedAt = cursor.getLong(cursor.getColumnIndexOrThrow("added_at")),
                    ),
                )
            }
        }
        return list
    }

    fun saveContact(code: String, alias: String, publicKeyB64: String) {
        val values = ContentValues().apply {
            put("code", code)
            put("alias", alias.take(40))
            put("public_key_b64", publicKeyB64)
            put("added_at", System.currentTimeMillis() / 1000)
        }
        writableDatabase.insertWithOnConflict(TABLE_CONTACTS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun readBundle(cursor: Cursor): LocalBundle {
        val hopText = cursor.getString(cursor.getColumnIndexOrThrow("hop_log"))
        val hops: List<Hop> = runCatching { BundleFactory.parseHopLog(JSONArray(hopText)) }.getOrDefault(emptyList())
        return LocalBundle(
            bundleId = cursor.getString(cursor.getColumnIndexOrThrow("bundle_id")),
            channelType = ChannelType.from(cursor.getString(cursor.getColumnIndexOrThrow("channel_type"))),
            priorityTier = cursor.getInt(cursor.getColumnIndexOrThrow("priority_tier")),
            ttlExpiry = cursor.getLong(cursor.getColumnIndexOrThrow("ttl_expiry")),
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
            recipientHash = cursor.getString(cursor.getColumnIndexOrThrow("recipient_hash")),
            copyQuota = cursor.getInt(cursor.getColumnIndexOrThrow("copy_quota")),
            hopLog = hops,
            state = cursor.getString(cursor.getColumnIndexOrThrow("state")),
            summary = cursor.getString(cursor.getColumnIndexOrThrow("summary")),
            sizeBytes = cursor.getInt(cursor.getColumnIndexOrThrow("size_bytes")),
            source = cursor.getString(cursor.getColumnIndexOrThrow("source")),
            json = cursor.getStringOrNull("bundle_json"),
            plaintextJson = cursor.getStringOrNull("plaintext_json"),
            serverStatus = cursor.getStringOrNull("server_status"),
            detail = cursor.getStringOrNull("detail"),
            uploadedAt = cursor.getLongOrNull("uploaded_at"),
            updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
        )
    }

    private fun Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    companion object {
        private const val DB_NAME = "botol_arus.db"
        private const val DB_VERSION = 1
        private const val TABLE_BUNDLES = "bundles"
        private const val TABLE_CONTACTS = "contacts"
    }
}
