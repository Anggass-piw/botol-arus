package id.botolarus.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object BotolColors {
    val Navy = Color(0xFF0B192C)
    val NavySoft = Color(0xFF132A43)
    val Cream = Color(0xFFF3F6FA)
    val Paper = Color(0xFFFFFFFF)
    val Ink = Color(0xFF0B192C)
    val Muted = Color(0xFF52627A)
    val Teal = Color(0xFF14B8A6)
    val TealDark = Color(0xFF0F766E)
    val TealSoft = Color(0xFFE0F5F2)
    val Coral = Color(0xFF14B8A6)
    val CoralDark = Color(0xFF0F766E)
    val CoralSoft = Color(0xFFE0F5F2)
    val Gold = Color(0xFFF59E0B)
    val GoldSoft = Color(0xFFFEF3E0)
    val Line = Color(0xFFE2E8F0)
    val Sand = Color(0xFFEAF0F6)
    val Mist = Color(0xFFE6F1F4)
    val Lilac = Color(0xFFF2E9FF)
}

private val BotolColorScheme = lightColorScheme(
    primary = BotolColors.Coral,
    onPrimary = Color.White,
    primaryContainer = BotolColors.CoralSoft,
    onPrimaryContainer = BotolColors.Ink,
    secondary = BotolColors.Teal,
    onSecondary = Color.White,
    secondaryContainer = BotolColors.TealSoft,
    onSecondaryContainer = BotolColors.TealDark,
    tertiary = BotolColors.Navy,
    onTertiary = Color.White,
    background = BotolColors.Cream,
    onBackground = BotolColors.Ink,
    surface = BotolColors.Paper,
    onSurface = BotolColors.Ink,
    surfaceVariant = BotolColors.Sand,
    onSurfaceVariant = BotolColors.Muted,
    outline = Color(0xFFCBD5E1),
    outlineVariant = BotolColors.Line,
    error = BotolColors.CoralDark,
    onError = Color.White,
    errorContainer = BotolColors.CoralSoft,
    onErrorContainer = BotolColors.CoralDark,
)

private val BaseTypography = Typography()

private val BotolTypography = BaseTypography.copy(
    displaySmall = BaseTypography.displaySmall.copy(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineMedium = BaseTypography.headlineMedium.copy(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 32.sp,
    ),
    headlineSmall = BaseTypography.headlineSmall.copy(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = BaseTypography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = BaseTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = BaseTypography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 1.1.sp),
)

@Composable
fun BotolTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Aplikasi memakai satu tema laut yang konsisten (tidak ada dark mode terpisah).
    MaterialTheme(
        colorScheme = BotolColorScheme,
        typography = BotolTypography,
        content = content,
    )
}
