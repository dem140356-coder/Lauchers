package com.aura.launcher.ai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.MediaStore
import android.view.KeyEvent

/** Music, maps, camera and ringer commands. Whole-sentence matches only. */
object MoreSkills {
    private const val THING = "(?:gaana|gana|song|music|video)"

    fun handle(context: Context, q: String, isOwner: Boolean): String? {
        val audio = context.getSystemService(AudioManager::class.java)
        fun media(key: Int, reply: String): String {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            return reply
        }
        if (q.matches(Regex("$THING (roko|rok do|band karo|band kar do|pause( karo)?)|pause"))) return media(KeyEvent.KEYCODE_MEDIA_PAUSE, "Rok diya.")
        if (q.matches(Regex("$THING (chalao|chala do|resume( karo)?)|resume|play"))) return media(KeyEvent.KEYCODE_MEDIA_PLAY, "Chala diya.")
        if (q.matches(Regex("(agla|next) $THING( chalao| lagao)?|next"))) return media(KeyEvent.KEYCODE_MEDIA_NEXT, "Agla.")
        if (q.matches(Regex("(pichla|previous) $THING( chalao| lagao)?|previous"))) return media(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Pichla.")

        if (q.matches(Regex("(phone )?charg(e|ing) (ho raha|pe|par|pr) (hai|he)( kya)?"))) {
            val charging = context.getSystemService(BatteryManager::class.java).isCharging
            return if (charging) "Haan, charge ho raha hai." else "Nahi, charger nahi laga."
        }
        if (q.matches(Regex("(phone )?(vibrat(e|ion)|normal|ringing) (mode )?(lagao|laga do|karo|kar do|on karo)"))) {
            if (!isOwner) return "Ye sirf owner kar sakta hai."
            val vibrate = q.contains("vibrat")
            val ok = runCatching {
                audio.ringerMode = if (vibrate) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            }.isSuccess
            return if (!ok) "Phone ne mode badalne nahi diya." else if (vibrate) "Vibrate mode laga diya." else "Normal mode laga diya."
        }

        fun open(intent: Intent, reply: String): String {
            if (!isOwner) return "Ye sirf owner kar sakta hai."
            val ok = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            return if (ok) reply else "Is phone par ye nahi khul paya."
        }
        if (q.matches(Regex("(camera (kholo|chalao|open karo)|selfie( lo| lena hai)?|photo (lo|kheencho|khencho))"))) {
            return open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Camera khol raha hoon.")
        }
        Regex("(.+?) (?:ka |tak ka )?(?:raasta|rasta|route)( batao| dikhao| lagao)?|navigate to (.+)").matchEntire(q)?.let { m ->
            val place = m.groupValues[1].ifEmpty { m.groupValues[3] }
            return open(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place))), "$place ka raasta khol raha hoon.")
        }
        Regex("(?:youtube (?:pe|par|pr) (.+?) (?:chalao|lagao|search karo)|(.+?) (?:ka )?(?:gaana|gana|song) (?:chalao|lagao|sunao))").matchEntire(q)?.let { m ->
            val what = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val url = "https://www.youtube.com/results?search_query=" + Uri.encode(what)
            return open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "YouTube par $what dhoond diya.")
        }
        return null
    }
}
