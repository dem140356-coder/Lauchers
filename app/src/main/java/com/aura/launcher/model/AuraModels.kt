package com.aura.launcher.model

import android.graphics.drawable.Drawable

enum class AiProvider(val displayName: String, val defaultModel: String) {
    GEMINI("Google Gemini", "gemini-3.5-flash-lite"),
    OPENAI("OpenAI", "gpt-4o-mini"),
    GROQ("Groq (Fast)", "llama-3.3-70b-versatile"),
    OFFLINE_ONLY("Offline Smart Engine", "local-hinglish-v1")
}

enum class ControlPriority(val displayName: String) {
    AUTO_SMART("Auto Smart (Best engine per task)"),
    STANDARD_FIRST("Standard -> Shizuku -> Root"),
    SHIZUKU_FIRST("Shizuku -> Standard -> Root"),
    ROOT_FIRST("Root -> Shizuku -> Standard")
}

enum class AssistantState {
    IDLE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING
}

data class AuraConfig(
    val userName: String = "Boss",
    val assistantName: String = "Aura",
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val customModel: String = "",
    val enableStandardControl: Boolean = true,
    val enableShizukuControl: Boolean = true,
    val enableRootControl: Boolean = true,
    val controlPriority: ControlPriority = ControlPriority.AUTO_SMART,
    val ttsEnabled: Boolean = true,
    val continuousTalkMode: Boolean = true,
    val wakeWordEnabled: Boolean = true,
    val backgroundServiceEnabled: Boolean = true,
    val autoSpeakGreeting: Boolean = false,
    // Admin, Security & Auto-Update Settings
    val isOwnerUnlocked: Boolean = false,
    val isDeviceApproved: Boolean = false,
    val approvalToken: String = "",
    val adminPin: String = "24680",
    val remoteAccessUrl: String = "",
    val remoteUpdateUrl: String = "",
    val firebaseDbUrl: String = "",
    val firebaseApiKey: String = "",
    val autoCheckUpdates: Boolean = true,
    val silentAutoUpdate: Boolean = true,
    // Owner Voiceprint Biometric Lock
    val ownerVoiceLockEnabled: Boolean = false,
    val ownerVoiceprintCsv: String = "",
    val voiceMatchThreshold: Float = 0.84f
)

data class InstalledApp(
    val label: String,
    val packageName: String,
    val icon: Drawable?,
    val category: String = "Tools"
)

data class ContactEntry(
    val id: String,
    val name: String,
    val phoneNumber: String
)

data class ChatMessage(
    val id: Long = System.currentTimeMillis(),
    val isUser: Boolean,
    val text: String,
    val actionTrace: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

data class NotificationItem(
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long
)

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String,
    val mandatory: Boolean = false
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class Available(val info: UpdateInfo) : UpdateState()
    data class Downloading(val progressPercent: Int, val info: UpdateInfo) : UpdateState()
    data class ReadyToInstall(val filePath: String, val info: UpdateInfo) : UpdateState()
    data class UpToDate(val currentVersion: String) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

enum class RemoteAccessStatus {
    NOT_CONFIGURED,
    APPROVED,
    PENDING,
    BLOCKED,
    ERROR
}
