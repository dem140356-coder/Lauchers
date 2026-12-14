package com.aura.launcher.ai

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper

/** Small features that answer instantly, without internet or AI. Returns null if not one of them. */
object InstantSkills {
    private val FIND = Regex("(tum |phone |mobile )?(kahan|kaha) (ho|hai)( tum| phone| mobile)?|(find|ring) (my )?phone|(phone|mobile) (dhundo|dhoondo)")
    private val ADD_NOTE = Regex("(?:note (?:likho|karo|kar lo)|note) (.+)")
    private val READ_NOTES = Regex("(mere )?notes? (sunao|batao|padho|dikhao)")
    private val CLEAR_NOTES = Regex("(mere |saare |sare )?notes? (delete|saaf|clear|mita)( karo| kar do| do)?")
    private val PERCENT = Regex("([\\d.]+) (?:ka|of) ([\\d.]+) ?(?:percent|%)|([\\d.]+) ?(?:percent|%) (?:of )?([\\d.]+)")
    private val MATH = Regex("(?:what is )?([\\d.]+) ?(\\+|-|\\*|x|×|/|plus|minus|into|times|multiply|divide(?:d by)?) ?([\\d.]+)(?: kitna (?:hota )?(?:hai|he))?")

    private var ringing = false

    fun handle(context: Context, text: String, isOwner: Boolean): String? {
        val q = text.trim().lowercase().trimEnd('?', '.', '!', '।').trim()
        alarmControl(context.applicationContext, q, isOwner)?.let { return it }
        MoreSkills.handle(context.applicationContext, q, isOwner)?.let { return it }
        if (FIND.matches(q)) { ring(context.applicationContext); return "Main yahan hoon!" }
        if (q.matches(Regex("(coin )?toss( karo)?"))) return if ((0..1).random() == 0) "Heads aaya." else "Tails aaya."
        if (q.matches(Regex("(dice|ludo dice)( roll| phenko)?( karo)?|roll (a )?dice"))) return "${(1..6).random()} aaya."

        PERCENT.matchEntire(q)?.let { m ->
            val g = m.groupValues
            // "500 ka 20 percent" and "20 percent of 500"
            val base = (g[1].ifEmpty { g[4] }).toDoubleOrNull() ?: return null
            val pct = (g[2].ifEmpty { g[3] }).toDoubleOrNull() ?: return null
            return "Jawab ${pretty(base * pct / 100)} hai."
        }
        MATH.matchEntire(q)?.let { m ->
            val a = m.groupValues[1].toDoubleOrNull() ?: return null
            val b = m.groupValues[3].toDoubleOrNull() ?: return null
            val r = when (m.groupValues[2]) {
                "+", "plus" -> a + b
                "-", "minus" -> a - b
                "*", "x", "×", "into", "times", "multiply" -> a * b
                else -> if (b == 0.0) return "Zero se divide nahi hota." else a / b
            }
            return "Jawab ${pretty(r)} hai."
        }

        val prefs = context.getSharedPreferences("aura_notes", Context.MODE_PRIVATE)
        val notes = prefs.getString("notes", "").orEmpty().lines().filter { it.isNotBlank() }
        if (READ_NOTES.matches(q) || CLEAR_NOTES.matches(q)) {
            // Private: only the verified owner may hear or erase notes.
            if (!isOwner) return "Notes sirf owner ke liye hain. App khol kar mic dabayein."
            if (CLEAR_NOTES.matches(q)) { prefs.edit().remove("notes").apply(); return "Saare notes delete ho gaye." }
            return if (notes.isEmpty()) "Koi note nahi hai."
            else notes.takeLast(10).mapIndexed { i, n -> "${i + 1}. $n" }.joinToString(". ")
        }
        ADD_NOTE.matchEntire(q)?.let { m ->
            val all = (notes + m.groupValues[1]).takeLast(50)
            prefs.edit().putString("notes", all.joinToString("\n")).apply()
            return "Note likh liya."
        }
        return null
    }

    /** "alarm hatao", "6 baje wala alarm band karo", "timer band karo", "alarm kitne baje ka hai". */
    private fun alarmControl(context: Context, q: String, isOwner: Boolean): String? {
        val isAlarm = q.contains("alarm") || q.contains("अलार्म")
        val isTimer = q.contains("timer") || q.contains("टाइमर")
        if (!isAlarm && !isTimer) return null
        if (Regex("\\b(kaise|search|google)\\b").containsMatchIn(q)) return null

        val stop = Regex("\\b(hata|hatao|hata do|band|delete|cancel|mita|mitao|off|roko|rok do|dismiss)\\b|हटा|बंद").containsMatchIn(q)
        if (!stop) {
            if (!isAlarm || !Regex("kitne baje|kaun ?sa|kab (ka|hai)|dikhao|batao").containsMatchIn(q)) return null
            if (Regex("lagao|laga do|set").containsMatchIn(q)) return null
            val next = context.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock
                ?: return "Abhi koi alarm nahi laga."
            val time = java.text.SimpleDateFormat("EEEE h:mm a", java.util.Locale.US).format(java.util.Date(next.triggerTime))
            return "Agla alarm $time ka hai."
        }
        if (!isOwner) return "Ye sirf owner kar sakta hai."

        if (isTimer && !isAlarm) {
            if (android.os.Build.VERSION.SDK_INT < 28 || !open(context, Intent(AlarmClock.ACTION_DISMISS_TIMER)))
                return "Timer yahan se band nahi ho paya. Clock app se band karein."
            return "Timer band karne ko clock app se kaha hai."
        }

        var t = q
        QuickAlarm.words.forEachIndexed { i, w -> t = t.replace(Regex("\\b$w (?=baje)"), "${i + 1} ") }
        val time = Regex("\\b(\\d{1,2})(?:[:.](\\d{2}))? ?(baje|am|pm)").find(t)
        val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM)
        val mode = when {
            Regex("\\b(saare|sare|sab|all)\\b").containsMatchIn(q) -> AlarmClock.ALARM_SEARCH_MODE_ALL
            time != null -> {
                intent.putExtra(AlarmClock.EXTRA_HOUR, time.groupValues[1].toInt())
                intent.putExtra(AlarmClock.EXTRA_MINUTES, time.groupValues[2].toIntOrNull() ?: 0)
                if (Regex("\\b(pm|shaam|sham|raat|dopahar)\\b").containsMatchIn(t)) intent.putExtra(AlarmClock.EXTRA_IS_PM, true)
                AlarmClock.ALARM_SEARCH_MODE_TIME
            }
            else -> AlarmClock.ALARM_SEARCH_MODE_NEXT
        }
        intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, mode)
        return if (open(context, intent)) "Alarm band karne ko clock app se kaha hai. Screen par check kar lein."
        else if (open(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))) "Alarm list khol di hai, wahan se hata dein."
        else "Clock app nahi khul payi."
    }

    private fun open(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    private fun pretty(d: Double): String =
        if (d % 1.0 == 0.0) d.toLong().toString() else "%.2f".format(java.util.Locale.US, d)

    /** Rings at full alarm volume and blinks the torch for 10 seconds, even on silent. */
    private fun ring(context: Context) {
        if (ringing) return
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            val tone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                ?: return
            ringing = true
            val oldVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
            tone.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            tone.play()

            val camera = context.getSystemService(CameraManager::class.java)
            val flash = runCatching {
                camera.cameraIdList.firstOrNull {
                    camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }.getOrNull()
            val handler = Handler(Looper.getMainLooper())
            var step = 0
            handler.post(object : Runnable {
                override fun run() {
                    val done = step >= 20
                    if (flash != null) runCatching { camera.setTorchMode(flash, !done && step % 2 == 0) }
                    if (done) {
                        runCatching { tone.stop() }
                        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) }
                        ringing = false
                    } else {
                        step++
                        handler.postDelayed(this, 500L)
                    }
                }
            })
        }.onFailure { ringing = false }
    }
}
