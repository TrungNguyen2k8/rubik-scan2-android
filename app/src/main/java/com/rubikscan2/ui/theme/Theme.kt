package com.rubikscan2.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgObsidian = Color(0xFF0F172A)
val SurfaceSlate = Color(0xFF192134)
val SurfaceElevated = Color(0xFF222D45)
val SignalRed = Color(0xFFDC2626)
val SolvedGreen = Color(0xFF059669)
val SolvedGreenBright = Color(0xFF10B981)
val TrophyGold = Color(0xFFF59E0B)
val TextPrimary = Color(0xFFF8FAFC)
val TextMuted = Color(0xFF94A3B8)

private val DarkPalette = darkColorScheme(
    primary = SignalRed,
    onPrimary = Color.White,
    secondary = SolvedGreen,
    onSecondary = Color.White,
    tertiary = TrophyGold,
    onTertiary = Color(0xFF0F172A),
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = SurfaceSlate,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    error = Color(0xFFEF4444),
)

@Composable
fun RubikScanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content,
    )
}
