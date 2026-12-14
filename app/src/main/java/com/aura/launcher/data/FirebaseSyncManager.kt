package com.aura.launcher.data

import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.RemoteAccessStatus
import com.aura.launcher.model.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FirebaseParsedConfig(
    val databaseUrl: String,
    val apiKey: String = ""
)

enum class OwnerClaimResult { OWNED_BY_ME, OWNED_BY_OTHER, UNREACHABLE }

data class FirebaseDeviceEntry(
    val deviceId: String,
    val deviceLabel: String,
    val status: String, // "pending", "approved", "blocked"
    val lastSeen: Long
)

/**
 * Connects Aura to Firebase Realtime Database via REST API without requiring compile-time google-services.json.
 * Users can paste a RTDB URL, Firebase Web Config JS snippet, or full google-services.json directly in Admin Panel.
 */
class FirebaseSyncManager {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun parsePastedConfig(rawText: String): FirebaseParsedConfig? {
        val text = rawText.trim()
        if (text.isEmpty()) return null

        // Direct RTDB URL pasted
        if (text.startsWith("https://") && !text.contains("{")) {
            return FirebaseParsedConfig(databaseUrl = normalizeDbUrl(text))
        }

        // Try google-services.json format
        runCatching {
            val json = JSONObject(text)
            val projectInfo = json.optJSONObject("project_info")
            val firebaseUrl = projectInfo?.optString("firebase_url").orEmpty()
            val apiKey = json.optJSONArray("client")
                ?.optJSONObject(0)
                ?.optJSONArray("api_key")
                ?.optJSONObject(0)
                ?.optString("current_key")
                .orEmpty()
            if (firebaseUrl.isNotBlank()) {
                return FirebaseParsedConfig(normalizeDbUrl(firebaseUrl), apiKey)
            }
        }

        // Try Firebase Web Config snippet (databaseURL: "...", apiKey: "...") or generic regex
        val dbRegex = Regex("""(?:databaseURL|firebase_url)["']?\s*[:=]\s*["'](https://[^"'\s]+)["']""")
        val urlRegex = Regex("""(https://[a-zA-Z0-9.-]+firebaseio\.com|https://[a-zA-Z0-9.-]+firebasedatabase\.app)""")
        val apiRegex = Regex("""(?:apiKey|current_key)["']?\s*[:=]\s*["']([^"'\s]+)["']""")

        val matchedUrl = dbRegex.find(text)?.groupValues?.get(1)
            ?: urlRegex.find(text)?.groupValues?.get(1)
            ?: return null
        val matchedKey = apiRegex.find(text)?.groupValues?.get(1).orEmpty()

        return FirebaseParsedConfig(normalizeDbUrl(matchedUrl), matchedKey)
    }

    private fun normalizeDbUrl(url: String): String = url.trim().trimEnd('/')

    private fun buildEndpoint(dbUrl: String, path: String, authSecret: String): String {
        val cleanBase = normalizeDbUrl(dbUrl)
        val cleanPath = path.trimStart('/')
        return if (authSecret.isNotBlank() && authSecret.length > 20 && !authSecret.startsWith("AIza")) {
            "$cleanBase/$cleanPath.json?auth=$authSecret"
        } else {
            "$cleanBase/$cleanPath.json"
        }
    }

    suspend fun testConnection(config: AuraConfig): Result<String> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL empty"))
        runCatching {
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_meta", config.firebaseApiKey))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) "Firebase Connected (HTTP ${resp.code})"
                else error("HTTP ${resp.code}: ${resp.body?.string()?.take(120)}")
            }
        }
    }

    suspend fun registerDeviceIfMissing(
        config: AuraConfig,
        deviceId: String,
        deviceLabel: String
    ): RemoteAccessStatus = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext RemoteAccessStatus.NOT_CONFIGURED

        runCatching {
            val endpoint = buildEndpoint(dbUrl, "aura_devices/$deviceId", config.firebaseApiKey)
            val getReq = Request.Builder().url(endpoint).get().build()
            val existingBody = client.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.trim()
            }

            if (existingBody != null && existingBody != "null" && existingBody.startsWith("{")) {
                val obj = JSONObject(existingBody)
                // Heartbeat so the Owner can see which devices are online / last seen
                runCatching {
                    val hb = JSONObject().put("lastSeen", System.currentTimeMillis()).toString()
                    client.newCall(
                        Request.Builder().url(endpoint).patch(hb.toRequestBody(jsonMedia)).build()
                    ).execute().close()
                }
                return@runCatching when (obj.optString("status", "pending").lowercase()) {
                    "approved" -> RemoteAccessStatus.APPROVED
                    "blocked" -> RemoteAccessStatus.BLOCKED
                    else -> RemoteAccessStatus.PENDING
                }
            }

            // Register device as pending so Owner sees it in Admin Panel immediately
            val payload = JSONObject().apply {
                put("deviceId", deviceId)
                put("deviceLabel", deviceLabel)
                put("status", "pending")
                put("lastSeen", System.currentTimeMillis())
            }.toString()

            val putReq = Request.Builder()
                .url(endpoint)
                .put(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(putReq).execute().close()
            RemoteAccessStatus.PENDING
        }.getOrDefault(RemoteAccessStatus.ERROR)
    }

    /** Returns the deviceId registered as the one and only Owner, or null if nobody claimed it yet. */
    suspend fun fetchOwnerId(config: AuraConfig): Result<String?> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL not configured"))
        runCatching {
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_owner", config.firebaseApiKey))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isEmpty() || body == "null") null
                else JSONObject(body).optString("deviceId").takeIf { it.isNotBlank() }
            }
        }
    }

    /**
     * Atomically claims Owner for [deviceId]. The first device wins (conditional PUT on a null node);
     * every other device gets OWNED_BY_OTHER. To change owner, delete `aura_owner` in the Firebase console.
     */
    suspend fun claimOwner(
        config: AuraConfig,
        deviceId: String,
        deviceLabel: String
    ): OwnerClaimResult = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext OwnerClaimResult.UNREACHABLE
        runCatching {
            val endpoint = buildEndpoint(dbUrl, "aura_owner", config.firebaseApiKey)
            val getReq = Request.Builder().url(endpoint).header("X-Firebase-ETag", "true").get().build()
            val (etag, currentOwner) = client.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string()?.trim().orEmpty()
                val owner = if (body.isEmpty() || body == "null") null
                else JSONObject(body).optString("deviceId").takeIf { it.isNotBlank() }
                (resp.header("ETag") ?: "null_etag") to owner
            }
            if (currentOwner != null) {
                return@runCatching if (currentOwner.equals(deviceId, ignoreCase = true))
                    OwnerClaimResult.OWNED_BY_ME else OwnerClaimResult.OWNED_BY_OTHER
            }
            val payload = JSONObject().apply {
                put("deviceId", deviceId)
                put("deviceLabel", deviceLabel)
                put("claimedAt", System.currentTimeMillis())
            }.toString()
            val putReq = Request.Builder()
                .url(endpoint)
                .header("if-match", etag)
                .put(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(putReq).execute().use { resp ->
                when {
                    resp.isSuccessful -> OwnerClaimResult.OWNED_BY_ME
                    resp.code == 412 -> OwnerClaimResult.OWNED_BY_OTHER // someone claimed a moment ago
                    else -> error("HTTP ${resp.code}")
                }
            }
        }.getOrDefault(OwnerClaimResult.UNREACHABLE)
    }

    /** Owner gives up ownership (so another phone can become Owner). Only the current owner can do this. */
    suspend fun releaseOwner(config: AuraConfig, deviceId: String): Boolean = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext false
        runCatching {
            val owner = fetchOwnerId(config).getOrNull()
            if (owner == null || !owner.equals(deviceId, ignoreCase = true)) return@runCatching false
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_owner", config.firebaseApiKey))
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun fetchAllDevices(config: AuraConfig): Result<List<FirebaseDeviceEntry>> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL not configured"))

        runCatching {
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_devices", config.firebaseApiKey))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isEmpty() || body == "null") return@use emptyList()
                val root = JSONObject(body)
                val list = mutableListOf<FirebaseDeviceEntry>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val item = root.optJSONObject(id) ?: continue
                    list.add(
                        FirebaseDeviceEntry(
                            deviceId = item.optString("deviceId", id),
                            deviceLabel = item.optString("deviceLabel", "Android Device"),
                            status = item.optString("status", "pending"),
                            lastSeen = item.optLong("lastSeen", 0L)
                        )
                    )
                }
                list.sortedByDescending { it.lastSeen }
            }
        }
    }

    suspend fun updateDeviceStatus(
        config: AuraConfig,
        targetDeviceId: String,
        newStatus: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL not configured"))
        runCatching {
            val payload = JSONObject().apply {
                put("deviceId", targetDeviceId)
                put("status", newStatus)
            }.toString()
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_devices/$targetDeviceId", config.firebaseApiKey))
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
            }
        }
    }

    suspend fun publishUpdateManifest(config: AuraConfig, info: UpdateInfo): Result<Unit> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL not configured"))
        runCatching {
            val payload = JSONObject().apply {
                put("versionCode", info.versionCode)
                put("versionName", info.versionName)
                put("apkUrl", info.apkUrl)
                put("changelog", info.changelog)
                put("mandatory", info.mandatory)
                put("publishedAt", System.currentTimeMillis())
            }.toString()
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_update", config.firebaseApiKey))
                .put(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
            }
        }
    }

    suspend fun fetchUpdateManifest(config: AuraConfig, currentVersionCode: Int): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        val dbUrl = config.firebaseDbUrl.trim()
        if (dbUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Firebase URL not configured"))
        runCatching {
            val req = Request.Builder()
                .url(buildEndpoint(dbUrl, "aura_update", config.firebaseApiKey))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isEmpty() || body == "null") return@use null
                val json = JSONObject(body)
                val code = json.optInt("versionCode", 0)
                val name = json.optString("versionName", "v$code")
                val apkUrl = json.optString("apkUrl", "").trim()
                val changelog = json.optString("changelog", "New update available.")
                val mandatory = json.optBoolean("mandatory", false)
                if (code > currentVersionCode && apkUrl.isNotEmpty()) {
                    UpdateInfo(code, name, apkUrl, changelog, mandatory)
                } else null
            }
        }
    }
}
