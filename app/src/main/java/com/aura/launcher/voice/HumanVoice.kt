package com.aura.launcher.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import com.aura.launcher.model.AiProvider
import com.aura.launcher.model.AuraConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Speaks like a person: Gemini's neural voice when a Gemini key is set, otherwise the best Indian
 * voice installed on the phone, read sentence by sentence with natural pauses.
 */
class HumanVoice(
    private val context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {}
) {
    private val scope = CoroutineScope(Job() + Dispatchers.Main)
    private var job: Job? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var lastUtterance = ""
    @Volatile private var deviceDone = true
    private var track: AudioTrack? = null
    @Volatile private var lastError = ""

    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            val engine = tts ?: return@TextToSpeech
            val res = engine.setLanguage(Locale("en", "IN"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            } else {
                pickBestVoice(engine)
            }
            engine.setSpeechRate(0.98f)
            engine.setPitch(1.0f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == lastUtterance) deviceDone = true }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { deviceDone = true }
            })
            ttsReady = true
        }
    }

    private fun pickBestVoice(engine: TextToSpeech) {
        runCatching {
            val best: Voice? = engine.voices
                ?.filter { it.locale.country == "IN" && it.locale.language in listOf("en", "hi") }
                ?.filter { !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                // English-India reads Roman Hinglish best; then the highest quality one.
                ?.maxByOrNull { (if (it.locale.language == "en") 10_000 else 0) + it.quality }
            if (best != null) engine.voice = best
        }
    }

    fun speak(text: String, config: AuraConfig) {
        val clean = text
            .replace(Regex("https?://\\S+"), " ")
            .replace(Regex("[•\\-*`#_]"), " ")
            .replace(Regex("[\\p{So}\\p{Cs}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(600)
        stop()
        if (clean.isEmpty()) return
        job = scope.launch {
            setSpeaking(true)
            val self = coroutineContext[Job]
            try {
                if (config.aiProvider == AiProvider.GEMINI && config.apiKey.isNotBlank()) {
                    // Gemini voice only: saved audio first (instant, offline), then live. Never the robotic voice.
                    lastError = if (Recognizers.isOnline(context)) "" else "internet band hai"
                    val played = withContext(Dispatchers.IO) {
                        playCached(clean) || (Recognizers.isOnline(context) && streamNeural(clean, config.apiKey.trim()))
                    }
                    ensureActive()
                    if (!played) showInstead(clean)
                } else {
                    speakOnDevice(clean)
                }
            } finally {
                // A newer sentence may already have taken over; only the latest one reports "finished".
                if (job === self) setSpeaking(false)
            }
        }
    }

    private fun setSpeaking(value: Boolean) {
        MicArbiter.appSpeaking = value
        onSpeakingChanged(value)
    }

    /**
     * Plays Gemini's voice while it is still downloading (24 kHz 16-bit mono PCM).
     * false = nothing was played, so the phone's own voice should be used.
     */
    private suspend fun streamNeural(text: String, apiKey: String): Boolean {
        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", "Kore")))))
            .toString()
        val rate = 24_000
        var t: AudioTrack? = null
        var bytes = 0L
        val copy = java.io.ByteArrayOutputStream()
        try {
            for (model in listOf(workingModel) + TTS_MODELS.filter { it != workingModel }) {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse")
                    .header("x-goog-api-key", apiKey)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                val code = http.newCall(req).execute().use { resp ->
                    val src = resp.body?.source()
                    if (resp.isSuccessful && src != null) {
                        while (true) {
                            val line = src.readUtf8Line() ?: break
                            coroutineContext.ensureActive()
                            if (!line.startsWith("data:")) continue
                            val data = JSONObject(line.substring(5)).optJSONArray("candidates")
                                ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                                ?.optJSONObject(0)?.optJSONObject("inlineData")?.optString("data")
                            if (data.isNullOrEmpty()) continue
                            var pcm = Base64.decode(data, Base64.DEFAULT)
                            if (pcm.size > 44 && String(pcm, 0, 4) == "RIFF") pcm = pcm.copyOfRange(44, pcm.size)
                            val out = t ?: newTrack(rate).also { t = it; track = it; it.play() }
                            out.write(pcm, 0, pcm.size)
                            copy.write(pcm)
                            bytes += pcm.size
                        }
                    }
                    resp.code
                }
                if (bytes > 0) { workingModel = model; break }
                lastError = if (code == 429) "Gemini voice ki limit khatam (429)" else "Gemini voice error $code"
                if (code == 401 || code == 403) return false // wrong key: other models will fail too
            }
            val out = t ?: return false
            // Silence at the end pushes very short replies out of the buffer.
            val pad = ByteArray(rate)
            out.write(pad, 0, pad.size)
            val frames = bytes / 2
            var waited = 0L
            while (out.playbackHeadPosition < frames && waited < 60_000L) { delay(60); waited += 60 }
            if (text.length <= 200) runCatching { saveVoice(text, copy.toByteArray()) }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            lastError = "network ka masla"
            return bytes > 0 // network dropped half-way: do not repeat the whole sentence
        } finally {
            t?.let { runCatching { it.release() } }
            if (track === t) track = null
        }
    }

    private fun voiceFile(text: String): java.io.File {
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest("Kore|$text".toByteArray())
        return java.io.File(java.io.File(context.filesDir, "gemini_voice"), hash.joinToString("") { "%02x".format(it) })
    }

    private fun saveVoice(text: String, pcm: ByteArray) {
        val file = voiceFile(text)
        file.parentFile?.mkdirs()
        file.parentFile?.listFiles()?.sortedBy { it.lastModified() }?.dropLast(150)?.forEach { it.delete() }
        file.writeBytes(pcm)
    }

    private suspend fun playCached(text: String): Boolean {
        val file = voiceFile(text)
        if (!file.exists()) return false
        val pcm = file.readBytes()
        val out = newTrack(24_000)
        track = out
        try {
            out.play()
            out.write(pcm, 0, pcm.size)
            val pad = ByteArray(24_000)
            out.write(pad, 0, pad.size)
            var waited = 0L
            while (out.playbackHeadPosition < pcm.size / 2 && waited < 30_000L) { delay(60); waited += 60 }
        } finally {
            runCatching { out.release() }
            if (track === out) track = null
        }
        return true
    }

    /** Gemini voice not available: a soft beep and the reply on screen, with the reason. */
    private suspend fun showInstead(text: String) {
        android.widget.Toast.makeText(
            context.applicationContext, "$text\n($lastError)", android.widget.Toast.LENGTH_LONG
        ).show()
        runCatching {
            val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 60)
            tone.startTone(android.media.ToneGenerator.TONE_PROP_ACK)
            delay(250)
            tone.release()
        }
    }

    private fun newTrack(rate: Int): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder()
            .setSampleRate(rate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(rate) // half a second
        .build()

    private suspend fun speakOnDevice(text: String) {
        var waited = 0
        while (!ttsReady && waited < 2000) { delay(100); waited += 100 }
        val engine = tts ?: return
        if (!ttsReady) return
        val sentences = text.split(Regex("(?<=[.!?।])\\s+")).filter { it.isNotBlank() }
        deviceDone = false
        val stamp = System.currentTimeMillis()
        lastUtterance = "aura_${stamp}_${sentences.lastIndex}"
        sentences.forEachIndexed { i, s ->
            engine.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "aura_${stamp}_$i")
            if (i < sentences.lastIndex) engine.playSilentUtterance(220L, TextToSpeech.QUEUE_ADD, "gap_${stamp}_$i")
        }
        var total = 0L
        while (!deviceDone && total < 60_000L) { delay(100); total += 100 }
    }

    fun stop() {
        val old = job
        job = null
        old?.cancel()
        runCatching { tts?.stop() }
        runCatching { track?.pause(); track?.flush() }
        if (old?.isActive == true) setSpeaking(false)
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    companion object {
        private val TTS_MODELS = listOf("gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
        @Volatile private var workingModel = TTS_MODELS.first()
    }
}
