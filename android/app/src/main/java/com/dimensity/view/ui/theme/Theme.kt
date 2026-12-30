package com.dimensity.view.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF06080F)
val SurfaceDark = Color(0xFF101524)
val SurfaceCard = Color(0xCC131A2D)
val BorderGlass = Color(0x2E94A3B8)
val CyanAccent = Color(0xFF22D3EE)
val VioletAccent = Color(0xFFA855F7)
val GreenOk = Color(0xFF34D399)
val RedDanger = Color(0xFFF43F5E)
val TextPrimary = Color(0xFFF1F5F9)
val TextMuted = Color(0xFF94A3B8)

private val DimensityColorScheme = darkColorScheme(
    primary = CyanAccent,
    secondary = VioletAccent,
    background = BgDark,
    surface = SurfaceDark,
    onPrimary = Color.Black,
    onSecondary = Color.White,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    error = RedDanger
)

@Composable
fun DimensityTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DimensityColorScheme,
        content = content
    )
}
