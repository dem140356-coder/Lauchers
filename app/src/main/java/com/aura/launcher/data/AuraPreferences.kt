package com.aura.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aura.launcher.R
import com.aura.launcher.model.AiProvider
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.ControlPriority
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_settings")

class AuraPreferences(private val context: Context) {

    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val API_KEY = stringPreferencesKey("api_key")
        val CUSTOM_MODEL = stringPreferencesKey("custom_model")
        val ENABLE_STANDARD = booleanPreferencesKey("enable_standard")
        val ENABLE_SHIZUKU = booleanPreferencesKey("enable_shizuku")
        val ENABLE_ROOT = booleanPreferencesKey("enable_root")
        val CONTROL_PRIORITY = stringPreferencesKey("control_priority")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val CONTINUOUS_TALK = booleanPreferencesKey("continuous_talk")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val BG_SERVICE = booleanPreferencesKey("bg_service")
        val AUTO_SPEAK_GREETING = booleanPreferencesKey("auto_speak_greeting")

        val IS_OWNER_UNLOCKED = booleanPreferencesKey("is_owner_unlocked")
        val IS_DEVICE_APPROVED = booleanPreferencesKey("is_device_approved")
        val APPROVAL_TOKEN = stringPreferencesKey("approval_token")
        val ADMIN_PIN = stringPreferencesKey("admin_pin")
        val REMOTE_ACCESS_URL = stringPreferencesKey("remote_access_url")
        val REMOTE_UPDATE_URL = stringPreferencesKey("remote_update_url")
        val FIREBASE_DB_URL = stringPreferencesKey("firebase_db_url")
        val FIREBASE_API_KEY = stringPreferencesKey("firebase_api_key")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val SILENT_AUTO_UPDATE = booleanPreferencesKey("silent_auto_update")
        val OWNER_VOICE_LOCK = booleanPreferencesKey("owner_voice_lock")
        val OWNER_VOICEPRINT = stringPreferencesKey("owner_voiceprint")
        val VOICE_THRESHOLD = floatPreferencesKey("voice_threshold")
    }

    val configFlow: Flow<AuraConfig> = context.dataStore.data.map { prefs ->
        val provider = runCatching {
            AiProvider.valueOf(prefs[Keys.AI_PROVIDER] ?: AiProvider.GEMINI.name)
        }.getOrDefault(AiProvider.GEMINI)

        val priority = runCatching {
            ControlPriority.valueOf(prefs[Keys.CONTROL_PRIORITY] ?: ControlPriority.AUTO_SMART.name)
        }.getOrDefault(ControlPriority.AUTO_SMART)

        AuraConfig(
            userName = prefs[Keys.USER_NAME]?.takeIf { it.isNotBlank() } ?: "Boss",
            assistantName = prefs[Keys.ASSISTANT_NAME]?.takeIf { it.isNotBlank() } ?: "Aura",
            aiProvider = provider,
            apiKey = prefs[Keys.API_KEY] ?: "",
            customModel = prefs[Keys.CUSTOM_MODEL] ?: "",
            enableStandardControl = prefs[Keys.ENABLE_STANDARD] ?: true,
            enableShizukuControl = prefs[Keys.ENABLE_SHIZUKU] ?: true,
            enableRootControl = prefs[Keys.ENABLE_ROOT] ?: true,
            controlPriority = priority,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            continuousTalkMode = prefs[Keys.CONTINUOUS_TALK] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            backgroundServiceEnabled = prefs[Keys.BG_SERVICE] ?: true,
            autoSpeakGreeting = prefs[Keys.AUTO_SPEAK_GREETING] ?: false,
            isOwnerUnlocked = prefs[Keys.IS_OWNER_UNLOCKED] ?: false,
            isDeviceApproved = prefs[Keys.IS_DEVICE_APPROVED] ?: false,
            approvalToken = prefs[Keys.APPROVAL_TOKEN] ?: "",
            adminPin = prefs[Keys.ADMIN_PIN]?.takeIf { it.isNotBlank() } ?: "24680",
            remoteAccessUrl = prefs[Keys.REMOTE_ACCESS_URL] ?: "",
            remoteUpdateUrl = prefs[Keys.REMOTE_UPDATE_URL] ?: "",
            firebaseDbUrl = prefs[Keys.FIREBASE_DB_URL]?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.default_firebase_db_url).trim(),
            firebaseApiKey = prefs[Keys.FIREBASE_API_KEY] ?: "",
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            silentAutoUpdate = prefs[Keys.SILENT_AUTO_UPDATE] ?: true,
            ownerVoiceLockEnabled = prefs[Keys.OWNER_VOICE_LOCK] ?: false,
            ownerVoiceprintCsv = prefs[Keys.OWNER_VOICEPRINT] ?: "",
            voiceMatchThreshold = prefs[Keys.VOICE_THRESHOLD] ?: 0.84f
        )
    }

    suspend fun updateConfig(transform: (AuraConfig) -> AuraConfig) {
        context.dataStore.edit { prefs ->
            val current = AuraConfig(
                userName = prefs[Keys.USER_NAME] ?: "Boss",
                assistantName = prefs[Keys.ASSISTANT_NAME] ?: "Aura",
                aiProvider = runCatching {
                    AiProvider.valueOf(prefs[Keys.AI_PROVIDER] ?: AiProvider.GEMINI.name)
                }.getOrDefault(AiProvider.GEMINI),
                apiKey = prefs[Keys.API_KEY] ?: "",
                customModel = prefs[Keys.CUSTOM_MODEL] ?: "",
                enableStandardControl = prefs[Keys.ENABLE_STANDARD] ?: true,
                enableShizukuControl = prefs[Keys.ENABLE_SHIZUKU] ?: true,
                enableRootControl = prefs[Keys.ENABLE_ROOT] ?: true,
                controlPriority = runCatching {
                    ControlPriority.valueOf(prefs[Keys.CONTROL_PRIORITY] ?: ControlPriority.AUTO_SMART.name)
                }.getOrDefault(ControlPriority.AUTO_SMART),
                ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
                continuousTalkMode = prefs[Keys.CONTINUOUS_TALK] ?: true,
                wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
                backgroundServiceEnabled = prefs[Keys.BG_SERVICE] ?: true,
                autoSpeakGreeting = prefs[Keys.AUTO_SPEAK_GREETING] ?: false,
                isOwnerUnlocked = prefs[Keys.IS_OWNER_UNLOCKED] ?: false,
                isDeviceApproved = prefs[Keys.IS_DEVICE_APPROVED] ?: false,
                approvalToken = prefs[Keys.APPROVAL_TOKEN] ?: "",
                adminPin = prefs[Keys.ADMIN_PIN] ?: "24680",
                remoteAccessUrl = prefs[Keys.REMOTE_ACCESS_URL] ?: "",
                remoteUpdateUrl = prefs[Keys.REMOTE_UPDATE_URL] ?: "",
                firebaseDbUrl = prefs[Keys.FIREBASE_DB_URL] ?: "",
                firebaseApiKey = prefs[Keys.FIREBASE_API_KEY] ?: "",
                autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
                silentAutoUpdate = prefs[Keys.SILENT_AUTO_UPDATE] ?: true,
                ownerVoiceLockEnabled = prefs[Keys.OWNER_VOICE_LOCK] ?: false,
                ownerVoiceprintCsv = prefs[Keys.OWNER_VOICEPRINT] ?: "",
                voiceMatchThreshold = prefs[Keys.VOICE_THRESHOLD] ?: 0.84f
            )
            val updated = transform(current)
            prefs[Keys.USER_NAME] = updated.userName.trim().ifEmpty { "Boss" }
            prefs[Keys.ASSISTANT_NAME] = updated.assistantName.trim().ifEmpty { "Aura" }
            prefs[Keys.AI_PROVIDER] = updated.aiProvider.name
            prefs[Keys.API_KEY] = updated.apiKey.trim()
            prefs[Keys.CUSTOM_MODEL] = updated.customModel.trim()
            prefs[Keys.ENABLE_STANDARD] = updated.enableStandardControl
            prefs[Keys.ENABLE_SHIZUKU] = updated.enableShizukuControl
            prefs[Keys.ENABLE_ROOT] = updated.enableRootControl
            prefs[Keys.CONTROL_PRIORITY] = updated.controlPriority.name
            prefs[Keys.TTS_ENABLED] = updated.ttsEnabled
            prefs[Keys.CONTINUOUS_TALK] = updated.continuousTalkMode
            prefs[Keys.WAKE_WORD_ENABLED] = updated.wakeWordEnabled
            prefs[Keys.BG_SERVICE] = updated.backgroundServiceEnabled
            prefs[Keys.AUTO_SPEAK_GREETING] = updated.autoSpeakGreeting
            prefs[Keys.IS_OWNER_UNLOCKED] = updated.isOwnerUnlocked
            prefs[Keys.IS_DEVICE_APPROVED] = updated.isDeviceApproved
            prefs[Keys.APPROVAL_TOKEN] = updated.approvalToken.trim()
            prefs[Keys.ADMIN_PIN] = updated.adminPin.trim().ifEmpty { "24680" }
            prefs[Keys.REMOTE_ACCESS_URL] = updated.remoteAccessUrl.trim()
            prefs[Keys.REMOTE_UPDATE_URL] = updated.remoteUpdateUrl.trim()
            prefs[Keys.FIREBASE_DB_URL] = updated.firebaseDbUrl.trim()
            prefs[Keys.FIREBASE_API_KEY] = updated.firebaseApiKey.trim()
            prefs[Keys.AUTO_CHECK_UPDATES] = updated.autoCheckUpdates
            prefs[Keys.SILENT_AUTO_UPDATE] = updated.silentAutoUpdate
            prefs[Keys.OWNER_VOICE_LOCK] = updated.ownerVoiceLockEnabled
            prefs[Keys.OWNER_VOICEPRINT] = updated.ownerVoiceprintCsv
            prefs[Keys.VOICE_THRESHOLD] = updated.voiceMatchThreshold
        }
    }
}
