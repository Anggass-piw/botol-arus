package id.botolarus.app.dtn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.BundleSources
import id.botolarus.app.core.BundleStates
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.DeviceStatus
import id.botolarus.app.core.Hop
import id.botolarus.app.core.LocalBundle
import id.botolarus.app.core.Protocol
import id.botolarus.app.core.PublicReport
import id.botolarus.app.data.BotolDatabase
import id.botolarus.app.data.SecureStore
import id.botolarus.app.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class GatewayOutcome(
    val skipped: Boolean = false,
    val uploaded: Int = 0,
    val rejected: Int = 0,
    val inboxCount: Int = 0,
    val reports: List<PublicReport>? = null,
    val message: String,
    val throttle: Boolean = false,
)

/**
 * Fase Gateway: mengunggah bundle ke server GAMARASA lewat HTTPS/TLS (atau HTTP untuk
 * pengembangan lokal), menerima ACK, menghapus cache lokal, mengambil pesan pribadi,
 * dan menyegarkan laporan publik.
 *
 * Kunci publik server di-pin ke BuildConfig.SERVER_PUBLIC_KEY. Jika `/meta` mengumumkan
 * kunci berbeda, seluruh unggahan dibatalkan.
 */
class GatewayUploader(
    context: Context,
    private val database: BotolDatabase,
    private val settingsStore: SettingsStore,
    private val secureStore: SecureStore,
) {
    private val appContext = context.applicationContext

    suspend fun sync(manual: Boolean): GatewayOutcome = withContext(Dispatchers.IO) {
        val settings = settingsStore.load()
        val base = settings.serverUrl.trim().trimEnd('/')
        if (base.isEmpty()) return@withContext GatewayOutcome(skipped = true, message = "URL server belum diatur")

        if (!manual) {
            val battery = DeviceStatus.batteryPercent(appContext)
            if (battery < settings.minBatteryPct) {
                return@withContext GatewayOutcome(skipped = true, message = "Baterai $battery% di bawah ambang ${settings.minBatteryPct}%. Gateway otomatis dijeda.")
            }
        }

        val networkError = checkNetwork(settings.allowCellular)
        if (networkError != null) {
            return@withContext GatewayOutcome(skipped = true, message = networkError)
        }

        val metaResponse = runCatching { request("GET", "$base/api/v1/meta") }.getOrElse {
            return@withContext GatewayOutcome(message = "Server belum terjangkau. Botol tetap aman di cache.")
        }
        if (metaResponse.code != 200 || metaResponse.json == null) {
            return@withContext GatewayOutcome(message = "Server membalas kode ${metaResponse.code}. Coba lagi nanti.")
        }
        val announcedKey = metaResponse.json.optString("server_public_key", "")
        if (announcedKey != Protocol.SERVER_PUBLIC_KEY) {
            return@withContext GatewayOutcome(
                message = "Kunci server berbeda dari yang tertanam di aplikasi. Unggahan dibatalkan demi keamanan.",
            )
        }

        var uploaded = 0
        var rejected = 0
        var throttle = false
        var problem: String? = null
        val nowSec = System.currentTimeMillis() / 1000

        val queue = database.listActive()
            .filter { it.source != BundleSources.INBOX }
            .sortedWith(compareBy<LocalBundle> { it.priorityTier }.thenBy { it.ttlExpiry })

        for (local in queue) {
            val raw = local.json ?: continue
            val bundle = runCatching { JSONObject(raw) }.getOrNull()
            if (bundle == null) {
                database.markState(local.bundleId, BundleStates.REJECTED, "Data lokal rusak", nowSec)
                rejected += 1
                continue
            }
            if (bundle.optLong("ttl_expiry", 0L) <= nowSec) {
                database.markState(local.bundleId, BundleStates.EXPIRED, "Kedaluwarsa sebelum terunggah", nowSec)
                continue
            }
            BundleFactory.appendHop(bundle, settings.currentCorridor, nowSec)
            val response = try {
                request("POST", "$base/api/v1/bundles", JSONObject().put("bundle", bundle).toString())
            } catch (error: IOException) {
                problem = "Gateway terputus saat mengunggah: ${error.message ?: "jaringan tidak stabil"}"
                break
            }
            val body = response.json
            when (response.code) {
                200, 201 -> {
                    val receipt = body?.optJSONObject("receipt")
                    val status = receipt?.optString("status") ?: "uploaded"
                    val detail = when {
                        receipt?.optBoolean("duplicate", false) == true -> "Salinan ganda di-ACK server"
                        local.channelType == ChannelType.PRIVATE -> "Tersimpan terenkripsi untuk penerima"
                        receipt?.optString("moderation") == "pending_review" -> "Masuk antrean moderasi GAMARASA"
                        else -> "Terbit di Peta Estafet GAMARASA"
                    }
                    database.markUploaded(local.bundleId, bundle, status, detail, nowSec)
                    uploaded += 1
                }
                429 -> {
                    throttle = true
                    problem = "Server membatasi laju unggahan. Sisa antrean dicoba lagi nanti."
                    break
                }
                422 -> {
                    val errors = body?.optJSONArray("errors")
                    val list = (0 until (errors?.length() ?: 0)).map { errors?.optString(it).orEmpty() }
                    if ("bundle_expired" in list) {
                        database.markState(local.bundleId, BundleStates.EXPIRED, "Kedaluwarsa saat tiba di gateway", nowSec)
                    } else {
                        database.markState(local.bundleId, BundleStates.REJECTED, "Ditolak server: ${list.joinToString(", ").ifEmpty { "tidak sah" }}", nowSec)
                        rejected += 1
                    }
                }
                else -> {
                    problem = "Server membalas kode ${response.code}. Sisa antrean dicoba lagi nanti."
                    break
                }
            }
        }

        // Kotak masuk pribadi: ambil, verifikasi, dekripsi lokal, lalu ACK.
        var inboxCount = 0
        val identity = secureStore.identity()
        val inboxResponse = runCatching { request("GET", "$base/api/v1/inbox/${identity.recipientHash}") }.getOrNull()
        if (inboxResponse?.code == 200) {
            val bundles = inboxResponse.json?.optJSONArray("bundles")
            val ackIds = JSONArray()
            for (i in 0 until (bundles?.length() ?: 0)) {
                val bundle = bundles?.optJSONObject(i) ?: continue
                val errors = BundleFactory.verify(
                    bundle = bundle,
                    expectedServerRecipientHash = BundleFactory.recipientHashForServer(Protocol.SERVER_PUBLIC_KEY),
                    nowSec = nowSec,
                )
                if (errors.isNotEmpty()) continue
                if (bundle.optString("recipient_hash") != identity.recipientHash) continue
                val plain = runCatching {
                    BundleFactory.decryptPayload(bundle, identity.x25519PrivateB64, identity.x25519PublicB64)
                        .toString(Charsets.UTF_8)
                }.getOrNull() ?: continue
                val payload = runCatching { JSONObject(plain) }.getOrNull() ?: continue
                val summary = payload.optString("title", "").trim().take(80).ifBlank {
                    payload.optString("text", "").trim().take(56).ifBlank { "Botol untukmu" }
                }
                database.insertInbox(bundle, payload.toString(), summary)
                ackIds.put(bundle.getString("bundle_id"))
                inboxCount += 1
            }
            if (ackIds.length() > 0) {
                runCatching {
                    request(
                        "POST",
                        "$base/api/v1/inbox/${identity.recipientHash}/ack",
                        JSONObject().put("bundle_ids", ackIds).toString(),
                    )
                }
            }
        }

        // Segarkan laporan publik.
        var reports: List<PublicReport>? = null
        val feedResponse = runCatching { request("GET", "$base/api/v1/reports") }.getOrNull()
        if (feedResponse?.code == 200) {
            reports = parseReports(feedResponse.json?.optJSONArray("reports"))
        }

        val message = problem
            ?: when {
                uploaded > 0 || inboxCount > 0 -> "$uploaded botol terunggah • $inboxCount pesan pribadi diterima"
                throttle -> "Server membatasi laju unggahan. Coba lagi nanti."
                else -> "Tersinkron dengan GAMARASA"
            }
        GatewayOutcome(
            skipped = false,
            uploaded = uploaded,
            rejected = rejected,
            inboxCount = inboxCount,
            reports = reports,
            message = message,
            throttle = throttle,
        )
    }

    private fun checkNetwork(allowCellular: Boolean): String? {
        val manager = appContext.getSystemService(ConnectivityManager::class.java)
            ?: return "Layanan jaringan tidak tersedia"
        val network = manager.activeNetwork ?: return "Tidak ada koneksi internet"
        val caps = manager.getNetworkCapabilities(network) ?: return "Tidak ada koneksi internet"
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return "Tidak ada koneksi internet"
        val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        if (wifi) return null
        val cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        if (cellular && allowCellular) return null
        return "Menunggu Wi-Fi. Izin kuota seluler sedang dimatikan."
    }

    private fun parseReports(array: JSONArray?): List<PublicReport> {
        if (array == null) return emptyList()
        val reports = ArrayList<PublicReport>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val hops = ArrayList<Hop>()
            val hopArray = obj.optJSONArray("hop_log")
            for (j in 0 until (hopArray?.length() ?: 0)) {
                val hop = hopArray?.optJSONObject(j) ?: continue
                val corridor = hop.optString("corridor", "")
                if (corridor.isNotEmpty()) hops.add(Hop(corridor, hop.optLong("ts", 0L)))
            }
            reports.add(
                PublicReport(
                    id = obj.optString("id", ""),
                    title = obj.optString("title", "Laporan"),
                    body = obj.optString("body", ""),
                    action = obj.optString("action", "").takeIf { it.isNotBlank() },
                    alias = obj.optString("alias", "Warga Nusantara"),
                    category = obj.optString("category", "KOMUNITAS"),
                    priorityTier = obj.optInt("priority_tier", 2),
                    channelType = ChannelType.from(obj.optString("channel_type", "PUBLIC_REPORT")),
                    originCorridor = obj.optString("origin_corridor", "").takeIf { it.isNotBlank() },
                    hopCount = obj.optInt("hop_count", 0),
                    distanceKm = obj.optInt("distance_km", 0),
                    transitHours = obj.optDouble("transit_hours", 0.0),
                    hopLog = hops,
                    publishedAt = obj.optLong("published_at", 0L),
                ),
            )
        }
        return reports
    }

    private data class HttpResponse(val code: Int, val json: JSONObject?, val raw: String)

    private fun request(method: String, url: String, body: String? = null): HttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 8000
            readTimeout = 25000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "BotolArus/1.0 (Android)")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResponse(code, runCatching { JSONObject(text) }.getOrNull(), text)
        } catch (error: IOException) {
            throw error
        } finally {
            connection.disconnect()
        }
    }
}
