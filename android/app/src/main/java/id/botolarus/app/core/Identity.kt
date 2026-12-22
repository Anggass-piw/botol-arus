package id.botolarus.app.core

import java.util.Base64

data class Identity(
    val alias: String,
    val x25519PrivateB64: String,
    val x25519PublicB64: String,
    val ed25519PrivateB64: String,
    val ed25519PublicB64: String,
) {
    val recipientCode: String get() = IdentityCodec.encodeRecipientCode(x25519PublicB64)
    val recipientHash: String get() = BundleFactory.recipientHashForPublicKey(x25519PublicB64)
}

/**
 * Kode botol: "BA1" + kunci publik X25519 mentah dalam Base64 URL tanpa padding.
 * Kode ini aman dibagikan; tanpa kunci privat penerima, isi botol tidak bisa dibuka.
 */
object IdentityCodec {
    fun encodeRecipientCode(x25519PublicB64: String): String =
        "BA1" + CryptoBox.toBase64Url(CryptoBox.fromBase64(x25519PublicB64))

    fun decodeRecipientCode(input: String?): String? {
        if (input.isNullOrBlank()) return null
        // Hanya buang spasi/baris baru; tanda '-' dan '_' adalah bagian sah dari Base64 URL.
        val compact = input.filterNot { it.isWhitespace() }
        if (!compact.startsWith("BA1")) return null
        val encoded = compact.substring(3)
        if (encoded.isEmpty()) return null
        return try {
            val padded = encoded + "=".repeat((4 - encoded.length % 4) % 4)
            val raw = Base64.getUrlDecoder().decode(padded)
            if (raw.size != 32) null else Base64.getEncoder().encodeToString(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun newIdentity(alias: String = "Warga Baru"): Identity {
        val (xPrivate, xPublic) = CryptoBox.x25519KeyPair()
        val (edPrivate, edPublic) = CryptoBox.ed25519KeyPair()
        return Identity(
            alias = alias,
            x25519PrivateB64 = CryptoBox.toBase64(xPrivate),
            x25519PublicB64 = CryptoBox.toBase64(xPublic),
            ed25519PrivateB64 = CryptoBox.toBase64(edPrivate),
            ed25519PublicB64 = CryptoBox.toBase64(edPublic),
        )
    }
}
