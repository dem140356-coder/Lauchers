package com.aura.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.control.ControlEnginesStatus
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.ui.theme.AuraColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Personalized Launcher Hero Card showing the user's name on screen, live clock,
 * battery telemetry, and active control engine badges (Standard / Shizuku / Root).
 */
@Composable
fun HudClockCard(
    config: AuraConfig,
    enginesStatus: ControlEnginesStatus,
    batteryPercent: Int,
    onOpenControlCenter: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenSettings: () -> Unit,
    showAdminButton: Boolean = true
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000)
        }
    }

    val date = remember(nowMillis) { Date(nowMillis) }
    val timeText = remember(nowMillis) { SimpleDateFormat("hh:mm", Locale.getDefault()).format(date) }
    val amPmText = remember(nowMillis) { SimpleDateFormat("a", Locale.getDefault()).format(date) }
    val dateText = remember(nowMillis) { SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(date) }
    val greeting = remember(nowMillis) {
        val hour = Calendar.getInstance().apply { time = date }.get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good Morning"
            hour < 17 -> "Good Afternoon"
            hour < 21 -> "Good Evening"
            else -> "Good Night"
        }
    }

    Surface(
        shape = com.aura.launcher.ui.theme.HudShape.Panel,
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, AuraColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$greeting,",
                        color = AuraColors.Cyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = config.userName,
                        color = AuraColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenControlCenter) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Control Center",
                            tint = AuraColors.Cyan
                        )
                    }
                    if (showAdminButton) {
                        IconButton(onClick = onOpenAdminPanel) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Admin Panel",
                                tint = if (config.isOwnerUnlocked) AuraColors.Emerald else AuraColors.Violet
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = AuraColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = timeText,
                        color = Color.White,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = amPmText,
                        color = AuraColors.Violet,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = dateText,
                        color = AuraColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = AuraColors.Emerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "$batteryPercent%",
                            color = AuraColors.Emerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Active 3-Engine Status Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EngineBadge(
                    label = "STD",
                    active = config.enableStandardControl && enginesStatus.accessibilityReady,
                    enabled = config.enableStandardControl
                )
                EngineBadge(
                    label = "SHZ",
                    active = config.enableShizukuControl && enginesStatus.shizukuPermissionGranted,
                    enabled = config.enableShizukuControl
                )
                EngineBadge(
                    label = "ROOT",
                    active = config.enableRootControl && enginesStatus.rootAvailable,
                    enabled = config.enableRootControl
                )
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .background(
                            brush = Brush.horizontalGradient(
                                listOf(AuraColors.Cyan.copy(alpha = 0.2f), AuraColors.Violet.copy(alpha = 0.2f))
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = config.aiProvider.displayName,
                        color = AuraColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineBadge(label: String, active: Boolean, enabled: Boolean) {
    val bg = when {
        active -> AuraColors.Emerald.copy(alpha = 0.18f)
        enabled -> AuraColors.Amber.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val fg = when {
        active -> AuraColors.Emerald
        enabled -> AuraColors.Amber
        else -> AuraColors.TextSecondary
    }
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
