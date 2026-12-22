package id.botolarus.app.ui

import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.botolarus.app.R
import id.botolarus.app.dtn.DtnEngine
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import id.botolarus.app.ui.theme.BotolColors
import id.botolarus.app.ui.screens.ComposeScreen
import id.botolarus.app.ui.screens.EstafetScreen
import id.botolarus.app.ui.screens.KendaliScreen
import id.botolarus.app.ui.screens.RadarScreen

private data class RootTab(val label: String, val icon: Int)

private val tabs = listOf(
    RootTab("Peta", R.drawable.ic_tab_map),
    RootTab("Antrean", R.drawable.ic_tab_inbox),
    RootTab("Buat Botol", R.drawable.ic_tab_bottle),
    RootTab("Radar", R.drawable.ic_tab_radar),
    RootTab("Profil", R.drawable.ic_tab_user),
)

@Composable
fun BotolArusRoot(engine: DtnEngine) {
    val state by engine.state.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message.text)
        engine.clearMessage(message.id)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BotolColors.Cream, Color(0xFFEAF2F7), BotolColors.Cream))),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("BOTOL ", fontWeight = FontWeight.Black, color = BotolColors.Navy, fontSize = 17.sp)
                    Text("ARUS", fontWeight = FontWeight.Black, color = BotolColors.TealDark, fontSize = 17.sp)
                    Spacer(Modifier.weight(1f))
                    Surface(shape = CircleShape, color = BotolColors.TealSoft) {
                        Text(
                            if (state.sailing) "● Relay Aktif" else "● Siaga",
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            color = BotolColors.TealDark, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                }
            },
            bottomBar = {
                Surface(
                    Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp), color = BotolColors.Paper, shadowElevation = 14.dp,
                ) {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            val center = index == 2
                            Column(
                                Modifier.weight(1f).clickable { selectedTab = index },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.size(if (center) 52.dp else 32.dp).clip(CircleShape).background(
                                        when {
                                            center -> BotolColors.Teal
                                            selected -> BotolColors.TealSoft
                                            else -> Color.Transparent
                                        },
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(tab.icon), contentDescription = tab.label,
                                        tint = when {
                                            center -> Color.White
                                            selected -> BotolColors.TealDark
                                            else -> BotolColors.Muted
                                        },
                                    )
                                }
                                Text(
                                    tab.label, fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) BotolColors.Navy else BotolColors.Muted,
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding(),
            ) {
                when (selectedTab) {
                    0 -> EstafetScreen(engine = engine, state = state, showMap = true)
                    1 -> EstafetScreen(engine = engine, state = state, showMap = false)
                    2 -> ComposeScreen(engine = engine, state = state, onSent = { selectedTab = 1 })
                    3 -> RadarScreen(state = state, onOpenProfile = { selectedTab = 4 })
                    else -> KendaliScreen(engine = engine, state = state)
                }
            }
        }
    }
}

@Suppress("unused")
private val unusedTypography = MaterialTheme
