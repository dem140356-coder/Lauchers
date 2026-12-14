package com.aura.launcher.ui.screens

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.ui.theme.AuraColors

/** Turns the "home screen" role of the app on or off. The app icon keeps working either way. */
@Composable
fun LauncherToggleCard() {
    val context = LocalContext.current
    val alias = remember { ComponentName(context, "com.aura.launcher.HomeAlias") }
    var enabled by remember {
        mutableStateOf(
            context.packageManager.getComponentEnabledSetting(alias) !=
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        )
    }

    fun openHomeSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, AuraColors.CardBorder),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("App ko Launcher banayein", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (enabled) "On: isay phone ki home screen chun sakte hain."
                        else "Off: normal app ki tarah chalegi.",
                        color = AuraColors.TextSecondary, fontSize = 11.sp
                    )
                }
                Switch(checked = enabled, onCheckedChange = { on ->
                    context.packageManager.setComponentEnabledSetting(
                        alias,
                        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                    enabled = on
                    if (on) openHomeSettings()
                })
            }
            if (enabled) TextButton(onClick = { openHomeSettings() }) {
                Text("Default home app chunein", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
