package id.botolarus.app.transport

import id.botolarus.app.core.CryptoBox

/**
 * Bloom filter ringkas untuk negosiasi "bundle_id apa yang sudah kamu punya?".
 * Ukuran 1024 byte (8192 bit) dengan 3 fungsi hash; cukup untuk ratusan bundle
 * dengan tingkat false positive rendah.
 */
class BloomFilter(private val bits: ByteArray = ByteArray(SIZE_BYTES)) {

    fun add(key: String) {
        for (i in 0 until HASH_COUNT) setBit(indexFor(key, i), true)
    }

    fun mightContain(key: String): Boolean {
        for (i in 0 until HASH_COUNT) {
            if (!getBit(indexFor(key, i))) return false
        }
        return true
    }

    fun toBase64(): String = CryptoBox.toBase64(bits)

    private fun setBit(index: Int, value: Boolean) {
        val byteIndex = index ushr 3
        val mask = 1 shl (index and 7)
        if (value) bits[byteIndex] = (bits[byteIndex].toInt() or mask).toByte()
        else bits[byteIndex] = (bits[byteIndex].toInt() and mask.inv()).toByte()
    }

    private fun getBit(index: Int): Boolean {
        val byteIndex = index ushr 3
        return (bits[byteIndex].toInt() shr (index and 7)) and 1 == 1
    }

    companion object {
        const val SIZE_BYTES = 1024
        const val SIZE_BITS = SIZE_BYTES * 8
        const val HASH_COUNT = 3

        fun fromBase64(text: String): BloomFilter {
            val raw = CryptoBox.fromBase64(text)
            val normalized = if (raw.size == SIZE_BYTES) raw else raw.copyOf(SIZE_BYTES)
            return BloomFilter(normalized)
        }

        fun indexFor(key: String, hashIndex: Int): Int {
            val digest = CryptoBox.sha256(key.toByteArray(Charsets.UTF_8))
            val offset = hashIndex * 4
            val value = ((digest[offset].toInt() and 0xff) shl 24) or
                ((digest[offset + 1].toInt() and 0xff) shl 16) or
                ((digest[offset + 2].toInt() and 0xff) shl 8) or
                (digest[offset + 3].toInt() and 0xff)
            return (value and 0x7fffffff) % SIZE_BITS
        }
    }
}
