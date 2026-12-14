package com.aura.launcher.ai

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.aura.launcher.service.AuraBackgroundService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ScheduledTask(val id: Long, val atMillis: Long, val command: String, val repeat: String = "")

/**
 * "Instagram kholkar 6 baje ye post kar dena": the command is stored with its time, an alarm wakes Aura
 * at that moment and the normal agent brain then carries the command out on its own.
 * Tasks survive reboot (BootReceiver calls [rescheduleAll]).
 */
class TaskScheduler(private val context: Context) {
    private val prefs = context.getSharedPreferences("aura_scheduled_tasks", Context.MODE_PRIVATE)

    private fun load(): MutableList<ScheduledTask> {
        val arr = runCatching { JSONArray(prefs.getString("tasks", "[]")) }.getOrDefault(JSONArray())
        val out = mutableListOf<ScheduledTask>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(ScheduledTask(o.optLong("id"), o.optLong("at"), o.optString("cmd"), o.optString("rep")))
        }
        return out
    }

    private fun save(list: List<ScheduledTask>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("at", it.atMillis).put("cmd", it.command).put("rep", it.repeat)) }
        prefs.edit().putString("tasks", arr.toString()).apply()
    }

    fun list(): List<ScheduledTask> = load().sortedBy { it.atMillis }

    fun get(id: Long): ScheduledTask? = load().firstOrNull { it.id == id }

    /** [hour]/[minute] = next occurrence of that clock time (today, or tomorrow if already passed). */
    fun scheduleAtClock(command: String, hour: Int, minute: Int, daysAhead: Int = 0, repeat: String = ""): ScheduledTask {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23)); set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, daysAhead.coerceAtLeast(0))
        }
        if (cal.timeInMillis <= System.currentTimeMillis() + 5_000L) cal.add(Calendar.DAY_OF_YEAR, 1)
        return schedule(command, cal.timeInMillis, repeat)
    }

    fun scheduleAfterMinutes(command: String, minutes: Double): ScheduledTask =
        schedule(command, System.currentTimeMillis() + (minutes * 60_000).toLong().coerceAtLeast(10_000L))

    private fun schedule(command: String, at: Long, repeat: String = ""): ScheduledTask {
        val task = ScheduledTask(System.currentTimeMillis(), at, command.trim(), repeat)
        save(load().apply { add(task) })
        arm(task)
        return task
    }

    fun cancel(id: Long): Boolean {
        val list = load()
        val t = list.firstOrNull { it.id == id } ?: return false
        disarm(t)
        save(list.filter { it.id != id })
        return true
    }

    fun cancelMatching(keyword: String): Int {
        val k = keyword.lowercase().trim()
        val hits = load().filter { k.isEmpty() || it.command.lowercase().contains(k) }
        hits.forEach { cancel(it.id) }
        return hits.size
    }

    /** One-shot tasks are removed; repeating ones ("daily" / "weekdays") move to their next slot. */
    fun completed(id: Long) {
        val list = load()
        val t = list.firstOrNull { it.id == id } ?: return
        if (t.repeat.isEmpty()) {
            save(list.filter { it.id != id })
            return
        }
        val cal = Calendar.getInstance().apply { timeInMillis = t.atMillis }
        do {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val skip = t.repeat == "weekdays" && (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY)
        } while (skip || cal.timeInMillis <= System.currentTimeMillis())
        val next = t.copy(atMillis = cal.timeInMillis)
        save(list.map { if (it.id == id) next else it })
        arm(next)
    }

    fun rescheduleAll() {
        val now = System.currentTimeMillis()
        load().forEach { t ->
            // Missed while the phone was off: run it shortly after boot instead of silently dropping it.
            arm(if (t.atMillis < now) t.copy(atMillis = now + 20_000L) else t)
        }
    }

    fun describe(t: ScheduledTask): String =
        SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date(t.atMillis)) +
            when (t.repeat) { "daily" -> " (roz)"; "weekdays" -> " (Mon-Fri)"; else -> "" }

    private fun pending(t: ScheduledTask): PendingIntent {
        val intent = Intent(context, AuraBackgroundService::class.java).apply {
            action = AuraBackgroundService.ACTION_RUN_TASK
            putExtra(AuraBackgroundService.EXTRA_TASK_ID, t.id)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val req = (t.id % Int.MAX_VALUE).toInt()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, req, intent, flags)
        } else {
            PendingIntent.getService(context, req, intent, flags)
        }
    }

    private fun arm(t: ScheduledTask) {
        runCatching {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = pending(t)
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.atMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.atMillis, pi)
        }
    }

    private fun disarm(t: ScheduledTask) {
        runCatching {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(t))
        }
    }
}
