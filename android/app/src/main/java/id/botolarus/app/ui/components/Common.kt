package id.botolarus.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Context.CLIPBOARD_SERVICE
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.botolarus.app.core.BundleStates
import id.botolarus.app.core.ChannelType
import id.botolarus.app.core.Corridors
import id.botolarus.app.ui.theme.BotolColors
import java.util.Locale

@Composable
fun ScreenHeader(
    eyebrow: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall,
            color = BotolColors.TealDark,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            color = BotolColors.Navy,
            modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = BotolColors.Muted,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = BotolColors.TealDark,
        modifier = modifier.padding(top = 6.dp, bottom = 8.dp),
    )
}

@Composable
fun Pill(
    text: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = background,
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun BotolCard(
    modifier: Modifier = Modifier,
    background: Color = BotolColors.Paper,
    borderColor: Color = BotolColors.Line.copy(alpha = 0.75f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = background,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) BotolColors.Navy else BotolColors.Paper,
        border = BorderStroke(1.dp, if (selected) BotolColors.Navy else BotolColors.Line),
    ) {
        Text(
            text = text,
            color = if (selected) Color.White else BotolColors.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
fun SegmentedOptions(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(BotolColors.Sand)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (selected) BotolColors.Paper else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) BotolColors.Navy else BotolColors.Muted,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun CorridorPicker(
    label: String,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = BotolColors.Ink)
        Box(modifier = Modifier.padding(top = 6.dp)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, BotolColors.Line),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = Corridors.name(selectedId),
                        style = MaterialTheme.typography.bodyMedium,
                        color = BotolColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Pilih koridor", tint = BotolColors.Muted)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 340.dp),
            ) {
                Corridors.all.forEach { corridor ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = corridor.name,
                                fontSize = 13.5.sp,
                                fontWeight = if (corridor.id == selectedId) FontWeight.Bold else FontWeight.Normal,
                                color = if (corridor.id == selectedId) BotolColors.TealDark else BotolColors.Ink,
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(corridor.id)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun botolFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = BotolColors.Teal,
    unfocusedBorderColor = BotolColors.Line,
    disabledBorderColor = BotolColors.Line.copy(alpha = 0.5f),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    disabledContainerColor = Color.White.copy(alpha = 0.6f),
    cursorColor = BotolColors.TealDark,
    focusedTextColor = BotolColors.Ink,
    unfocusedTextColor = BotolColors.Ink,
    focusedLabelColor = BotolColors.TealDark,
    unfocusedLabelColor = BotolColors.Muted,
    focusedPlaceholderColor = BotolColors.Muted.copy(alpha = 0.7f),
    unfocusedPlaceholderColor = BotolColors.Muted.copy(alpha = 0.7f),
    focusedSupportingTextColor = BotolColors.TealDark,
    unfocusedSupportingTextColor = BotolColors.Muted,
    errorBorderColor = BotolColors.CoralDark,
    errorSupportingTextColor = BotolColors.CoralDark,
)

@Composable
fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = BotolColors.TealSoft,
    foreground: Color = BotolColors.TealDark,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = background,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = foreground,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun HorizontalChipRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val manager = context.getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun channelLabel(type: ChannelType): String = when (type) {
    ChannelType.PRIVATE -> "Pribadi"
    ChannelType.PUBLIC_REPORT -> "Laporan warga"
    ChannelType.ALERT -> "Alert warga"
}

fun priorityLabel(tier: Int): String = when (tier) {
    1 -> "P1 · Darurat"
    2 -> "P2 · Layanan"
    else -> "P3 · Komunitas"
}

fun categoryLabel(category: String): String = when (category.uppercase(Locale.ROOT)) {
    "LOGISTIK" -> "Logistik"
    "KESEHATAN" -> "Kesehatan"
    "FASILITAS" -> "Fasilitas"
    "KOMUNITAS" -> "Komunitas"
    else -> category
}

fun stateLabel(state: String): String = when (state) {
    BundleStates.ACTIVE -> "Dalam perjalanan"
    BundleStates.UPLOADED -> "Terunggah"
    BundleStates.INBOX -> "Diterima"
    BundleStates.EXPIRED -> "Kedaluwarsa"
    BundleStates.DROPPED -> "Dibuang otomatis"
    BundleStates.REJECTED -> "Ditolak server"
    else -> state
}

@Composable
fun StatePill(state: String) {
    val (bg, fg) = when (state) {
        BundleStates.ACTIVE -> BotolColors.GoldSoft to Color(0xFF855A0D)
        BundleStates.UPLOADED -> BotolColors.TealSoft to BotolColors.TealDark
        BundleStates.INBOX -> Color(0xFFE5F3FF) to Color(0xFF1C5F97)
        BundleStates.EXPIRED, BundleStates.DROPPED, BundleStates.REJECTED -> BotolColors.Sand to BotolColors.Muted
        else -> BotolColors.Sand to BotolColors.Muted
    }
    Pill(text = stateLabel(state), background = bg, foreground = fg)
}

@Composable
fun CategoryPill(category: String) {
    val (bg, fg) = when (category.uppercase(Locale.ROOT)) {
        "LOGISTIK" -> Color(0xFFE5F3FF) to Color(0xFF1C5F97)
        "KESEHATAN" -> BotolColors.TealSoft to BotolColors.TealDark
        "FASILITAS" -> BotolColors.GoldSoft to Color(0xFF855A0D)
        else -> BotolColors.Lilac to Color(0xFF6B3FA3)
    }
    Pill(text = categoryLabel(category), background = bg, foreground = fg)
}

@Composable
fun PriorityPill(tier: Int, isAlert: Boolean = false) {
    if (isAlert) {
        Pill(text = "Alert · P1", background = BotolColors.CoralSoft, foreground = BotolColors.CoralDark)
    } else {
        val (bg, fg) = when (tier) {
            1 -> BotolColors.Coral to Color.White
            2 -> BotolColors.GoldSoft to Color(0xFF855A0D)
            else -> BotolColors.Sand to BotolColors.Muted
        }
        Pill(text = priorityLabel(tier), background = bg, foreground = fg)
    }
}

@Composable
fun ChannelPill(type: ChannelType) {
    when (type) {
        ChannelType.PRIVATE -> Pill(text = "Pribadi", background = Color(0xFFE8E3F7), foreground = Color(0xFF4B3A8A))
        ChannelType.PUBLIC_REPORT -> Pill(text = "Laporan", background = BotolColors.TealSoft, foreground = BotolColors.TealDark)
        ChannelType.ALERT -> Pill(text = "Alert", background = BotolColors.CoralSoft, foreground = BotolColors.CoralDark)
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

fun formatDurationMs(ms: Int): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}

fun relativeTime(epochSeconds: Long?): String {
    if (epochSeconds == null || epochSeconds <= 0L) return "—"
    val diff = (System.currentTimeMillis() / 1000 - epochSeconds).coerceAtLeast(0)
    return when {
        diff < 60 -> "baru saja"
        diff < 3600 -> "${diff / 60} menit lalu"
        diff < 86400 -> "${diff / 3600} jam lalu"
        else -> "${diff / 86400} hari lalu"
    }
}

fun remainingTime(ttlExpiry: Long): String {
    val diff = ttlExpiry - System.currentTimeMillis() / 1000
    if (diff <= 0) return "kedaluwarsa"
    return when {
        diff < 3600 -> "${(diff / 60).coerceAtLeast(1)} menit lagi"
        diff < 86400 -> "${diff / 3600} jam lagi"
        else -> "${diff / 86400} hari lagi"
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier.padding(vertical = 4.dp), thickness = 1.dp, color = BotolColors.Line.copy(alpha = 0.7f))
}
