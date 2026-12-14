package com.aura.launcher.control

sealed class DeviceAction {
    data class CallContact(val query: String) : DeviceAction()
    data class DialNumber(val number: String) : DeviceAction()
    data class OpenApp(val appName: String) : DeviceAction()
    data class TapText(val text: String) : DeviceAction()
    data class TapCoords(val x: Float, val y: Float) : DeviceAction()
    data class TypeText(val text: String) : DeviceAction()
    data class Scroll(val down: Boolean) : DeviceAction()
    data class SystemAction(val name: String) : DeviceAction() // back, home, recents, screenshot, lock, notifications, power
    data class ToggleFlashlight(val enable: Boolean?) : DeviceAction() // null = toggle
    data class SetVolume(val direction: String) : DeviceAction() // up, down, mute, max
    data class ToggleWifi(val enable: Boolean) : DeviceAction()
    data class ToggleBluetooth(val enable: Boolean) : DeviceAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "Aura Alarm") : DeviceAction()
    data class SetTimer(val seconds: Int, val label: String = "Aura Reminder") : DeviceAction()
    data class OpenUrl(val url: String) : DeviceAction()
    data class SearchWebIntent(val query: String) : DeviceAction()
    data class PlayYouTube(val query: String) : DeviceAction()
    data class SendWhatsApp(val contactOrPhone: String, val message: String) : DeviceAction()
    data class RunShell(val command: String) : DeviceAction()
    data class UninstallApp(val appName: String) : DeviceAction() // "" = the app used last
    data class OpenSettings(val page: String) : DeviceAction()
    data class MediaKey(val key: String) : DeviceAction() // play, pause, next, previous
    data object BatteryInfo : DeviceAction()
    data object ReadScreen : DeviceAction()
    data object ReadNotifications : DeviceAction()
}

data class ActionResult(
    val success: Boolean,
    val message: String,
    val engineUsed: String,
    val data: String? = null
)

data class ControlEnginesStatus(
    val accessibilityReady: Boolean,
    val deviceAdminActive: Boolean,
    val contactsPermission: Boolean,
    val callPermission: Boolean,
    val notificationListenerReady: Boolean,
    val shizukuInstalled: Boolean,
    val shizukuRunning: Boolean,
    val shizukuPermissionGranted: Boolean,
    val shizukuServiceBound: Boolean,
    val rootAvailable: Boolean
)
