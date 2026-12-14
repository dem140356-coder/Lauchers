package com.aura.launcher.ui.screens

import android.content.ClipData
import com.aura.launcher.security.PinVault
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.BuildConfig
import com.aura.launcher.data.FirebaseDeviceEntry
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.UpdateInfo
import com.aura.launcher.model.UpdateState
import com.aura.launcher.ui.theme.AuraColors

/**
 * Owner Admin Panel:
 * 1) Firebase Paste & Auto-Connect (paste google-services.json, Web Config, or RTDB URL)
 * 2) Live Firebase Device Approval/Block list + Per-Device Offline Approval Key Generator
 * 3) OTA Auto-Update Manager + Push Live Update to Firebase
 */
@Composable
fun AdminPanelScreen(
    config: AuraConfig,
    deviceId: String,
    updateState: UpdateState,
    firebaseDevices: List<FirebaseDeviceEntry>,
    firebaseStatus: String,
    onPasteFirebaseConfig: (String) -> Unit,
    onTestFirebase: () -> Unit,
    onRefreshFirebaseDevices: () -> Unit,
    onSetFirebaseDeviceStatus: (String, String) -> Unit,
    onPublishUpdateToFirebase: (UpdateInfo) -> Unit,
    onGenerateApprovalKey: (String) -> String,
    onUpdateConfig: ((AuraConfig) -> AuraConfig) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateInfo) -> Unit,
    onInstallReady: (String, UpdateInfo) -> Unit,
    onBack: () -> Unit,
    onReleaseOwner: ((String) -> Unit) -> Unit = {}
) {
    val context = LocalContext.current
    var firebasePasteBox by remember { mutableStateOf("") }
    var targetDeviceId by remember { mutableStateOf("") }
    var generatedKey by remember { mutableStateOf("") }

    var remoteAccessUrl by remember(config.remoteAccessUrl) { mutableStateOf(config.remoteAccessUrl) }
    var remoteUpdateUrl by remember(config.remoteUpdateUrl) { mutableStateOf(config.remoteUpdateUrl) }
    var newPin by remember(config.adminPin) { mutableStateOf("") }

    var nextVersionCode by remember { mutableStateOf((BuildConfig.VERSION_CODE + 1).toString()) }
    var nextVersionName by remember { mutableStateOf("1.1.0") }
    var nextApkUrl by remember { mutableStateOf("https://your-host.com/AuraLauncherAI-latest.apk") }
    var nextChangelog by remember { mutableStateOf("New AI features, UI upgrades, and speed improvements.") }

    var adminNotice by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF505070E))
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
            Column(modifier = Modifier.weight(1f)) {
                Text("Owner Admin Panel", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Owner Device: $deviceId • v${BuildConfig.VERSION_NAME}", color = AuraColors.Cyan, fontSize = 11.sp)
            }
        }

        UserAccountsCard(config)

        // 0. Firebase Paste & Auto-Connect
        AdminCard("1. Firebase Paste & Cloud Sync") {
            Text(
                "Apna Firebase Realtime Database URL, Firebase Web Config JS snippet, ya poora google-services.json yahan paste karein:",
                color = AuraColors.TextSecondary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (config.firebaseDbUrl.isNotBlank()) {
                Text(
                    "Connected DB: ${config.firebaseDbUrl}",
                    color = AuraColors.Emerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            OutlinedTextField(
                value = firebasePasteBox,
                onValueChange = { firebasePasteBox = it },
                label = { Text("Paste Firebase Config / google-services.json / DB URL") },
                maxLines = 5,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        onPasteFirebaseConfig(firebasePasteBox)
                        firebasePasteBox = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Parse & Connect", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onTestFirebase,
                    enabled = config.firebaseDbUrl.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Test & Load", color = AuraColors.Cyan, fontSize = 12.sp)
                }
            }
            if (firebaseStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(firebaseStatus, color = AuraColors.Amber, fontSize = 11.sp)
            }

            if (config.firebaseDbUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Firebase Devices (${firebaseDevices.size})", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = onRefreshFirebaseDevices) {
                        Text("Refresh", fontSize = 11.sp, color = AuraColors.Cyan)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (firebaseDevices.isEmpty()) {
                    Text("No devices registered in Firebase yet.", color = AuraColors.TextSecondary, fontSize = 11.sp)
                } else {
                    firebaseDevices.forEach { dev ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, AuraColors.CardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.deviceLabel, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("${dev.deviceId} • ${dev.status.uppercase()} • ${lastSeenLabel(dev.lastSeen)}", color = when (dev.status) {
                                        "approved" -> AuraColors.Emerald
                                        "blocked" -> AuraColors.Rose
                                        else -> AuraColors.Amber
                                    }, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { onSetFirebaseDeviceStatus(dev.deviceId, "approved") },
                                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Emerald, contentColor = Color.Black),
                                    modifier = Modifier.padding(end = 4.dp)
                                ) {
                                    Text("Approve", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onSetFirebaseDeviceStatus(dev.deviceId, "blocked") }
                                ) {
                                    Text("Block", fontSize = 10.sp, color = AuraColors.Rose)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Approve Friend's Device (Offline Key Generator)
        AdminCard("2. Offline Approval Key Generator") {
            Text(
                "Bina internet/Firebase ke bhi kisi user ke Device ID ke liye Approval Key bana sakte hain:",
                color = AuraColors.TextSecondary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = targetDeviceId,
                onValueChange = { targetDeviceId = it.uppercase() },
                label = { Text("User's Device ID (e.g. A1B2C3D4E5F6)") },
                singleLine = true,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    if (targetDeviceId.isNotBlank()) {
                        generatedKey = onGenerateApprovalKey(targetDeviceId)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Generate Approval Key", fontWeight = FontWeight.Bold)
            }

            if (generatedKey.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, AuraColors.Emerald.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("KEY FOR $targetDeviceId", color = AuraColors.TextSecondary, fontSize = 10.sp)
                            Text(generatedKey, color = AuraColors.Emerald, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        IconButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Approval Key", generatedKey))
                            adminNotice = "Approval Key copied!"
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = AuraColors.Cyan)
                        }
                        IconButton(onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Your Aura AI Approval Key for Device $targetDeviceId:\n$generatedKey")
                            }
                            context.startActivity(Intent.createChooser(share, "Share Approval Key"))
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share", tint = AuraColors.Violet)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Remote Access Registry URL + Master PIN
        AdminCard("3. Security PIN & Fallback Access URL") {
            OutlinedTextField(
                value = remoteAccessUrl,
                onValueChange = { remoteAccessUrl = it },
                label = { Text("Fallback Remote Access JSON URL (optional)") },
                placeholder = { Text("https://raw.githubusercontent.com/.../access.json") },
                singleLine = true,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = newPin,
                onValueChange = { newPin = it },
                label = { Text("New Admin PIN (min 6 chars, blank = unchanged)") },
                singleLine = true,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            if (PinVault.isDefault(config.adminPin)) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Warning: abhi factory PIN chal raha hai. Isse abhi badal do.",
                    color = AuraColors.Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val pin = newPin.trim()
                    if (pin.isNotEmpty() && !PinVault.isAcceptableNewPin(pin)) {
                        adminNotice = "PIN kam se kam ${PinVault.MIN_LENGTH} character ka ho aur factory PIN na ho."
                    } else {
                        onUpdateConfig {
                            it.copy(
                                remoteAccessUrl = remoteAccessUrl,
                                adminPin = if (pin.isEmpty()) it.adminPin else PinVault.hash(pin)
                            )
                        }
                        newPin = ""
                        adminNotice = "Security settings saved!"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Security Settings")
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { onReleaseOwner { msg -> adminNotice = msg } },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Release Owner (naye phone ko Owner banane ke liye)", color = AuraColors.Rose, fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4. OTA Auto-Update System
        AdminCard("4. Automatic OTA App Update System") {
            OutlinedTextField(
                value = remoteUpdateUrl,
                onValueChange = { remoteUpdateUrl = it },
                label = { Text("Fallback Update JSON URL (if not using Firebase)") },
                singleLine = true,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Auto-Check & Download on Launch", color = AuraColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.autoCheckUpdates,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(autoCheckUpdates = c) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = AuraColors.Cyan)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Silent Install via Shizuku / Root", color = AuraColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = config.silentAutoUpdate,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(silentAutoUpdate = c) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = AuraColors.Emerald)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    onUpdateConfig { it.copy(remoteUpdateUrl = remoteUpdateUrl) }
                    onCheckUpdates()
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Check for Updates Now", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))
            when (updateState) {
                UpdateState.Checking -> Text("Checking for updates...", color = AuraColors.Cyan, fontSize = 12.sp)
                is UpdateState.UpToDate -> Text("Up to date (v${updateState.currentVersion})", color = AuraColors.Emerald, fontSize = 12.sp)
                is UpdateState.Available -> {
                    Text("Update Available: ${updateState.info.versionName} — ${updateState.info.changelog}", color = AuraColors.Amber, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(onClick = { onDownloadUpdate(updateState.info) }) {
                        Text("Download & Install Now")
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Downloading ${updateState.info.versionName}: ${updateState.progressPercent}%", color = AuraColors.Cyan, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { updateState.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = AuraColors.Cyan
                    )
                }
                is UpdateState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstallReady(updateState.filePath, updateState.info) },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Emerald, contentColor = Color.Black)
                    ) {
                        Text("Install Downloaded APK (${updateState.info.versionName})")
                    }
                }
                is UpdateState.Error -> Text(updateState.message, color = AuraColors.Rose, fontSize = 11.sp)
                UpdateState.Idle -> {}
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. Publish Update Live (Firebase or JSON)
        AdminCard("5. Publish New App Update to All Users") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nextVersionCode,
                    onValueChange = { nextVersionCode = it },
                    label = { Text("versionCode") },
                    singleLine = true,
                    colors = adminFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = nextVersionName,
                    onValueChange = { nextVersionName = it },
                    label = { Text("versionName") },
                    singleLine = true,
                    colors = adminFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = nextApkUrl,
                onValueChange = { nextApkUrl = it },
                label = { Text("Direct APK Download URL") },
                singleLine = true,
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = nextChangelog,
                onValueChange = { nextChangelog = it },
                label = { Text("Changelog") },
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val info = UpdateInfo(
                            versionCode = nextVersionCode.toIntOrNull() ?: (BuildConfig.VERSION_CODE + 1),
                            versionName = nextVersionName,
                            apkUrl = nextApkUrl,
                            changelog = nextChangelog,
                            mandatory = true
                        )
                        onPublishUpdateToFirebase(info)
                    },
                    enabled = config.firebaseDbUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Emerald, contentColor = Color.Black),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Push to Firebase", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = {
                        val json = """
                            {
                              "versionCode": ${nextVersionCode.toIntOrNull() ?: 2},
                              "versionName": "$nextVersionName",
                              "apkUrl": "$nextApkUrl",
                              "changelog": "$nextChangelog",
                              "mandatory": true
                            }
                        """.trimIndent()
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("update.json", json))
                        adminNotice = "update.json copied!"
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy update.json", color = AuraColors.Cyan, fontSize = 11.sp)
                }
            }
        }

        if (adminNotice.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(adminNotice, color = AuraColors.Emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun AdminCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, AuraColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun adminFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AuraColors.Cyan,
    unfocusedBorderColor = AuraColors.CardBorder,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = AuraColors.Cyan,
    unfocusedLabelColor = AuraColors.TextSecondary
)

private fun lastSeenLabel(lastSeenMillis: Long): String {
    if (lastSeenMillis <= 0L) return "never seen"
    val minutes = (System.currentTimeMillis() - lastSeenMillis) / 60_000L
    return when {
        minutes < 2 -> "online"
        minutes < 60 -> "${minutes}m ago"
        minutes < 1440 -> "${minutes / 60}h ago"
        else -> "${minutes / 1440}d ago"
    }
}
