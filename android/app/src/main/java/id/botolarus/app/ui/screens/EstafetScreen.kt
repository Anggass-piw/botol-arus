package id.botolarus.app.ui.screens

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.botolarus.app.core.BundleSources
import id.botolarus.app.core.BundleStates
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.Corridors
import id.botolarus.app.core.CryptoBox
import id.botolarus.app.core.EngineState
import id.botolarus.app.core.Hop
import id.botolarus.app.core.LocalBundle
import id.botolarus.app.core.PublicReport
import id.botolarus.app.dtn.DtnEngine
import id.botolarus.app.ui.components.BotolCard
import id.botolarus.app.ui.theme.BotolColors
import id.botolarus.app.ui.components.CategoryPill
import id.botolarus.app.ui.components.ChannelPill
import id.botolarus.app.ui.components.InfoNote
import id.botolarus.app.ui.components.Pill
import id.botolarus.app.ui.components.PriorityPill
import id.botolarus.app.ui.components.ScreenHeader
import id.botolarus.app.ui.components.SectionLabel
import id.botolarus.app.ui.components.StatePill
import id.botolarus.app.ui.components.copyToClipboard
import id.botolarus.app.ui.components.formatBytes
import id.botolarus.app.ui.components.formatDurationMs
import id.botolarus.app.ui.components.relativeTime
import id.botolarus.app.ui.components.remainingTime
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EstafetScreen(engine: DtnEngine, state: EngineState, showMap: Boolean) {
    val context = LocalContext.current
    val inbox = state.inbox
    val traces = state.traceBundles

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScreenHeader(
                eyebrow = if (showMap) "PETA ESTAFET" else "ANTREAN BOTOL",
                title = if (showMap) "Jejak botol di arus." else "Botol yang menunggu arus.",
                subtitle = if (showMap) "Laporan warga berjalan hop demi hop." else "Botol tersimpan di perangkat ini sampai ada koneksi.",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))

        BotolCard(
            background = BotolColors.NavySoft,
            borderColor = BotolColors.NavySoft,
            contentPadding = PaddingValues(15.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (state.sailing) BotolColors.Teal else BotolColors.Gold),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.feedLoading) "Menyinkronkan ke GAMARASA…" else (state.lastGateway ?: "Belum ada sinkronisasi. Botol menunggu di cache."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                    )
                    if (state.lastGatewayAt != null) {
                        Text(
                            text = "Sinkron terakhir ${relativeTime(state.lastGatewayAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9BB6D1),
                            fontSize = 11.sp,
                        )
                    }
                }
                TextButton(
                    onClick = { engine.syncNow() },
                    enabled = !state.feedLoading,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = null,
                        tint = if (state.feedLoading) Color(0xFF6F8BA6) else Color(0xFF7FE0D4),
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "Sinkron",
                        color = if (state.feedLoading) Color(0xFF6F8BA6) else Color(0xFF7FE0D4),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
            if (state.feedLoading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = BotolColors.Teal,
                    trackColor = Color.White.copy(alpha = 0.12f),
                )
            }
            if (state.relayPaused) {
                Spacer(Modifier.height(10.dp))
                InfoNote(
                    text = "Relay pasif dijeda: ${state.relayPauseReason ?: "kebijakan buffer"}. Botol prioritas rendah dibuang lebih dulu.",
                    background = Color(0xFF3A2A22),
                    foreground = Color(0xFFFFC7B6),
                )
            }
        }

        if (!showMap) {
        if (inbox.isNotEmpty()) {
            SectionLabel("BOTOL UNTUKMU · ${inbox.size}", modifier = Modifier.padding(top = 20.dp))
            inbox.forEach { bundle ->
                InboxCard(engine, bundle, context)
                Spacer(Modifier.height(12.dp))
            }
        }

        SectionLabel("JEJAK PERJALANAN BOTOL", modifier = Modifier.padding(top = if (inbox.isEmpty()) 20.dp else 6.dp))
        if (traces.isEmpty()) {
            EmptyTraceCard(
                title = "Belum ada botol yang berjalan.",
                body = "Buat botol di tab Buat Botol, lalu aktifkan Mode Berlayar di tab Profil. Setiap hop koridor akan muncul di sini.",
            )
        } else {
            traces.forEach { bundle ->
                BundleTraceCard(bundle)
                Spacer(Modifier.height(12.dp))
            }
        }

        }
        if (showMap) {
        val routes = state.publicReports.flatMap { it.hopLog }
        if (routes.isNotEmpty()) {
            SectionLabel("PETA KORIDOR · LAPORAN TERBARU", modifier = Modifier.padding(top = 20.dp))
            HopTraceMap(hops = state.publicReports.first().hopLog, modifier = Modifier.fillMaxWidth().height(180.dp))
        }
        SectionLabel("LAPORAN PUBLIK TERBARU", modifier = Modifier.padding(top = 10.dp))
        if (state.feedError != null && state.publicReports.isEmpty()) {
            InfoNote(
                text = state.feedError,
                background = BotolColors.GoldSoft,
                foreground = Color(0xFF855A0D),
            )
            Spacer(Modifier.height(10.dp))
        }
        if (state.publicReports.isEmpty()) {
            EmptyTraceCard(
                title = "Peta publik belum termuat.",
                body = "Sambungkan perangkat ke internet lalu tekan Sinkron. Laporan warga yang lolos moderasi akan tampil di sini.",
            )
        } else {
            state.publicReports.take(12).forEach { report ->
                PublicReportCard(report)
                Spacer(Modifier.height(12.dp))
            }
        }
        }
    }
}

@Composable
private fun EmptyTraceCard(title: String, body: String) {
    BotolCard(background = BotolColors.Paper.copy(alpha = 0.75f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = BotolColors.Navy)
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = BotolColors.Muted,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BundleTraceCard(bundle: LocalBundle) {
    BotolCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ChannelPill(bundle.channelType)
            PriorityPill(bundle.priorityTier, bundle.channelType == ChannelType.ALERT)
            Spacer(Modifier.weight(1f))
            StatePill(bundle.state)
        }
        Text(
            text = bundle.summary,
            style = MaterialTheme.typography.titleMedium,
            color = BotolColors.Navy,
            modifier = Modifier.padding(top = 10.dp),
        )
        Row(
            modifier = Modifier.padding(top = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (bundle.json != null) {
                Text("Jatah salinan L=${bundle.copyQuota}", style = MaterialTheme.typography.bodySmall, color = BotolColors.TealDark, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = if (bundle.state == BundleStates.ACTIVE) "Kedaluwarsa ${remainingTime(bundle.ttlExpiry)}" else stateTimeLabel(bundle),
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
            )
            if (bundle.sizeBytes > 0) {
                Text(formatBytes(bundle.sizeBytes.toLong()), style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted)
            }
        }
        Spacer(Modifier.height(11.dp))
        HopTraceMap(hops = bundle.hopLog, modifier = Modifier.fillMaxWidth().height(124.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            bundle.hopLog.forEachIndexed { index, hop ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (index > 0) Text("→", color = Color(0xFF9AAAB9), fontSize = 11.sp)
                    Surface(shape = CircleShape, color = BotolColors.Sand) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (index == 0) BotolColors.Coral else BotolColors.Teal),
                            )
                            Text(hop.name, fontSize = 11.sp, color = Color(0xFF40566E), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (!bundle.detail.isNullOrBlank()) {
            Text(
                text = bundle.detail,
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
                modifier = Modifier.padding(top = 9.dp),
            )
        }
    }
}

private fun stateTimeLabel(bundle: LocalBundle): String = when (bundle.state) {
    BundleStates.UPLOADED -> "Terunggah ${relativeTime(bundle.uploadedAt ?: bundle.updatedAt)}"
    BundleStates.EXPIRED -> "Kedaluwarsa ${relativeTime(bundle.ttlExpiry)}"
    else -> "Diperbarui ${relativeTime(bundle.updatedAt)}"
}

@Composable
private fun HopTraceMap(hops: List<Hop>, modifier: Modifier = Modifier) {
    val points = hops.mapNotNull { hop -> Corridors.get(hop.corridor)?.let { it to hop } }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(BotolColors.Mist),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val grid = Color(0xFFD1DEE3)
            for (i in 1..3) {
                val x = width * i / 4f
                val y = height * i / 4f
                drawLine(grid, Offset(x, 0f), Offset(x, height), strokeWidth = 1.dp.toPx())
                drawLine(grid, Offset(0f, y), Offset(width, y), strokeWidth = 1.dp.toPx())
            }
            val padX = 22.dp.toPx()
            val padY = 16.dp.toPx()
            fun project(lat: Double, lon: Double): Offset {
                val nx = ((lon - 94.0) / 48.0).coerceIn(0.0, 1.0).toFloat()
                val ny = ((6.5 - lat) / 18.0).coerceIn(0.0, 1.0).toFloat()
                return Offset(padX + nx * (width - 2 * padX), padY + ny * (height - 2 * padY))
            }
            val projected = points.map { project(it.first.lat, it.first.lon) }
            val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 8f), 0f)
            for (i in 0 until projected.size - 1) {
                drawLine(
                    color = BotolColors.Teal.copy(alpha = 0.6f),
                    start = projected[i],
                    end = projected[i + 1],
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = dash,
                )
            }
            projected.forEachIndexed { index, point ->
                val isFirst = index == 0
                val isLast = index == projected.lastIndex
                drawCircle(color = BotolColors.Mist.copy(alpha = 0.95f), radius = 9.dp.toPx(), center = point)
                drawCircle(color = Color.White, radius = 7.dp.toPx(), center = point)
                drawCircle(
                    color = when {
                        isFirst -> BotolColors.Coral
                        isLast -> BotolColors.Navy
                        else -> BotolColors.Teal
                    },
                    radius = 4.6.dp.toPx(),
                    center = point,
                )
            }
        }
        Text(
            text = "Peta skematis koridor",
            style = MaterialTheme.typography.bodySmall,
            color = BotolColors.Muted.copy(alpha = 0.85f),
            fontSize = 9.5.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxCard(engine: DtnEngine, bundle: LocalBundle, context: android.content.Context) {
    val payload = bundle.plaintextJson?.let { runCatching { JSONObject(it) }.getOrNull() }
    val title = payload?.optString("title", "").orEmpty().trim().ifBlank { bundle.summary }
    val body = payload?.optString("text", "").orEmpty().trim()
    val alias = payload?.optString("alias", "").orEmpty().trim()
    val replyTo = payload?.optString("reply_to", "").orEmpty().trim()
    val media = payload?.optJSONObject("media")
    val mime = media?.optString("mime", "").orEmpty()
    val dataB64 = media?.optString("data_b64", "").orEmpty()

    BotolCard(background = Color(0xFFF2F8FC), borderColor = Color(0xFFCDE1F0)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Pill(text = "Botol untukmu", background = Color(0xFFDCEBF8), foreground = Color(0xFF1C5F97))
            Spacer(Modifier.weight(1f))
            Text(relativeTime(bundle.createdAt), style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = BotolColors.Navy, modifier = Modifier.padding(top = 9.dp))
        if (body.isNotBlank()) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = BotolColors.Ink, modifier = Modifier.padding(top = 4.dp))
        }
        if (mime.startsWith("image/") && dataB64.isNotBlank()) {
            val image = remember(dataB64) {
                runCatching {
                    val bytes = CryptoBox.fromBase64(dataB64)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = "Lampiran foto pada botol pribadi",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 220.dp)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
        }
        if (mime.startsWith("audio/") && dataB64.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            VoiceNotePlayer(dataB64, mime, media?.optInt("duration_ms", 0) ?: 0)
        }
        if (alias.isNotBlank()) {
            Text("Dari $alias", style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted, modifier = Modifier.padding(top = 8.dp))
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            bundle.hopLog.forEachIndexed { index, hop ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (index > 0) Text("→", color = Color(0xFF9AAAB9), fontSize = 11.sp)
                    Text(hop.name, fontSize = 11.sp, color = BotolColors.Muted, fontWeight = FontWeight.Medium)
                }
            }
        }
        if (replyTo.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Balas ke ${replyTo.take(16)}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = BotolColors.Muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {
                        copyToClipboard(context, "Kode balasan", replyTo)
                        engine.postMessage("Kode balasan disalin. Tempel di botol pribadi baru untuk membalas.")
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Salin kode balasan", color = BotolColors.TealDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
        Text(
            text = "Didekripsi lokal dengan kunci privat perangkat ini.",
            style = MaterialTheme.typography.bodySmall,
            color = BotolColors.Muted.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun VoiceNotePlayer(dataB64: String, mime: String, durationMs: Int) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BotolColors.Mist)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(BotolColors.Teal)
                .clickable {
                    if (playing) {
                        runCatching { player?.stop() }
                        runCatching { player?.release() }
                        player = null
                        playing = false
                    } else {
                        runCatching {
                            val suffix = if (mime.contains("ogg") || mime.contains("opus")) "ogg" else "m4a"
                            val file = File(context.cacheDir, "inbox_voice_${dataB64.hashCode()}.$suffix")
                            file.writeBytes(CryptoBox.fromBase64(dataB64))
                            val mp = MediaPlayer()
                            mp.setDataSource(file.absolutePath)
                            mp.setOnCompletionListener {
                                playing = false
                                runCatching { it.release() }
                                player = null
                            }
                            mp.prepare()
                            mp.start()
                            player = mp
                            playing = true
                        }.onFailure {
                            playing = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (playing) "■" else "▶", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text("Pesan suara", style = MaterialTheme.typography.labelMedium, color = BotolColors.Navy)
            Text(
                text = if (durationMs > 0) "${formatDurationMs(durationMs)} · ketuk untuk memutar" else "Ketuk untuk memutar",
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
            )
        }
    }
}

@Composable
private fun PublicReportCard(report: PublicReport) {
    BotolCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CategoryPill(report.category)
            PriorityPill(report.priorityTier, report.channelType == ChannelType.ALERT)
            Spacer(Modifier.weight(1f))
            Text(
                text = relativeTime(report.publishedAt),
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
                fontSize = 11.sp,
            )
        }
        Text(
            text = report.title,
            style = MaterialTheme.typography.titleMedium,
            color = BotolColors.Navy,
            modifier = Modifier.padding(top = 9.dp),
        )
        Text(
            text = report.body,
            style = MaterialTheme.typography.bodyMedium,
            color = BotolColors.Ink.copy(alpha = 0.88f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (!report.action.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                shape = RoundedCornerShape(12.dp),
                color = BotolColors.TealSoft,
            ) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text("Aksi  ", style = MaterialTheme.typography.labelMedium, color = BotolColors.TealDark)
                    Text(report.action, style = MaterialTheme.typography.bodySmall, color = Color(0xFF214B48), modifier = Modifier.weight(1f))
                }
            }
        }
        Row(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("${report.hopCount} hop koridor", style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted, fontWeight = FontWeight.SemiBold)
            Text("${report.distanceKm} km", style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted, fontWeight = FontWeight.SemiBold)
            Text(transitLabel(report.transitHours), style = MaterialTheme.typography.bodySmall, color = BotolColors.Muted, fontWeight = FontWeight.SemiBold)
        }
        if (report.hopLog.isNotEmpty()) {
            Text(
                text = report.hopLog.joinToString(" → ") { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = BotolColors.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp),
            )
        }
        Text(
            text = "Oleh ${report.alias} · terverifikasi Ed25519",
            style = MaterialTheme.typography.bodySmall,
            color = BotolColors.Muted.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private fun transitLabel(hours: Double): String = when {
    hours <= 0.0 -> "<1 jam di jalan"
    hours < 24.0 -> "${hours.roundToInt()} jam di jalan"
    else -> String.format(Locale.US, "%.1f hari di jalan", hours / 24.0)
}
