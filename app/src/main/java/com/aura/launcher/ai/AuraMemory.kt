package com.aura.launcher.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent brain storage (survives app restarts and reboots):
 *  - long-term facts about the user ("Bhai = Rahul", "mujhe chai pasand hai")
 *  - saved routines (named multi-step macros, e.g. "good morning")
 *  - the last conversation turns, so Aura keeps context
 */
class AuraMemory(context: Context) {

    companion object {
        private const val PREFS = "aura_memory"
        private const val KEY_FACTS = "facts"
        private const val KEY_ROUTINES = "routines"
        private const val KEY_TURNS = "turns"
        private const val MAX_FACTS = 60
        private const val MAX_ROUTINES = 25
        private const val MAX_STORED_TURNS = 16

        fun normalize(text: String): String =
            text.lowercase()
                .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------- Facts ----------------

    @Synchronized
    fun facts(): List<String> {
        val arr = runCatching { JSONArray(prefs.getString(KEY_FACTS, "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    /** Returns true if a new fact was stored. */
    @Synchronized
    fun remember(fact: String): Boolean {
        val clean = fact.trim().take(200)
        if (clean.isEmpty()) return false
        val current = facts().toMutableList()
        if (current.any { it.equals(clean, ignoreCase = true) }) return false
        current.add(clean)
        while (current.size > MAX_FACTS) current.removeAt(0)
        prefs.edit().putString(KEY_FACTS, JSONArray(current).toString()).apply()
        return true
    }

    /** Removes every fact containing [keyword]; returns how many were removed. */
    @Synchronized
    fun forget(keyword: String): Int {
        val key = keyword.trim().lowercase()
        if (key.isEmpty()) return 0
        val current = facts()
        val kept = current.filterNot { it.lowercase().contains(key) }
        if (kept.size != current.size) {
            prefs.edit().putString(KEY_FACTS, JSONArray(kept).toString()).apply()
        }
        return current.size - kept.size
    }

    // ---------------- Routines ----------------

    private fun routinesObject(): JSONObject =
        runCatching { JSONObject(prefs.getString(KEY_ROUTINES, "{}")) }.getOrDefault(JSONObject())

    @Synchronized
    fun routineNames(): List<String> = routinesObject().keys().asSequence().toList().sorted()

    @Synchronized
    fun getRoutine(name: String): JSONArray? = routinesObject().optJSONArray(normalize(name))

    @Synchronized
    fun saveRoutine(name: String, steps: JSONArray): Boolean {
        val key = normalize(name)
        if (key.isEmpty() || steps.length() == 0) return false
        val all = routinesObject()
        if (!all.has(key) && all.length() >= MAX_ROUTINES) return false
        all.put(key, steps)
        prefs.edit().putString(KEY_ROUTINES, all.toString()).apply()
        return true
    }

    @Synchronized
    fun deleteRoutine(name: String): Boolean {
        val key = normalize(name)
        val all = routinesObject()
        if (!all.has(key)) return false
        all.remove(key)
        prefs.edit().putString(KEY_ROUTINES, all.toString()).apply()
        return true
    }

    // ---------------- Conversation history ----------------

    @Synchronized
    fun loadTurns(): MutableList<Pair<String, String>> {
        val arr = runCatching { JSONArray(prefs.getString(KEY_TURNS, "[]")) }.getOrDefault(JSONArray())
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val role = o.optString("r")
            val text = o.optString("t")
            if ((role == "user" || role == "assistant") && text.isNotBlank()) out.add(role to text)
        }
        return out
    }

    @Synchronized
    fun saveTurns(turns: List<Pair<String, String>>) {
        val arr = JSONArray()
        turns.takeLast(MAX_STORED_TURNS).forEach { (role, text) ->
            arr.put(JSONObject().put("r", role).put("t", text.take(600)))
        }
        prefs.edit().putString(KEY_TURNS, arr.toString()).apply()
    }

    @Synchronized
    fun clearTurns() {
        prefs.edit().remove(KEY_TURNS).apply()
    }
}
