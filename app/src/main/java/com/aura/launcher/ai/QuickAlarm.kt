package com.aura.launcher.ai

import com.aura.launcher.control.DeviceAction
import java.util.Calendar

/** "6 baje alarm lagao", "paanch baje ka alarm", "10 minute ka timer" -> phone action + spoken reply. */
object QuickAlarm {
    internal val words = listOf("ek", "do", "teen", "char", "paanch", "chhe", "saat", "aath", "nau", "das", "gyarah", "barah")

    fun parse(text: String): Pair<DeviceAction, String>? {
        var t = text.lowercase().replace("a.m", "am").replace("p.m", "pm")
        if (!Regex("\\b(alarm|timer)\\b").containsMatchIn(t)) return null
        // Cancelling, asking how, or searching is left to the AI.
        if (Regex("\\b(band|hatao|delete|cancel|kaise|search|net|google|mat)\\b").containsMatchIn(t)) return null
        words.forEachIndexed { i, w -> t = t.replace(Regex("\\b$w (?=baje|minute|min\\b|ghant|second)"), "${i + 1} ") }

        Regex("(\\d{1,3}) ?(second|sec|minute|min|ghant[ae]|hour)s?\\b").find(t)?.let {
            val n = it.groupValues[1].toInt()
            val unit = it.groupValues[2]
            val seconds = n * if (unit.startsWith("sec")) 1 else if (unit.startsWith("min")) 60 else 3600
            if (seconds !in 1..86_400) return null
            return DeviceAction.SetTimer(seconds, "Aura timer") to "$n $unit ka timer laga diya."
        }

        val m = Regex("\\b(\\d{1,2})(?:[:.](\\d{2}))? ?(baje|am|pm|\\b)").find(t) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        if (hour > 23 || minute > 59) return null
        val am = Regex("\\b(am|subah|savere|sawere|morning)\\b|\\dam\\b").containsMatchIn(t)
        val pm = Regex("\\b(pm|shaam|sham|raat|dopahar|evening|night)\\b|\\dpm\\b").containsMatchIn(t)
        if (hour in 1..12) {
            hour = when {
                // "raat 12" is midnight, "raat 2" is 2 AM.
                t.contains("raat") && (hour == 12 || hour < 4) -> hour % 12
                pm -> hour % 12 + 12
                am -> hour % 12
                else -> {
                    // Nothing said: take whichever comes next.
                    val now = Calendar.getInstance()
                    val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                    listOf(hour % 12, hour % 12 + 12).minByOrNull { (it * 60 + minute - nowMin + 1439) % 1440 }!!
                }
            }
        }
        val shown = "%d:%02d %s".format((hour + 11) % 12 + 1, minute, if (hour < 12) "AM" else "PM")
        return DeviceAction.SetAlarm(hour, minute) to "$shown ka alarm laga diya."
    }
}
