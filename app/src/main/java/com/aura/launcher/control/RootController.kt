package com.aura.launcher.control

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Root (`su`) controller: optional deep system control when the device is rooted and the user enables Root mode.
 */
class RootController {

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    suspend fun checkRootAvailable(forceRefresh: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedRootAvailable != null) {
            return@withContext cachedRootAvailable!!
        }
        val available = runCatching {
            val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            exit == 0 && out.contains("uid=0")
        }.getOrDefault(false)
        cachedRootAvailable = available
        available
    }

    suspend fun runCommand(command: String): ActionResult = withContext(Dispatchers.IO) {
        runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val exit = process.waitFor()
            if (exit == 0) {
                ActionResult(true, "Root executed: $command", "Root", data = out.ifEmpty { "OK" })
            } else {
                ActionResult(false, "Root command failed (exit $exit): $out", "Root", data = out)
            }
        }.getOrElse {
            ActionResult(false, "Root unavailable or denied: ${it.message}", "Root")
        }
    }

    suspend fun execute(action: DeviceAction): ActionResult? {
        if (!checkRootAvailable()) return null

        return when (action) {
            is DeviceAction.ToggleWifi -> runCommand("svc wifi ${if (action.enable) "enable" else "disable"}")
            is DeviceAction.ToggleBluetooth -> runCommand("svc bluetooth ${if (action.enable) "enable" else "disable"}")
            is DeviceAction.TapCoords -> runCommand("input tap ${action.x.toInt()} ${action.y.toInt()}")
            is DeviceAction.TypeText -> {
                val escaped = action.text.replace(" ", "%s").replace("'", "\\'")
                runCommand("input text '$escaped'")
            }
            is DeviceAction.Scroll -> {
                val cmd = if (action.down) "input swipe 540 1600 540 500 300" else "input swipe 540 500 540 1600 300"
                runCommand(cmd)
            }
            is DeviceAction.SystemAction -> {
                val cmd = when (action.name.lowercase()) {
                    "back" -> "input keyevent 4"
                    "home" -> "input keyevent 3"
                    "recents" -> "input keyevent 187"
                    "lock" -> "input keyevent 223"
                    "power" -> "input keyevent 26"
                    "notifications" -> "cmd statusbar expand-notifications"
                    "quick_settings" -> "cmd statusbar expand-settings"
                    "screenshot" -> "screencap -p /sdcard/Pictures/aura_root_${System.currentTimeMillis()}.png"
                    else -> return null
                }
                runCommand(cmd)
            }
            is DeviceAction.RunShell -> runCommand(action.command)
            else -> null
        }
    }
}
