package com.aura.launcher.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** One complete futuristic colour world for the launcher (original palettes, applied app-wide). */
data class HudTheme(
    val id: String,
    val label: String,
    val accent: Color,
    val accent2: Color,
    val bgTop: Color,
    val bgBottom: Color,
    /** 0 = hex grid, 1 = square tech grid, 2 = circuit traces, 3 = code rain, 4 = radar terminal */
    val style: Int = 0,
    /** 0 = rounded hex frame, 1 = cut-corner octagon frame */
    val frame: Int = 0
)

/** Angular sci-fi shapes shared by every card, tab and dock cell. */
object HudShape {
    val Panel = CutCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomEnd = 18.dp, bottomStart = 4.dp)
    val Small = CutCornerShape(topStart = 10.dp, topEnd = 3.dp, bottomEnd = 10.dp, bottomStart = 3.dp)
    val Cell = CutCornerShape(percent = 30)
}

object HudThemes {
    val all = listOf(
        HudTheme("royal_gold", "Royal Gold", Color(0xFFE8C468), Color(0xFFFFF1C9), Color(0xFF12100A), Color(0xFF030303), 0, 0),
        HudTheme("neon_cyan", "Neon Cyan", Color(0xFF00F0FF), Color(0xFF7B61FF), Color(0xFF031017), Color(0xFF02060C), 0, 0),
        HudTheme("solar_amber", "Solar Amber", Color(0xFFFFB300), Color(0xFFFF6D00), Color(0xFF140D02), Color(0xFF080500), 0, 0),
        HudTheme("matrix_green", "Matrix Green", Color(0xFF39FF88), Color(0xFF00BFA5), Color(0xFF03120A), Color(0xFF010603), 1, 1),
        HudTheme("crimson_core", "Crimson Core", Color(0xFFFF2E63), Color(0xFFFF8A00), Color(0xFF150409), Color(0xFF070104), 2, 1),
        HudTheme("violet_pulse", "Violet Pulse", Color(0xFFB388FF), Color(0xFF00E5FF), Color(0xFF0A0516), Color(0xFF030108), 2, 0),
        HudTheme("ice_blue", "Ice Blue", Color(0xFF82B1FF), Color(0xFFE0F7FA), Color(0xFF050B18), Color(0xFF02050C), 1, 1),
        HudTheme("rose_gold", "Rose Gold", Color(0xFFFFB7A5), Color(0xFFFFD54F), Color(0xFF140A0A), Color(0xFF070303), 0, 1),
        HudTheme("hacker_rain", "Hacker Rain", Color(0xFF00FF66), Color(0xFF00C853), Color(0xFF010A04), Color(0xFF000201), 3, 1),
        HudTheme("red_team", "Red Team", Color(0xFFFF1744), Color(0xFFFF6E40), Color(0xFF0E0203), Color(0xFF030000), 3, 1),
        HudTheme("ghost_terminal", "Ghost Terminal", Color(0xFF00E5FF), Color(0xFF39FF88), Color(0xFF01090C), Color(0xFF000203), 4, 1)
    )

    fun byIdOrName(key: String): HudTheme? {
        val k = key.trim().lowercase().replace(" ", "_")
        return all.firstOrNull { it.id == k || it.label.lowercase().replace(" ", "_") == k }
            ?: all.firstOrNull { it.id.contains(k) || it.label.lowercase().contains(key.trim().lowercase()) }
    }
}

/** Current theme: a Compose state, so every screen re-tints the moment it changes. Saved on the phone. */
object HudThemeState {
    private const val PREFS = "aura_hud_theme"
    private var appContext: Context? = null
    var current by mutableStateOf(HudThemes.all[0])
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("id", null)
        HudThemes.byIdOrName(saved.orEmpty())?.let { current = it }
    }

    fun set(theme: HudTheme) {
        current = theme
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("id", theme.id)?.apply()
    }

    fun next(): HudTheme {
        val i = HudThemes.all.indexOfFirst { it.id == current.id }
        return HudThemes.all[(i + 1) % HudThemes.all.size].also { set(it) }
    }
}
