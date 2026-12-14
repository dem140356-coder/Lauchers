package com.aura.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AuraColors {
    val BgObsidian = Color(0xCC06080F)
    val CardGlass = Color(0xB3101626)
    val CardBorder: Color get() = HudThemeState.current.accent.copy(alpha = 0.22f)
    val Cyan: Color get() = HudThemeState.current.accent
    val Violet: Color get() = HudThemeState.current.accent2
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

@Composable
fun AuraLauncherTheme(content: @Composable () -> Unit) {
    val t = HudThemeState.current
    val scheme = darkColorScheme(
        primary = t.accent,
        secondary = t.accent2,
        tertiary = AuraColors.Emerald,
        background = t.bgBottom,
        surface = Color(0xFF0F1629),
        onPrimary = Color(0xFF041016),
        onSecondary = Color.White,
        onBackground = AuraColors.TextPrimary,
        onSurface = AuraColors.TextPrimary
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
