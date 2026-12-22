package id.botolarus.app

import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.CryptoBox
import id.botolarus.app.core.Hop
import id.botolarus.app.core.IdentityCodec
import id.botolarus.app.core.Protocol
import id.botolarus.app.core.SealRequest
import id.botolarus.app.core.ChannelType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundleFactoryTest {

    private val serverPublicKey = "FsdxpRsbf+OgVUwSvOncBM8dI+h8Qi15trFm2ShKeDI="
    private val serverHash = BundleFactory.recipientHashForServer(serverPublicKey)

    private fun signer(): Pair<String, String> {
        val (privateKey, publicKey) = CryptoBox.ed25519KeyPair()
        return CryptoBox.toBase64(privateKey) to CryptoBox.toBase64(publicKey)
    }

    private fun publicBundle(nowSec: Long = 1_760_000_000L): JSONObject {
        val (privateKey, publicKey) = signer()
        return BundleFactory.seal(
            SealRequest(
                channelType = ChannelType.PUBLIC_REPORT,
                priorityTier = 2,
                plaintext = """{"kind":"report","category":"LOGISTIK","title":"Uji coba","text":"Isi laporan uji coba yang cukup panjang.","action":"","alias":"Penguji"}""".toByteArray(),
                serverPublicKeyB64 = serverPublicKey,
                signerPublicKeyB64 = publicKey,
                signerPrivateKeyB64 = privateKey,
                originCorridor = "karimunjawa",
                nowSec = nowSec,
            ),
        )
    }

    @Test
    fun publicBundleSealsWithServerKeyAndValidProofOfWork() {
        val now = 1_760_000_000L
        val bundle = publicBundle(now)
        val errors = BundleFactory.verify(bundle, serverHash, nowSec = now + 60)
        assertTrue("errors: $errors", errors.isEmpty())
        assertEquals(serverHash, bundle.getString("recipient_hash"))
        assertEquals("PUBLIC_REPORT", bundle.getString("channel_type"))
        assertEquals(8, bundle.getInt("copy_quota"))
        for (field in listOf(
            "bundle_id", "channel_type", "priority_tier", "ttl_expiry", "created_at", "recipient_hash",
            "copy_quota", "hop_log", "ciphertext", "signature", "pow", "signer_public_key",
        )) {
            assertTrue("field $field hilang", bundle.has(field))
        }
        assertTrue(BundleFactory.powDigest(bundle.getString("bundle_id"), bundle.getString("pow")).startsWith("0000"))
        val cipher = CryptoBox.fromBase64(bundle.getString("ciphertext"))
        assertEquals(bundle.getInt("payload_size") + Protocol.AEAD_TAG_BYTES, cipher.size)
        assertTrue(cipher.size <= Protocol.MAX_CIPHERTEXT_BYTES)
    }

    @Test
    fun privateBundleRoundTripDecryptsOnlyWithRecipientKey() {
        val now = 1_760_000_000L
        val (recipientPrivate, recipientPublic) = CryptoBox.x25519KeyPair()
        val recipientPublicB64 = CryptoBox.toBase64(recipientPublic)
        val recipientPrivateB64 = CryptoBox.toBase64(recipientPrivate)
        val (signerPrivate, signerPublic) = signer()
        val plaintext = """{"kind":"text","title":"Rahasia","text":"Hanya penerima yang bisa membaca."}""".toByteArray()
        val bundle = BundleFactory.seal(
            SealRequest(
                channelType = ChannelType.PRIVATE,
                priorityTier = 3,
                plaintext = plaintext,
                recipientPublicKeyB64 = recipientPublicB64,
                serverPublicKeyB64 = serverPublicKey,
                signerPublicKeyB64 = signerPublic,
                signerPrivateKeyB64 = signerPrivate,
                originCorridor = "masalembu",
                nowSec = now,
            ),
        )
        assertTrue(BundleFactory.verify(bundle, serverHash, nowSec = now + 60).isEmpty())
        assertEquals(BundleFactory.recipientHashForPublicKey(recipientPublicB64), bundle.getString("recipient_hash"))
        assertEquals("", bundle.getString("pow"))
        val decrypted = BundleFactory.decryptPayload(bundle, recipientPrivateB64, recipientPublicB64)
        assertEquals(String(plaintext), String(decrypted))

        // Relay tidak punya kunci privat penerima: kunci lain harus gagal.
        val (otherPrivate, otherPublic) = CryptoBox.x25519KeyPair()
        assertThrows(Exception::class.java) {
            BundleFactory.decryptPayload(bundle, CryptoBox.toBase64(otherPrivate), CryptoBox.toBase64(otherPublic))
        }
    }

    @Test
    fun tamperedSignedFieldIsRejected() {
        val now = 1_760_000_000L
        val bundle = publicBundle(now)
        bundle.put("priority_tier", 3)
        val errors = BundleFactory.verify(bundle, serverHash, nowSec = now + 60)
        assertTrue(errors.contains("invalid_signature"))
    }

    @Test
    fun expiredAndBadPowBundlesAreRejected() {
        val now = 1_760_000_000L
        val bundle = publicBundle(now)
        val expiredErrors = BundleFactory.verify(bundle, serverHash, nowSec = now + 7 * 86400L + 1)
        assertTrue(expiredErrors.contains("bundle_expired"))

        bundle.put("pow", "palsu")
        val powErrors = BundleFactory.verify(bundle, serverHash, nowSec = now + 60)
        assertTrue(powErrors.contains("invalid_proof_of_work"))
    }

    @Test
    fun mutableRoutingFieldsDoNotBreakSignature() {
        val now = 1_760_000_000L
        val bundle = publicBundle(now)
        BundleFactory.appendHop(bundle, "semarang", now + 3600)
        bundle.put("copy_quota", 3)
        val errors = BundleFactory.verify(bundle, serverHash, nowSec = now + 60)
        assertTrue("errors: $errors", errors.isEmpty())
        assertEquals(2, BundleFactory.parseHopLog(bundle).size)
        assertEquals("semarang", BundleFactory.parseHopLog(bundle).last().corridor)
    }

    @Test
    fun recipientCodeRoundTrip() {
        val (_, publicKey) = CryptoBox.x25519KeyPair()
        val publicB64 = CryptoBox.toBase64(publicKey)
        val code = IdentityCodec.encodeRecipientCode(publicB64)
        assertTrue(code.startsWith("BA1"))
        assertEquals(publicB64, IdentityCodec.decodeRecipientCode(code))
        assertEquals(publicB64, IdentityCodec.decodeRecipientCode("  $code\n"))
        assertEquals(null, IdentityCodec.decodeRecipientCode("bukan-kode"))
        assertEquals(null, IdentityCodec.decodeRecipientCode("BA1pendek"))
    }

    @Test
    fun decryptsAndVerifiesBundlesCreatedByNodeServerScript() {
        val stream = javaClass.classLoader!!.getResourceAsStream("node_bundles_fixture.json")
        assertNotNull("Fixture Node tidak ditemukan", stream)
        val fixture = JSONObject(stream!!.bufferedReader().use { it.readText() })
        val now = fixture.getLong("now") + 3600
        val expectedServerHash = BundleFactory.recipientHashForServer(fixture.getString("server_public_key"))
        assertEquals(serverHash, expectedServerHash)

        val publicBundle = fixture.getJSONObject("public_bundle")
        val publicErrors = BundleFactory.verify(publicBundle, expectedServerHash, nowSec = now)
        assertTrue("public errors: $publicErrors", publicErrors.isEmpty())

        val privatePart = fixture.getJSONObject("private")
        val privateBundle = privatePart.getJSONObject("bundle")
        val privateErrors = BundleFactory.verify(privateBundle, expectedServerHash, nowSec = now)
        assertTrue("private errors: $privateErrors", privateErrors.isEmpty())
        val decrypted = BundleFactory.decryptPayload(
            privateBundle,
            privatePart.getString("recipient_private_key"),
            privatePart.getString("recipient_public_key"),
        )
        assertEquals(privatePart.getString("plaintext"), String(decrypted, Charsets.UTF_8))
        assertEquals(
            privatePart.getString("recipient_hash"),
            BundleFactory.recipientHashForPublicKey(privatePart.getString("recipient_public_key")),
        )
    }

    @Test
    fun writesKotlinBundleFixtureForNodeInteropTest() {
        val now = System.currentTimeMillis() / 1000
        val (privateKey, publicKey) = signer()
        val plaintext = """{"kind":"report","category":"KESEHATAN","title":"Fixture Kotlin untuk Node","text":"Laporan ini dibuat oleh BundleFactory Kotlin dan harus bisa didekripsi server Node.","action":"Tidak ada.","alias":"Penguji Kotlin"}"""
        val bundle = BundleFactory.seal(
            SealRequest(
                channelType = ChannelType.PUBLIC_REPORT,
                priorityTier = 2,
                plaintext = plaintext.toByteArray(Charsets.UTF_8),
                serverPublicKeyB64 = serverPublicKey,
                signerPublicKeyB64 = publicKey,
                signerPrivateKeyB64 = privateKey,
                originCorridor = "biak",
                hopLog = listOf(Hop("biak", now), Hop("sorong", now + 600)),
                nowSec = now,
            ),
        )
        assertTrue(BundleFactory.verify(bundle, serverHash, nowSec = now + 30).isEmpty())
        val outDir = File("build/interop").apply { mkdirs() }
        val outFile = File(outDir, "kotlin_bundle.json")
        outFile.writeText(
            JSONObject()
                .put("notice", "Dibuat oleh BundleFactoryTest; dipakai tests/interop.test.js")
                .put("server_public_key", serverPublicKey)
                .put("bundle", bundle)
                .toString(2),
        )
        assertTrue(outFile.exists())
        assertFalse(outFile.readText().isBlank())
    }
}
