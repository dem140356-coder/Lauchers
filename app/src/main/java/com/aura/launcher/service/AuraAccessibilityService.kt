package com.aura.launcher.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Human-like UI automation bridge: reads on-screen elements, taps buttons by label or coordinates,
 * types text into active fields, scrolls, and triggers system navigation actions.
 */
class AuraAccessibilityService : AccessibilityService() {

    companion object {
        private val _instance = MutableStateFlow<AuraAccessibilityService?>(null)
        val instance: StateFlow<AuraAccessibilityService?> = _instance.asStateFlow()

        fun isRunning(): Boolean = _instance.value != null

        /** Last app the user was in (not Aura, not system UI). This is what "ye app" means. */
        @Volatile var lastExternalPackage: String = ""
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen tree is queried on demand; here we only remember which app is in front.
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Keyboards, dialogs and the current launcher are not "apps" for this purpose.
        if (pkg == packageName || packageManager.getLaunchIntentForPackage(pkg) == null) return
        lastExternalPackage = pkg
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (_instance.value === this) {
            _instance.value = null
        }
        super.onDestroy()
    }

    fun dumpScreenSummary(maxItems: Int = 45): String {
        val root = rootInActiveWindow ?: return "No active window visible."
        val pkg = root.packageName?.toString().orEmpty()
        val lines = mutableListOf<String>()
        collectNodeLines(root, lines, maxItems)
        return buildString {
            appendLine("Active App: $pkg")
            if (lines.isEmpty()) {
                appendLine("(No readable UI nodes)")
            } else {
                lines.forEach { appendLine(it) }
            }
        }
    }

    private fun collectNodeLines(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        maxItems: Int
    ) {
        if (node == null || out.size >= maxItems) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val label = text.ifEmpty { desc }
        val isInteractive = node.isClickable || node.isEditable || node.isScrollable

        if (label.isNotEmpty() || isInteractive) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val tags = buildList {
                if (node.isClickable) add("tap")
                if (node.isEditable) add("input")
                if (node.isScrollable) add("scroll")
            }.joinToString(",")
            val displayLabel = label.take(60).ifEmpty { node.className?.toString()?.substringAfterLast('.') ?: "View" }
            out.add("- [$displayLabel] ($tags) @(${rect.centerX()},${rect.centerY()})")
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxItems) break
            collectNodeLines(node.getChild(i), out, maxItems)
        }
    }

    fun tapByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findNodeByText(root, query.trim().lowercase()) ?: return false
        var clickable: AccessibilityNodeInfo? = target
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        val rect = Rect()
        target.getBoundsInScreen(rect)
        return tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat())
    }

    private fun findNodeByText(node: AccessibilityNodeInfo?, lowerQuery: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (text == lowerQuery || desc == lowerQuery || text.contains(lowerQuery) || desc.contains(lowerQuery)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val match = findNodeByText(node.getChild(i), lowerQuery)
            if (match != null) return match
        }
        return null
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 320): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun scrollDirection(down: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val top = metrics.heightPixels * 0.25f
        val bottom = metrics.heightPixels * 0.78f
        return if (down) {
            swipe(cx, bottom, cx, top)
        } else {
            swipe(cx, top, cx, bottom)
        }
    }

    fun inputText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root) ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            findEditableNode(node.getChild(i))?.let { return it }
        }
        if (node.isEditable) return node
        return null
    }

    fun performSystemAction(actionName: String): Boolean {
        val action = when (actionName.lowercase().trim()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents", "recent" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power" -> GLOBAL_ACTION_POWER_DIALOG
            "lock" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            else -> return false
        }
        return performGlobalAction(action)
    }
}
