package id.botolarus.app.dtn

import id.botolarus.app.transport.RelayCustody
import android.content.Context
import android.os.Handler
import android.os.Looper
import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.BundleSources
import id.botolarus.app.core.BundleStates
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.ComposeRequest
import id.botolarus.app.core.Corridors
import id.botolarus.app.core.DeviceStatus
import id.botolarus.app.core.EngineState
import id.botolarus.app.core.Identity
import id.botolarus.app.core.IdentityCodec
import id.botolarus.app.core.LocalBundle
import id.botolarus.app.core.PayloadBuilder
import id.botolarus.app.core.Protocol
import id.botolarus.app.core.SealRequest
import id.botolarus.app.core.UiMessage
import id.botolarus.app.data.BotolDatabase
import id.botolarus.app.data.SecureStore
import id.botolarus.app.data.SettingsStore
import id.botolarus.app.transport.BlePresence
import id.botolarus.app.transport.ExchangeProtocol
import id.botolarus.app.transport.WifiDirectTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

/**
 * Inti DTN Routing & Buffer Manager.
 * Menyatukan store lokal, kebijakan antrean/GC, sesi BLE + Wi-Fi Direct, dan gateway.
 */
class DtnEngine(
    context: Context,
    private val database: BotolDatabase,
    private val secureStore: SecureStore,
    private val settingsStore: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gatewayUploader = GatewayUploader(appContext, database, settingsStore, secureStore)
    private val messageCounter = AtomicLong(0)

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var ble: BlePresence? = null
    private var wifi: WifiDirectTransport? = null
    private var policyJob: Job? = null
    private var gatewayJob: Job? = null

    @Volatile
    private var sailingFlag = false

    @Volatile
    private var lastPresenceTriggerAt = 0L

    @Volatile
    private var relayPausedCache = false

    init {
        scope.launch { refreshState() }
    }

    fun refresh() {
        scope.launch { refreshState() }
    }

    fun postMessage(text: String) {
        _state.update { it.copy(message = UiMessage(messageCounter.incrementAndGet(), text)) }
    }

    fun clearMessage(id: Long) {
        _state.update { if (it.message?.id == id) it.copy(message = null) else it }
    }

    // ---------------------------------------------------------------------
    // Mode Berlayar: BLE beacon + Wi-Fi Direct + kebijakan buffer + gateway
    // ---------------------------------------------------------------------

    fun startSailing() {
        if (sailingFlag) return
        sailingFlag = true
        _state.update { it.copy(sailing = true) }

        ble = BlePresence(
            context = appContext,
            onPresence = { onPresenceDetected() },
            onStatus = { active, text -> _state.update { it.copy(bleActive = active, bleStatus = text) } },
        ).also { it.start() }

        wifi = WifiDirectTransport(
            context = appContext,
            scope = scope,
            listener = object : WifiDirectTransport.Listener {
                override fun onWifiStatus(text: String, scanning: Boolean) {
                    _state.update { it.copy(wifiStatus = text, wifiScanning = scanning) }
                }

                override fun onSocketReady(socket: Socket, isGroupOwner: Boolean) {
                    scope.launch { handleSocket(socket, isGroupOwner) }
                }

                override fun onGroupFinished() = Unit
            },
        ).also { it.start() }

        policyJob = scope.launch {
            while (isActive) {
                enforcePolicies()
                delay(POLICY_INTERVAL_MS)
            }
        }
        gatewayJob = scope.launch {
            runGateway(manual = false)
            while (isActive) {
                delay(GATEWAY_INTERVAL_MS)
                runGateway(manual = false)
            }
        }
        postMessage("Mode Berlayar aktif. BLE menyala; Wi-Fi Direct menunggu rekan.")
    }

    fun stopSailing() {
        if (!sailingFlag) return
        sailingFlag = false
        policyJob?.cancel()
        gatewayJob?.cancel()
        policyJob = null
        gatewayJob = null
        runCatching { ble?.stop() }
        ble = null
        val transport = wifi
        wifi = null
        mainHandler.post { runCatching { transport?.stop() } }
        _state.update {
            it.copy(
                sailing = false,
                bleActive = false,
                bleStatus = "BLE nonaktif",
                wifiScanning = false,
                wifiStatus = "Wi-Fi Direct siaga",
            )
        }
        postMessage("Mode Berlayar dihentikan.")
    }

    private fun onPresenceDetected() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPresenceTriggerAt < PRESENCE_COOLDOWN_MS) return
        lastPresenceTriggerAt = now
        _state.update { it.copy(wifiStatus = "Beacon BOTOL ARUS terdeteksi. Menaikkan ke Wi-Fi Direct…") }
        mainHandler.post { wifi?.triggerScan() }
    }

    /** Pertukaran bundle lewat socket Wi-Fi Direct yang sudah tersambung. */
    private suspend fun handleSocket(socket: Socket, isGroupOwner: Boolean) {
        try {
            if (relayPausedCache) {
                postMessage("Relay dijeda (${pauseReason()} ). Pertukaran dilewati.")
                return
            }
            val corridor = settingsStore.load().currentCorridor
            val nowSec = nowSec()
            val snapshot = database.listActive()
                .filter { it.source != BundleSources.INBOX }
                .mapNotNull { local -> local.json?.let { runCatching { JSONObject(it) }.getOrNull() } }
            val nodeTag = id.botolarus.app.core.CryptoBox.toHex(id.botolarus.app.core.CryptoBox.randomBytes(4))

            val identity = SecureStore(appContext).identity()
            val custody = RelayCustody(
                identity.ed25519PublicB64,
                identity.ed25519PrivateB64,
                load = { id -> database.bundleJson(id)?.let { JSONObject(it) } },
                save = { id, json -> database.updateRouting(id, json) },
            )
            val result = socket.use { activeSocket ->
                ExchangeProtocol.run(
                    socket = activeSocket,
                    isGroupOwner = isGroupOwner,
                    nodeTag = nodeTag,
                    corridor = corridor,
                    localBundles = snapshot,
                    nowSec = nowSec,
                    custody = custody,
                )
            }
            val after = nowSec()

            // Binary Spray-and-Wait sisi pengirim: sisa kuota = floor(L/2), koridor ditambahkan.
            for (copy in result.sent) {
                val kept = database.bundleJson(copy.bundleId)?.let { JSONObject(it) } ?: continue
                BundleFactory.appendHop(kept, corridor, after)
                database.updateRouting(copy.bundleId, kept, "Diserahkan ke kurir, sisa L=${kept.optInt("copy_quota")}")
            }

            // Sisi penerima: verifikasi tanda tangan, TTL, PoW, lalu simpan amplop terenkripsi.
            val expectedHash = BundleFactory.recipientHashForServer(Protocol.SERVER_PUBLIC_KEY)
            var accepted = 0
            var duplicates = 0
            var invalid = 0
            for (incoming in result.received) {
                val errors = BundleFactory.verify(incoming, expectedHash, after)
                if (errors.isNotEmpty()) {
                    invalid += 1
                    continue
                }
                if (!custody.accept(incoming)) {
                    invalid += 1
                    continue
                }
                val id = incoming.getString("bundle_id")
                if (database.exists(id)) {
                    duplicates += 1
                    continue
                }
                if (relayPausedCache || database.storageBytes() > settingsStore.load().storageQuotaBytes) {
                    invalid += 1
                    continue
                }
                BundleFactory.appendHop(incoming, corridor, after)
                val quota = incoming.optInt("copy_quota", 1)
                if (database.insertIncomingIfAbsent(incoming, "Botol titipan (L=$quota)")) accepted += 1
            }

            val summary = buildString {
                append("Bertukar dengan peer ")
                append(result.peerTag ?: "?")
                append(": ")
                append(accepted)
                append(" diterima, ")
                append(result.sent.size)
                append(" diserahkan")
                if (duplicates > 0) append(", $duplicates duplikat")
                if (invalid > 0) append(", $invalid tidak sah")
            }
            _state.update { it.copy(lastExchange = summary, wifiStatus = "Sesi selesai. Wi-Fi Direct dilepas.") }
            refreshState()
            postMessage(summary)
        } catch (error: Exception) {
            _state.update { it.copy(lastExchange = "Pertukaran gagal") }
            postMessage("Pertukaran gagal: ${error.message ?: "kanal terputus"}")
        } finally {
            mainHandler.post { wifi?.finishSession() }
        }
    }

    // ---------------------------------------------------------------------
    // Kebijakan buffer: TTL, kuota penyimpanan, baterai, prioritas
    // ---------------------------------------------------------------------

    suspend fun enforcePolicies() = withContext(Dispatchers.IO) {
        val now = nowSec()
        val settings = settingsStore.load()
        val battery = DeviceStatus.batteryPercent(appContext)
        val quota = settings.storageQuotaBytes
        val lowBattery = battery < settings.minBatteryPct

        for (bundle in database.listActive()) {
            if (bundle.ttlExpiry <= now) {
                database.markState(bundle.bundleId, BundleStates.EXPIRED, "Kedaluwarsa (TTL habis), dihapus otomatis", now)
            }
        }

        val current = database.listActive().filter { it.source != BundleSources.INBOX }
        var total = current.sumOf { it.sizeBytes.toLong() }
        val dropOrder = current.sortedWith(
            compareByDescending<LocalBundle> { it.priorityTier }
                .thenBy { it.ttlExpiry }
                .thenBy { it.createdAt },
        )
        val dropped = HashSet<String>()
        fun drop(bundle: LocalBundle, reason: String) {
            if (dropped.add(bundle.bundleId)) {
                database.markState(bundle.bundleId, BundleStates.DROPPED, "Dibuang otomatis: $reason", now)
                total -= bundle.sizeBytes
            }
        }

        if (lowBattery) {
            // Baterai rendah: buang P3 lalu P2 lebih dulu hingga 50% kuota. P1 dipertahankan.
            val reason = "baterai $battery% di bawah ambang ${settings.minBatteryPct}%"
            for (bundle in dropOrder) {
                if (bundle.priorityTier < 2) continue
                if (total <= (quota * 0.5).toLong()) break
                drop(bundle, reason)
            }
            // Jika penyimpanan tetap kritis (>85% kuota), P1 boleh dibuang paling akhir.
            if (total > (quota * 0.85).toLong()) {
                for (bundle in dropOrder) {
                    if (total <= (quota * 0.6).toLong()) break
                    drop(bundle, "$reason; penyimpanan kritis")
                }
            }
        } else if (total > quota) {
            val reason = "kuota penyimpanan ${settings.storageQuotaMb} MB terlampaui"
            for (bundle in dropOrder) {
                if (total <= (quota * 0.85).toLong()) break
                drop(bundle, reason)
            }
        }
        refreshState()
    }

    private fun pauseReason(): String = _state.value.relayPauseReason ?: "kebijakan buffer"

    // ---------------------------------------------------------------------
    // Fase Origin: membuat bundle baru
    // ---------------------------------------------------------------------

    suspend fun submitBundle(request: ComposeRequest): Result<LocalBundle> {
        _state.update { it.copy(busy = true) }
        return try {
            val local = withContext(Dispatchers.IO) {
                val identity = secureStore.identity()
                val settings = settingsStore.load()
                val isPrivate = request.channelType == ChannelType.PRIVATE
                var recipientPublicB64: String? = null
                if (isPrivate) {
                    recipientPublicB64 = IdentityCodec.decodeRecipientCode(request.recipientCode)
                        ?: throw IllegalArgumentException("Kode botol penerima tidak valid. Contoh format: BA1…")
                    if (request.text.isBlank() && request.title.isBlank() && request.media == null) {
                        throw IllegalArgumentException("Tulis pesan atau lampirkan suara/foto.")
                    }
                } else {
                    if (request.category !in Protocol.REPORT_CATEGORIES) throw IllegalArgumentException("Kategori laporan tidak dikenal.")
                    if (request.title.trim().length !in 4..90) throw IllegalArgumentException("Judul laporan harus 4–90 karakter.")
                    if (request.text.trim().length !in 10..3000) throw IllegalArgumentException("Isi laporan harus 10–3000 karakter.")
                    if (request.action.trim().length > 240) throw IllegalArgumentException("Ajakan aksi maksimal 240 karakter.")
                }

                val plaintext = PayloadBuilder.buildBytes(
                    request = request,
                    alias = identity.alias,
                    replyToCode = if (isPrivate) identity.recipientCode else null,
                )
                if (plaintext.size > Protocol.MAX_PAYLOAD_BYTES) {
                    throw IllegalArgumentException(
                        "Payload ${plaintext.size / 1024} KB melebihi batas 500 KB. Perkecil lampiran.",
                    )
                }
                val priority = if (request.channelType == ChannelType.ALERT) 1 else request.priorityTier.coerceIn(1, 3)
                val sealed = BundleFactory.seal(
                    SealRequest(
                        channelType = request.channelType,
                        priorityTier = priority,
                        plaintext = plaintext,
                        recipientPublicKeyB64 = recipientPublicB64,
                        serverPublicKeyB64 = Protocol.SERVER_PUBLIC_KEY,
                        signerPublicKeyB64 = identity.ed25519PublicB64,
                        signerPrivateKeyB64 = identity.ed25519PrivateB64,
                        originCorridor = settings.originCorridor,
                        ttlDays = settings.ttlDays,
                    ),
                )
                database.insertOutgoing(sealed, PayloadBuilder.summary(request), BundleSources.LOCAL)
                if (isPrivate && recipientPublicB64 != null) {
                    val normalized = IdentityCodec.encodeRecipientCode(recipientPublicB64)
                    database.saveContact(normalized, "Penerima •••${normalized.takeLast(4)}", recipientPublicB64)
                }
                database.listAll().first { it.bundleId == sealed.getString("bundle_id") }
            }
            refreshState()
            postMessage(
                if (request.channelType == ChannelType.PRIVATE) "Botol pribadi tersegel. Jatah salinan L=8." else "Laporan tersegel. Proof-of-work selesai, jatah salinan L=8.",
            )
            if (sailingFlag) {
                scope.launch {
                    delay(1200)
                    runGateway(manual = false)
                }
            }
            Result.success(local)
        } catch (error: Exception) {
            postMessage(error.message ?: "Gagal membuat botol.")
            Result.failure(error)
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    // ---------------------------------------------------------------------
    // Fase Gateway & umpan publik
    // ---------------------------------------------------------------------

    fun syncNow() {
        scope.launch { runGateway(manual = true) }
    }

    private suspend fun runGateway(manual: Boolean) {
        if (manual) _state.update { it.copy(feedLoading = true) }
        val outcome = gatewayUploader.sync(manual)
        _state.update { state ->
            state.copy(
                feedLoading = false,
                publicReports = outcome.reports ?: state.publicReports,
                feedError = if (outcome.reports == null) outcome.message else null,
                lastGateway = outcome.message,
                lastGatewayAt = if (!outcome.skipped) nowSec() else state.lastGatewayAt,
            )
        }
        if (outcome.uploaded > 0 || outcome.inboxCount > 0 || outcome.rejected > 0 || outcome.throttle) {
            refreshState()
        }
        if (manual || outcome.uploaded > 0 || outcome.inboxCount > 0) {
            postMessage(outcome.message)
        }
    }

    // ---------------------------------------------------------------------
    // Pengaturan, identitas, kontak, dan alat demo
    // ---------------------------------------------------------------------

    fun updateSettings(newSettings: id.botolarus.app.core.AppSettings) {
        scope.launch {
            settingsStore.save(newSettings)
            enforcePolicies()
            postMessage("Pengaturan kontributor disimpan.")
        }
    }

    fun updateAlias(alias: String) {
        scope.launch {
            secureStore.updateAlias(alias)
            refreshState()
            postMessage("Nama panggilan diperbarui.")
        }
    }

    fun saveContact(alias: String, code: String) {
        scope.launch {
            val publicKey = IdentityCodec.decodeRecipientCode(code)
            if (publicKey == null) {
                postMessage("Kode botol tidak valid.")
                return@launch
            }
            val normalized = IdentityCodec.encodeRecipientCode(publicKey)
            database.saveContact(normalized, alias.trim().take(40).ifBlank { "Penerima" }, publicKey)
            refreshState()
            postMessage("Kontak disimpan.")
        }
    }

    /**
     * Alat demo untuk emulator satu perangkat: meniru satu hop Binary Spray-and-Wait
     * pada botol lokal pertama yang masih memiliki jatah > 1.
     */
    fun simulateRelayHop() {
        scope.launch {
            val active = database.listActive()
                .filter { it.source == BundleSources.LOCAL && it.copyQuota > 1 }
                .sortedWith(compareBy<LocalBundle> { it.priorityTier }.thenBy { it.ttlExpiry })
            val local = active.firstOrNull()
            if (local == null) {
                postMessage("Tidak ada botol lokal aktif dengan jatah salinan > 1. Buat botol baru dulu.")
                return@launch
            }
            val bundle = local.json?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (bundle == null) {
                postMessage("Data botol tidak dapat dibaca.")
                return@launch
            }
            val previous = bundle.optInt("copy_quota", 1)
            val kept = (previous / 2).coerceAtLeast(1)
            val given = previous - kept
            bundle.put("copy_quota", kept)
            bundle.put("handoffs", bundle.optInt("handoffs", 0) + 1)
            val last = BundleFactory.parseHopLog(bundle).lastOrNull()?.corridor
            val simulated = listOf("jepara", "surabaya", "jakarta", "makassar", "semarang")
                .firstOrNull { it != last } ?: "jakarta"
            BundleFactory.appendHop(bundle, simulated, nowSec())
            database.updateRouting(
                local.bundleId,
                bundle,
                "Simulasi 1 hop: L=$previous → sisa $kept, $given salinan diserahkan ke kurir",
            )
            refreshState()
            postMessage("Simulasi hop: L=$previous → $kept, koridor ${Corridors.name(simulated)} ditambahkan.")
        }
    }

    // ---------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------

    private suspend fun refreshState() = withContext(Dispatchers.IO) {
        val settings = settingsStore.load()
        val bundles = database.listAll()
        val storage = database.storageBytes()
        val contacts = database.contacts()
        val identity: Identity = secureStore.identity()
        val battery = DeviceStatus.batteryPercent(appContext)
        val low = battery < settings.minBatteryPct
        val overQuota = storage > settings.storageQuotaBytes
        relayPausedCache = low || overQuota
        val reason = when {
            low && overQuota -> "Baterai $battery% < ${settings.minBatteryPct}% dan penyimpanan > ${settings.storageQuotaMb} MB"
            low -> "Baterai $battery% < ${settings.minBatteryPct}%"
            overQuota -> "Penyimpanan ${storage / (1024 * 1024)} MB > kuota ${settings.storageQuotaMb} MB"
            else -> null
        }
        _state.update {
            it.copy(
                identity = identity,
                settings = settings,
                bundles = bundles,
                contacts = contacts,
                storageBytes = storage,
                batteryPct = battery,
                relayPaused = relayPausedCache,
                relayPauseReason = reason,
            )
        }
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    companion object {
        private const val PRESENCE_COOLDOWN_MS = 15_000L
        private const val POLICY_INTERVAL_MS = 20_000L
        private const val GATEWAY_INTERVAL_MS = 30_000L
    }
}
