package id.botolarus.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import id.botolarus.app.core.CryptoBox
import id.botolarus.app.core.Identity
import id.botolarus.app.core.IdentityCodec
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Menyimpan identitas (kunci X25519 + Ed25519) dalam bentuk terenkripsi.
 * Kunci pembungkus AES-256-GCM dibuat di Android Keystore dan tidak pernah keluar dari perangkat.
 */
class SecureStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var cached: Identity? = null

    @Synchronized
    fun identity(): Identity {
        cached?.let { return it }
        val loaded = runCatching { load() }.getOrNull()
        val value = loaded ?: createAndPersist()
        cached = value
        return value
    }

    @Synchronized
    fun updateAlias(alias: String): Identity {
        val cleaned = alias.trim().take(40).ifBlank { "Warga Baru" }
        val updated = identity().copy(alias = cleaned)
        persist(updated)
        cached = updated
        return updated
    }

    private fun createAndPersist(): Identity {
        val created = IdentityCodec.newIdentity()
        persist(created)
        return created
    }

    private fun persist(identity: Identity) {
        val json = JSONObject()
            .put("alias", identity.alias)
            .put("x25519_private", identity.x25519PrivateB64)
            .put("x25519_public", identity.x25519PublicB64)
            .put("ed25519_private", identity.ed25519PrivateB64)
            .put("ed25519_public", identity.ed25519PublicB64)
            .toString()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_CT, CryptoBox.toBase64(ciphertext))
            .putString(KEY_IV, CryptoBox.toBase64(iv))
            .apply()
    }

    private fun load(): Identity? {
        val ct = prefs.getString(KEY_CT, null) ?: return null
        val iv = prefs.getString(KEY_IV, null) ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, CryptoBox.fromBase64(iv)))
        val plain = cipher.doFinal(CryptoBox.fromBase64(ct)).toString(Charsets.UTF_8)
        val json = JSONObject(plain)
        return Identity(
            alias = json.getString("alias"),
            x25519PrivateB64 = json.getString("x25519_private"),
            x25519PublicB64 = json.getString("x25519_public"),
            ed25519PrivateB64 = json.getString("ed25519_private"),
            ed25519PublicB64 = json.getString("ed25519_public"),
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS = "secure_identity"
        private const val KEY_CT = "identity_ct"
        private const val KEY_IV = "identity_iv"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "botol_arus_identity_wrap_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG = "SecureStore"

        @Suppress("unused")
        private fun logFailure(error: Throwable) = Log.w(TAG, "Identitas lokal tidak dapat dibuka, membuat identitas baru", error)
    }
}
