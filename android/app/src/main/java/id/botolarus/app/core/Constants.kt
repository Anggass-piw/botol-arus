package id.botolarus.app.core

import id.botolarus.app.BuildConfig

object Protocol {
    const val VERSION = 1

    /** Kunci publik server X25519 yang tertanam di aplikasi (dipakai untuk pinning /meta). */
    val SERVER_PUBLIC_KEY: String = BuildConfig.SERVER_PUBLIC_KEY

    const val PAYLOAD_ALG = "X25519-HKDF-SHA256-AES-256-GCM"

    const val MAX_PAYLOAD_BYTES = 500 * 1024
    const val AEAD_TAG_BYTES = 16
    const val MAX_CIPHERTEXT_BYTES = MAX_PAYLOAD_BYTES + AEAD_TAG_BYTES

    const val INITIAL_COPY_QUOTA = 8
    const val MAX_HOP_LOG = 24
    const val DEFAULT_TTL_DAYS = 7
    const val MAX_TTL_DAYS = 14
    const val TTL_CLOCK_SKEW_SECONDS = 300

    const val POW_DIFFICULTY_PUBLIC = 4
    const val POW_DIFFICULTY_PRIVATE = 0

    const val DOMAIN_BUNDLE_ID = "BOTOLARUS:bundle:v1:"
    const val DOMAIN_RECIPIENT = "BOTOLARUS:recipient:v1:"
    const val DOMAIN_SERVER = "BOTOLARUS:server:v1:"
    const val DOMAIN_AAD = "BOTOLARUS:aad:v1"
    const val KDF_INFO = "BOTOLARUS:v1:AEAD"

    const val BLE_SERVICE_UUID = "0000ba01-0000-1000-8000-00805f9b34fb"
    const val WIFI_DIRECT_PORT = 8988
    const val EXCHANGE_MAGIC = "BOTOLARUS/1"
    const val MAX_EXCHANGE_BUNDLES = 4
    const val MAX_EXCHANGE_BYTES = 1_800_000
    const val MAX_FRAME_BYTES = 2_000_000

    val REPORT_CATEGORIES = listOf("LOGISTIK", "KESEHATAN", "FASILITAS", "KOMUNITAS")
}

object BundleStates {
    const val ACTIVE = "active"
    const val UPLOADED = "uploaded"
    const val INBOX = "inbox"
    const val EXPIRED = "expired"
    const val DROPPED = "dropped"
    const val REJECTED = "rejected"
}

object BundleSources {
    const val LOCAL = "local"
    const val RELAY = "relay"
    const val INBOX = "inbox"
}

enum class ChannelType {
    PRIVATE,
    PUBLIC_REPORT,
    ALERT;

    companion object {
        fun from(value: String?): ChannelType = entries.firstOrNull { it.name == value } ?: PRIVATE
    }
}

data class Hop(val corridor: String, val ts: Long) {
    val name: String get() = Corridors.name(corridor)
}
