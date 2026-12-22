package id.botolarus.app.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import id.botolarus.app.core.Protocol
import java.util.UUID

/**
 * Beaconing BLE hemat daya. Perangkat hanya mengiklankan UUID layanan BOTOL ARUS
 * (tanpa nama perangkat) dan memindai UUID yang sama. Saat beacon terdeteksi,
 * pemanggil menaikkan koneksi ke Wi-Fi Direct untuk transfer data.
 */
class BlePresence(
    private val context: Context,
    private val onPresence: () -> Unit,
    private val onStatus: (active: Boolean, text: String) -> Unit,
) {
    private val serviceUuid: ParcelUuid = ParcelUuid(UUID.fromString(Protocol.BLE_SERVICE_UUID))
    private var advertising = false
    private var scanning = false

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            advertising = true
            onStatus(true, "BLE beacon aktif")
        }

        override fun onStartFailure(errorCode: Int) {
            advertising = false
            onStatus(false, "Beacon BLE gagal (kode $errorCode)")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            onPresence()
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            onStatus(false, "Pemindaian BLE gagal (kode $errorCode)")
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            onStatus(false, "Perangkat tidak mendukung Bluetooth")
            return
        }
        if (!adapter.isEnabled) {
            onStatus(false, "Bluetooth mati")
            return
        }
        try {
            val advertiser = adapter.bluetoothLeAdvertiser
            val scanner = adapter.bluetoothLeScanner
            if (advertiser == null || scanner == null) {
                onStatus(false, "BLE tidak tersedia di perangkat ini")
                return
            }
            stopInternal(adapter)

            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(false)
                .setTimeout(0)
                .build()
            val data = AdvertiseData.Builder()
                .addServiceUuid(serviceUuid)
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .build()
            advertiser.startAdvertising(settings, data, advertiseCallback)

            val filters = listOf(ScanFilter.Builder().setServiceUuid(serviceUuid).build())
            val scanSettings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build()
            scanner.startScan(filters, scanSettings, scanCallback)
            scanning = true
        } catch (error: SecurityException) {
            onStatus(false, "Izin Bluetooth belum lengkap")
        } catch (error: Exception) {
            onStatus(false, "BLE gagal dimulai: ${error.message ?: "tidak diketahui"}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter != null && adapter.isEnabled) stopInternal(adapter)
        onStatus(false, "BLE nonaktif")
    }

    @SuppressLint("MissingPermission")
    private fun stopInternal(adapter: BluetoothAdapter) {
        try {
            if (advertising) adapter.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        try {
            if (scanning) adapter.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        advertising = false
        scanning = false
    }
}
