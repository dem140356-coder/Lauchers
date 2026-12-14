package com.aura.launcher.control

import android.content.Context
import com.aura.launcher.data.AppRepository
import com.aura.launcher.data.ContactsHelper
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.model.ControlPriority
import com.aura.launcher.service.AuraAccessibilityService
import com.aura.launcher.service.AuraNotificationListener

/**
 * Unified execution router that orchestrates Standard, Shizuku, and Root control engines.
 * Users can enable any combination (1, 2, or all 3 simultaneously) with automatic smart fallback.
 */
class ControlRouter(
    private val context: Context,
    appRepository: AppRepository,
    private val contactsHelper: ContactsHelper
) {
    val standard = StandardController(context, appRepository, contactsHelper)
    val shizuku = ShizukuController(context)
    val root = RootController()

    private enum class Engine { STANDARD, SHIZUKU, ROOT }

    suspend fun getStatus(checkRoot: Boolean = false): ControlEnginesStatus {
        return ControlEnginesStatus(
            accessibilityReady = AuraAccessibilityService.isRunning(),
            deviceAdminActive = standard.isDeviceAdminActive(),
            contactsPermission = contactsHelper.hasContactsPermission(),
            callPermission = standard.hasCallPermission(),
            notificationListenerReady = AuraNotificationListener.isConnected.value,
            shizukuInstalled = shizuku.isShizukuInstalled(),
            shizukuRunning = shizuku.isShizukuRunning(),
            shizukuPermissionGranted = shizuku.hasPermission(),
            shizukuServiceBound = shizuku.isBound(),
            rootAvailable = if (checkRoot) root.checkRootAvailable(forceRefresh = true) else root.checkRootAvailable(forceRefresh = false)
        )
    }

    suspend fun execute(action: DeviceAction, config: AuraConfig): ActionResult {
        val order = resolveEngineOrder(action, config)
        if (order.isEmpty()) {
            return ActionResult(
                false,
                "No control engines are enabled. Enable Standard, Shizuku, or Root in Control Center.",
                "None"
            )
        }

        var lastFailure: ActionResult? = null
        for (engine in order) {
            val result = when (engine) {
                Engine.STANDARD -> standard.execute(action)
                Engine.SHIZUKU -> shizuku.execute(action)
                Engine.ROOT -> root.execute(action)
            }
            if (result != null) {
                if (result.success) return result
                lastFailure = result
            }
        }

        return lastFailure ?: ActionResult(
            false,
            "Action could not be completed by active engines (${order.joinToString()}). Check Control Center permissions.",
            order.joinToString("/")
        )
    }

    private fun resolveEngineOrder(action: DeviceAction, config: AuraConfig): List<Engine> {
        val enabled = buildList {
            if (config.enableStandardControl) add(Engine.STANDARD)
            if (config.enableShizukuControl) add(Engine.SHIZUKU)
            if (config.enableRootControl) add(Engine.ROOT)
        }
        if (enabled.isEmpty()) return emptyList()

        return when (config.controlPriority) {
            ControlPriority.STANDARD_FIRST -> listOf(Engine.STANDARD, Engine.SHIZUKU, Engine.ROOT)
            ControlPriority.SHIZUKU_FIRST -> listOf(Engine.SHIZUKU, Engine.STANDARD, Engine.ROOT)
            ControlPriority.ROOT_FIRST -> listOf(Engine.ROOT, Engine.SHIZUKU, Engine.STANDARD)
            ControlPriority.AUTO_SMART -> when (action) {
                // Silent hardware toggles & raw shell work best with Shizuku or Root first
                is DeviceAction.ToggleWifi,
                is DeviceAction.ToggleBluetooth,
                is DeviceAction.RunShell -> listOf(Engine.SHIZUKU, Engine.ROOT, Engine.STANDARD)
                // Everything else (Calls, Apps, Contacts, Accessibility UI) uses Standard first with Shizuku/Root fallback
                else -> listOf(Engine.STANDARD, Engine.SHIZUKU, Engine.ROOT)
            }
        }.filter { it in enabled }
    }
}
