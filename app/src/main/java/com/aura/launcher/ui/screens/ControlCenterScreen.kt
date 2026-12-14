package com.aura.launcher.ui.screens

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.aura.launcher.receiver.AuraDeviceAdminReceiver
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.control.ControlEnginesStatus
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.ControlPriority
import com.aura.launcher.ui.theme.AuraColors

/**
 * Unified 3-Engine Control Center: allows enabling Standard Android, Shizuku, and Root
 * individually or all together, plus granting all required permissions & Default Launcher status.
 */
@Composable
fun ControlCenterScreen(
    config: AuraConfig,
    status: ControlEnginesStatus,
    onRequestRuntimePermissions: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onBindShizuku: () -> Unit,
    onRefreshStatus: () -> Unit,
    onUpdateConfig: ((AuraConfig) -> AuraConfig) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        onRefreshStatus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF005070E))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = "3-Engine Control Center",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefreshStatus) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = AuraColors.Cyan)
            }
        }

        Text(
            text = "Enable any single mode or ALL THREE modes together. Aura automatically routes actions to the best available engine.",
            color = AuraColors.TextSecondary,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 1. Standard Android Engine
        EngineSectionCard(
            title = "1. Standard Android Control",
            subtitle = "No root needed. Contacts, Phone Calls, Accessibility UI tapping/typing & Notifications.",
            enabled = config.enableStandardControl,
            onToggleEnabled = { checked -> onUpdateConfig { it.copy(enableStandardControl = checked) } }
        ) {
            StatusLine("Contacts & Call Permission", status.contactsPermission && status.callPermission)
            StatusLine("Accessibility UI Control", status.accessibilityReady)
            StatusLine("Device Admin (Instant Lock)", status.deviceAdminActive)
            StatusLine("Notification Reader", status.notificationListenerReady)

            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRequestRuntimePermissions,
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Grant Call & Mic", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Accessibility", fontSize = 11.sp, color = AuraColors.Cyan)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Notifications", fontSize = 11.sp, color = AuraColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Set Home Launcher", fontSize = 11.sp, color = AuraColors.Violet)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = {
                    val adminComponent = ComponentName(context, AuraDeviceAdminReceiver::class.java)
                    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                        putExtra(
                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "Allows Aura to lock your phone instantly when you say 'lock my phone'."
                        )
                    }
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Enable Instant Screen Lock (Device Admin)", fontSize = 11.sp, color = AuraColors.Amber)
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = {
                    val pm = context.getSystemService(PowerManager::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && pm?.isIgnoringBatteryOptimizations(context.packageName) == false) {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow Unrestricted Background Battery", fontSize = 11.sp, color = AuraColors.Emerald)
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = {
                    // Needed so Aura can open apps when you speak to it while the app itself is closed.
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow Display Over Other Apps (app band ho tab bhi apps kholne ke liye)", fontSize = 11.sp, color = AuraColors.Cyan)
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = {
                    // Realme/Oppo/Xiaomi/Vivo kill background apps unless Auto-start is allowed; try their screens, else app settings.
                    val candidates = listOf(
                        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
                        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
                        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                    )
                    var opened = false
                    for ((pkg, cls) in candidates) {
                        opened = runCatching {
                            context.startActivity(Intent().setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.isSuccess
                        if (opened) break
                    }
                    if (!opened) {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow Auto-start / Background (app close ke baad bhi sunne ke liye)", fontSize = 11.sp, color = AuraColors.Cyan)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Shizuku Engine
        EngineSectionCard(
            title = "2. Shizuku / ADB Deep Control",
            subtitle = "Powerful shell-level taps, silent Wi-Fi/BT toggle & system control without root.",
            enabled = config.enableShizukuControl,
            onToggleEnabled = { checked -> onUpdateConfig { it.copy(enableShizukuControl = checked) } }
        ) {
            StatusLine("Shizuku App Installed", status.shizukuInstalled)
            StatusLine("Shizuku Service Running", status.shizukuRunning)
            StatusLine("Shizuku Permission Granted", status.shizukuPermissionGranted)
            StatusLine("Aura UserService Bound", status.shizukuServiceBound)

            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRequestShizukuPermission,
                    enabled = status.shizukuRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Authorize Shizuku", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onBindShizuku,
                    enabled = status.shizukuPermissionGranted,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Bind Service", fontSize = 11.sp, color = AuraColors.Cyan)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Root Engine
        EngineSectionCard(
            title = "3. Root (su) System Control",
            subtitle = "Full superuser control for rooted devices (silent toggles, deep automation, shell).",
            enabled = config.enableRootControl,
            onToggleEnabled = { checked -> onUpdateConfig { it.copy(enableRootControl = checked) } }
        ) {
            StatusLine("Root (su uid=0) Available", status.rootAvailable)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = onRefreshStatus,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Re-check Root Access", fontSize = 11.sp, color = AuraColors.Amber)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Priority Order Selector
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Multi-Engine Priority Mode",
                    color = AuraColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                ControlPriority.entries.forEach { mode ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onUpdateConfig { it.copy(controlPriority = mode) } }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(
                            selected = config.controlPriority == mode,
                            onClick = { onUpdateConfig { it.copy(controlPriority = mode) } },
                            colors = RadioButtonDefaults.colors(selectedColor = AuraColors.Cyan)
                        )
                        Text(
                            text = mode.displayName,
                            color = AuraColors.TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun EngineSectionCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, if (enabled) AuraColors.Cyan.copy(alpha = 0.4f) else AuraColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = AuraColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(subtitle, color = AuraColors.TextSecondary, fontSize = 11.sp)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(checkedThumbColor = AuraColors.Cyan)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun StatusLine(label: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = AuraColors.TextSecondary, fontSize = 12.sp)
        Text(
            text = if (ok) "READY" else "NOT SET",
            color = if (ok) AuraColors.Emerald else AuraColors.Amber,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
