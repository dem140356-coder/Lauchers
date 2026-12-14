package com.aura.launcher.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Always-on microphone listener that cuts speech into utterances with a simple adaptive voice-activity detector.
 * It uses AudioRecord directly (no SpeechRecognizer), so there is NO system beep.
 * While [paused] returns true the microphone is fully released (used while Aura is speaking or the app uses the mic).
 */
class WakeAudioListener(
    private val paused: () -> Boolean,
    private val onUtterance: (ShortArray) -> Unit
) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHUNK = 320 // 20 ms
        private const val PRE_ROLL_CHUNKS = 8
        private const val END_SILENCE_CHUNKS = 28 // ~560 ms of silence ends an utterance
        private const val MIN_VOICED_CHUNKS = 13 // ~260 (the name alone is short) ms of real speech
        private const val MAX_SAMPLES = SAMPLE_RATE * 9
    }

    @Volatile private var running = false
    private var thread: Thread? = null

    fun isRunning() = running && thread?.isAlive == true

    fun start() {
        if (isRunning()) return
        running = true
        thread = Thread({ loop() }, "AuraWakeAudio").also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        var recorder: AudioRecord? = null
        val chunk = ShortArray(CHUNK)
        val preRoll = ArrayDeque<ShortArray>()
        val utter = ShortArray(MAX_SAMPLES)
        var utterLen = 0
        var speaking = false
        var silence = 0
        var voiced = 0
        var noise = 0.008

        try {
            while (running) {
                if (paused()) {
                    recorder?.let { runCatching { it.stop() }; it.release() }
                    recorder = null
                    speaking = false; utterLen = 0; preRoll.clear()
                    Thread.sleep(250)
                    continue
                }
                if (recorder == null) {
                    val min = AudioRecord.getMinBufferSize(
                        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (min <= 0) { Thread.sleep(1500); continue }
                    val r = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min * 2, SAMPLE_RATE)
                    )
                    if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); Thread.sleep(2000); continue }
                    // Use the phone's own gain and noise filters where it has them.
                    runCatching { if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(r.audioSessionId)?.enabled = true }
                    runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(r.audioSessionId)?.enabled = true }
                    r.startRecording()
                    recorder = r
                }

                val read = recorder.read(chunk, 0, CHUNK)
                if (read < 0) {
                    runCatching { recorder?.stop() }
                    recorder?.release()
                    recorder = null
                    speaking = false; utterLen = 0; preRoll.clear()
                    Thread.sleep(1000)
                    continue
                }
                if (read == 0) { Thread.sleep(20); continue }

                var sum = 0.0
                for (i in 0 until read) { val s = chunk[i] / 32768.0; sum += s * s }
                val rms = sqrt(sum / read)
                val threshold = max(0.007, noise * 2.8) // low floor so a distant voice still counts

                if (!speaking) {
                    if (rms < threshold) noise = noise * 0.97 + rms * 0.03
                    preRoll.addLast(chunk.copyOf(read))
                    if (preRoll.size > PRE_ROLL_CHUNKS) preRoll.removeFirst()
                    if (rms >= threshold) {
                        speaking = true; silence = 0; voiced = 1; utterLen = 0
                        for (p in preRoll) {
                            System.arraycopy(p, 0, utter, utterLen, p.size); utterLen += p.size
                        }
                        preRoll.clear()
                    }
                } else {
                    if (utterLen + read <= MAX_SAMPLES) {
                        System.arraycopy(chunk, 0, utter, utterLen, read); utterLen += read
                    }
                    if (rms >= threshold) { voiced++; silence = 0 } else silence++
                    if (silence >= END_SILENCE_CHUNKS || utterLen + CHUNK > MAX_SAMPLES) {
                        if (voiced >= MIN_VOICED_CHUNKS) onUtterance(utter.copyOf(utterLen))
                        speaking = false; utterLen = 0; voiced = 0; silence = 0
                    }
                }
            }
        } catch (_: InterruptedException) {
            // stopping
        } catch (_: Exception) {
            running = false // the service watchdog starts a fresh listener
        } finally {
            recorder?.let { runCatching { it.stop() }; it.release() }
        }
    }
}

/** Wraps 16-bit mono PCM into a WAV container so it can be sent to a speech-to-text API. */
object WavUtil {
    /** Raises quiet speech to a normal level (at most 8x, so silence does not become noise). */
    fun boost(pcm: ShortArray): ShortArray {
        var peak = 1
        for (s in pcm) peak = max(peak, kotlin.math.abs(s.toInt()))
        val gain = (26000f / peak).coerceIn(1f, 8f)
        return ShortArray(pcm.size) { (pcm[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
    }

    fun pcmToWav(pcm: ShortArray, sampleRate: Int = WakeAudioListener.SAMPLE_RATE): ByteArray {
        val dataLen = pcm.size * 2
        val out = ByteArray(44 + dataLen)
        fun putInt(off: Int, v: Int) { for (i in 0..3) out[off + i] = (v shr (8 * i)).toByte() }
        fun putShort(off: Int, v: Int) { out[off] = v.toByte(); out[off + 1] = (v shr 8).toByte() }
        "RIFF".toByteArray().copyInto(out, 0)
        putInt(4, 36 + dataLen)
        "WAVEfmt ".toByteArray().copyInto(out, 8)
        putInt(16, 16); putShort(20, 1); putShort(22, 1)
        putInt(24, sampleRate); putInt(28, sampleRate * 2)
        putShort(32, 2); putShort(34, 16)
        "data".toByteArray().copyInto(out, 36)
        putInt(40, dataLen)
        for (i in pcm.indices) putShort(44 + i * 2, pcm[i].toInt())
        return out
    }
}
