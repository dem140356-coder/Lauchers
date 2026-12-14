package com.aura.launcher

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aura.launcher.model.AssistantState
import com.aura.launcher.ui.AuraViewModel
import com.aura.launcher.ui.screens.AccessGateScreen
import com.aura.launcher.ui.screens.AdminPanelScreen
import com.aura.launcher.ui.screens.ControlCenterScreen
import com.aura.launcher.ui.screens.LauncherHomeScreen
import com.aura.launcher.ui.screens.SettingsScreen
import com.aura.launcher.ui.theme.AuraColors
import com.aura.launcher.ui.theme.AuraLauncherTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_START_VOICE = "extra_start_voice"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_WAKE_COMMAND = "extra_wake_command"
    }

    private val viewModel: AuraViewModel by viewModels()

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshEngineStatus(checkRoot = false)
        // Mic may have just been allowed: start the wake word listener now.
        if (viewModel.isAccessGranted()) viewModel.syncBackgroundService(viewModel.config.value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        askBatteryExemptionOnce()
        enableEdgeToEdge()
        configureLockscreenWake(intent)

        requestCorePermissions()

        setContent {
            AuraLauncherTheme {
                val navController = rememberNavController()
                val config by viewModel.config.collectAsState()
                val remoteAccessStatus by viewModel.remoteAccessStatus.collectAsState()
                val ownerElsewhere by viewModel.ownerElsewhere.collectAsState()
                val guestVoices by viewModel.guestVoices.collectAsState()
                val phonePinSaved by viewModel.phonePinSaved.collectAsState()
                val updateState by viewModel.updateState.collectAsState()
                val assistantState by viewModel.assistantState.collectAsState()
                val statusBanner by viewModel.statusBanner.collectAsState()
                val partialTranscript by viewModel.partialTranscript.collectAsState()
                val messages by viewModel.messages.collectAsState()
                val installedApps by viewModel.installedApps.collectAsState()
                val enginesStatus by viewModel.enginesStatus.collectAsState()
                val batteryPercent by viewModel.batteryPercent.collectAsState()
                val voiceEnrollStatus by viewModel.voiceEnrollStatus.collectAsState()
                val firebaseDevices by viewModel.firebaseDevices.collectAsState()
                val firebaseStatus by viewModel.firebaseStatus.collectAsState()

                var showAdminPinPrompt by remember { mutableStateOf(false) }
                var adminPinInput by remember { mutableStateOf("") }
                var adminPinError by remember { mutableStateOf("") }

                val accessGranted = viewModel.isAccessGranted(config)

                LaunchedEffect(accessGranted, config.backgroundServiceEnabled, config.assistantName, config.userName, config.wakeWordEnabled) {
                    if (accessGranted) {
                        viewModel.syncBackgroundService(config)
                    }
                }

                LaunchedEffect(accessGranted) {
                    if (accessGranted) {
                        handleWakeIntent(intent)
                    }
                }

                if (!accessGranted) {
                    AccessGateScreen(
                        deviceId = viewModel.deviceId,
                        deviceLabel = viewModel.deviceLabel,
                        remoteStatus = remoteAccessStatus,
                        ownerElsewhere = ownerElsewhere,
                        onSubmitApprovalKey = viewModel::submitApprovalKey,
                        onOwnerUnlock = viewModel::unlockAsOwner,
                        onRefreshRemote = viewModel::refreshRemoteAccess,
                        userLogin = {
                            com.aura.launcher.ui.screens.UserLoginCard(
                                config.firebaseDbUrl, viewModel.deviceId, viewModel.deviceLabel,
                                viewModel::completeUserLogin
                            )
                        }
                    )
                } else {
                    NavHost(navController = navController, startDestination = "home") {
                        composable("home") {
                            LauncherHomeScreen(
                                config = config,
                                assistantState = assistantState,
                                statusBanner = statusBanner,
                                partialTranscript = partialTranscript,
                                messages = messages,
                                installedApps = installedApps,
                                enginesStatus = enginesStatus,
                                batteryPercent = batteryPercent,
                                updateState = updateState,
                                onMicClick = {
                                    if (assistantState == AssistantState.LISTENING) {
                                        viewModel.stopVoiceListening()
                                    } else {
                                        viewModel.startVoiceListening()
                                    }
                                },
                                onToggleTalkMode = { enabled ->
                                    viewModel.updateConfig { it.copy(continuousTalkMode = enabled) }
                                    if (enabled && assistantState == AssistantState.IDLE) {
                                        viewModel.startVoiceListening()
                                    }
                                },
                                onToggleWakeWord = { enabled ->
                                    viewModel.updateConfig { it.copy(wakeWordEnabled = enabled, backgroundServiceEnabled = true) }
                                },
                                onSendCommand = viewModel::sendCommand,
                                onSpeakText = viewModel::speakText,
                                onQuickAction = viewModel::quickAction,
                                onLaunchApp = viewModel::launchApp,
                                onClearChat = viewModel::clearChat,
                                onInstallReadyUpdate = viewModel::triggerReadyInstall,
                                onDownloadUpdate = viewModel::downloadAndInstallUpdate,
                                onOpenControlCenter = { navController.navigate("control_center") },
                                showAdminButton = config.isOwnerUnlocked || !ownerElsewhere,
                                onOpenAdminPanel = {
                                    if (config.isOwnerUnlocked) {
                                        navController.navigate("admin_panel")
                                    } else {
                                        adminPinInput = ""
                                        adminPinError = ""
                                        showAdminPinPrompt = true
                                    }
                                },
                                onOpenSettings = { navController.navigate("settings") }
                            )
                        }

                        composable("control_center") {
                            ControlCenterScreen(
                                config = config,
                                status = enginesStatus,
                                onRequestRuntimePermissions = ::requestCorePermissions,
                                onRequestShizukuPermission = viewModel::requestShizukuPermission,
                                onBindShizuku = viewModel::bindShizuku,
                                onRefreshStatus = { viewModel.refreshEngineStatus(checkRoot = true) },
                                onUpdateConfig = viewModel::updateConfig,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable("admin_panel") {
                            AdminPanelScreen(
                                config = config,
                                deviceId = viewModel.deviceId,
                                updateState = updateState,
                                firebaseDevices = firebaseDevices,
                                firebaseStatus = firebaseStatus,
                                onPasteFirebaseConfig = viewModel::pasteFirebaseConfig,
                                onTestFirebase = { viewModel.testFirebaseConnection() },
                                onRefreshFirebaseDevices = viewModel::refreshFirebaseDevices,
                                onSetFirebaseDeviceStatus = viewModel::setFirebaseDeviceStatus,
                                onPublishUpdateToFirebase = viewModel::publishUpdateToFirebase,
                                onGenerateApprovalKey = viewModel::generateApprovalKeyFor,
                                onUpdateConfig = viewModel::updateConfig,
                                onCheckUpdates = { viewModel.checkForUpdates(autoDownload = false) },
                                onDownloadUpdate = viewModel::downloadAndInstallUpdate,
                                onInstallReady = viewModel::triggerReadyInstall,
                                onBack = { navController.popBackStack() },
                                onReleaseOwner = { done -> viewModel.releaseOwnership(done) }
                            )
                        }

                        composable("settings") {
                            SettingsScreen(
                                config = config,
                                voiceEnrollStatus = voiceEnrollStatus,
                                onEnrollVoice = viewModel::enrollOwnerVoice,
                                onTestVoice = viewModel::testOwnerVoice,
                                onClearVoice = viewModel::clearOwnerVoice,
                                onUpdateConfig = viewModel::updateConfig,
                                onBack = { navController.popBackStack() },
                                guestVoices = guestVoices,
                                phonePinSaved = phonePinSaved,
                                onAddGuestVoice = viewModel::enrollGuestVoice,
                                onRemoveGuestVoice = viewModel::removeGuestVoice,
                                onSavePhonePin = viewModel::savePhoneUnlockPin,
                                onClearPhonePin = viewModel::clearPhoneUnlockPin
                            )
                        }
                    }

                    if (showAdminPinPrompt) {
                        AlertDialog(
                            onDismissRequest = { showAdminPinPrompt = false },
                            containerColor = Color(0xFF0E1528),
                            title = { Text("Enter Owner Admin PIN", color = Color.White) },
                            text = {
                                Column {
                                    Text(
                                        "Only the Owner can access Admin Panel.",
                                        color = AuraColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = adminPinInput,
                                        onValueChange = { adminPinInput = it },
                                        label = { Text("Admin PIN") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = AuraColors.Cyan,
                                            unfocusedBorderColor = AuraColors.CardBorder,
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White
                                        )
                                    )
                                    if (adminPinError.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(adminPinError, color = AuraColors.Rose, fontSize = 11.sp)
                                    }
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    viewModel.unlockAsOwner(adminPinInput) { ok, msg ->
                                        if (ok) {
                                            showAdminPinPrompt = false
                                            navController.navigate("admin_panel")
                                        } else {
                                            adminPinError = msg
                                        }
                                    }
                                }) {
                                    Text("Enter")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showAdminPinPrompt = false }) {
                                    Text("Cancel", color = AuraColors.TextSecondary)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureLockscreenWake(intent)
        if (viewModel.isAccessGranted()) {
            handleWakeIntent(intent)
        }
    }

    private fun handleWakeIntent(intent: Intent?) {
        if (intent == null) return
        val wakeCmd = intent.getStringExtra(EXTRA_WAKE_COMMAND)
        if (!wakeCmd.isNullOrBlank()) {
            intent.removeExtra(EXTRA_WAKE_COMMAND)
            viewModel.sendCommand(wakeCmd)
        } else if (intent.getBooleanExtra(EXTRA_START_VOICE, false)) {
            intent.removeExtra(EXTRA_START_VOICE)
            viewModel.startVoiceListening()
        }
    }

    @Suppress("DEPRECATION")
    private fun configureLockscreenWake(intent: Intent?) {
        val wake = intent?.getBooleanExtra(EXTRA_WAKE_TRIGGERED, false) == true ||
            intent?.getBooleanExtra(EXTRA_START_VOICE, false) == true ||
            !intent?.getStringExtra(EXTRA_WAKE_COMMAND).isNullOrBlank()
        if (!wake) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(KeyguardManager::class.java)
            km?.requestDismissKeyguard(this, null)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
    }

    /** Without this many phones stop the background wake word after a few minutes. Asked only once. */
    private fun askBatteryExemptionOnce() {
        val prefs = getSharedPreferences("aura_setup", MODE_PRIVATE)
        if (prefs.getBoolean("battery_asked", false)) return
        val pm = getSystemService(android.os.PowerManager::class.java) ?: return
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        prefs.edit().putBoolean("battery_asked", true).apply()
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(android.net.Uri.parse("package:$packageName")))
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshEngineStatus(checkRoot = false)
        viewModel.refreshRemoteAccess()
    }

    private fun requestCorePermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionsLauncher.launch(perms)
    }
}
