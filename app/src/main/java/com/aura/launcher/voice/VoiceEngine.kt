package com.aura.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.os.Handler
import android.os.Looper
import com.aura.launcher.model.AuraConfig

/**
 * Handles hands-free speech recognition (Hindi/English/Hinglish friendly) and natural Text-To-Speech.
 */
class VoiceEngine(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var voice: HumanVoice? = null
    private val beepGuard = BeepGuard(context)
    private val main = Handler(Looper.getMainLooper())
    /** Bumped on every start/stop so callbacks and retries of an old session are ignored. */
    private var session = 0

    fun initTts(onSpeakingStateChanged: (Boolean) -> Unit) {
        if (voice == null) voice = HumanVoice(context, onSpeakingStateChanged)
    }

    fun speak(text: String, config: AuraConfig) {
        voice?.speak(text, config)
    }

    fun stopSpeaking() {
        voice?.stop()
    }

    fun startListening(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition service is not available on this device.")
            return
        }
        stopListening()
        val id = session
        MicArbiter.claimForForeground { if (id == session) begin(id, 0, onPartial, onResult, onError) }
    }

    private fun begin(
        id: Int,
        attempt: Int,
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        destroyRecognizer()
        val recognizer = runCatching { Recognizers.create(context) }.getOrNull()
        if (recognizer == null) {
            onError("Mic start nahi ho paya.")
            return
        }
        speechRecognizer = recognizer
        beepGuard.muteFor(1500L)

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { beepGuard.muteFor(300L) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { beepGuard.muteFor(900L) }

            override fun onError(error: Int) {
                if (id != session) return
                beepGuard.muteFor(900L)
                Recognizers.onFailure(context, error)
                // 5 client, 8 busy, 10 too many requests, 11 service disconnected: all temporary.
                if ((error in intArrayOf(5, 8, 10, 11, 12, 13) || (error == 2 && !Recognizers.isOnline(context))) && attempt < 6) {
                    destroyRecognizer()
                    main.postDelayed({
                        if (id == session) begin(id, attempt + 1, onPartial, onResult, onError)
                    }, 350L)
                    return
                }
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Samajh nahi aaya, dobara boliye."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Awaaz sunai nahi di."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission chahiye."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice network error."
                    8 -> "Mic kisi aur app ke paas hai. Use band karke dobara tap karo."
                    5, 12, 13 -> "Offline voice pack nahi mila. Internet on karke Google voice typing me offline Hindi/English download karein."
                    else -> "Voice error ($error)"
                }
                destroyRecognizer()
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                if (id != session) return
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                destroyRecognizer()
                if (spoken.isNotEmpty()) onResult(spoken) else onError("Kuch sunai nahi diya.")
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (id != session) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim()
                if (!partial.isNullOrEmpty()) onPartial(partial)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer.startListening(Recognizers.preferOfflineIfNeeded(context, intent)) }.onFailure { onError("Mic start nahi ho paya.") }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun stopListening() {
        session++
        destroyRecognizer()
    }

    fun release() {
        stopListening()
        beepGuard.unmuteNow()
        voice?.release()
        voice = null
    }
}
