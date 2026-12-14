package com.aura.launcher.voice

import android.os.Handler
import android.os.Looper

/**
 * One microphone, two users (the screen's tap-to-speak and the background wake word).
 * Without this both open a SpeechRecognizer at once and Android answers "error 8" (recognizer busy).
 */
object MicArbiter {
    /** Set by the background service: drop the microphone right now. */
    @Volatile var releaseBackground: (() -> Unit)? = null

    /** True while the app itself is speaking, so the wake word listener does not hear our own voice. */
    @Volatile var appSpeaking: Boolean = false

    private val main = Handler(Looper.getMainLooper())

    /** Frees the background recognizer and runs [then] once Android has had time to let go of the mic. */
    fun claimForForeground(then: () -> Unit) {
        main.post {
            releaseBackground?.invoke()
            main.postDelayed(then, 350L)
        }
    }
}
