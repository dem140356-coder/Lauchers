package com.aura.launcher.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class AutomationRule(
    val id: Long,
    val trigger: String,   // battery_low | charger_connected | charger_disconnected | notification
    val value: String,     // battery level (e.g. "20") or notification keyword/app name; may be empty
    val command: String
)

/**
 * "Jab battery 20% se kam ho to saver on karo", "jab charger lage to ...", "jab WhatsApp par 'OTP' aaye to ...".
 * Rules live on the phone; AuraBackgroundService and the notification listener report events here.
 * The saved command is fixed text: notification contents are never put into a command (injection defence).
 */
class AutomationRules(context: Context) {
    companion object {
        val TRIGGERS = setOf("battery_low", "charger_connected", "charger_disconnected", "notification")
        private val lastFired = HashMap<Long, Long>()
        private const val COOLDOWN_MS = 60_000L
    }

    private val prefs = context.getSharedPreferences("aura_automations", Context.MODE_PRIVATE)

    fun list(): List<AutomationRule> {
        val arr = runCatching { JSONArray(prefs.getString("rules", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map {
            AutomationRule(it.optLong("id"), it.optString("t"), it.optString("v"), it.optString("c"))
        }
    }

    private fun save(l: List<AutomationRule>) {
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.trigger).put("v", it.value).put("c", it.command)) }
        prefs.edit().putString("rules", arr.toString()).apply()
    }

    fun add(trigger: String, value: String, command: String): AutomationRule? {
        if (trigger !in TRIGGERS || command.isBlank()) return null
        val r = AutomationRule(System.currentTimeMillis(), trigger, value.trim(), command.trim())
        save(list() + r)
        return r
    }

    fun remove(keyword: String): Int {
        val k = keyword.lowercase().trim()
        val keep = list().filterNot { k.isEmpty() || it.command.lowercase().contains(k) || it.value.lowercase().contains(k) || it.trigger.contains(k) }
        val n = list().size - keep.size
        save(keep)
        return n
    }

    fun describe(r: AutomationRule): String = when (r.trigger) {
        "battery_low" -> "battery ${r.value.ifBlank { "20" }}% se kam ho"
        "charger_connected" -> "charger lage"
        "charger_disconnected" -> "charger hate"
        else -> "notification me '${r.value}' aaye"
    } + " -> ${r.command}"

    /** Commands to run for this event (respects a 60 s cooldown per rule so nothing loops). */
    fun due(trigger: String, matches: (AutomationRule) -> Boolean): List<AutomationRule> {
        val now = System.currentTimeMillis()
        return list().filter { it.trigger == trigger && matches(it) }.filter { r ->
            val last = synchronized(lastFired) { lastFired[r.id] ?: 0L }
            if (now - last < COOLDOWN_MS) false else { synchronized(lastFired) { lastFired[r.id] = now }; true }
        }
    }
}
