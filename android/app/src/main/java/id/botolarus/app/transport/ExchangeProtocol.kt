package id.botolarus.app.transport

import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.Protocol
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

class ProtocolException(message: String) : Exception(message)

data class OutboundCopy(
    val bundleId: String,
    val bundle: JSONObject,
    val keptQuota: Int,
    val givenQuota: Int,
)

data class ExchangeResult(
    val sent: List<OutboundCopy>,
    val received: List<JSONObject>,
    val peerTag: String?,
)

/**
 * Negosiasi dan transfer di atas kanal Wi-Fi Direct.
 *
 * Urutan frame:
 *   HELLO  { magic, node, bloom }
 *   OFFER  { ids }            -> daftar bundle yang bisa saya berikan (L > 1, tidak ada di Bloom peer)
 *   WANT   { ids }            -> daftar bundle yang saya minta dari OFFER peer
 *   BUNDLE { bundle } ... DONE
 *   (pengirim lebih dulu adalah Group Owner, lalu peer membalas; ini mencegah deadlock buffer)
 *
 * Algoritma: Binary Spray-and-Wait. Pengirim membagi L menjadi floor(L/2) untuk dirinya
 * dan ceil(L/2) untuk penerima. Node dengan L = 1 tidak menawarkan bundle (mode wait).
 */
object ExchangeProtocol {

    fun selectCandidates(
        localBundles: List<JSONObject>,
        peerBloom: BloomFilter,
        corridor: String,
        nowSec: Long,
        maxCount: Int = Protocol.MAX_EXCHANGE_BUNDLES,
        maxBytes: Int = Protocol.MAX_EXCHANGE_BYTES,
    ): List<OutboundCopy> {
        val candidates = localBundles
            .filter { bundle ->
                val id = bundle.optString("bundle_id", "")
                val quota = bundle.optInt("copy_quota", 1)
                val expiry = bundle.optLong("ttl_expiry", 0L)
                id.isNotEmpty() && quota > 1 && expiry > nowSec && !peerBloom.mightContain(id)
            }
            .sortedWith(compareBy<JSONObject> { it.optInt("priority_tier", 3) }.thenBy { it.optLong("ttl_expiry", Long.MAX_VALUE) })

        val result = ArrayList<OutboundCopy>()
        var totalBytes = 0
        for (bundle in candidates) {
            if (result.size >= maxCount) break
            val originalId = bundle.optString("bundle_id")
            val originalSize = bundle.toString().toByteArray(Charsets.UTF_8).size
            if (result.isNotEmpty() && totalBytes + originalSize > maxBytes) continue
            val quota = bundle.optInt("copy_quota", 1)
            if (quota <= 1) continue
            val kept = quota / 2
            val given = quota - kept
            val outgoing = JSONObject(bundle.toString())
            outgoing.put("copy_quota", given)
            BundleFactory.appendHop(outgoing, corridor, nowSec)
            result.add(OutboundCopy(originalId, outgoing, kept, given))
            totalBytes += originalSize
        }
        return result
    }

    fun run(
        socket: Socket,
        isGroupOwner: Boolean,
        nodeTag: String,
        corridor: String,
        localBundles: List<JSONObject>,
        nowSec: Long = System.currentTimeMillis() / 1000,
        custody: RelayCustody? = null,
    ): ExchangeResult {
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

        val localIds = localBundles.mapNotNull { it.optString("bundle_id", "").takeIf { id -> id.isNotEmpty() } }.toSet()
        val localBloom = BloomFilter()
        localIds.forEach(localBloom::add)

        // 1. Deteksi & negosiasi ringkas: tukar Bloom filter.
        sendFrame(
            output,
            JSONObject()
                .put("type", "HELLO")
                .put("magic", Protocol.EXCHANGE_MAGIC)
                .put("node", nodeTag)
                .put("bloom", localBloom.toBase64())
                .put("relay_key", custody?.publicKey ?: "")
                .put("chains", JSONObject().apply {
                    localBundles.filter { it.has("delegation") }.take(64)
                        .forEach { put(it.optString("bundle_id"), it.optJSONArray("delegation")) }
                }),
        )
        val peerHello = readFrame(input)
        if (peerHello.optString("magic") != Protocol.EXCHANGE_MAGIC || peerHello.optString("type") != "HELLO") {
            throw ProtocolException("Peer bukan perangkat BOTOL ARUS")
        }
        val peerTag = peerHello.optString("node", "?").take(16)
        val peerBloom = runCatching { BloomFilter.fromBase64(peerHello.optString("bloom", "")) }.getOrDefault(BloomFilter())

        val peerKey = peerHello.optString("relay_key", "")
        peerHello.optJSONObject("chains")?.let { chains ->
            localIds.forEach { id ->
                chains.optJSONArray(id)?.let { custody?.reconcile(id, JSONObject().put("delegation", it)) }
            }
        }

        // 2. Tawarkan bundle yang belum dimiliki peer.
        val candidates = selectCandidates(localBundles, peerBloom, corridor, nowSec)
        val offeredIds = JSONArray()
        candidates.forEach { offeredIds.put(it.bundleId) }
        sendFrame(output, JSONObject().put("type", "OFFER").put("ids", offeredIds))

        // 3. Baca OFFER peer, kirim WANT untuk bundle yang belum kita miliki.
        val peerOffer = readFrame(input)
        if (peerOffer.optString("type") != "OFFER") throw ProtocolException("Frame OFFER tidak terduga")
        val wants = JSONArray()
        val offered = peerOffer.optJSONArray("ids") ?: JSONArray()
        val seenWants = HashSet<String>()
        for (i in 0 until offered.length()) {
            if (wants.length() >= Protocol.MAX_EXCHANGE_BUNDLES) break
            val id = offered.optString(i, "")
            if (id.isNotEmpty() && id !in localIds && seenWants.add(id)) wants.put(id)
        }
        sendFrame(output, JSONObject().put("type", "WANT").put("ids", wants))

        // 4. Baca WANT peer; hanya kirim bundle yang memang kita tawarkan.
        val peerWant = readFrame(input)
        if (peerWant.optString("type") != "WANT") throw ProtocolException("Frame WANT tidak terduga")
        val peerWantedIds = HashSet<String>()
        val wantedArray = peerWant.optJSONArray("ids") ?: JSONArray()
        for (i in 0 until wantedArray.length()) peerWantedIds.add(wantedArray.optString(i, ""))
        val toSend = candidates.filter { it.bundleId in peerWantedIds }

        val received = ArrayList<JSONObject>()

        val sent = ArrayList<OutboundCopy>()

        fun sendMine() {
            for (copy in toSend) {
                if (custody != null && !custody.delegate(copy.bundleId, peerKey, copy.bundle)) continue
                sent.add(copy)
                sendFrame(output, JSONObject().put("type", "BUNDLE").put("bundle", copy.bundle))
            }
            sendFrame(output, JSONObject().put("type", "DONE"))
        }

        fun readTheirs() {
            while (true) {
                val frame = readFrame(input)
                when (frame.optString("type")) {
                    "BUNDLE" -> {
                        val bundle = frame.optJSONObject("bundle") ?: throw ProtocolException("Bundle kosong")
                        if (received.size >= Protocol.MAX_EXCHANGE_BUNDLES) throw ProtocolException("Terlalu banyak bundle dalam satu sesi")
                        received.add(bundle)
                    }
                    "DONE" -> return
                    else -> Unit
                }
            }
        }

        if (isGroupOwner) {
            sendMine()
            readTheirs()
        } else {
            readTheirs()
            sendMine()
        }
        output.flush()

        return ExchangeResult(sent = sent, received = received, peerTag = peerTag)
    }

    private fun sendFrame(output: DataOutputStream, frame: JSONObject) {
        val bytes = frame.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > Protocol.MAX_FRAME_BYTES) throw ProtocolException("Frame melebihi batas")
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    private fun readFrame(input: DataInputStream): JSONObject {
        val length = input.readInt()
        if (length <= 0 || length > Protocol.MAX_FRAME_BYTES) throw ProtocolException("Panjang frame tidak sah: $length")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return JSONObject(String(bytes, Charsets.UTF_8))
    }
}
