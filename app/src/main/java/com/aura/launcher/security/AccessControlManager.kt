package com.aura.launcher.security

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.aura.launcher.data.FirebaseSyncManager
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.RemoteAccessStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Manages device identity, Owner PIN verification, HMAC-SHA256 per-device approval keys,
 * and remote JSON access whitelist/blocklist enforcement.
 */
class AccessControlManager(
    private val context: Context,
    private val firebaseSync: FirebaseSyncManager
) {

    companion object {
        private const val HMAC_SECRET = "AURA_OWNER_MASTER_KEY_V1_2026"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    @SuppressLint("HardwareIds")
    fun getDeviceId(): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty().ifBlank { "${Build.BOARD}_${Build.MODEL}" }

        val digest = MessageDigest.getInstance("SHA-256")
            .digest("AURA_DEV_$androidId".toByteArray())
        return digest.take(6).joinToString("") { "%02X".format(it) }
    }

    fun getDeviceLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun generateApprovalKey(targetDeviceId: String): String {
        val cleanId = targetDeviceId.trim().uppercase()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(HMAC_SECRET.toByteArray(), "HmacSHA256"))
        val raw = mac.doFinal(cleanId.toByteArray())
        val hex = raw.take(6).joinToString("") { "%02X".format(it) }
        return "AURA-${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
    }

    fun verifyApprovalKey(inputKey: String, deviceId: String = getDeviceId()): Boolean {
        val expected = generateApprovalKey(deviceId)
        return inputKey.trim().uppercase() == expected
    }

    suspend fun checkRemoteAccess(config: AuraConfig): RemoteAccessStatus = withContext(Dispatchers.IO) {
        if (config.firebaseDbUrl.isNotBlank()) {
            val fbStatus = firebaseSync.registerDeviceIfMissing(config, getDeviceId(), getDeviceLabel())
            if (fbStatus != RemoteAccessStatus.NOT_CONFIGURED && fbStatus != RemoteAccessStatus.ERROR) {
                return@withContext fbStatus
            }
        }
        val url = config.remoteAccessUrl.trim()
        if (url.isEmpty()) return@withContext RemoteAccessStatus.NOT_CONFIGURED

        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use RemoteAccessStatus.ERROR
                val json = JSONObject(resp.body?.string().orEmpty())
                val myId = getDeviceId().uppercase()

                val blocked = json.optJSONArray("blockedDevices")
                if (blocked != null) {
                    for (i in 0 until blocked.length()) {
                        if (blocked.optString(i).trim().uppercase() == myId) {
                            return@use RemoteAccessStatus.BLOCKED
                        }
                    }
                }

                val requireApproval = json.optBoolean("requireApproval", true)
                if (!requireApproval) return@use RemoteAccessStatus.APPROVED

                val approved = json.optJSONArray("approvedDevices")
                if (approved != null) {
                    for (i in 0 until approved.length()) {
                        val entry = approved.optString(i).trim().uppercase()
                        if (entry == myId || entry == "*") {
                            return@use RemoteAccessStatus.APPROVED
                        }
                    }
                }
                RemoteAccessStatus.PENDING
            }
        }.getOrDefault(RemoteAccessStatus.ERROR)
    }

    fun isAccessGranted(config: AuraConfig, remoteStatus: RemoteAccessStatus): Boolean {
        if (remoteStatus == RemoteAccessStatus.BLOCKED && !config.isOwnerUnlocked) return false
        if (config.isOwnerUnlocked) return true
        if (remoteStatus == RemoteAccessStatus.APPROVED) return true
        if (config.isDeviceApproved && verifyApprovalKey(config.approvalToken)) return true
        return false
    }
}
