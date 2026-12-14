package com.aura.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aura.launcher.data.AuraPreferences
import com.aura.launcher.service.AuraBackgroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restarts Aura's persistent background service automatically when the device boots.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    runCatching { com.aura.launcher.ai.TaskScheduler(context.applicationContext).rescheduleAll() }
                    val config = AuraPreferences(context).configFlow.first()
                    if (config.backgroundServiceEnabled) {
                        AuraBackgroundService.start(
                            context = context,
                            assistantName = config.assistantName,
                            userName = config.userName,
                            wakeWordEnabled = config.wakeWordEnabled,
                            fromBoot = true
                        )
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
