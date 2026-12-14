package com.aura.launcher.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Silences the system "ding" that SpeechRecognizer plays when listening starts/stops.
 *
 * Streams are muted only for short windows around those beeps and ALWAYS auto-restored by a
 * timer, so the phone can never stay muted. Music is left alone while something is playing
 * (this also protects our own TextToSpeech, which plays on the music stream).
 */
class BeepGuard(context: Context) {

    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val mutedByUs = mutableSetOf<Int>()
    private val restore = Runnable { unmuteNow() }

    fun muteFor(durationMs: Long) {
        val am = audio ?: return
        val streams = buildList {
            add(AudioManager.STREAM_NOTIFICATION)
            add(AudioManager.STREAM_SYSTEM)
            if (!am.isMusicActive) add(AudioManager.STREAM_MUSIC)
        }
        for (stream in streams) {
            if (stream in mutedByUs) continue
            runCatching {
                if (!am.isStreamMute(stream)) {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                    mutedByUs.add(stream)
                }
            }
        }
        handler.removeCallbacks(restore)
        handler.postDelayed(restore, durationMs)
    }

    fun unmuteNow() {
        handler.removeCallbacks(restore)
        val am = audio ?: return
        for (stream in mutedByUs.toList()) {
            runCatching { am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0) }
        }
        mutedByUs.clear()
    }
}
