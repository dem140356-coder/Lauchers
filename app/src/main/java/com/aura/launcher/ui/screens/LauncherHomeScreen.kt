package com.aura.launcher.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.control.ControlEnginesStatus
import com.aura.launcher.control.DeviceAction
import com.aura.launcher.model.AssistantState
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.ChatMessage
import com.aura.launcher.model.InstalledApp
import com.aura.launcher.model.UpdateInfo
import com.aura.launcher.model.UpdateState
import com.aura.launcher.ui.components.AppDrawerSheet
import com.aura.launcher.ui.components.AuraOrb
import com.aura.launcher.ui.components.ChatFeedSection
import com.aura.launcher.ui.components.HudClockCard
import com.aura.launcher.ui.components.HudBackground
import com.aura.launcher.ui.components.HudInfoRow
import com.aura.launcher.ui.components.WorldMapDots
import com.aura.launcher.ui.theme.HudShape
import com.aura.launcher.ui.components.hudEntrance
import com.aura.launcher.ui.components.WebHudView
import com.aura.launcher.ui.theme.AuraColors

/**
 * All-in-One Cyber Launcher with 3 live workspaces:
 * 0 = AI Core (Voice + Chat + Quick Actions)
 * 1 = App Hub (Categorized All-in-One Launcher Grid)
 * 2 = HTML5 HUD (Embedded WebView + Native Android Bridge)
 */
@Composable
fun LauncherHomeScreen(
    config: AuraConfig,
    assistantState: AssistantState,
    statusBanner: String,
    partialTranscript: String,
    messages: List<ChatMessage>,
    installedApps: List<InstalledApp>,
    enginesStatus: ControlEnginesStatus,
    batteryPercent: Int,
    updateState: UpdateState,
    onMicClick: () -> Unit,
    onToggleTalkMode: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSendCommand: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onQuickAction: (DeviceAction) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onClearChat: () -> Unit,
    onInstallReadyUpdate: (String, UpdateInfo) -> Unit,
    onDownloadUpdate: (UpdateInfo) -> Unit,
    onOpenControlCenter: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenSettings: () -> Unit,
    showAdminButton: Boolean = true
) {
    var inputText by remember { mutableStateOf("") }
    var showAppDrawer by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showChat by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        HudBackground(Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.fillMaxWidth().hudEntrance(0)) {
            HudClockCard(
                config = config,
                enginesStatus = enginesStatus,
                batteryPercent = batteryPercent,
                onOpenControlCenter = onOpenControlCenter,
                onOpenAdminPanel = onOpenAdminPanel,
                onOpenSettings = onOpenSettings,
                showAdminButton = showAdminButton
            )
            }

            // Live OTA Auto-Update Notification Strip (if update available/ready)
            when (updateState) {
                is UpdateState.Available -> {
                    UpdateBanner(
                        text = "New update ${updateState.info.versionName} available — Tap to download",
                        onClick = { onDownloadUpdate(updateState.info) }
                    )
                }
                is UpdateState.Downloading -> {
                    UpdateBanner(
                        text = "Downloading update ${updateState.info.versionName}: ${updateState.progressPercent}%",
                        onClick = {}
                    )
                }
                is UpdateState.ReadyToInstall -> {
                    UpdateBanner(
                        text = "Update ${updateState.info.versionName} ready — Tap to install!",
                        onClick = { onInstallReadyUpdate(updateState.filePath, updateState.info) }
                    )
                }
                else -> {}
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3-Mode All-in-One Workspace Switcher
            Row(
                modifier = Modifier.fillMaxWidth().hudEntrance(140),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WorkspaceTab("AI Core", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                WorkspaceTab("App Hub", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                WorkspaceTab("HTML5 HUD", selectedTab == 2, Modifier.weight(1f)) { selectedTab = 2 }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (selectedTab) {
                0 -> {
                    // AI Core Workspace: data wings + analog clock on top, dot-matrix world map behind the AI orb
                    HudInfoRow(
                        batteryPercent = batteryPercent,
                        modifier = Modifier.fillMaxWidth().hudEntrance(60)
                    )
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                        WorldMapDots(modifier = Modifier.fillMaxWidth().height(118.dp))
                        AuraOrb(
                            state = assistantState,
                            assistantName = config.assistantName,
                            onClick = onMicClick
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = partialTranscript.ifBlank { statusBanner },
                            color = if (partialTranscript.isNotBlank()) AuraColors.Emerald else AuraColors.TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Talk Mode + Quick Dock
                    Surface(
                        shape = HudShape.Panel,
                        color = AuraColors.CardGlass,
                        border = BorderStroke(1.dp, AuraColors.CardBorder),
                        modifier = Modifier.fillMaxWidth().hudEntrance(300)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            QuickDockButton(
                                icon = Icons.Rounded.AutoAwesome,
                                label = if (config.wakeWordEnabled) "Wake ON" else "Wake",
                                highlight = config.wakeWordEnabled
                            ) {
                                onToggleWakeWord(!config.wakeWordEnabled)
                            }
                            QuickDockButton(
                                icon = Icons.Rounded.RecordVoiceOver,
                                label = if (config.continuousTalkMode) "Talk ON" else "Talk",
                                highlight = config.continuousTalkMode
                            ) {
                                onToggleTalkMode(!config.continuousTalkMode)
                            }
                            QuickDockButton(Icons.Rounded.Call, "Phone") {
                                onQuickAction(DeviceAction.OpenApp("Phone"))
                            }
                            QuickDockButton(Icons.Rounded.FlashlightOn, "Torch") {
                                onQuickAction(DeviceAction.ToggleFlashlight(null))
                            }
                            QuickDockButton(Icons.Rounded.Lock, "Lock") {
                                onQuickAction(DeviceAction.SystemAction("lock"))
                            }
                            QuickDockButton(Icons.Rounded.Screenshot, "Shot") {
                                onQuickAction(DeviceAction.SystemAction("screenshot"))
                            }
                            QuickDockButton(Icons.Rounded.Apps, "All", highlight = true) {
                                showAppDrawer = true
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Chat text stays hidden unless the user asks to see it.
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (showChat) {
                            ChatFeedSection(
                                messages = messages,
                                assistantName = config.assistantName,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    if (messages.isNotEmpty()) {
                        Surface(
                            shape = HudShape.Small,
                            color = AuraColors.CardGlass,
                            border = BorderStroke(1.dp, AuraColors.CardBorder),
                            modifier = Modifier
                                .clip(HudShape.Small)
                                .clickable { showChat = !showChat }
                        ) {
                            Text(
                                text = if (showChat) "▼  Chat chhupao" else "▲  Chat dekho (${messages.size})",
                                color = AuraColors.Cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                1 -> {
                    // Categorized All-in-One App Hub Workspace
                    AppHubWorkspace(
                        apps = installedApps,
                        onLaunchApp = onLaunchApp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }

                2 -> {
                    // Embedded HTML5 Interactive HUD Workspace
                    Surface(
                        shape = HudShape.Panel,
                        color = AuraColors.CardGlass,
                        border = BorderStroke(1.dp, AuraColors.CardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        WebHudView(
                            config = config,
                            batteryPercent = batteryPercent,
                            onRunCommand = onSendCommand,
                            onOpenUrl = { url -> onQuickAction(DeviceAction.OpenUrl(url)) },
                            onSpeak = onSpeakText,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Persistent Bottom Command Input Bar (works across all tabs)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isNotEmpty() && selectedTab == 0) {
                    IconButton(onClick = onClearChat) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear Chat",
                            tint = AuraColors.TextSecondary
                        )
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            "Bolke ya likh ke command do...",
                            color = AuraColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank()) {
                                selectedTab = 0
                                onSendCommand(inputText)
                                inputText = ""
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AuraColors.Cyan,
                        unfocusedBorderColor = AuraColors.CardBorder,
                        focusedContainerColor = AuraColors.CardGlass,
                        unfocusedContainerColor = AuraColors.CardGlass,
                        focusedTextColor = AuraColors.TextPrimary,
                        unfocusedTextColor = AuraColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    shape = CircleShape,
                    color = if (inputText.isNotBlank()) AuraColors.Cyan
                    else if (assistantState == AssistantState.LISTENING) AuraColors.Rose
                    else AuraColors.Violet,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (inputText.isNotBlank()) {
                                selectedTab = 0
                                onSendCommand(inputText)
                                inputText = ""
                            } else {
                                selectedTab = 0
                                onMicClick()
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                inputText.isNotBlank() -> Icons.Rounded.Send
                                assistantState == AssistantState.LISTENING -> Icons.Rounded.Stop
                                else -> Icons.Rounded.Mic
                            },
                            contentDescription = "Command",
                            tint = if (inputText.isNotBlank()) Color.Black else Color.White
                        )
                    }
                }
            }
        }
    }

    if (showAppDrawer) {
        AppDrawerSheet(
            apps = installedApps,
            onLaunchApp = onLaunchApp,
            onDismiss = { showAppDrawer = false }
        )
    }
}

@Composable
private fun WorkspaceTab(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = HudShape.Small,
        color = if (selected) AuraColors.Cyan.copy(alpha = 0.22f) else AuraColors.CardGlass,
        border = BorderStroke(1.dp, if (selected) AuraColors.Cyan else AuraColors.CardBorder),
        modifier = modifier
            .clip(HudShape.Small)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = title,
            color = if (selected) AuraColors.Cyan else AuraColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun UpdateBanner(text: String, onClick: () -> Unit) {
    Spacer(modifier = Modifier.height(6.dp))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = AuraColors.Emerald.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, AuraColors.Emerald),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = AuraColors.Emerald, modifier = Modifier.size(16.dp))
            Text(
                text = "  $text",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AppHubWorkspace(
    apps: List<InstalledApp>,
    onLaunchApp: (InstalledApp) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = listOf("All", "Communication", "Social", "Media", "Tools", "Games", "System")

    val filtered = remember(apps, search, selectedCategory) {
        apps.filter { app ->
            val matchesCat = selectedCategory == "All" || app.category == selectedCategory
            val matchesSearch = search.isBlank() || app.label.contains(search, ignoreCase = true)
            matchesCat && matchesSearch
        }
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search ${apps.size} apps...", color = AuraColors.TextSecondary, fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = AuraColors.Cyan) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AuraColors.Cyan,
                unfocusedBorderColor = AuraColors.CardBorder,
                focusedContainerColor = AuraColors.CardGlass,
                unfocusedContainerColor = AuraColors.CardGlass,
                focusedTextColor = AuraColors.TextPrimary,
                unfocusedTextColor = AuraColors.TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                val active = cat == selectedCategory
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) AuraColors.Violet.copy(alpha = 0.45f) else AuraColors.CardGlass,
                    border = BorderStroke(1.dp, if (active) AuraColors.Violet else AuraColors.CardBorder),
                    modifier = Modifier.clickable { selectedCategory = cat }
                ) {
                    Text(
                        text = cat,
                        color = if (active) Color.White else AuraColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val bitmap = remember(app.packageName) { hubDrawableToBitmap(app.icon) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onLaunchApp(app) }
                        .padding(4.dp)
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Icon(Icons.Rounded.Apps, contentDescription = app.label, tint = AuraColors.Cyan, modifier = Modifier.size(44.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = app.label,
                        color = AuraColors.TextPrimary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private fun hubDrawableToBitmap(drawable: Drawable?): Bitmap? {
    if (drawable == null) return null
    if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap
    val w = (drawable.intrinsicWidth.takeIf { it > 0 } ?: 96).coerceAtMost(144)
    val h = (drawable.intrinsicHeight.takeIf { it > 0 } ?: 96).coerceAtMost(144)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bmp
}

@Composable
private fun QuickDockButton(
    icon: ImageVector,
    label: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .background(
                    if (highlight) AuraColors.Cyan.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                    HudShape.Cell
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlight) AuraColors.Cyan else AuraColors.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = AuraColors.TextSecondary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
