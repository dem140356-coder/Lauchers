package com.aura.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.ui.theme.AuraColors
import com.aura.launcher.ui.theme.HudThemeState
import com.aura.launcher.ui.theme.HudThemes

/** Settings card: tap a swatch and the whole launcher (background, orb, cards) re-tints instantly. */
@Composable
fun HudThemePickerCard(modifier: Modifier = Modifier) {
    val current = HudThemeState.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, AuraColors.CardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Launcher Theme", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "Rang chuno: poora UI, background aur AI orb turant badal jaata hai. ('theme badlo' bol ke bhi badal sakte ho)",
                color = AuraColors.TextSecondary, fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(HudThemes.all) { t ->
                    val selected = t.id == current.id
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(t.accent, t.accent2)))
                                .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color(0x55FFFFFF), CircleShape)
                                .clickable { HudThemeState.set(t) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            t.label, fontSize = 10.sp,
                            color = if (selected) Color.White else AuraColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

