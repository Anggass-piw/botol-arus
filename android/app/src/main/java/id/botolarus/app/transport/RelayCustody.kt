package id.botolarus.app.transport

import id.botolarus.app.core.CryptoBox
import id.botolarus.app.core.Delegation
import org.json.JSONArray
import org.json.JSONObject

/** Kuota diturunkan dari rantai + jumlah serah-terima yang tersimpan di bundle_json. */
class RelayCustody(
    val publicKey: String,
    private val privateKey: String,
    private val load: (String) -> JSONObject?,
    private val save: (String, JSONObject) -> Unit,
) {
    fun chain(b: JSONObject): List<Delegation.Record> = runCatching {
        val a = b.optJSONArray("delegation") ?: return emptyList()
        require(a.length() <= 3)
        (0 until a.length()).map { i ->
            val p = a.getString(i).split("|")
            Delegation.Record(p[0], p[1], p[2].toInt(), CryptoBox.fromBase64(p[3]))
        }
    }.getOrDefault(emptyList())

    private fun encode(c: List<Delegation.Record>) =
        JSONArray().apply { c.forEach { put("${it.from}|${it.to}|${it.step}|${CryptoBox.toBase64(it.signature)}") } }

    private fun granted(b: JSONObject, receiver: String): Int? {
        val c = chain(b)
        val origin = b.optString("signer_public_key")
        if (c.isEmpty()) return if (!b.has("delegation") && origin == receiver) Delegation.ROOT_QUOTA else null
        return Delegation.verify(c, b.optString("bundle_id"), origin, receiver) { m, s, k ->
            runCatching { CryptoBox.ed25519Verify(m, s, CryptoBox.fromBase64(k)) }.getOrDefault(false)
        }
    }

    /** Catat dulu, baru kirim: crash hanya menghanguskan salinan, tidak menggandakan. */
    fun delegate(id: String, peer: String, outgoing: JSONObject): Boolean = synchronized(LOCK) {
        val mine = load(id) ?: return false
        val total = granted(mine, publicKey) ?: return false
        val done = mine.optInt("handoffs", 0)
        if (mine.optBoolean("flagged") || peer.isEmpty() || peer.contains('|') || Delegation.remaining(total, done) <= 1) return false
        val c = chain(mine)
        val issued = mine.optJSONArray("issued") ?: JSONArray()
        if ((0 until issued.length()).any { issued.getString(it) == peer }) return false
        if (peer == mine.optString("signer_public_key") || c.any { it.to == peer }) return false
        val next = Delegation.append(c, id, publicKey, peer, done + 1) {
            CryptoBox.ed25519Sign(it, CryptoBox.fromBase64(privateKey))
        }
        mine.put("issued", issued.put(peer)).put("handoffs", done + 1).put("copy_quota", Delegation.remaining(total, done + 1))
        save(id, mine)
        outgoing.put("delegation", encode(next)).put("copy_quota", total shr (done + 1))
        outgoing.remove("handoffs")
        outgoing.remove("flagged")
        outgoing.remove("issued")
        true
    }

    /** Sah: set kuota dari rantai. Tidak sah: false. */
    fun accept(incoming: JSONObject): Boolean {
        val q = granted(incoming, publicKey) ?: return false
        if (chain(incoming).isEmpty()) return false
        incoming.put("copy_quota", q)
        incoming.remove("handoffs")
        incoming.remove("flagged")
        incoming.remove("issued")
        return true
    }

    /** Bukti delegasi ganda dari peer: hentikan penyebaran botol ini. */
    fun reconcile(id: String, peerBundle: JSONObject): Boolean = synchronized(LOCK) {
        val mine = load(id) ?: return false
        val theirs = chain(peerBundle)
        val holder = theirs.lastOrNull()?.to ?: return false
        val probe = JSONObject(mine.toString()).put("delegation", peerBundle.optJSONArray("delegation"))
        if (granted(probe, holder) == null || !Delegation.conflicts(chain(mine), theirs)) return false
        save(id, mine.put("flagged", true).put("copy_quota", 1))
        true
    }

    private companion object { val LOCK = Any() }
}
