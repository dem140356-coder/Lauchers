package com.aura.launcher.service

import com.aura.launcher.IShizukuService
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's elevated (ADB shell / root) process to execute deep device automation commands.
 */
class ShizukuUserService : IShizukuService.Stub() {

    override fun executeCommand(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0) output.trim().ifEmpty { "OK" }
            else "EXIT($exitCode): ${output.trim()}"
        } catch (e: Exception) {
            "ERROR: ${e.message}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
