package com.aura.launcher.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aura.launcher.MainActivity
import com.aura.launcher.R
import com.aura.launcher.AuraApplication
import com.aura.launcher.ai.AiApiClient
import com.aura.launcher.ai.IntentParser
import com.aura.launcher.ai.Speaker
import com.aura.launcher.model.AiProvider
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.voice.BeepGuard
import com.aura.launcher.voice.GuestVoiceStore
import com.aura.launcher.voice.HumanVoice
import com.aura.launcher.voice.MicArbiter
import com.aura.launcher.voice.Recognizers
import com.aura.launcher.voice.SpeakerRegistry
import com.aura.launcher.voice.SpeakerVerifier
import com.aura.launcher.voice.WakeAudioListener
import com.aura.launcher.voice.WavUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Persistent background assistant service.
 * When Wake-Word Mode is enabled, continuously listens for the assistant's name (e.g. "Aura")
 * even when the screen is locked, wakes the display, unlocks keyguard, and executes commands hands-free.
 */
class AuraBackgroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "aura_background_channel"
        private const val NOTIFICATION_ID = 1001
        const val EXTRA_ASSISTANT_NAME = "assistant_name"
        const val EXTRA_USER_NAME = "user_name"
        const val EXTRA_WAKE_ENABLED = "wake_enabled"
        const val EXTRA_FROM_BOOT = "from_boot"
        const val ACTION_RUN_TASK = "com.aura.launcher.RUN_SCHEDULED_TASK"
        const val EXTRA_TASK_ID = "task_id"
        const val ACTION_RUN_COMMAND = "com.aura.launcher.RUN_AUTOMATION_COMMAND"
        const val EXTRA_COMMAND = "command_text"
        const val EXTRA_COMMAND_TITLE = "command_title"

        const val ACTION_TOGGLE_MIC = "com.aura.launcher.TOGGLE_MIC"

        @Volatile
        var userPaused: Boolean = false

        @Volatile
        var isForegroundMicBusy: Boolean = false

        fun start(
            context: Context,
            assistantName: String = "Aura",
            userName: String = "Boss",
            wakeWordEnabled: Boolean = true,
            fromBoot: Boolean = false
        ) {
            val intent = Intent(context, AuraBackgroundService::class.java).apply {
                putExtra(EXTRA_ASSISTANT_NAME, assistantName)
                putExtra(EXTRA_USER_NAME, userName)
                putExtra(EXTRA_WAKE_ENABLED, wakeWordEnabled)
                putExtra(EXTRA_FROM_BOOT, fromBoot)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AuraBackgroundService::class.java))
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var wakeRecognizer: SpeechRecognizer? = null
    private var assistantName: String = "Aura"
    private var userName: String = "Boss"
    private var wakeEnabled: Boolean = true
    private var isListeningCycle = false
    private var errorStreak = 0

    /** Some phones never call the recognizer back; without this, listening would stop for good. */
    private val stuckCheck = Runnable {
        if (isListeningCycle) {
            stopWakeCycle()
            scheduleNextCycle(500L)
        }
    }
    private val beepGuard by lazy { BeepGuard(this) }

    private val svcScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val auraApp get() = application as AuraApplication
    private val verifier = SpeakerVerifier()
    private val guestStore by lazy { GuestVoiceStore(this) }
    private val apiClient = AiApiClient()
    private var audioListener: WakeAudioListener? = null
    private val processing = AtomicBoolean(false)
    private var commandRecognizer: SpeechRecognizer? = null
    private var voice: HumanVoice? = null
    private var heardName = false
    @Volatile private var speakUntil = 0L
    @Volatile private var conversationUntil = 0L
    @Volatile private var commandListening = false

    /**
     * Decides every few seconds which listening mode to use:
     *  - VOICE-AUTH mode (Gemini key + at least one enrolled voice): own AudioRecord loop, no beeps,
     *    only enrolled voices are transcribed, so strangers are ignored and their audio never leaves the phone.
     *  - CLASSIC mode: Android SpeechRecognizer wake loop (works for anyone, limited permissions).
     */
    private val restartRunnable = Runnable {
        if (userPaused) return@Runnable
        svcScope.launch {
            val cfg = runCatching { auraApp.preferences.configFlow.first() }.getOrNull()
            val useAudio = cfg != null && wakeEnabled && Recognizers.isOnline(this@AuraBackgroundService) &&
                cfg.aiProvider == AiProvider.GEMINI && cfg.apiKey.isNotBlank() &&
                SpeakerRegistry.hasAnyVoice(cfg, guestStore.list())
            mainHandler.post {
                if (!wakeEnabled || userPaused) return@post
                if (useAudio) {
                    if (isListeningCycle) stopWakeCycle()
                    ensureAudioPipeline()
                    scheduleNextCycle(6000L) // watchdog: re-check settings, restart if the pipeline died
                } else {
                    stopAudioPipeline()
                    val busy = isForegroundMicBusy || commandListening || MicArbiter.appSpeaking ||
                        System.currentTimeMillis() < speakUntil
                    if (busy) scheduleNextCycle(600L)
                    else if (!isListeningCycle) startWakeCycle()
                }
            }
        }
    }

    private fun ensureAudioPipeline() {
        if (audioListener?.isRunning() == true) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        audioListener = WakeAudioListener(
            paused = { isForegroundMicBusy || MicArbiter.appSpeaking || System.currentTimeMillis() < speakUntil || !wakeEnabled },
            onUtterance = { pcm -> onUtterance(pcm) }
        ).also { it.start() }
    }

    private fun stopAudioPipeline() {
        audioListener?.stop()
        audioListener = null
    }

    private fun onUtterance(pcm: ShortArray) {
        if (!processing.compareAndSet(false, true)) return
        svcScope.launch {
            try {
                handleUtterance(pcm)
            } catch (_: Throwable) {
                // never crash the always-on service because of one bad utterance
            } finally {
                processing.set(false)
            }
        }
    }

    private suspend fun handleUtterance(raw: ShortArray) {
        val pcm = WavUtil.boost(raw) // a voice from across the room arrives very quiet
        val cfg = auraApp.preferences.configFlow.first()
        if (!(cfg.isOwnerUnlocked || cfg.isDeviceApproved)) return
        val embedding = verifier.extractEmbedding(pcm) ?: return
        // Voice gate: unknown voices are dropped here, before anything is sent to the cloud.
        var match = SpeakerRegistry.match(cfg, guestStore.list(), embedding, verifier)
        // The name alone is too short for a strict voice match: allow a near match, but only to wake.
        var wakeOnly = false
        if (match == null && raw.size < WakeAudioListener.SAMPLE_RATE * 3 / 2) {
            val soft = cfg.copy(voiceMatchThreshold = cfg.voiceMatchThreshold - 0.05f)
            match = SpeakerRegistry.match(soft, guestStore.list(), embedding, verifier)
            wakeOnly = true
        }
        if (match == null) return
        val text = apiClient.transcribeAudio(cfg, WavUtil.pcmToWav(pcm)).getOrNull()?.trim().orEmpty()
        if (text.isBlank() || text.contains("NO_SPEECH", ignoreCase = true)) return

        val hasWake = containsWakeWord(text)
        if (!hasWake && System.currentTimeMillis() > conversationUntil) return
        val command = if (hasWake) extractTrailingCommand(text) else text
        if (command.trim().lowercase() in setOf("chup", "chup ho jao", "ruko", "bas", "stop", "band karo")) {
            conversationUntil = 0L
            return
        }
        if (command.isBlank()) {
            buzz()
            speak(cfg, "Ji ${match.name}, boliye?")
            conversationUntil = System.currentTimeMillis() + 9000L
            return
        }
        if (wakeOnly && !IntentParser.isLockCommand(command)) return
        buzz()
        val role = if (match.isOwner) Speaker.OWNER else Speaker.GUEST
        val reply = runCommand(cfg, command, role, match.name)
        speak(cfg, reply)
        conversationUntil = System.currentTimeMillis() + 8000L
    }

    /** Short vibration so the user knows the name was heard. */
    private fun buzz() {
        runCatching {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(android.os.VibrationEffect.createOneShot(60, 160))
        }
    }

    private suspend fun runCommand(cfg: AuraConfig, text: String, speaker: Speaker, name: String): String {
        if (!(cfg.isOwnerUnlocked || cfg.isDeviceApproved)) return "Pehle Owner se approval lelo."
        val wl = runCatching {
            getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraLauncher:Command")
                ?.also { it.acquire(45_000L) }
        }.getOrNull()
        val role = if (speaker == Speaker.UNVERIFIED && !Recognizers.isOnline(this) &&
            SpeakerRegistry.hasAnyVoice(cfg, guestStore.list())
        ) Speaker.GUEST else speaker
        return try {
            auraApp.auraBrain.processCommand(text, cfg, {}, role, name).replyText
        } catch (t: Throwable) {
            "Kuch gadbad ho gayi: ${t.message?.take(60)}"
        } finally {
            runCatching { if (wl?.isHeld == true) wl.release() }
        }
    }

    /** Speaks [text] and keeps the microphone released until it is finished (so Aura never hears itself). */
    private fun speak(cfg: AuraConfig, text: String) {
        val v = voice ?: return
        if (!cfg.ttsEnabled || text.isBlank()) return
        // Safety limit only; the voice clears this as soon as it really finishes.
        speakUntil = System.currentTimeMillis() + 60_000L
        mainHandler.post {
            stopWakeCycle()
            v.speak(text, cfg)
            // The listener was just stopped: keep the wake word loop alive (it waits until speech ends).
            if (wakeEnabled) scheduleNextCycle(800L)
        }
    }

    /** The screen's tap-to-speak needs the microphone: let go of it immediately. */
    private fun releaseMicForApp() {
        stopWakeCycle()
        runCatching { commandRecognizer?.cancel(); commandRecognizer?.destroy() }
        commandRecognizer = null
        commandListening = false
        if (wakeEnabled) scheduleNextCycle(1500L)
    }

    override fun onCreate() {
        super.onCreate()
        voice = HumanVoice(applicationContext) { speaking ->
            if (!speaking) {
                speakUntil = System.currentTimeMillis() + 350L
                // Follow-up time counts from when the reply finishes, not from when it starts.
                if (conversationUntil > 0L) conversationUntil = System.currentTimeMillis() + 10_000L
            }
        }
        MicArbiter.releaseBackground = { releaseMicForApp() }
        runCatching {
            val f = android.content.IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(powerReceiver, f, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(powerReceiver, f)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // App swiped away from recents: bring the always-listening service straight back.
        if (wakeEnabled) {
            runCatching { start(applicationContext, assistantName, userName, true, false) }
            scheduleKeepAlive()
        }
    }

    /** Backup restart: some phones kill the service when the app is swiped away; an alarm brings it back in ~3 s. */
    private fun scheduleKeepAlive() {
        runCatching {
            val intent = Intent(applicationContext, AuraBackgroundService::class.java).apply {
                putExtra(EXTRA_ASSISTANT_NAME, assistantName)
                putExtra(EXTRA_USER_NAME, userName)
                putExtra(EXTRA_WAKE_ENABLED, true)
                putExtra(EXTRA_FROM_BOOT, false)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(applicationContext, 7731, intent, flags)
            } else {
                PendingIntent.getService(applicationContext, 7731, intent, flags)
            }
            val am = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            am.setAndAllowWhileIdle(
                android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                android.os.SystemClock.elapsedRealtime() + 3000L,
                pi
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TOGGLE_MIC) {
            userPaused = !userPaused
            if (userPaused) {
                mainHandler.removeCallbacks(restartRunnable)
                releaseMicForApp()
                stopAudioPipeline()
                holdListenLock(false)
            } else if (wakeEnabled) {
                holdListenLock(true)
                scheduleNextCycle(300L)
            }
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(assistantName, userName, wakeEnabled))
            return START_STICKY
        }
        val taskId = if (intent?.action == ACTION_RUN_TASK) intent.getLongExtra(EXTRA_TASK_ID, -1L) else -1L
        val autoCommand = if (intent?.action == ACTION_RUN_COMMAND) intent.getStringExtra(EXTRA_COMMAND) else null
        if (taskId == -1L && autoCommand == null) {
            assistantName = intent?.getStringExtra(EXTRA_ASSISTANT_NAME)?.takeIf { it.isNotBlank() } ?: "Aura"
            userName = intent?.getStringExtra(EXTRA_USER_NAME)?.takeIf { it.isNotBlank() } ?: "Boss"
            wakeEnabled = intent?.getBooleanExtra(EXTRA_WAKE_ENABLED, true) ?: true
        }
        val fromBoot = intent?.getBooleanExtra(EXTRA_FROM_BOOT, false) ?: false

        ensureChannel()
        val notification = buildNotification(assistantName, userName, wakeEnabled)

        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fgsType = if (!fromBoot && wakeEnabled && hasMicPerm) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, fgsType)
            }.onFailure {
                runCatching { startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
                    .onFailure { stopSelf(); return START_NOT_STICKY }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (autoCommand != null) {
            runOwnerCommand(autoCommand, intent?.getStringExtra(EXTRA_COMMAND_TITLE) ?: "Automation", null)
        } else if (taskId != -1L) {
            runScheduledTask(taskId)
        } else if (wakeEnabled && hasMicPerm && !fromBoot && !userPaused) {
            holdListenLock(true)
            scheduleNextCycle(500L)
        } else {
            holdListenLock(false)
            stopWakeCycle()
        }

        return START_STICKY
    }

    /** Time reached: wake the screen and let the agent carry out the saved command by itself. */
    private fun runScheduledTask(id: Long) {
        val scheduler = com.aura.launcher.ai.TaskScheduler(applicationContext)
        val task = scheduler.get(id) ?: return
        runOwnerCommand(task.command, "Scheduled kaam", id) { scheduler.completed(id) }
    }

    /** Runs a command the Owner saved earlier (scheduled task or automation rule) with Owner rights. */
    private fun runOwnerCommand(command: String, title: String, notifyId: Long?, onStarted: () -> Unit = {}) {
        svcScope.launch {
            onStarted()
            val cfg = runCatching { auraApp.preferences.configFlow.first() }.getOrNull() ?: return@launch
            val wl = runCatching {
                getSystemService(PowerManager::class.java)?.newWakeLock(
                    PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                    "AuraLauncher:OwnerCommand"
                )?.also { it.acquire(120_000L) }
            }.getOrNull()
            try {
                val reply = if (!(cfg.isOwnerUnlocked || cfg.isDeviceApproved)) "Kaam nahi chala: pehle Owner approval chahiye."
                else auraApp.auraBrain.processCommand(command, cfg, {}, Speaker.OWNER, cfg.userName).replyText
                speak(cfg, "$title: " + reply.take(160))
                runCatching {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(
                        2000 + ((notifyId ?: System.currentTimeMillis()) % 1000).toInt(),
                        NotificationCompat.Builder(this@AuraBackgroundService, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.ic_popup_reminder)
                            .setContentTitle("Aura: ${command.take(40)}")
                            .setContentText(reply.take(120))
                            .setStyle(NotificationCompat.BigTextStyle().bigText(reply.take(600)))
                            .setAutoCancel(true)
                            .build()
                    )
                }
            } finally {
                runCatching { if (wl?.isHeld == true) wl.release() }
            }
        }
    }

    // ---- automation triggers: charger / battery -------------------------------------------------
    private var batteryLowFired = false
    private val powerReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val rules = com.aura.launcher.ai.AutomationRules(applicationContext)
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> rules.due("charger_connected") { true }
                    .forEach { runOwnerCommand(it.command, "Automation", it.id) }
                Intent.ACTION_POWER_DISCONNECTED -> rules.due("charger_disconnected") { true }
                    .forEach { runOwnerCommand(it.command, "Automation", it.id) }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                    val plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
                    if (level < 0) return
                    val pct = level * 100 / scale.coerceAtLeast(1)
                    if (plugged || pct > 40) { batteryLowFired = false; return }
                    rules.due("battery_low") { pct <= (it.value.toIntOrNull() ?: 20) }
                        .forEach { runOwnerCommand(it.command, "Automation", it.id) }
                }
            }
        }
    }

    private fun scheduleNextCycle(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    /** Keeps the processor awake so the name is heard with the screen off (costs some battery). */
    private var listenLock: PowerManager.WakeLock? = null

    private fun holdListenLock(hold: Boolean) {
        runCatching {
            if (hold && listenLock?.isHeld != true) {
                listenLock = getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraLauncher:Listen")
                    ?.also { it.acquire() }
            } else if (!hold) {
                if (listenLock?.isHeld == true) listenLock?.release()
                listenLock = null
            }
        }
    }

    private fun startWakeCycle() {
        if (!wakeEnabled || isForegroundMicBusy || isListeningCycle) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        stopWakeCycle()
        heardName = false
        isListeningCycle = true
        mainHandler.removeCallbacks(stuckCheck)
        mainHandler.postDelayed(stuckCheck, 30_000L)
        beepGuard.muteFor(1500L) // start-of-listening beep

        val recognizer = runCatching { Recognizers.create(this) }.getOrNull()
        if (recognizer == null) {
            isListeningCycle = false
            scheduleNextCycle(2500L)
            return
        }
        wakeRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { beepGuard.muteFor(300L) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { beepGuard.muteFor(900L) } // end-of-listening beep

            override fun onError(error: Int) {
                isListeningCycle = false
                beepGuard.muteFor(900L)
                Recognizers.onFailure(this@AuraBackgroundService, error)
                if (heardName) {
                    heardName = false
                    stopWakeCycle()
                    wakeDeviceAndLaunch(null)
                    return
                }
                errorStreak++
                // Back off while nothing is happening so we don't restart the recognizer (and beep) non-stop
                val backoff = (600L * errorStreak).coerceAtMost(2500L)
                scheduleNextCycle(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500L else backoff)
            }

            override fun onResults(results: Bundle?) {
                isListeningCycle = false
                beepGuard.muteFor(900L)
                errorStreak = 0
                val nameInPartial = heardName
                heardName = false
                val guesses = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val spoken = (guesses.firstOrNull { containsWakeWord(it) } ?: guesses.firstOrNull())?.trim().orEmpty()
                if (nameInPartial && !containsWakeWord(spoken)) {
                    stopWakeCycle()
                    wakeDeviceAndLaunch(null)
                } else if (spoken.isNotEmpty() && !handleWakeTranscript(spoken)) {
                    scheduleNextCycle(350L)
                } else if (spoken.isEmpty()) {
                    scheduleNextCycle(450L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                // Only remember that the name was heard; the full sentence arrives in onResults.
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (containsWakeWord(partial)) heardName = true
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        }
        runCatching { recognizer.startListening(Recognizers.preferOfflineIfNeeded(this, intent)) }.onFailure {
            isListeningCycle = false
            scheduleNextCycle(2000L)
        }
    }

    private fun stopWakeCycle() {
        isListeningCycle = false
        runCatching {
            wakeRecognizer?.stopListening()
            wakeRecognizer?.destroy()
        }
        wakeRecognizer = null
    }

    private fun handleWakeTranscript(spoken: String): Boolean {
        if (!containsWakeWord(spoken)) return false
        val trailingCommand = extractTrailingCommand(spoken)
        stopWakeCycle()
        wakeDeviceAndLaunch(trailingCommand.ifBlank { null })
        return true
    }

    private fun containsWakeWord(text: String): Boolean = IntentParser.containsWakeWord(text, assistantName)

    private fun extractTrailingCommand(spoken: String): String = IntentParser.commandAfterWake(spoken, assistantName)

    /** Classic mode: the wake word was heard. The command is handled right here in the service (no Activity needed). */
    private fun wakeDeviceAndLaunch(command: String?) {
        svcScope.launch {
            val cfg = runCatching { auraApp.preferences.configFlow.first() }.getOrNull()
            if (cfg == null) {
                mainHandler.post { scheduleNextCycle(1500L) }
                return@launch
            }
            if (!command.isNullOrBlank()) {
                val reply = runCommand(cfg, command, Speaker.UNVERIFIED, "")
                speak(cfg, reply)
                mainHandler.post { scheduleNextCycle(3000L) }
            } else {
                buzz()
                speak(cfg, "Ji ${cfg.userName}, boliye?")
                delay(150L)
                while (System.currentTimeMillis() < speakUntil || MicArbiter.appSpeaking) delay(120L)
                mainHandler.post { startCommandRecognizer() }
            }
        }
    }

    private fun startCommandRecognizer() {
        if (isForegroundMicBusy || !SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleNextCycle(1500L)
            return
        }
        stopWakeCycle() // never two recognizers at once
        commandListening = true
        beepGuard.muteFor(1500L)
        val recognizer = runCatching { Recognizers.create(this) }.getOrNull()
        if (recognizer == null) {
            commandListening = false
            scheduleNextCycle(2000L)
            return
        }
        commandRecognizer = recognizer
        fun finish() {
            commandListening = false
            runCatching { recognizer.destroy() }
            if (commandRecognizer === recognizer) commandRecognizer = null
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { beepGuard.muteFor(300L) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { beepGuard.muteFor(900L) }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                beepGuard.muteFor(900L)
                Recognizers.onFailure(this@AuraBackgroundService, error)
                finish()
                scheduleNextCycle(800L)
            }
            override fun onResults(results: Bundle?) {
                beepGuard.muteFor(900L)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                finish()
                if (text.isBlank()) {
                    scheduleNextCycle(800L)
                } else {
                    svcScope.launch {
                        val cfg = runCatching { auraApp.preferences.configFlow.first() }.getOrNull()
                        if (cfg != null) speak(cfg, runCommand(cfg, text, Speaker.UNVERIFIED, ""))
                        mainHandler.post { scheduleNextCycle(3000L) }
                    }
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        runCatching { recognizer.startListening(Recognizers.preferOfflineIfNeeded(this, intent)) }.onFailure {
            finish()
            scheduleNextCycle(1500L)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(powerReceiver) }
        mainHandler.removeCallbacks(restartRunnable)
        stopWakeCycle()
        stopAudioPipeline()
        runCatching { commandRecognizer?.destroy() }
        holdListenLock(false)
        MicArbiter.releaseBackground = null
        voice?.release()
        beepGuard.unmuteNow()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Aura Background Assistant",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Aura AI Assistant & Wake Word active in the background"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(assistantName: String, userName: String, wakeOn: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_VOICE, true)
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleMic = PendingIntent.getService(
            this, 1,
            Intent(this, AuraBackgroundService::class.java).setAction(ACTION_TOGGLE_MIC),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusDesc = if (userPaused) {
            "Mic band hai"
        } else if (wakeOn) {
            "Say \"$assistantName\" anytime (even on lockscreen)"
        } else {
            "Ready for $userName — Tap to speak or command"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aura_orb)
            .setContentTitle("$assistantName AI Active")
            .setContentText(statusDesc)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingOpen)
            .addAction(R.drawable.ic_aura_orb, "Speak Now", pendingOpen)
            .addAction(R.drawable.ic_aura_orb, if (userPaused) "Mic chalu" else "Mic band", toggleMic)
            .build()
    }
}
