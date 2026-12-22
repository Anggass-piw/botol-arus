package id.botolarus.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.botolarus.app.core.AppSettings
import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.EngineState
import id.botolarus.app.core.Protocol
import id.botolarus.app.core.IdentityCodec
import id.botolarus.app.dtn.DtnEngine
import id.botolarus.app.service.SailingService
import id.botolarus.app.ui.components.BotolCard
import id.botolarus.app.ui.theme.BotolColors
import id.botolarus.app.ui.components.CorridorPicker
import id.botolarus.app.ui.components.InfoNote
import id.botolarus.app.ui.components.Pill
import id.botolarus.app.ui.components.ScreenHeader
import id.botolarus.app.ui.components.SectionLabel
import id.botolarus.app.ui.components.ThinDivider
import id.botolarus.app.ui.components.botolFieldColors
import id.botolarus.app.ui.components.copyToClipboard
import id.botolarus.app.ui.components.formatBytes
import id.botolarus.app.ui.components.relativeTime
import java.util.Locale
import kotlin.math.roundToInt

private fun bluetoothPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

private fun wifiDirectPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

private fun notificationPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyList()
    }

private fun missingPermissions(context: android.content.Context, permissions: List<String>): List<String> =
    permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

@Composable
fun KendaliScreen(engine: DtnEngine, state: EngineState) {
    val context = LocalContext.current
    val settings = state.settings
    val identity = state.identity
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        permissionTick += 1
        val denied = result.filterValues { !it }.keys
        if (denied.isEmpty()) {
            engine.postMessage("Izin diberikan. Tekan Mulai Berlayar bila belum aktif.")
        } else {
            engine.postMessage("Sebagian izin belum diberikan. Fitur terkait mungkin terbatas.")
        }
    }

    val btPerms = remember { bluetoothPermissions() }
    val wifiPerms = remember { wifiDirectPermissions() }
    val notifPerms = remember { notificationPermissions() }
    val bluetoothOk = missingPermissions(context, btPerms).isEmpty()
    val wifiOk = missingPermissions(context, wifiPerms).isEmpty()
    val notifOk = notifPerms.isEmpty() || missingPermissions(context, notifPerms).isEmpty()
    // permissionTick memaksa pembacaan ulang status izin setiap layar kembali aktif.
    @Suppress("UNUSED_VARIABLE") val tick = permissionTick

    var aliasInput by rememberSaveable { mutableStateOf("") }
    var serverUrlInput by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(identity?.alias) { aliasInput = identity?.alias ?: "" }
    LaunchedEffect(settings.serverUrl) { serverUrlInput = settings.serverUrl }

    var quotaMb by remember { mutableFloatStateOf(settings.storageQuotaMb.toFloat()) }
    var minBattery by remember { mutableFloatStateOf(settings.minBatteryPct.toFloat()) }
    var ttlDays by remember { mutableFloatStateOf(settings.ttlDays.toFloat()) }
    LaunchedEffect(settings.storageQuotaMb) { quotaMb = settings.storageQuotaMb.toFloat() }
    LaunchedEffect(settings.minBatteryPct) { minBattery = settings.minBatteryPct.toFloat() }
    LaunchedEffect(settings.ttlDays) { ttlDays = settings.ttlDays.toFloat() }

    fun startOrStopSailing() {
        if (state.sailing) {
            SailingService.stop(context)
            return
        }
        val missing = missingPermissions(context, (btPerms + wifiPerms).distinct())
        if (missing.isNotEmpty()) {
            permissionLauncher.launch((btPerms + wifiPerms + notifPerms).distinct().toTypedArray())
            engine.postMessage("Beri izin Bluetooth dan Wi-Fi Direct, lalu tekan Mulai Berlayar lagi.")
            return
        }
        runCatching { SailingService.start(context) }.onFailure {
            engine.postMessage("Gagal memulai layanan: ${it.message ?: "tidak diketahui"}")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 28.dp),
    ) {
        ScreenHeader(
            eyebrow = "PROFIL KONTRIBUTOR",
            title = "Atur peranmu di arus.",
            subtitle = "Kendalikan kapan perangkatmu menjadi kurir, seberapa besar cache, dan dari koridor mana botol berangkat.",
        )
        Spacer(Modifier.height(16.dp))

        // ---------------- Status Mode Berlayar ----------------
        BotolCard(
            background = BotolColors.Navy,
            borderColor = BotolColors.Navy,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MODE BERLAYAR", style = MaterialTheme.typography.labelSmall, color = Color(0xFF7FE0D4))
                    Text(
                        text = if (state.sailing) "Kamu sedang menjadi arus." else "Perangkatmu sedang siaga.",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Pill(
                    text = if (state.sailing) "Aktif" else "Mati",
                    background = if (state.sailing) Color(0xFF1FA89A) else Color.White.copy(alpha = 0.12f),
                    foreground = Color.White,
                )
            }
            Text(
                text = if (state.sailing) {
                    "BLE mengiklankan kehadiran BOTOL ARUS. Saat beacon lain terdeteksi, Wi-Fi Direct menyala sesaat untuk bertukar amplop terenkripsi. Gateway mengunggah otomatis saat ada sinyal."
                } else {
                    "Aktifkan saat naik kapal, menunggu di dermaga, atau berada di pelabuhan transit. Tanpa mode ini, botol hanya tersimpan di perangkatmu."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB9CBDF),
                modifier = Modifier.padding(top = 9.dp),
            )
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkMetric("Baterai", "${state.batteryPct}%", Modifier.weight(1f))
                DarkMetric("Botol aktif", "${state.activeCount}", Modifier.weight(1f))
                DarkMetric("Cache", formatBytes(state.storageBytes), "${(state.storageBytes * 100 / settings.storageQuotaBytes.coerceAtLeast(1))}%", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (state.storageBytes.toFloat() / settings.storageQuotaBytes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = if (state.storageBytes > settings.storageQuotaBytes) BotolColors.Coral else BotolColors.Teal,
                trackColor = Color.White.copy(alpha = 0.12f),
            )
            if (state.relayPaused) {
                Spacer(Modifier.height(10.dp))
                InfoNote(
                    text = "Relay pasif dijeda: ${state.relayPauseReason ?: "kebijakan buffer"}. Botol P3 lalu P2 dibuang lebih dulu; P1 dipertahankan paling akhir.",
                    background = Color(0xFF3A2A22),
                    foreground = Color(0xFFFFC7B6),
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { startOrStopSailing() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.sailing) Color.White.copy(alpha = 0.14f) else BotolColors.Coral,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.sailing) "Hentikan Mode Berlayar" else "Mulai Mode Berlayar", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            StatusLine("BLE", state.bleStatus, state.bleActive)
            StatusLine("Wi-Fi Direct", state.wifiStatus, !state.wifiScanning && state.wifiStatus == "Wi-Fi Direct siaga")
            if (!state.lastExchange.isNullOrBlank()) {
                StatusLine("Pertukaran terakhir", state.lastExchange ?: "", true)
            }
            if (!state.lastGateway.isNullOrBlank()) {
                StatusLine("Gateway", state.lastGateway + (state.lastGatewayAt?.let { " · ${relativeTime(it)}" } ?: ""), true)
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Izin perangkat ----------------
        BotolCard {
            SectionLabel("IZIN PERANGKAT")
            PermissionRow(
                label = "Bluetooth sekitar (BLE beacon & scan)",
                granted = bluetoothOk,
                onRequest = { permissionLauncher.launch(btPerms.toTypedArray()) },
            )
            ThinDivider()
            PermissionRow(
                label = "Wi-Fi Direct (kanal data antar-HP)",
                granted = wifiOk,
                onRequest = { permissionLauncher.launch(wifiPerms.toTypedArray()) },
            )
            if (notifPerms.isNotEmpty()) {
                ThinDivider()
                PermissionRow(
                    label = "Notifikasi mode berlayar (opsional)",
                    granted = notifOk,
                    onRequest = { permissionLauncher.launch(notifPerms.toTypedArray()) },
                )
            }
            InfoNote(
                text = "Nyalakan Bluetooth dan Wi-Fi sebelum mulai. Di iOS, pemindaian BLE latar belakang dibatasi sistem operasi; di Android mode ini berjalan lewat foreground service ringan.",
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Identitas ----------------
        BotolCard {
            SectionLabel("IDENTITAS & KODE BOTOL")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it.take(40) },
                    label = { Text("Nama panggilan") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = botolFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { engine.updateAlias(aliasInput) },
                    enabled = aliasInput.trim().isNotEmpty() && aliasInput.trim() != identity?.alias,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BotolColors.Navy, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text("Simpan", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Kode botolmu", style = MaterialTheme.typography.labelMedium, color = BotolColors.Ink)
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = BotolColors.Mist,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = identity?.recipientCode ?: "Menyiapkan kunci…",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = BotolColors.Navy,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val code = identity?.recipientCode ?: return@TextButton
                            copyToClipboard(context, "Kode botol BOTOL ARUS", code)
                            engine.postMessage("Kode botol disalin. Bagikan agar orang bisa mengirim botol pribadi kepadamu.")
                        },
                    ) {
                        Text("Salin", color = BotolColors.TealDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                text = "Kode ini hanya berisi kunci publik X25519. Tanpa kunci privat di perangkatmu, isi botol tidak bisa dibuka. Kunci privat dibungkus kunci Android Keystore dan tidak pernah keluar dari HP.",
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
                modifier = Modifier.padding(top = 7.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Koridor ----------------
        BotolCard {
            SectionLabel("KORIDOR & RUTE")
            CorridorPicker(
                label = "Koridor asal (tempat botol baru dibuat)",
                selectedId = settings.originCorridor,
                onSelect = { engine.updateSettings(settings.copy(originCorridor = it)) },
            )
            Spacer(Modifier.height(12.dp))
            CorridorPicker(
                label = "Koridor saat ini (posisi kapalmu)",
                selectedId = settings.currentCorridor,
                onSelect = { engine.updateSettings(settings.copy(currentCorridor = it)) },
            )
            InfoNote(
                text = "Hop log hanya mencatat ID koridor kasar dan waktu. Tidak ada GPS presisi atau ID perangkat di dalam bundle.",
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Preferensi relay ----------------
        BotolCard {
            SectionLabel("PREFERENSI RELAY & PENYIMPANAN")
            SliderSetting(
                title = "Batas penyimpanan cache",
                description = "Jika terlampaui, botol P3 lalu P2 dibuang lebih dulu.",
                valueText = "${quotaMb.roundToInt()} MB",
                value = quotaMb,
                range = 10f..200f,
                steps = 18,
                onChange = { quotaMb = it },
                onFinished = {
                    val rounded = ((quotaMb / 10f).roundToInt() * 10).coerceIn(10, 200)
                    engine.updateSettings(settings.copy(storageQuotaMb = rounded))
                },
            )
            SliderSetting(
                title = "Baterai minimum untuk relay",
                description = "Di bawah ambang ini relay pasif dijeda dan paket rendah prioritas dibuang.",
                valueText = "${minBattery.roundToInt()}%",
                value = minBattery,
                range = 10f..50f,
                steps = 7,
                onChange = { minBattery = it },
                onFinished = {
                    val rounded = ((minBattery / 5f).roundToInt() * 5).coerceIn(10, 50)
                    engine.updateSettings(settings.copy(minBatteryPct = rounded))
                },
            )
            SliderSetting(
                title = "Masa hidup botol (TTL)",
                description = "Botol yang lewat masa hidup dihapus otomatis dari cache.",
                valueText = "${ttlDays.roundToInt()} hari",
                value = ttlDays,
                range = 7f..14f,
                steps = 6,
                onChange = { ttlDays = it },
                onFinished = {
                    engine.updateSettings(settings.copy(ttlDays = ttlDays.roundToInt().coerceIn(7, 14)))
                },
            )
            ThinDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Izinkan unggah via kuota seluler", style = MaterialTheme.typography.labelMedium, color = BotolColors.Ink)
                    Text(
                        text = "Matikan untuk menghemat kuota. Saat mati, gateway hanya mengunggah lewat Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BotolColors.Muted,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = settings.allowCellular,
                    onCheckedChange = { engine.updateSettings(settings.copy(allowCellular = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = BotolColors.Teal,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = BotolColors.Line,
                    ),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Server ----------------
        BotolCard {
            SectionLabel("SERVER GAMARASA")
            OutlinedTextField(
                value = serverUrlInput,
                onValueChange = { serverUrlInput = it.trim() },
                label = { Text("URL server") },
                placeholder = { Text("http://10.0.2.2:8787") },
                supportingText = {
                    Text("Emulator: http://10.0.2.2:8787 · HP fisik: http://<IP-LAN>:8787 · Produksi: https://…")
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = botolFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val cleaned = serverUrlInput.trim().trimEnd('/')
                    if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
                        engine.postMessage("URL server harus diawali http:// atau https://")
                    } else {
                        engine.updateSettings(settings.copy(serverUrl = cleaned))
                    }
                },
                enabled = serverUrlInput.trim().trimEnd('/') != settings.serverUrl,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BotolColors.Navy, contentColor = Color.White),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text("Simpan URL server", fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = "Kunci publik server tertanam (fingerprint): ${remember { BundleFactory.recipientHashForServer(Protocol.SERVER_PUBLIC_KEY).take(16) }}…",
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            InfoNote(
                text = "Jika kunci yang diumumkan server berbeda dari yang tertanam di aplikasi, gateway membatalkan semua unggahan. Untuk produksi, gunakan HTTPS dan ganti kunci pengembangan.",
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- Alat demo ----------------
        BotolCard(background = BotolColors.Paper.copy(alpha = 0.72f)) {
            SectionLabel("ALAT DEMO · EMULATOR SATU PERANGKAT")
            Text(
                text = "Untuk presentasi tanpa dua HP: tombol ini meniru satu hop Binary Spray-and-Wait pada botol lokal pertama. Jatah salinan dibelah dua dan satu koridor transit ditambahkan ke hop log, lalu botol bisa diunggah ke gateway.",
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
            )
            OutlinedButton(
                onClick = { engine.simulateRelayHop() },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BotolColors.Teal.copy(alpha = 0.55f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.padding(top = 10.dp),
            ) {
                Text("Simulasi 1 hop estafet", color = BotolColors.TealDark, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(14.dp))
        InfoNote(
            text = "BOTOL ARUS adalah pelengkap, bukan pengganti radio maritim atau satelit untuk keadaan darurat real-time seperti kapal karam. Perannya adalah lapisan komunikasi asinkron toleran tunda untuk suara warga dan solidaritas antarpulau.",
            background = BotolColors.GoldSoft,
            foreground = Color(0xFF7A5310),
        )
    }
}

@Composable
private fun DarkMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
        Text(label, color = Color(0xFFB9CBDF), fontSize = 10.5.sp, maxLines = 1)
    }
}

@Composable
private fun DarkMetric(label: String, value: String, secondary: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
        Text("$label · $secondary", color = Color(0xFFB9CBDF), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatusLine(label: String, value: String, positive: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(if (positive) Color(0xFF57D6C8) else Color(0xFFE4A83B)),
        )
        Text(
            text = "$label  ",
            color = Color(0xFF9BB6D1),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = value,
            color = Color(0xFFE6EEF6),
            fontSize = 11.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onRequest: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = BotolColors.Ink,
            modifier = Modifier.weight(1f),
        )
        Pill(
            text = if (granted) "Diizinkan" else "Belum",
            background = if (granted) BotolColors.TealSoft else BotolColors.CoralSoft,
            foreground = if (granted) BotolColors.TealDark else BotolColors.CoralDark,
        )
        if (!granted) {
            TextButton(
                onClick = onRequest,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("Izinkan", color = BotolColors.TealDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    description: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = BotolColors.Ink)
                Text(description, style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted)
            }
            Spacer(Modifier.width(8.dp))
            Text(valueText, style = MaterialTheme.typography.titleSmall, color = BotolColors.TealDark, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onFinished,
            colors = SliderDefaults.colors(
                thumbColor = BotolColors.Coral,
                activeTrackColor = BotolColors.Teal,
                inactiveTrackColor = BotolColors.Sand,
                activeTickColor = Color.White.copy(alpha = 0.5f),
                inactiveTickColor = BotolColors.Line,
            ),
            modifier = Modifier.height(36.dp),
        )
    }
}
