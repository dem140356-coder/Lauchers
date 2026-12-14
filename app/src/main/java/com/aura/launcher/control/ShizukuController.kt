package com.aura.launcher.control

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.aura.launcher.IShizukuService
import com.aura.launcher.service.ShizukuUserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Shizuku controller: performs privileged ADB-shell automation (taps, swipes, Wi-Fi/BT toggles,
 * app control, system settings) via Shizuku UserService without requiring root.
 */
class ShizukuController(private val context: Context) {

    @Volatile
    private var remoteService: IShizukuService? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context, ShizukuUserService::class.java))
            .processNameSuffix("aura_shizuku")
            .debuggable(false)
            .version(1)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                remoteService = IShizukuService.Stub.asInterface(service)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
        }
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun isShizukuRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isBound(): Boolean = remoteService?.asBinder()?.pingBinder() == true

    fun requestPermission(requestCode: Int = 9001) {
        if (isShizukuRunning() && !hasPermission()) {
            runCatching { Shizuku.requestPermission(requestCode) }
        }
    }

    fun ensureBound() {
        if (hasPermission() && !isBound()) {
            runCatching { Shizuku.bindUserService(userServiceArgs, serviceConnection) }
        }
    }

    fun unbind() {
        runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
        remoteService = null
    }

    suspend fun runShell(command: String): ActionResult = withContext(Dispatchers.IO) {
        if (!isShizukuRunning()) {
            return@withContext ActionResult(false, "Shizuku service is not running.", "Shizuku")
        }
        if (!hasPermission()) {
            return@withContext ActionResult(false, "Shizuku permission not granted.", "Shizuku")
        }
        ensureBound()
        val service = remoteService
            ?: return@withContext ActionResult(false, "Shizuku UserService is still binding; try again in a moment.", "Shizuku")

        val output = runCatching { service.executeCommand(command) }
            .getOrElse { "ERROR: ${it.message}" }
        val ok = !output.startsWith("ERROR:") && !output.startsWith("EXIT(")
        ActionResult(ok, if (ok) "Shizuku executed: $command" else output, "Shizuku", data = output)
    }

    suspend fun execute(action: DeviceAction): ActionResult? {
        if (!hasPermission()) return null
        ensureBound()
        if (!isBound()) return null

        return when (action) {
            is DeviceAction.TapCoords -> runShell("input tap ${action.x.toInt()} ${action.y.toInt()}")
            is DeviceAction.TypeText -> {
                val escaped = action.text.replace(" ", "%s").replace("'", "\\'")
                runShell("input text '$escaped'")
            }
            is DeviceAction.Scroll -> {
                val cmd = if (action.down) "input swipe 540 1600 540 500 300" else "input swipe 540 500 540 1600 300"
                runShell(cmd)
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
                    "screenshot" -> "screencap -p /sdcard/Pictures/aura_screen_${System.currentTimeMillis()}.png"
                    else -> return null
                }
                runShell(cmd)
            }
            is DeviceAction.ToggleWifi -> runShell("svc wifi ${if (action.enable) "enable" else "disable"}")
            is DeviceAction.ToggleBluetooth -> runShell("svc bluetooth ${if (action.enable) "enable" else "disable"}")
            is DeviceAction.RunShell -> runShell(action.command)
            else -> null
        }
    }
}
