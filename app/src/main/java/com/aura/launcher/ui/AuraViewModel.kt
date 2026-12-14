package com.aura.launcher.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aura.launcher.AuraApplication
import com.aura.launcher.BuildConfig
import com.aura.launcher.control.ControlEnginesStatus
import com.aura.launcher.control.DeviceAction
import com.aura.launcher.data.FirebaseDeviceEntry
import com.aura.launcher.data.OwnerClaimResult
import com.aura.launcher.security.PinVault
import com.aura.launcher.model.AssistantState
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.ChatMessage
import com.aura.launcher.model.InstalledApp
import com.aura.launcher.model.RemoteAccessStatus
import com.aura.launcher.model.UpdateInfo
import com.aura.launcher.model.UpdateState
import com.aura.launcher.service.AuraBackgroundService
import com.aura.launcher.security.PhoneUnlockVault
import com.aura.launcher.voice.MicArbiter
import com.aura.launcher.voice.GuestVoice
import com.aura.launcher.voice.GuestVoiceStore
import com.aura.launcher.voice.SpeakerVerifier
import com.aura.launcher.voice.VoiceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.File

class AuraViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AuraApplication
    private val voiceEngine = VoiceEngine(application)
    private val speakerVerifier = SpeakerVerifier()
    private var voiceVerifiedUntilMillis = 0L

    private val guestStore = GuestVoiceStore(application)
    private val unlockVault = PhoneUnlockVault(application)
    private val _guestVoices = MutableStateFlow(guestStore.list())
    val guestVoices: StateFlow<List<GuestVoice>> = _guestVoices.asStateFlow()
    private val _phonePinSaved = MutableStateFlow(unlockVault.hasPin())
    val phonePinSaved: StateFlow<Boolean> = _phonePinSaved.asStateFlow()

    private val _voiceEnrollStatus = MutableStateFlow("")
    val voiceEnrollStatus: StateFlow<String> = _voiceEnrollStatus.asStateFlow()

    private val _firebaseDevices = MutableStateFlow<List<FirebaseDeviceEntry>>(emptyList())
    val firebaseDevices: StateFlow<List<FirebaseDeviceEntry>> = _firebaseDevices.asStateFlow()

    private val _firebaseStatus = MutableStateFlow("")
    val firebaseStatus: StateFlow<String> = _firebaseStatus.asStateFlow()

    val config: StateFlow<AuraConfig> = app.preferences.configFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuraConfig())

    val deviceId: String = app.accessControl.getDeviceId()
    val deviceLabel: String = app.accessControl.getDeviceLabel()

    private val _remoteAccessStatus = MutableStateFlow(RemoteAccessStatus.NOT_CONFIGURED)
    val remoteAccessStatus: StateFlow<RemoteAccessStatus> = _remoteAccessStatus.asStateFlow()

    /** True when Firebase says a DIFFERENT phone is the registered Owner -> hide all admin login UI here. */
    private val _ownerElsewhere = MutableStateFlow(false)
    val ownerElsewhere: StateFlow<Boolean> = _ownerElsewhere.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _statusBanner = MutableStateFlow("Ready for your command")
    val statusBanner: StateFlow<String> = _statusBanner.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    private val _enginesStatus = MutableStateFlow(
        ControlEnginesStatus(
            accessibilityReady = false,
            deviceAdminActive = false,
            contactsPermission = false,
            callPermission = false,
            notificationListenerReady = false,
            shizukuInstalled = false,
            shizukuRunning = false,
            shizukuPermissionGranted = false,
            shizukuServiceBound = false,
            rootAvailable = false
        )
    )
    val enginesStatus: StateFlow<ControlEnginesStatus> = _enginesStatus.asStateFlow()

    private val _batteryPercent = MutableStateFlow(100)
    val batteryPercent: StateFlow<Int> = _batteryPercent.asStateFlow()

    private var wasSpeakingFromCommand = false

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            app.controlRouter.shizuku.ensureBound()
        }
        refreshEngineStatus(checkRoot = false)
    }

    init {
        voiceEngine.initTts { speaking ->
            viewModelScope.launch(Dispatchers.Main) {
                if (speaking) {
                    _assistantState.value = AssistantState.SPEAKING
                } else {
                    _assistantState.value = AssistantState.IDLE
                    if (wasSpeakingFromCommand && config.value.continuousTalkMode) {
                        wasSpeakingFromCommand = false
                        delay(350)
                        startVoiceListening()
                    }
                }
            }
        }

        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }

        viewModelScope.launch {
            val initialCfg = app.preferences.configFlow.first()
            _installedApps.value = app.appRepository.loadApps()
            refreshEngineStatus(checkRoot = true)
            refreshRemoteAccess()
            if (initialCfg.enableShizukuControl && app.controlRouter.shizuku.hasPermission()) {
                app.controlRouter.shizuku.ensureBound()
            }
            if (initialCfg.autoCheckUpdates && (initialCfg.remoteUpdateUrl.isNotBlank() || initialCfg.firebaseDbUrl.isNotBlank())) {
                checkForUpdates(autoDownload = true)
            }
        }

        viewModelScope.launch {
            while (true) {
                val bm = app.getSystemService(BatteryManager::class.java)
                val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
                if (pct in 1..100) _batteryPercent.value = pct
                delay(20_000)
            }
        }
    }

    fun isAccessGranted(cfg: AuraConfig = config.value): Boolean {
        return app.accessControl.isAccessGranted(cfg, _remoteAccessStatus.value)
    }

    fun refreshRemoteAccess() {
        viewModelScope.launch {
            _remoteAccessStatus.value = app.accessControl.checkRemoteAccess(config.value)
            syncOwnerState()
        }
    }

    /**
     * Keeps "who is the Owner" in sync with Firebase:
     *  - another phone owns it  -> hide admin login here (and drop any stale local owner flag)
     *  - nobody owns it yet but this phone was already unlocked -> register this phone as Owner
     * Does nothing when Firebase is not configured / unreachable (never locks the owner out offline).
     */
    private suspend fun syncOwnerState() {
        val cfg = config.value
        if (cfg.firebaseDbUrl.isBlank()) {
            _ownerElsewhere.value = false
            return
        }
        val ownerId = app.firebaseSync.fetchOwnerId(cfg).getOrElse { return }
        when {
            ownerId == null && cfg.isOwnerUnlocked -> {
                app.firebaseSync.claimOwner(cfg, deviceId, deviceLabel)
                _ownerElsewhere.value = false
            }
            ownerId == null -> _ownerElsewhere.value = false
            ownerId.equals(deviceId, ignoreCase = true) -> _ownerElsewhere.value = false
            else -> {
                _ownerElsewhere.value = true
                if (cfg.isOwnerUnlocked) updateConfig { it.copy(isOwnerUnlocked = false) }
            }
        }
    }

    /**
     * Owner login. Correct PIN is required; with Firebase configured only the FIRST phone to log in
     * becomes Owner (it stays logged in, stored in DataStore). Other phones are refused.
     */
    fun unlockAsOwner(pin: String, onResult: (success: Boolean, message: String) -> Unit) {
        val cfg = config.value
        val secPrefs = app.getSharedPreferences("aura_security", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lockedUntil = secPrefs.getLong("pin_locked_until", 0L)
        if (now < lockedUntil) {
            onResult(false, "Bahut galat attempts. ${(lockedUntil - now) / 1000 + 1} second baad try karein.")
            return
        }
        if (!PinVault.verify(pin, cfg.adminPin)) {
            val fails = secPrefs.getInt("pin_fails", 0) + 1
            if (fails >= 5) {
                secPrefs.edit().putInt("pin_fails", 0).putLong("pin_locked_until", now + 60_000L).apply()
                onResult(false, "5 galat attempts. 60 second ke liye lock.")
            } else {
                secPrefs.edit().putInt("pin_fails", fails).apply()
                onResult(false, "Wrong Admin PIN (${5 - fails} attempts baaki)")
            }
            return
        }
        secPrefs.edit().putInt("pin_fails", 0).apply()
        viewModelScope.launch {
            if (cfg.firebaseDbUrl.isNotBlank()) {
                when (app.firebaseSync.claimOwner(cfg, deviceId, deviceLabel)) {
                    OwnerClaimResult.OWNED_BY_OTHER -> {
                        _ownerElsewhere.value = true
                        onResult(false, "Owner pehle se doosre phone par registered hai.")
                        return@launch
                    }
                    OwnerClaimResult.UNREACHABLE -> {
                        onResult(false, "Internet / Firebase se connect nahi ho paya. Dobara try karein.")
                        return@launch
                    }
                    OwnerClaimResult.OWNED_BY_ME -> _ownerElsewhere.value = false
                }
            }
            val myToken = app.accessControl.generateApprovalKey(deviceId)
            app.preferences.updateConfig {
                it.copy(isOwnerUnlocked = true, isDeviceApproved = true, approvalToken = myToken)
            }
            onResult(true, "")
        }
    }

    /** Owner gives up ownership so another phone can become Owner. */
    fun releaseOwnership(onDone: (String) -> Unit) {
        viewModelScope.launch {
            val cfg = config.value
            val ok = cfg.firebaseDbUrl.isBlank() || app.firebaseSync.releaseOwner(cfg, deviceId)
            if (ok) {
                app.preferences.updateConfig { it.copy(isOwnerUnlocked = false) }
                _ownerElsewhere.value = false
                onDone("Owner release ho gaya. Ab koi bhi phone sahi PIN se Owner ban sakta hai.")
            } else {
                onDone("Release nahi hua (internet check karein ya aap current Owner nahi hain).")
            }
        }
    }

    /** Called after a username/password made by the admin was accepted. */
    fun completeUserLogin(dbUrl: String) {
        updateConfig {
            it.copy(
                firebaseDbUrl = dbUrl,
                isDeviceApproved = true,
                approvalToken = app.accessControl.generateApprovalKey(deviceId)
            )
        }
    }

    fun submitApprovalKey(key: String): Boolean {
        if (app.accessControl.verifyApprovalKey(key, deviceId)) {
            updateConfig {
                it.copy(
                    isDeviceApproved = true,
                    approvalToken = key.trim().uppercase()
                )
            }
            return true
        }
        return false
    }

    fun generateApprovalKeyFor(targetDeviceId: String): String {
        return app.accessControl.generateApprovalKey(targetDeviceId)
    }

    fun pasteFirebaseConfig(rawText: String) {
        val parsed = app.firebaseSync.parsePastedConfig(rawText)
        if (parsed == null) {
            _firebaseStatus.value = "Invalid Firebase snippet. Paste google-services.json, Web Config, or https://...firebaseio.com URL."
            return
        }
        updateConfig {
            it.copy(
                firebaseDbUrl = parsed.databaseUrl,
                firebaseApiKey = parsed.apiKey.ifBlank { it.firebaseApiKey }
            )
        }
        _firebaseStatus.value = "Firebase Parsed & Saved: ${parsed.databaseUrl}"
        testFirebaseConnection(parsed.databaseUrl, parsed.apiKey)
    }

    fun testFirebaseConnection(overrideUrl: String? = null, overrideKey: String? = null) {
        viewModelScope.launch {
            val cfg = config.value.let {
                if (overrideUrl != null) it.copy(firebaseDbUrl = overrideUrl, firebaseApiKey = overrideKey ?: it.firebaseApiKey)
                else it
            }
            _firebaseStatus.value = "Testing Firebase connection..."
            app.firebaseSync.testConnection(cfg)
                .onSuccess { msg ->
                    _firebaseStatus.value = msg
                    refreshFirebaseDevices()
                }
                .onFailure { err -> _firebaseStatus.value = "Connection error: ${err.message}" }
        }
    }

    fun refreshFirebaseDevices() {
        viewModelScope.launch {
            app.firebaseSync.fetchAllDevices(config.value)
                .onSuccess { list ->
                    _firebaseDevices.value = list
                    _firebaseStatus.value = "Loaded ${list.size} device(s) from Firebase."
                }
                .onFailure { err -> _firebaseStatus.value = "Failed loading devices: ${err.message}" }
        }
    }

    fun setFirebaseDeviceStatus(targetDeviceId: String, status: String) {
        viewModelScope.launch {
            app.firebaseSync.updateDeviceStatus(config.value, targetDeviceId, status)
                .onSuccess {
                    _firebaseStatus.value = "$targetDeviceId marked as $status"
                    refreshFirebaseDevices()
                }
                .onFailure { err -> _firebaseStatus.value = "Update failed: ${err.message}" }
        }
    }

    fun publishUpdateToFirebase(info: UpdateInfo) {
        viewModelScope.launch {
            app.firebaseSync.publishUpdateManifest(config.value, info)
                .onSuccess { _firebaseStatus.value = "Published ${info.versionName} (code ${info.versionCode}) live to Firebase!" }
                .onFailure { err -> _firebaseStatus.value = "Publish failed: ${err.message}" }
        }
    }

    fun checkForUpdates(autoDownload: Boolean = false) {
        val cfg = config.value
        if (cfg.remoteUpdateUrl.isBlank() && cfg.firebaseDbUrl.isBlank()) {
            _updateState.value = UpdateState.Error("Paste Firebase config or Remote Update JSON URL in Admin Panel first.")
            return
        }
        viewModelScope.launch {
            _updateState.value = UpdateState.Checking
            val result = app.autoUpdateManager.checkForUpdate(cfg)
            result.onSuccess { info ->
                if (info == null) {
                    _updateState.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME)
                } else {
                    _updateState.value = UpdateState.Available(info)
                    if (autoDownload) {
                        downloadAndInstallUpdate(info)
                    }
                }
            }.onFailure { err ->
                _updateState.value = UpdateState.Error(err.message ?: "Update check failed")
            }
        }
    }

    fun downloadAndInstallUpdate(info: UpdateInfo) {
        viewModelScope.launch {
            _updateState.value = UpdateState.Downloading(0, info)
            val dl = app.autoUpdateManager.downloadApk(info) { pct ->
                _updateState.value = UpdateState.Downloading(pct, info)
            }
            dl.onSuccess { file ->
                _updateState.value = UpdateState.ReadyToInstall(file.absolutePath, info)
                val (ok, msg) = app.autoUpdateManager.installApk(file, config.value)
                _statusBanner.value = msg
                if (!ok) {
                    _updateState.value = UpdateState.ReadyToInstall(file.absolutePath, info)
                }
            }.onFailure { err ->
                _updateState.value = UpdateState.Error(err.message ?: "Download failed")
            }
        }
    }

    fun triggerReadyInstall(filePath: String, info: UpdateInfo) {
        viewModelScope.launch {
            val (_, msg) = app.autoUpdateManager.installApk(File(filePath), config.value)
            _statusBanner.value = msg
        }
    }

    fun refreshEngineStatus(checkRoot: Boolean = false) {
        viewModelScope.launch {
            _enginesStatus.value = app.controlRouter.getStatus(checkRoot = checkRoot)
        }
    }

    fun requestShizukuPermission() {
        app.controlRouter.shizuku.requestPermission()
    }

    fun bindShizuku() {
        app.controlRouter.shizuku.ensureBound()
        viewModelScope.launch {
            delay(500)
            refreshEngineStatus(checkRoot = false)
        }
    }

    fun enrollOwnerVoice() {
        viewModelScope.launch {
            _voiceEnrollStatus.value = "Speak naturally for 2.2 seconds (e.g. 'Hey Aura, yeh meri awaaz hai')..."
            AuraBackgroundService.isForegroundMicBusy = true
            delay(400)
            val res = try { speakerVerifier.recordVoiceprint(durationMs = 2200L) } finally { AuraBackgroundService.isForegroundMicBusy = false }
            res.onSuccess { vec ->
                val csv = SpeakerVerifier.serializeVector(vec)
                updateConfig { it.copy(ownerVoiceprintCsv = csv, ownerVoiceLockEnabled = true) }
                _voiceEnrollStatus.value = "Owner Voiceprint saved! Ab sirf aapki awaaz par voice commands chalenge."
                if (config.value.ttsEnabled) {
                    voiceEngine.speak("Voiceprint saved. Ab main sirf aapki awaaz pehchanunga.", config.value)
                }
            }.onFailure { err ->
                _voiceEnrollStatus.value = "Enrollment failed: ${err.message}"
            }
        }
    }

    /** Owner adds another person's voice so Aura also obeys them (with limited permissions). */
    fun enrollGuestVoice(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) {
            _voiceEnrollStatus.value = "Pehle us vyakti ka naam likho."
            return
        }
        viewModelScope.launch {
            _voiceEnrollStatus.value = "$clean ko 2.5 second bolne ko kaho (e.g. 'Hey Aura, main $clean hoon')..."
            AuraBackgroundService.isForegroundMicBusy = true
            delay(400)
            val res = try { speakerVerifier.recordVoiceprint(durationMs = 2500L) } finally { AuraBackgroundService.isForegroundMicBusy = false }
            res.onSuccess { vec ->
                guestStore.add(clean, SpeakerVerifier.serializeVector(vec))
                _guestVoices.value = guestStore.list()
                _voiceEnrollStatus.value = "$clean ki awaaz save ho gayi. Ab Aura inki bhi sunega (limited permissions)."
            }.onFailure { err ->
                _voiceEnrollStatus.value = "Enrollment failed: ${err.message}"
            }
        }
    }

    fun removeGuestVoice(id: String) {
        guestStore.remove(id)
        _guestVoices.value = guestStore.list()
    }

    fun savePhoneUnlockPin(pin: String) {
        _voiceEnrollStatus.value = if (unlockVault.savePin(pin)) {
            _phonePinSaved.value = true
            "Phone unlock PIN encrypted save ho gaya. Ab 'mobile unlock karo' kaam karega (Shizuku/Root chahiye)."
        } else {
            "PIN sirf letters/digits ka ho aur 16 se chhota. (Pattern support nahi hai.)"
        }
    }

    fun clearPhoneUnlockPin() {
        unlockVault.clear()
        _phonePinSaved.value = false
        _voiceEnrollStatus.value = "Phone unlock PIN hata diya gaya."
    }

    fun testOwnerVoice() {
        viewModelScope.launch {
            _voiceEnrollStatus.value = "Speak for 1.5 seconds to test voice match..."
            AuraBackgroundService.isForegroundMicBusy = true
            delay(400)
            val res = try {
                speakerVerifier.verifySpeaker(
                    enrolledCsv = config.value.ownerVoiceprintCsv,
                    threshold = config.value.voiceMatchThreshold,
                    durationMs = 1500L
                )
            } finally { AuraBackgroundService.isForegroundMicBusy = false }
            _voiceEnrollStatus.value = res.message
        }
    }

    fun clearOwnerVoice() {
        voiceVerifiedUntilMillis = 0L
        updateConfig { it.copy(ownerVoiceLockEnabled = false, ownerVoiceprintCsv = "") }
        _voiceEnrollStatus.value = "Owner Voiceprint cleared."
    }

    fun startVoiceListening() {
        voiceEngine.stopSpeaking()
        AuraBackgroundService.isForegroundMicBusy = true
        val cfg = config.value
        val needsVoiceCheck = cfg.ownerVoiceLockEnabled &&
            cfg.ownerVoiceprintCsv.isNotBlank() &&
            System.currentTimeMillis() > voiceVerifiedUntilMillis

        if (needsVoiceCheck) {
            _assistantState.value = AssistantState.LISTENING
            _partialTranscript.value = ""
            _statusBanner.value = "Voiceprint verify ho raha hai — 1.5s bolein..."
            viewModelScope.launch {
                MicArbiter.releaseBackground?.invoke()
                delay(350)
                val res = speakerVerifier.verifySpeaker(
                    enrolledCsv = cfg.ownerVoiceprintCsv,
                    threshold = cfg.voiceMatchThreshold,
                    durationMs = 1500L
                )
                if (res.matched) {
                    voiceVerifiedUntilMillis = System.currentTimeMillis() + 60_000L
                    _statusBanner.value = "${res.message} — Ab apna command bolein!"
                    launchSpeechRecognizer()
                } else {
                    AuraBackgroundService.isForegroundMicBusy = false
                    _assistantState.value = AssistantState.IDLE
                    _statusBanner.value = res.message
                    if (cfg.ttsEnabled) {
                        wasSpeakingFromCommand = false
                        voiceEngine.speak("Sorry, main sirf ${cfg.userName} ki awaaz par kaam karta hoon.", cfg)
                    }
                }
            }
            return
        }

        launchSpeechRecognizer()
    }

    private fun launchSpeechRecognizer() {
        AuraBackgroundService.isForegroundMicBusy = true
        _assistantState.value = AssistantState.LISTENING
        _partialTranscript.value = ""
        _statusBanner.value = "Sun raha hoon..."

        voiceEngine.startListening(
            onPartial = { partial -> _partialTranscript.value = partial },
            onResult = { spoken ->
                AuraBackgroundService.isForegroundMicBusy = false
                _partialTranscript.value = ""
                sendCommand(spoken)
            },
            onError = { err ->
                AuraBackgroundService.isForegroundMicBusy = false
                _partialTranscript.value = ""
                _assistantState.value = AssistantState.IDLE
                _statusBanner.value = err
            }
        )
    }

    fun stopVoiceListening() {
        wasSpeakingFromCommand = false
        AuraBackgroundService.isForegroundMicBusy = false
        voiceEngine.stopListening()
        _assistantState.value = AssistantState.IDLE
        _statusBanner.value = "Ready"
    }

    fun speakText(text: String) {
        wasSpeakingFromCommand = false
        voiceEngine.speak(text, config.value)
    }

    fun sendCommand(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch(Dispatchers.Main) {
            _messages.value = _messages.value + ChatMessage(isUser = true, text = trimmed)
            _assistantState.value = AssistantState.THINKING
            _statusBanner.value = "Processing..."

            val currentConfig = config.value
            val response = app.auraBrain.processCommand(
                userMessage = trimmed,
                config = currentConfig,
                onProgress = { status ->
                    _assistantState.value = AssistantState.EXECUTING
                    _statusBanner.value = status
                }
            )
            _messages.value = _messages.value + ChatMessage(
                isUser = false,
                text = response.replyText,
                actionTrace = response.actionTrace
            )
            _statusBanner.value = "Done"
            if (currentConfig.ttsEnabled) {
                wasSpeakingFromCommand = true
                voiceEngine.speak(response.replyText, currentConfig)
            } else {
                _assistantState.value = AssistantState.IDLE
            }
        }
    }

    fun quickAction(action: DeviceAction) {
        viewModelScope.launch {
            val res = app.controlRouter.execute(action, config.value)
            _statusBanner.value = res.message
        }
    }

    fun launchApp(appItem: InstalledApp) {
        val intent = app.packageManager.getLaunchIntentForPackage(appItem.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent != null) {
            app.startActivity(intent)
        }
    }

    fun clearChat() {
        _messages.value = emptyList()
        app.auraBrain.clearMemory()
        _statusBanner.value = "Conversation cleared"
    }

    fun updateConfig(transform: (AuraConfig) -> AuraConfig) {
        viewModelScope.launch {
            app.preferences.updateConfig(transform)
            val updated = app.preferences.configFlow.first()
            if (updated.backgroundServiceEnabled) {
                AuraBackgroundService.start(
                    context = app,
                    assistantName = updated.assistantName,
                    userName = updated.userName,
                    wakeWordEnabled = updated.wakeWordEnabled,
                    fromBoot = false
                )
            } else {
                AuraBackgroundService.stop(app)
            }
        }
    }

    fun syncBackgroundService(cfg: AuraConfig) {
        if (cfg.backgroundServiceEnabled) {
            AuraBackgroundService.start(
                context = app,
                assistantName = cfg.assistantName,
                userName = cfg.userName,
                wakeWordEnabled = cfg.wakeWordEnabled,
                fromBoot = false
            )
        }
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        app.controlRouter.shizuku.unbind()
        voiceEngine.release()
        super.onCleared()
    }
}
