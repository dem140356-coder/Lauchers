package com.aura.launcher.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aura.launcher.BuildConfig
import com.aura.launcher.control.ControlRouter
import com.aura.launcher.control.DeviceAction
import com.aura.launcher.data.FirebaseSyncManager
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * OTA Auto-Update Manager: checks remote JSON manifest, downloads updated APK with progress,
 * and installs silently via Shizuku/Root or launches Android's FileProvider APK installer.
 */
class AutoUpdateManager(
    private val context: Context,
    private val controlRouter: ControlRouter,
    private val firebaseSync: FirebaseSyncManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkForUpdate(config: AuraConfig): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        if (config.firebaseDbUrl.isNotBlank()) {
            val fbResult = firebaseSync.fetchUpdateManifest(config, BuildConfig.VERSION_CODE)
            if (fbResult.isSuccess) return@withContext fbResult
        }
        val cleanUrl = config.remoteUpdateUrl.trim()
        if (cleanUrl.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Configure Firebase DB URL or Update Manifest URL in Admin Panel."))
        }
        runCatching {
            val req = Request.Builder()
                .url(cleanUrl)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} checking update manifest")
                val json = JSONObject(resp.body?.string().orEmpty())
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "").ifBlank { "v$remoteCode" }
                val apkUrl = json.optString("apkUrl", "").trim()
                val changelog = json.optString("changelog", "New Aura AI update available.")
                val mandatory = json.optBoolean("mandatory", false)

                if (remoteCode > BuildConfig.VERSION_CODE && apkUrl.isNotEmpty()) {
                    UpdateInfo(remoteCode, remoteName, apkUrl, changelog, mandatory)
                } else {
                    null
                }
            }
        }
    }

    suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.externalCacheDir ?: context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "aura_update_v${info.versionCode}.apk")
            if (outFile.exists()) outFile.delete()

            val req = Request.Builder().url(info.apkUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed: HTTP ${resp.code}")
                val body = resp.body ?: error("Empty APK response body")
                val total = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                            }
                        }
                    }
                }
            }
            onProgress(100)
            outFile
        }
    }

    suspend fun installApk(file: File, config: AuraConfig): Pair<Boolean, String> {
        // Attempt silent background install if enabled and Shizuku/Root is active
        if (config.silentAutoUpdate && (config.enableShizukuControl || config.enableRootControl)) {
            val res = controlRouter.execute(
                DeviceAction.RunShell("pm install -r \"${file.absolutePath}\""),
                config
            )
            if (res.success) {
                return true to "Silently installed update via ${res.engineUsed}."
            }
        }

        // Standard Android Package Installer via FileProvider
        return withContext(Dispatchers.Main) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(permIntent)
                return@withContext false to "Allow 'Install unknown apps' permission, then tap Install Update."
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            true to "Launched Android APK installer."
        }
    }
}
