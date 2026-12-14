package com.aura.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.aura.launcher.model.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(private val context: Context) {

    @Volatile
    private var cachedApps: List<InstalledApp> = emptyList()

    suspend fun loadApps(forceRefresh: Boolean = false): List<InstalledApp> = withContext(Dispatchers.IO) {
        if (cachedApps.isNotEmpty() && !forceRefresh) return@withContext cachedApps

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val apps = resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { info.activityInfo.packageName }
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                val category = classifyApp(info.activityInfo.applicationInfo, label, info.activityInfo.packageName)
                InstalledApp(
                    label = label,
                    packageName = info.activityInfo.packageName,
                    icon = icon,
                    category = category
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()

        cachedApps = apps
        apps
    }

    private fun classifyApp(appInfo: ApplicationInfo?, label: String, pkg: String): String {
        val lower = "$label $pkg".lowercase()
        if (lower.contains("whatsapp") || lower.contains("telegram") || lower.contains("dialer") ||
            lower.contains("phone") || lower.contains("messaging") || lower.contains("sms") ||
            lower.contains("mail") || lower.contains("gmail")
        ) return "Communication"

        if (lower.contains("instagram") || lower.contains("facebook") || lower.contains("snapchat") ||
            lower.contains("twitter") || lower.contains("reddit") || lower.contains("linkedin")
        ) return "Social"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return "Games"
                ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_IMAGE -> return "Media"
                ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
            }
        }
        if (lower.contains("youtube") || lower.contains("spotify") || lower.contains("music") ||
            lower.contains("video") || lower.contains("camera") || lower.contains("gallery")
        ) return "Media"

        if ((appInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0) return "System"
        return "Tools"
    }

    suspend fun findBestMatch(query: String): InstalledApp? {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return null
        return matchIn(loadApps(), clean)
            // App list may be stale (just installed / updated): reload once and try again
            ?: matchIn(loadApps(forceRefresh = true), clean)
    }

    private fun matchIn(apps: List<InstalledApp>, clean: String): InstalledApp? {

        val alias = when {
            clean in listOf("wa", "whatsap", "watsapp", "whatsapp") -> "whatsapp"
            clean in listOf("yt", "youtub", "youtube") -> "youtube"
            clean in listOf("insta", "ig", "instagram") -> "instagram"
            clean in listOf("chrome", "browser") -> "chrome"
            clean in listOf("cam", "camera") -> "camera"
            clean in listOf("msg", "messages", "sms") -> "messages"
            clean in listOf("phone", "dialer", "call") -> "phone"
            clean in listOf("setting", "settings") -> "settings"
            else -> clean
        }

        val squashed = alias.replace(" ", "")
        return apps.firstOrNull { it.label.lowercase() == alias }
            ?: apps.firstOrNull { it.label.lowercase().replace(" ", "") == squashed }
            ?: apps.firstOrNull { it.label.lowercase().startsWith(alias) }
            ?: apps.firstOrNull { it.label.lowercase().contains(alias) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(squashed) }
            // Spelling / pronunciation slips ("klaud", "whatsap"): allow a small edit distance
            ?: apps.minByOrNull { editDistance(it.label.lowercase().replace(" ", ""), squashed) }
                ?.takeIf { editDistance(it.label.lowercase().replace(" ", ""), squashed) <= (squashed.length / 4).coerceAtLeast(1) }
    }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
}
