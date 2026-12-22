package id.botolarus.app.core

/**
 * Rantai delegasi salinan (Binary Spray-and-Wait). "step" = serah-terima ke-n oleh pengirim;
 * penerima mendapat kuota pengirim >> step. Pemakaian ulang step hanya bisa dideteksi (conflicts).
 */
object Delegation {
    const val ROOT_QUOTA = 8

    class Record(val from: String, val to: String, val step: Int, val signature: ByteArray)

    fun message(bundleId: String, previous: ByteArray, from: String, to: String, step: Int): ByteArray =
        listOf("BA-DELEG1", bundleId, previous.joinToString("") { "%02x".format(it) }, from, to, step.toString())
            .joinToString("") { "${it.length}:$it" }
            .toByteArray(Charsets.UTF_8)

    fun append(
        chain: List<Record>, bundleId: String, from: String, to: String, step: Int,
        sign: (ByteArray) -> ByteArray,
    ): List<Record> {
        require(step in 1..3 && chain.fold(ROOT_QUOTA) { q, r -> q shr r.step } shr step >= 1) { "kuota habis" }
        val previous = chain.lastOrNull()?.signature ?: ByteArray(0)
        return chain + Record(from, to, step, sign(message(bundleId, previous, from, to, step)))
    }

    /** Kuota yang diterima [receiver], atau null bila rantai tidak sah. */
    fun verify(
        chain: List<Record>, bundleId: String, origin: String, receiver: String,
        check: (message: ByteArray, signature: ByteArray, publicKey: String) -> Boolean,
    ): Int? {
        if (chain.isEmpty() || chain.size > 3) return null
        var quota = ROOT_QUOTA
        var holder = origin
        var previous = ByteArray(0)
        val seen = hashSetOf(origin)
        for (r in chain) {
            if (r.from != holder || !seen.add(r.to)) return null
            if (!check(message(bundleId, previous, r.from, r.to, r.step), r.signature, r.from)) return null
            if (r.step !in 1..3) return null
            quota = quota shr r.step
            if (quota < 1) return null
            holder = r.to
            previous = r.signature
        }
        return if (holder == receiver) quota else null
    }

    /** Sisa kuota pemegang jujur setelah [handoffs] kali menyerahkan. */
    fun remaining(granted: Int, handoffs: Int): Int = (granted shr handoffs).coerceAtLeast(1)

    /** Delegasi ganda: pengirim memakai step yang sama (pada induk sama) untuk penerima berbeda. */
    fun conflicts(a: List<Record>, b: List<Record>): Boolean = a.indices.any { i ->
        i < b.size && (0 until i).all { a[it].signature.contentEquals(b[it].signature) } &&
            a[i].from == b[i].from && a[i].step == b[i].step && a[i].to != b[i].to
    }
}
