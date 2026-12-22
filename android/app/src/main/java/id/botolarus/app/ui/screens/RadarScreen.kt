package id.botolarus.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import id.botolarus.app.core.EngineState
import id.botolarus.app.ui.components.BotolCard
import id.botolarus.app.ui.components.ScreenHeader
import id.botolarus.app.ui.theme.BotolColors

@Composable
fun RadarScreen(state: EngineState, onOpenProfile: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
    ) {
        ScreenHeader(
            eyebrow = "RADAR SEKITAR",
            title = "Cari kurir di dekatmu.",
            subtitle = "Dua perangkat BOTOL ARUS yang berdekatan bertukar amplop terenkripsi tanpa internet.",
        )
        Canvas(modifier = Modifier.fillMaxWidth().height(240.dp)) {
            val color = if (state.bleActive) BotolColors.Teal else BotolColors.Muted
            for (i in 1..3) drawCircle(color, radius = size.minDimension / 6f * i, style = Stroke(2.dp.toPx()))
            drawCircle(color, radius = 8.dp.toPx())
        }
        BotolCard {
            Text(if (state.sailing) "Mode Berlayar aktif" else "Mode Berlayar nonaktif", color = BotolColors.Navy)
            Text(state.bleStatus, color = BotolColors.Muted)
            Text(state.wifiStatus, color = BotolColors.Muted)
            Text("Pertukaran terakhir: ${state.lastExchange ?: "belum ada"}", color = BotolColors.Muted)
            Text("Botol aktif: ${state.activeCount}", color = BotolColors.Muted)
            Text("Gateway: ${state.lastGateway ?: "belum sinkron"}", color = BotolColors.Muted)
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onOpenProfile) { Text("Atur Mode Berlayar di Profil") }
    }
}
