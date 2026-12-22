package id.botolarus.app

import id.botolarus.app.core.CryptoBox
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoBoxTest {

    @Test
    fun x25519AgreementIsSymmetricAndDeterministic() {
        val (privateA, publicA) = CryptoBox.x25519KeyPair()
        val (privateB, publicB) = CryptoBox.x25519KeyPair()
        val sharedAB = CryptoBox.x25519SharedSecret(privateA, publicB)
        val sharedBA = CryptoBox.x25519SharedSecret(privateB, publicA)
        assertArrayEquals(sharedAB, sharedBA)
        assertEquals(32, sharedAB.size)
    }

    @Test
    fun hkdfMatchesRfc5869TestVectorCase1() {
        // RFC 5869 Test Case 1 (tanpa info panjang; kita memakai 32 byte output).
        val ikm = ByteArray(22) { 0x0b }
        val salt = ByteArray(13) { it.toByte() }
        val info = ByteArray(10) { (0xf0 + it).toByte() }
        val expected = "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"
        assertEquals(expected, CryptoBox.toHex(CryptoBox.hkdfSha256(ikm, salt, info, 32)))
    }

    @Test
    fun aesGcmRoundTripAndTamperDetection() {
        val key = CryptoBox.randomBytes(32)
        val nonce = CryptoBox.randomBytes(12)
        val aad = "BOTOLARUS:aad:v1|uji".toByteArray()
        val plain = "Pesan rahasia dari pulau tanpa sinyal".toByteArray()
        val cipher = CryptoBox.aesGcmEncrypt(key, nonce, aad, plain)
        assertEquals(plain.size + 16, cipher.size)
        assertArrayEquals(plain, CryptoBox.aesGcmDecrypt(key, nonce, aad, cipher))

        val tampered = cipher.copyOf().also { it[2] = (it[2].toInt() xor 0x01).toByte() }
        assertThrows(Exception::class.java) { CryptoBox.aesGcmDecrypt(key, nonce, aad, tampered) }
        val wrongAad = "BOTOLARUS:aad:v1|lain".toByteArray()
        assertThrows(Exception::class.java) { CryptoBox.aesGcmDecrypt(key, nonce, wrongAad, cipher) }
    }

    @Test
    fun ed25519SignsAndRejectsTamperedMessage() {
        val (privateKey, publicKey) = CryptoBox.ed25519KeyPair()
        val message = "bundle_id=abc".toByteArray()
        val signature = CryptoBox.ed25519Sign(message, privateKey)
        assertEquals(64, signature.size)
        assertTrue(CryptoBox.ed25519Verify(message, signature, publicKey))
        assertFalse(CryptoBox.ed25519Verify("bundle_id=abd".toByteArray(), signature, publicKey))
        val tampered = signature.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() }
        assertFalse(CryptoBox.ed25519Verify(message, tampered, publicKey))
    }
}
