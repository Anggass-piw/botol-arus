package id.botolarus.app.core

import org.json.JSONArray
import org.json.JSONObject

data class SealRequest(
    val channelType: ChannelType,
    val priorityTier: Int,
    val plaintext: ByteArray,
    val recipientPublicKeyB64: String? = null,
    val serverPublicKeyB64: String,
    val serverRecipientHash: String? = null,
    val signerPublicKeyB64: String,
    val signerPrivateKeyB64: String,
    val originCorridor: String,
    val hopLog: List<Hop>? = null,
    val ttlDays: Int = Protocol.DEFAULT_TTL_DAYS,
    val copyQuota: Int = Protocol.INITIAL_COPY_QUOTA,
    val nowSec: Long = System.currentTimeMillis() / 1000,
    val powDifficulty: Int? = null,
)

/**
 * Pembuat dan pemverifikasi "Anatomi Botol".
 *
 * Field yang ditandatangani (imutable): v, bundle_id, channel_type, priority_tier, ttl_expiry,
 * created_at, recipient_hash, payload_alg, ephemeral_public_key, nonce, ciphertext, payload_size,
 * signer_public_key, pow.
 * Field routing yang boleh diubah relay: copy_quota dan hop_log.
 */
object BundleFactory {
    private val signatureFields = listOf(
        "v", "bundle_id", "channel_type", "priority_tier", "ttl_expiry", "created_at",
        "recipient_hash", "payload_alg", "ephemeral_public_key", "nonce", "ciphertext",
        "payload_size", "signer_public_key", "pow",
    )

    private fun text(bundle: JSONObject, field: String): String =
        if (bundle.isNull(field)) "" else bundle.opt(field)?.toString() ?: ""

    fun aadFor(
        channelType: String,
        priorityTier: Int,
        ttlExpiry: Long,
        createdAt: Long,
        recipientHash: String,
        ephemeralPublicB64: String,
        nonceB64: String,
        signerPublicB64: String,
    ): String = listOf(
        Protocol.VERSION.toString(),
        channelType,
        priorityTier.toString(),
        ttlExpiry.toString(),
        createdAt.toString(),
        recipientHash,
        Protocol.PAYLOAD_ALG,
        ephemeralPublicB64,
        nonceB64,
        signerPublicB64,
    ).joinToString("|")

    private fun aadForBundle(bundle: JSONObject): String = aadFor(
        channelType = text(bundle, "channel_type"),
        priorityTier = bundle.optInt("priority_tier"),
        ttlExpiry = bundle.optLong("ttl_expiry"),
        createdAt = bundle.optLong("created_at"),
        recipientHash = text(bundle, "recipient_hash"),
        ephemeralPublicB64 = text(bundle, "ephemeral_public_key"),
        nonceB64 = text(bundle, "nonce"),
        signerPublicB64 = text(bundle, "signer_public_key"),
    )

    fun canonicalForSignature(bundle: JSONObject): String =
        signatureFields.joinToString("|") { text(bundle, it) }

    fun computeBundleId(nonceB64: String, ciphertextB64: String, signerPublicB64: String): String =
        CryptoBox.toHex(
            CryptoBox.sha256(
                (Protocol.DOMAIN_BUNDLE_ID + nonceB64 + ":" + ciphertextB64 + ":" + signerPublicB64)
                    .toByteArray(Charsets.UTF_8),
            ),
        )

    fun recipientHashForPublicKey(publicKeyB64: String): String =
        CryptoBox.toHex(CryptoBox.sha256(Protocol.DOMAIN_RECIPIENT.toByteArray(Charsets.UTF_8), CryptoBox.fromBase64(publicKeyB64)))

    fun recipientHashForServer(serverPublicKeyB64: String): String =
        CryptoBox.toHex(CryptoBox.sha256(Protocol.DOMAIN_SERVER.toByteArray(Charsets.UTF_8), CryptoBox.fromBase64(serverPublicKeyB64)))

    fun powDigest(bundleId: String, pow: String): String =
        CryptoBox.toHex(CryptoBox.sha256("$bundleId:$pow".toByteArray(Charsets.UTF_8)))

    fun hasValidPow(bundleId: String, pow: String, difficulty: Int): Boolean {
        if (difficulty <= 0) return true
        if (!Regex("^[0-9a-zA-Z]{1,32}$").matches(pow)) return false
        return powDigest(bundleId, pow).startsWith("0".repeat(difficulty))
    }

    fun minePow(bundleId: String, difficulty: Int): String {
        if (difficulty <= 0) return ""
        val target = "0".repeat(difficulty)
        var counter = 0L
        while (true) {
            val candidate = counter.toString(36)
            if (powDigest(bundleId, candidate).startsWith(target)) return candidate
            counter += 1
        }
    }

    fun hopLogToJson(hops: List<Hop>): JSONArray {
        val array = JSONArray()
        for (hop in hops) {
            array.put(JSONObject().put("corridor", hop.corridor).put("ts", hop.ts))
        }
        return array
    }

    fun parseHopLog(array: JSONArray?): List<Hop> {
        if (array == null) return emptyList()
        val hops = ArrayList<Hop>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val corridor = item.optString("corridor", "")
            val ts = item.optLong("ts", 0L)
            if (corridor.isNotEmpty()) hops.add(Hop(corridor, ts))
        }
        return hops
    }

    fun parseHopLog(bundle: JSONObject): List<Hop> = parseHopLog(bundle.optJSONArray("hop_log"))

    /** Menambahkan koridor saat ini ke hop_log. Tidak mengubah tanda tangan karena hop_log bersifat mutable. */
    fun appendHop(bundle: JSONObject, corridor: String, tsSec: Long) {
        if (!Corridors.isValid(corridor)) return
        val hops = parseHopLog(bundle).toMutableList()
        if (hops.lastOrNull()?.corridor == corridor) return
        if (hops.size >= Protocol.MAX_HOP_LOG) {
            if (hops.size >= 2) hops.removeAt(1) else hops.removeAt(0)
        }
        hops.add(Hop(corridor, tsSec))
        bundle.put("hop_log", hopLogToJson(hops))
    }

    fun seal(request: SealRequest): JSONObject {
        val channel = request.channelType
        val isPublic = channel != ChannelType.PRIVATE
        require(isPublic || !request.recipientPublicKeyB64.isNullOrBlank()) { "Kunci publik penerima wajib untuk pesan pribadi" }
        require(request.plaintext.isNotEmpty()) { "Payload kosong" }
        require(request.plaintext.size <= Protocol.MAX_PAYLOAD_BYTES) { "Payload melebihi 500 KB" }
        require(request.priorityTier in 1..3) { "Prioritas harus 1..3" }
        require(Corridors.isValid(request.originCorridor)) { "Koridor asal tidak dikenal" }
        require(request.ttlDays in 1..Protocol.MAX_TTL_DAYS) { "TTL di luar batas" }

        val nowSec = request.nowSec
        val ttlExpiry = nowSec + request.ttlDays.toLong() * 86400L
        val recipientB64 = if (isPublic) request.serverPublicKeyB64 else request.recipientPublicKeyB64!!
        val recipientRaw = CryptoBox.fromBase64(recipientB64)
        require(recipientRaw.size == 32) { "Kunci publik penerima harus 32 byte" }
        val recipientHash = if (isPublic) {
            request.serverRecipientHash ?: recipientHashForServer(request.serverPublicKeyB64)
        } else {
            recipientHashForPublicKey(recipientB64)
        }

        val (ephemeralPrivate, ephemeralPublic) = CryptoBox.x25519KeyPair()
        val ephemeralPublicB64 = CryptoBox.toBase64(ephemeralPublic)
        val nonce = CryptoBox.randomBytes(12)
        val nonceB64 = CryptoBox.toBase64(nonce)

        val aad = aadFor(
            channelType = channel.name,
            priorityTier = request.priorityTier,
            ttlExpiry = ttlExpiry,
            createdAt = nowSec,
            recipientHash = recipientHash,
            ephemeralPublicB64 = ephemeralPublicB64,
            nonceB64 = nonceB64,
            signerPublicB64 = request.signerPublicKeyB64,
        )
        val shared = CryptoBox.x25519SharedSecret(ephemeralPrivate, recipientRaw)
        val key = CryptoBox.deriveBundleKey(shared, ephemeralPublic, recipientRaw)
        val ciphertext = CryptoBox.aesGcmEncrypt(key, nonce, aad.toByteArray(Charsets.UTF_8), request.plaintext)
        val ciphertextB64 = CryptoBox.toBase64(ciphertext)
        val bundleId = computeBundleId(nonceB64, ciphertextB64, request.signerPublicKeyB64)
        val difficulty = request.powDifficulty
            ?: if (isPublic) Protocol.POW_DIFFICULTY_PUBLIC else Protocol.POW_DIFFICULTY_PRIVATE
        val pow = minePow(bundleId, difficulty)

        val bundle = JSONObject()
        bundle.put("v", Protocol.VERSION)
        bundle.put("bundle_id", bundleId)
        bundle.put("channel_type", channel.name)
        bundle.put("priority_tier", request.priorityTier)
        bundle.put("ttl_expiry", ttlExpiry)
        bundle.put("created_at", nowSec)
        bundle.put("recipient_hash", recipientHash)
        bundle.put("payload_alg", Protocol.PAYLOAD_ALG)
        bundle.put("ephemeral_public_key", ephemeralPublicB64)
        bundle.put("nonce", nonceB64)
        bundle.put("ciphertext", ciphertextB64)
        bundle.put("payload_size", request.plaintext.size)
        bundle.put("signer_public_key", request.signerPublicKeyB64)
        bundle.put("pow", pow)

        val signature = CryptoBox.ed25519Sign(
            canonicalForSignature(bundle).toByteArray(Charsets.UTF_8),
            CryptoBox.fromBase64(request.signerPrivateKeyB64),
        )
        bundle.put("signature", CryptoBox.toBase64(signature))
        bundle.put("copy_quota", request.copyQuota.coerceIn(1, Protocol.INITIAL_COPY_QUOTA))
        bundle.put(
            "hop_log",
            hopLogToJson(request.hopLog ?: listOf(Hop(request.originCorridor, nowSec))),
        )
        return bundle
    }

    fun decryptPayload(bundle: JSONObject, recipientPrivateKeyB64: String, recipientPublicKeyB64: String): ByteArray {
        val ephemeralRaw = CryptoBox.fromBase64(text(bundle, "ephemeral_public_key"))
        val nonce = CryptoBox.fromBase64(text(bundle, "nonce"))
        val ciphertext = CryptoBox.fromBase64(text(bundle, "ciphertext"))
        val shared = CryptoBox.x25519SharedSecret(CryptoBox.fromBase64(recipientPrivateKeyB64), ephemeralRaw)
        val key = CryptoBox.deriveBundleKey(shared, ephemeralRaw, CryptoBox.fromBase64(recipientPublicKeyB64))
        return CryptoBox.aesGcmDecrypt(key, nonce, aadForBundle(bundle).toByteArray(Charsets.UTF_8), ciphertext)
    }

    /**
     * Verifikasi penuh sebelum relay menyimpan atau meneruskan bundle.
     * Mengembalikan daftar kode kesalahan; kosong berarti sah.
     */
    fun verify(
        bundle: JSONObject,
        expectedServerRecipientHash: String,
        nowSec: Long = System.currentTimeMillis() / 1000,
        checkPow: Boolean = true,
    ): List<String> {
        val errors = ArrayList<String>()
        fun requireText(field: String): String {
            val value = text(bundle, field)
            if (value.isEmpty()) errors.add("missing_$field")
            return value
        }

        if (bundle.optInt("v", -1) != Protocol.VERSION) errors.add("unsupported_version")
        val bundleId = requireText("bundle_id")
        val channelText = requireText("channel_type")
        val recipientHash = requireText("recipient_hash")
        val payloadAlg = requireText("payload_alg")
        val ephemeralB64 = requireText("ephemeral_public_key")
        val nonceB64 = requireText("nonce")
        val ciphertextB64 = requireText("ciphertext")
        val signerB64 = requireText("signer_public_key")
        val signatureB64 = requireText("signature")
        val pow = text(bundle, "pow")
        val priority = bundle.optInt("priority_tier", -1)
        val ttlExpiry = bundle.optLong("ttl_expiry", -1L)
        val createdAt = bundle.optLong("created_at", -1L)
        val payloadSize = bundle.optInt("payload_size", -1)
        val channel = ChannelType.entries.firstOrNull { it.name == channelText }

        if (channel == null) errors.add("invalid_channel_type")
        if (priority !in 1..3) errors.add("invalid_priority_tier")
        if (payloadAlg.isNotEmpty() && payloadAlg != Protocol.PAYLOAD_ALG) errors.add("unsupported_payload_alg")
        if (ttlExpiry <= nowSec) errors.add("bundle_expired")
        if (ttlExpiry > nowSec + Protocol.MAX_TTL_DAYS * 86400L + Protocol.TTL_CLOCK_SKEW_SECONDS) errors.add("ttl_too_long")
        if (createdAt > nowSec + Protocol.TTL_CLOCK_SKEW_SECONDS) errors.add("created_in_future")
        if (createdAt > 0 && ttlExpiry - createdAt > Protocol.MAX_TTL_DAYS * 86400L + Protocol.TTL_CLOCK_SKEW_SECONDS) errors.add("ttl_window_too_long")
        if (!Regex("^[0-9a-f]{64}$").matches(bundleId)) errors.add("invalid_bundle_id")
        if (!Regex("^[0-9a-f]{64}$").matches(recipientHash)) errors.add("invalid_recipient_hash")
        if (payloadSize !in 1..Protocol.MAX_PAYLOAD_BYTES) errors.add("payload_too_large")
        if (channel == ChannelType.ALERT && priority != 1) errors.add("alert_must_be_priority_1")
        if (channel != null && channel != ChannelType.PRIVATE && recipientHash != expectedServerRecipientHash) {
            errors.add("wrong_server_recipient_hash")
        }

        val ephemeral = runCatching { CryptoBox.fromBase64(ephemeralB64) }.getOrNull()
        val nonce = runCatching { CryptoBox.fromBase64(nonceB64) }.getOrNull()
        val ciphertext = runCatching { CryptoBox.fromBase64(ciphertextB64) }.getOrNull()
        val signer = runCatching { CryptoBox.fromBase64(signerB64) }.getOrNull()
        val signature = runCatching { CryptoBox.fromBase64(signatureB64) }.getOrNull()
        if (ephemeral?.size != 32) errors.add("invalid_ephemeral_public_key")
        if (nonce?.size != 12) errors.add("invalid_nonce")
        if (ciphertext == null || ciphertext.size != payloadSize + Protocol.AEAD_TAG_BYTES || ciphertext.size > Protocol.MAX_CIPHERTEXT_BYTES) {
            errors.add("ciphertext_size_mismatch")
        }
        if (signer?.size != 32) errors.add("invalid_signer_public_key")
        if (signature?.size != 64) errors.add("invalid_signature_length")

        if (bundleId.isNotEmpty()) {
            val expectedId = computeBundleId(nonceB64, ciphertextB64, signerB64)
            if (expectedId != bundleId) errors.add("bundle_id_mismatch")
            if (checkPow) {
                val difficulty = if (channel == ChannelType.PRIVATE) 0 else Protocol.POW_DIFFICULTY_PUBLIC
                if (!hasValidPow(bundleId, pow, difficulty)) errors.add("invalid_proof_of_work")
            }
        }

        val quota = bundle.optInt("copy_quota", -1)
        if (quota !in 1..Protocol.INITIAL_COPY_QUOTA) errors.add("invalid_copy_quota")
        val hopArray = bundle.optJSONArray("hop_log")
        if (hopArray == null || hopArray.length() !in 1..Protocol.MAX_HOP_LOG) {
            errors.add("invalid_hop_log")
        } else {
            for (i in 0 until hopArray.length()) {
                val hop = hopArray.optJSONObject(i)
                if (hop == null || !Corridors.isValid(hop.optString("corridor", "")) || !hop.has("ts")) {
                    errors.add("invalid_hop_entry")
                    break
                }
            }
        }

        if (signer?.size == 32 && signature?.size == 64) {
            val ok = CryptoBox.ed25519Verify(
                canonicalForSignature(bundle).toByteArray(Charsets.UTF_8),
                signature,
                signer,
            )
            if (!ok) errors.add("invalid_signature")
        }
        return errors
    }
}
