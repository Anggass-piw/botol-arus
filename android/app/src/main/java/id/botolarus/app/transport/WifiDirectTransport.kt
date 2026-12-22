package id.botolarus.app.transport

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.WpsInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import id.botolarus.app.core.Protocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Wi-Fi Direct untuk transfer bundle berukuran sedang.
 * Aktif sesaat setelah BLE mendeteksi beacon BOTOL ARUS di sekitar.
 *
 * Alur: discoverPeers -> requestPeers -> connect ke kandidat -> negosiasi grup ->
 * Group Owner membuka ServerSocket, client menyambung ke groupOwnerAddress -> socket
 * diserahkan ke ExchangeProtocol. Kandidat yang bukan aplikasi BOTOL ARUS akan ditolak
 * oleh magic handshake di ExchangeProtocol dan grup langsung dilepas.
 */
class WifiDirectTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val listener: Listener,
) : BroadcastReceiver() {

    interface Listener {
        fun onWifiStatus(text: String, scanning: Boolean)
        fun onSocketReady(socket: Socket, isGroupOwner: Boolean)
        fun onGroupFinished()
    }

    private val manager: WifiP2pManager? = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var connecting = false
    private var sessionActive = false
    private var pendingPeers: List<WifiP2pDevice> = emptyList()
    private val attempted = HashSet<String>()

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        val wifiManager = manager
        if (wifiManager == null) {
            listener.onWifiStatus("Wi-Fi Direct tidak didukung perangkat ini", false)
            return
        }
        val missing = missingPermissions(context)
        if (missing.isNotEmpty()) {
            listener.onWifiStatus("Izin Wi-Fi Direct belum lengkap", false)
            return
        }
        channel = wifiManager.initialize(context, Looper.getMainLooper(), null)
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        started = true
        listener.onWifiStatus("Wi-Fi Direct siaga", false)
    }

    fun stop() {
        if (!started) return
        started = false
        connecting = false
        sessionActive = false
        pendingPeers = emptyList()
        attempted.clear()
        runCatching { context.unregisterReceiver(this) }
        cleanupGroup()
        listener.onWifiStatus("Wi-Fi Direct siaga", false)
    }

    /** Dipanggil saat BLE melihat beacon atau pengguna menekan sinkronisasi manual. */
    fun triggerScan() {
        if (!started || connecting || sessionActive) return
        val wifiManager = manager ?: return
        val ch = channel ?: return
        if (missingPermissions(context).isNotEmpty()) {
            listener.onWifiStatus("Izin Wi-Fi Direct belum lengkap", false)
            return
        }
        listener.onWifiStatus("Memindai rekan Wi-Fi Direct…", true)
        wifiManager.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                // Beri waktu sistem menemukan peer, lalu minta daftar terbaru.
                handler.postDelayed({
                    if (started && !connecting && !sessionActive) {
                        requestPeersAndConnect()
                    }
                }, 3500)
                // Satu permintaan tambahan untuk perangkat yang lambat merespons.
                handler.postDelayed({
                    if (started && !connecting && !sessionActive && pendingPeers.isEmpty()) {
                        requestPeersAndConnect()
                    }
                }, 7000)
            }

            override fun onFailure(reason: Int) {
                listener.onWifiStatus("Pemindaian Wi-Fi Direct gagal (kode $reason)", false)
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun requestPeersAndConnect() {
        val wifiManager = manager ?: return
        val ch = channel ?: return
        if (missingPermissions(context).isNotEmpty()) return
        runCatching {
            wifiManager.requestPeers(ch) { peers: WifiP2pDeviceList? ->
                if (!started || connecting || sessionActive) return@requestPeers
                pendingPeers = peers?.deviceList?.filter { it.status == WifiP2pDevice.AVAILABLE }.orEmpty()
                if (pendingPeers.isEmpty()) {
                    listener.onWifiStatus("Tidak ada peer Wi-Fi Direct di sekitar", false)
                } else {
                    listener.onWifiStatus("${pendingPeers.size} kandidat peer ditemukan", false)
                    connectNext()
                }
            }
        }.onFailure {
            listener.onWifiStatus("Daftar peer Wi-Fi Direct tidak dapat dibaca", false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectNext() {
        if (connecting || sessionActive || !started) return
        val wifiManager = manager ?: return
        val ch = channel ?: return
        val device = pendingPeers.firstOrNull { it.deviceAddress !in attempted } ?: return
        if (missingPermissions(context).isNotEmpty()) return
        attempted.add(device.deviceAddress)
        connecting = true
        listener.onWifiStatus("Mencoba kanal data ke peer…", true)
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        wifiManager.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                // Hasil akhir datang lewat broadcast CONNECTION_CHANGED.
            }

            override fun onFailure(reason: Int) {
                connecting = false
                listener.onWifiStatus("Koneksi Wi-Fi Direct gagal (kode $reason)", false)
                if (reason == WifiP2pManager.BUSY) {
                    handler.postDelayed({ connectNext() }, 4000)
                } else {
                    handler.postDelayed({ connectNext() }, 800)
                }
            }
        })
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!started) return
        val wifiManager = manager ?: return
        val ch = channel ?: return
        when (intent.action) {
            WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                if (state != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                    listener.onWifiStatus("Wi-Fi mati", false)
                }
            }
            WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                if (!connecting && !sessionActive && started) requestPeersAndConnect()
            }
            WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                if (missingPermissions(context).isNotEmpty()) return
                runCatching {
                    wifiManager.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
                        if (info != null && info.groupFormed) {
                            if (!sessionActive) {
                                sessionActive = true
                                connecting = false
                                listener.onWifiStatus("Grup P2P terbentuk. Membuka kanal data…", false)
                                openSocket(info)
                            }
                        }
                    }
                }
            }
            WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> Unit
        }
    }

    private fun openSocket(info: WifiP2pInfo) {
        scope.launch(Dispatchers.IO) {
            try {
                val socket: Socket = if (info.isGroupOwner) {
                    ServerSocket(Protocol.WIFI_DIRECT_PORT).use { server ->
                        server.reuseAddress = true
                        server.soTimeout = 20_000
                        server.accept()
                    }
                } else {
                    connectAsClient(info.groupOwnerAddress, attempts = 8)
                }
                socket.soTimeout = 45_000
                socket.tcpNoDelay = true
                handler.post { listener.onSocketReady(socket, info.isGroupOwner) }
            } catch (error: Exception) {
                handler.post {
                    listener.onWifiStatus("Kanal data gagal: ${error.message ?: "tidak diketahui"}", false)
                    sessionActive = false
                    connecting = false
                    cleanupGroup()
                    listener.onGroupFinished()
                }
            }
        }
    }

    private fun connectAsClient(address: java.net.InetAddress, attempts: Int): Socket {
        var lastError: IOException? = null
        for (attempt in 0 until attempts) {
            val candidate = Socket()
            try {
                candidate.connect(InetSocketAddress(address, Protocol.WIFI_DIRECT_PORT), 2500)
                return candidate
            } catch (error: IOException) {
                lastError = error
                runCatching { candidate.close() }
                Thread.sleep(900)
            }
        }
        throw lastError ?: IOException("Koneksi ke Group Owner gagal")
    }

    /** Dipanggil engine setelah sesi pertukaran selesai atau gagal. */
    fun finishSession() {
        sessionActive = false
        connecting = false
        cleanupGroup()
        listener.onWifiStatus("Wi-Fi Direct siaga", false)
        listener.onGroupFinished()
    }

    private fun cleanupGroup() {
        val wifiManager = manager ?: return
        val ch = channel ?: return
        runCatching {
            if (missingPermissions(context).isEmpty()) {
                wifiManager.removeGroup(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = Unit
                    override fun onFailure(reason: Int) = Unit
                })
            }
        }
    }

    companion object {
        fun missingPermissions(context: Context): List<String> {
            val required = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(android.Manifest.permission.NEARBY_WIFI_DEVICES)
                } else {
                    add(android.Manifest.permission.ACCESS_FINE_LOCATION)
                }
            }
            return required.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        }
    }
}
