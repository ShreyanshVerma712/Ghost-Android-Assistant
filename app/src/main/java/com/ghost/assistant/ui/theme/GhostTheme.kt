package com.ghost.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.ghost.assistant.settings.MascotAccent

data class GhostAccentPalette(
    val primary: Color = Color(0xFF38E8FF),
    val secondary: Color = Color(0xFF8B7CFF),
    val success: Color = Color(0xFF34D399),
    val warning: Color = Color(0xFFFBBF24),
    val danger: Color = Color(0xFFFB7185),
    val glassSurface: Color = Color(0xD90E1626),
    val glassCard: Color = Color(0xB8141F35),
    val glassBorder: Color = Color(0x3894A3B8),
    val textPrimary: Color = Color(0xFFF1F5F9),
    val textMuted: Color = Color(0xFF94A3B8)
)

val LocalGhostPalette = staticCompositionLocalOf { GhostAccentPalette() }

@Composable
fun GhostTheme(
    accent: MascotAccent = MascotAccent.CYAN,
    content: @Composable () -> Unit
) {
    val primary = Color(accent.primaryHex)
    val secondary = Color(accent.secondaryHex)
    val palette = GhostAccentPalette(primary = primary, secondary = secondary)

    val colorScheme = darkColorScheme(
        primary = primary,
        secondary = secondary,
        background = Color(0xFF070A12),
        surface = Color(0xFF0E1626),
        surfaceVariant = Color(0xFF172238),
        onPrimary = Color(0xFF04101A),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = palette.textPrimary,
        onSurface = palette.textPrimary,
        onSurfaceVariant = palette.textMuted,
        error = palette.danger
    )

    CompositionLocalProvider(LocalGhostPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
