package id.botolarus.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.ComposeRequest
import id.botolarus.app.core.EngineState
import id.botolarus.app.core.IdentityCodec
import id.botolarus.app.core.MediaAttachment
import id.botolarus.app.core.PayloadBuilder
import id.botolarus.app.core.Protocol
import id.botolarus.app.dtn.DtnEngine
import id.botolarus.app.media.AudioRecorder
import id.botolarus.app.media.MediaCompressor
import id.botolarus.app.ui.components.BotolCard
import id.botolarus.app.ui.theme.BotolColors
import id.botolarus.app.ui.components.ChoiceChip
import id.botolarus.app.ui.components.InfoNote
import id.botolarus.app.ui.components.Pill
import id.botolarus.app.ui.components.ScreenHeader
import id.botolarus.app.ui.components.SectionLabel
import id.botolarus.app.ui.components.SegmentedOptions
import id.botolarus.app.ui.components.botolFieldColors
import id.botolarus.app.ui.components.formatBytes
import id.botolarus.app.ui.components.formatDurationMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ComposeScreen(engine: DtnEngine, state: EngineState, onSent: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val identity = state.identity
    val alias = identity?.alias ?: "Warga Baru"
    val ttlDays = state.settings.ttlDays
    val compressor = remember { MediaCompressor(context) }
    val recorder = remember { AudioRecorder(context) }

    var channelName by rememberSaveable { mutableStateOf(ChannelType.PUBLIC_REPORT.name) }
    val channel = ChannelType.from(channelName)
    var category by rememberSaveable { mutableStateOf("LOGISTIK") }
    var priority by rememberSaveable { mutableIntStateOf(2) }
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf("") }
    var recipientCode by rememberSaveable { mutableStateOf("") }
    var media by remember { mutableStateOf<MediaAttachment?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recordStartedAt by remember { mutableLongStateOf(0L) }
    var recordElapsed by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { recorder.cancel() }
    }

    fun beginRecordingNow() {
        val started = recorder.start()
        started.onSuccess {
            media = null
            recording = true
            recordStartedAt = SystemClock.elapsedRealtime()
            recordElapsed = 0
        }.onFailure {
            engine.postMessage("Gagal merekam: ${it.message ?: "mikrofon tidak tersedia"}")
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) beginRecordingNow() else engine.postMessage("Izin mikrofon diperlukan untuk pesan suara.")
    }

    fun stopRecording() {
        if (!recording) return
        recording = false
        recorder.stop().onSuccess { audio ->
            if (audio.bytes.size > 340 * 1024) {
                engine.postMessage("Pesan suara terlalu besar. Ulangi dengan durasi lebih singkat.")
            } else {
                media = MediaAttachment(
                    mime = audio.mime,
                    dataB64 = id.botolarus.app.core.CryptoBox.toBase64(audio.bytes),
                    durationMs = audio.durationMs,
                )
            }
        }.onFailure {
            engine.postMessage("Rekaman gagal: ${it.message ?: "terlalu pendek"}")
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                compressor.compressImage(uri).onSuccess {
                    media = it
                    engine.postMessage("Foto dikompresi menjadi WebP ${formatBytes((it.dataB64.length * 3L / 4L))}.")
                }.onFailure {
                    engine.postMessage(it.message ?: "Foto gagal diproses.")
                }
            }
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            delay(100)
            val elapsed = (SystemClock.elapsedRealtime() - recordStartedAt).toInt()
            recordElapsed = elapsed
            if (elapsed >= AudioRecorder.MAX_DURATION_MS) {
                stopRecording()
                break
            }
        }
    }

    val request = ComposeRequest(
        channelType = channel,
        category = category,
        priorityTier = if (channel == ChannelType.ALERT) 1 else priority,
        title = title,
        text = text,
        action = action,
        recipientCode = recipientCode,
        media = media,
    )
    val payloadBytes = remember(channelName, category, priority, title, text, action, recipientCode, media, alias, identity?.recipientCode) {
        runCatching { PayloadBuilder.estimatedBytes(request, alias, identity?.recipientCode) }.getOrDefault(0)
    }
    val payloadFraction = (payloadBytes.toFloat() / Protocol.MAX_PAYLOAD_BYTES.toFloat()).coerceIn(0f, 1f)
    val codeValid = !channel.let { it == ChannelType.PRIVATE } || IdentityCodec.decodeRecipientCode(recipientCode) != null

    val formError: String? = when {
        channel == ChannelType.PRIVATE && recipientCode.isBlank() -> "Masukkan kode botol penerima (diawali BA1…)."
        channel == ChannelType.PRIVATE && !codeValid -> "Kode botol penerima tidak valid. Periksa kembali atau tempel ulang kodenya."
        channel == ChannelType.PRIVATE && text.isBlank() && title.isBlank() && media == null -> "Tulis pesan atau lampirkan suara/foto."
        channel != ChannelType.PRIVATE && title.trim().length !in 4..90 -> "Judul laporan harus 4–90 karakter."
        channel != ChannelType.PRIVATE && text.trim().length !in 10..3000 -> "Isi laporan harus 10–3000 karakter."
        action.trim().length > 240 -> "Ajakan aksi maksimal 240 karakter."
        payloadBytes > Protocol.MAX_PAYLOAD_BYTES -> "Konten ${payloadBytes / 1024} KB melebihi batas 500 KB. Perkecil lampiran."
        recording -> "Hentikan rekaman terlebih dahulu."
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenHeader(
                eyebrow = "BOTOL ARUS · TITIPKAN PESAN",
                title = "Titipkan satu botol.",
                subtitle = "Pesanmu berjalan bersama kapal dan orang baik, bukan menunggu sinyal.",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(2.dp))
            Pill(
                text = if (state.sailing) "Sedang berlayar" else "Mode siaga",
                background = if (state.sailing) BotolColors.TealSoft else BotolColors.Sand,
                foreground = if (state.sailing) BotolColors.TealDark else BotolColors.Muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(16.dp))

        BotolCard {
            SectionLabel("1 · JENIS BOTOL")
            SegmentedOptions(
                options = listOf("Pribadi", "Laporan", "Alert"),
                selectedIndex = ChannelType.entries.indexOf(channel),
                onSelect = { index ->
                    val next = ChannelType.entries[index]
                    channelName = next.name
                    when {
                        next == ChannelType.ALERT -> priority = 1
                        channel == ChannelType.ALERT && priority == 1 -> priority = 2
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            InfoNote(
                text = when (channel) {
                    ChannelType.PRIVATE -> "Botol dibungkus kunci publik penerima. Kurir dan server tidak bisa membaca isinya."
                    ChannelType.PUBLIC_REPORT -> "Laporan dienkripsi ke kunci server GAMARASA. Kurir buta isi; server memoderasi sebelum terbit di peta."
                    ChannelType.ALERT -> "Alert selalu P1 dan masuk antrean cepat. Ini bukan pengganti panggilan darurat radio maritim atau satelit."
                },
                background = if (channel == ChannelType.ALERT) BotolColors.CoralSoft else BotolColors.TealSoft,
                foreground = if (channel == ChannelType.ALERT) BotolColors.CoralDark else BotolColors.TealDark,
            )
            Spacer(Modifier.height(14.dp))

            if (channel == ChannelType.PRIVATE) {
                OutlinedTextField(
                    value = recipientCode,
                    onValueChange = { recipientCode = it.trim() },
                    label = { Text("Kode botol penerima") },
                    placeholder = { Text("BA1…") },
                    supportingText = {
                        Text(if (codeValid) "Kode penerima valid. Kunci publik siap dipakai." else "Minta kode BA1… dari penerima lewat jalur aman.")
                    },
                    singleLine = true,
                    isError = recipientCode.isNotBlank() && !codeValid,
                    shape = RoundedCornerShape(14.dp),
                    colors = botolFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.contacts.isNotEmpty()) {
                    Text(
                        text = "Kontak tersimpan",
                        style = MaterialTheme.typography.labelMedium,
                        color = BotolColors.Ink,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.contacts.forEach { contact ->
                            ChoiceChip(
                                text = contact.alias,
                                selected = recipientCode == contact.code,
                                onClick = { recipientCode = contact.code },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                Text("Kategori laporan", style = MaterialTheme.typography.labelMedium, color = BotolColors.Ink)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Protocol.REPORT_CATEGORIES.forEach { item ->
                        ChoiceChip(
                            text = id.botolarus.app.ui.components.categoryLabel(item),
                            selected = category == item,
                            onClick = { category = item },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(90) },
                label = { Text(if (channel == ChannelType.PRIVATE) "Judul (opsional)" else "Judul laporan") },
                placeholder = {
                    Text(if (channel == ChannelType.PRIVATE) "Misalnya: Kabar dari kapal" else "Misalnya: Air bersih mulai mengalir di dermaga")
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = botolFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(3000) },
                label = { Text(if (channel == ChannelType.PRIVATE) "Pesan" else "Ceritakan kondisi di lapangan") },
                placeholder = {
                    Text(
                        if (channel == ChannelType.PRIVATE) "Tulis pesanmu di sini…"
                        else "Apa yang terjadi, di mana, dan bantuan seperti apa yang dibutuhkan?",
                    )
                },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                colors = botolFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                supportingText = { Text("${text.length}/3000 karakter") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (channel != ChannelType.PRIVATE) {
                OutlinedTextField(
                    value = action,
                    onValueChange = { action = it.take(240) },
                    label = { Text("Ajakan aksi (opsional)") },
                    placeholder = { Text("Misalnya: Kirim jadwal kapal atau tawarkan bantuan") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = botolFieldColors(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        BotolCard {
            SectionLabel("2 · PRIORITAS & LAMPIRAN")
            if (channel == ChannelType.ALERT) {
                InfoNote(
                    text = "Alert dikunci ke P1 · Darurat. Server memprosesnya lebih dulu setelah lolos verifikasi dan moderasi.",
                    background = BotolColors.CoralSoft,
                    foreground = BotolColors.CoralDark,
                )
            } else {
                SegmentedOptions(
                    options = listOf("P1", "P2", "P3"),
                    selectedIndex = priority - 1,
                    onSelect = { priority = it + 1 },
                )
                Text(
                    text = when (priority) {
                        1 -> "P1 · Darurat non-kritis: kesehatan, keselamatan, kebutuhan mendesak. Dikirim paling awal."
                        2 -> "P2 · Layanan: distribusi, fasilitas, akses pangan, pendidikan, dan logistik."
                        else -> "P3 · Komunitas: cerita warga, kegiatan, dan informasi umum."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = BotolColors.Muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaActionButton(
                    symbol = "🎙",
                    title = if (recording) "Hentikan rekaman" else "Rekam suara",
                    subtitle = if (recording) "${formatDurationMs(recordElapsed)} / ${formatDurationMs(AudioRecorder.MAX_DURATION_MS)}" else "Opus 24 kbps · maks. 20 dtk",
                    active = recording,
                    enabled = !state.busy,
                    onClick = {
                        if (recording) {
                            stopRecording()
                        } else {
                            media = null
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                beginRecordingNow()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                MediaActionButton(
                    symbol = "🖼",
                    title = "Pilih foto",
                    subtitle = "WebP kecil · ≤ 340 KB",
                    active = false,
                    enabled = !state.busy && !recording,
                    onClick = {
                        photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            val attachment = media
            if (recording) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BotolColors.CoralSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("●", color = BotolColors.Coral, fontSize = 14.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sedang merekam… bicara dekat mikrofon. Rekaman berhenti otomatis di 20 detik.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BotolColors.CoralDark,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (attachment != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BotolColors.Mist)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (attachment.mime.startsWith("audio/")) "🎙" else "🖼", fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (attachment.mime.startsWith("audio/")) {
                                "Pesan suara · ${formatDurationMs(attachment.durationMs ?: 0)}"
                            } else {
                                "Foto WebP siap dikirim"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = BotolColors.Navy,
                        )
                        Text(
                            text = "${formatBytes(attachment.dataB64.length * 3L / 4L)} sebelum enkripsi · satu lampiran per botol",
                            style = MaterialTheme.typography.bodySmall,
                            color = BotolColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = { media = null }) {
                        Text("Hapus", color = BotolColors.CoralDark, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        BotolCard(
            background = BotolColors.Navy,
            borderColor = BotolColors.Navy,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Estimasi sampai", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8FB2D2))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = estimateArrival(channel, ttlDays),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            Text(
                text = "Perkiraan berdasarkan jadwal kapal tipikal, bukan jaminan. Botol bisa terunggah lebih cepat bila ada kurir yang menyeberang.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB9CBDF),
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Ukuran payload", style = MaterialTheme.typography.labelMedium, color = Color(0xFFB9CBDF))
                Text(
                    text = "${formatBytes(payloadBytes.toLong())} / 500 KB",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (payloadBytes > Protocol.MAX_PAYLOAD_BYTES) Color(0xFFFFB39E) else Color.White,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { payloadFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape),
                color = if (payloadBytes > Protocol.MAX_PAYLOAD_BYTES) Color(0xFFFF8E70) else BotolColors.Teal,
                trackColor = Color.White.copy(alpha = 0.14f),
            )
            if (formError != null) {
                Text(
                    text = formError,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFC7B6),
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    scope.launch {
                        engine.submitBundle(request).onSuccess {
                            title = ""
                            text = ""
                            action = ""
                            recipientCode = ""
                            media = null
                            onSent()
                        }
                    }
                },
                enabled = formError == null && !state.busy,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BotolColors.Coral,
                    contentColor = Color.White,
                    disabledContainerColor = Color.White.copy(alpha = 0.16f),
                    disabledContentColor = Color.White.copy(alpha = 0.55f),
                ),
                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Menyegel botol…", fontWeight = FontWeight.Bold)
                } else {
                    Text(if (channel == ChannelType.PRIVATE) "Segel & Titipkan Botol" else "Segel & Kirim Laporan", fontWeight = FontWeight.Bold)
                }
            }
            Text(
                text = "L=8 salinan awal · TTL $ttlDays hari · ${if (channel == ChannelType.PRIVATE) "tanpa proof-of-work" else "mini proof-of-work 4 nol"}",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF9BB6D1),
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

private fun estimateArrival(channel: ChannelType, ttlDays: Int): String = when (channel) {
    ChannelType.ALERT -> "6–24 jam bila ada kapal menyeberang hari ini"
    ChannelType.PUBLIC_REPORT -> "1–4 hari · kedaluwarsa $ttlDays hari"
    ChannelType.PRIVATE -> "2–7 hari · kedaluwarsa $ttlDays hari"
}

@Composable
private fun MediaActionButton(
    symbol: String,
    title: String,
    subtitle: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (active) BotolColors.CoralSoft else Color.White,
        border = BorderStroke(1.dp, if (active) BotolColors.Coral else BotolColors.Line),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(symbol, fontSize = 20.sp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) BotolColors.Navy else BotolColors.Muted.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = BotolColors.Muted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
