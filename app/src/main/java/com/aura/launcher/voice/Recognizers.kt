package com.aura.launcher.voice

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Picks the phone's offline recognizer when there is no internet. */
object Recognizers {
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Phones differ: one has only the on-device engine, another only the Google app, and the offline
     * language may be English or Hindi. On a setup error we move to the next combination.
     */
    private data class Setup(val onDevice: Boolean, val language: String?)

    private val setups = listOf(
        Setup(true, "en-IN"), Setup(true, "hi-IN"), Setup(true, null),
        Setup(false, "en-IN"), Setup(false, "hi-IN"), Setup(false, null)
    )

    @Volatile private var index = 0
    private var downloadAsked = false

    fun onFailure(context: Context, error: Int) {
        // 5 client, 11 disconnected, 12 language not supported, 13 language not downloaded, 2 network
        if (error in intArrayOf(5, 11, 12, 13) || (error == 2 && !isOnline(context))) index = (index + 1) % setups.size
    }

    fun create(context: Context): SpeechRecognizer {
        val online = isOnline(context)
        if (online) askOfflineDownload(context)
        return if (!online && setups[index].onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
    }

    /** While internet is on, ask Android once to fetch the offline speech pack (Android 13+). */
    private fun askOfflineDownload(context: Context) {
        if (downloadAsked || Build.VERSION.SDK_INT < 33) return
        downloadAsked = true
        runCatching {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            r.triggerModelDownload(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            )
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { r.destroy() } }, 5000L)
        }
    }

    fun preferOfflineIfNeeded(context: Context, intent: Intent): Intent = intent.apply {
        if (!isOnline(context)) {
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            val language = setups[index].language
            if (language == null) removeExtra(RecognizerIntent.EXTRA_LANGUAGE)
            else putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        }
    }
}
