package id.botolarus.app.core

data class AppSettings(
    val serverUrl: String,
    val storageQuotaMb: Int = 50,
    val minBatteryPct: Int = 20,
    val allowCellular: Boolean = false,
    val ttlDays: Int = 7,
    val originCorridor: String = "kep-seribu",
    val currentCorridor: String = "kep-seribu",
) {
    val storageQuotaBytes: Long get() = storageQuotaMb.toLong() * 1024L * 1024L
}

data class LocalBundle(
    val bundleId: String,
    val channelType: ChannelType,
    val priorityTier: Int,
    val ttlExpiry: Long,
    val createdAt: Long,
    val recipientHash: String,
    val copyQuota: Int,
    val hopLog: List<Hop>,
    val state: String,
    val summary: String,
    val sizeBytes: Int,
    val source: String,
    val json: String?,
    val plaintextJson: String?,
    val serverStatus: String?,
    val detail: String?,
    val uploadedAt: Long?,
    val updatedAt: Long,
) {
    val isActive: Boolean get() = state == BundleStates.ACTIVE && json != null
}

data class Contact(
    val code: String,
    val alias: String,
    val publicKeyB64: String,
    val addedAt: Long,
)

data class PublicReport(
    val id: String,
    val title: String,
    val body: String,
    val action: String?,
    val alias: String,
    val category: String,
    val priorityTier: Int,
    val channelType: ChannelType,
    val originCorridor: String?,
    val hopCount: Int,
    val distanceKm: Int,
    val transitHours: Double,
    val hopLog: List<Hop>,
    val publishedAt: Long,
)

data class UiMessage(val id: Long, val text: String)

data class EngineState(
    val sailing: Boolean = false,
    val busy: Boolean = false,
    val relayPaused: Boolean = false,
    val relayPauseReason: String? = null,
    val batteryPct: Int = 100,
    val storageBytes: Long = 0L,
    val identity: Identity? = null,
    val settings: AppSettings = AppSettings(serverUrl = ""),
    val bundles: List<LocalBundle> = emptyList(),
    val contacts: List<Contact> = emptyList(),
    val publicReports: List<PublicReport> = emptyList(),
    val feedLoading: Boolean = false,
    val feedError: String? = null,
    val bleActive: Boolean = false,
    val bleStatus: String = "BLE nonaktif",
    val wifiStatus: String = "Wi-Fi Direct siaga",
    val wifiScanning: Boolean = false,
    val lastExchange: String? = null,
    val lastGateway: String? = null,
    val lastGatewayAt: Long? = null,
    val message: UiMessage? = null,
) {
    val activeCount: Int get() = bundles.count { it.state == BundleStates.ACTIVE }
    val inbox: List<LocalBundle> get() = bundles.filter { it.source == BundleSources.INBOX && it.state == BundleStates.INBOX }
    val traceBundles: List<LocalBundle> get() = bundles.filter { it.source != BundleSources.INBOX || it.state != BundleStates.INBOX }
}
