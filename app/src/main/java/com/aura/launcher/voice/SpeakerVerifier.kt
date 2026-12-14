package com.aura.launcher.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class VoiceVerifyResult(
    val matched: Boolean,
    val similarity: Float,
    val message: String
)

/**
 * On-device acoustic speaker verification engine ("Sirf meri awaaz pehchane").
 * Records raw 16kHz PCM audio via AudioRecord, extracts a 20D spectral + pitch voiceprint,
 * and verifies incoming speakers via L2-normalized Cosine Similarity.
 */
class SpeakerVerifier {

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SIZE = 256
        private const val HOP_SIZE = 128
        private const val NUM_BANDS = 16
        private const val FEATURE_DIM = 20

        fun serializeVector(vec: FloatArray): String =
            vec.joinToString(",") { "%.5f".format(it) }

        fun parseVector(csv: String): FloatArray? {
            if (csv.isBlank()) return null
            val parts = csv.split(",").mapNotNull { it.trim().toFloatOrNull() }
            return if (parts.size == FEATURE_DIM) parts.toFloatArray() else null
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun recordVoiceprint(durationMs: Long = 2200L): Result<FloatArray> = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            return@withContext Result.failure(IllegalStateException("AudioRecord buffer unavailable"))
        }

        val totalSamples = ((SAMPLE_RATE * durationMs) / 1000L).toInt()
        val bufferSize = max(minBuf * 2, SAMPLE_RATE)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext Result.failure(IllegalStateException("Microphone initialization failed"))
        }

        val samples = ShortArray(totalSamples)
        var offset = 0

        try {
            recorder.startRecording()
            while (offset < totalSamples) {
                val read = recorder.read(samples, offset, min(1024, totalSamples - offset))
                if (read <= 0) break
                offset += read
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }

        val actual = samples.copyOf(offset)
        val embedding = extractEmbedding(actual)
            ?: return@withContext Result.failure(IllegalStateException("Awaaz clear nahi aayi. Thoda zor se bolein."))

        Result.success(embedding)
    }

    suspend fun verifySpeaker(
        enrolledCsv: String,
        threshold: Float = 0.85f,
        durationMs: Long = 1500L
    ): VoiceVerifyResult {
        val enrolled = parseVector(enrolledCsv)
            ?: return VoiceVerifyResult(false, 0f, "Owner voiceprint enrolled nahi hai.")

        val sampleResult = recordVoiceprint(durationMs)
        val current = sampleResult.getOrElse { err ->
            return VoiceVerifyResult(false, 0f, err.message ?: "Voice capture failed")
        }

        val sim = cosineSimilarity(enrolled, current)
        val ok = sim >= threshold
        val pct = (sim * 100).toInt().coerceIn(0, 100)
        val msg = if (ok) {
            "Owner voice verified ($pct% match)"
        } else {
            "Voice rejected ($pct% match — sirf Owner ki awaaz allowed hai)"
        }
        return VoiceVerifyResult(ok, sim, msg)
    }

    fun extractEmbedding(pcm: ShortArray): FloatArray? {
        if (pcm.size < FRAME_SIZE * 4) return null

        val floatSignal = FloatArray(pcm.size) { pcm[it] / 32768f }
        val sumVec = FloatArray(FEATURE_DIM)
        var voicedFrames = 0

        // Precompute Hamming window
        val window = FloatArray(FRAME_SIZE) { i ->
            (0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1))).toFloat()
        }

        // Band bin boundaries across 128 positive spectrum bins (0..8000 Hz)
        val binBounds = IntArray(NUM_BANDS + 1) { b ->
            val frac = b.toDouble() / NUM_BANDS
            (1 + (126 * frac * frac)).toInt().coerceIn(1, 127)
        }

        var pos = 0
        while (pos + FRAME_SIZE <= floatSignal.size) {
            val frame = FloatArray(FRAME_SIZE)
            var energy = 0.0
            var zcr = 0
            for (i in 0 until FRAME_SIZE) {
                val s = floatSignal[pos + i]
                energy += s * s
                frame[i] = s * window[i]
                if (i > 0 && ((floatSignal[pos + i] >= 0f) != (floatSignal[pos + i - 1] >= 0f))) {
                    zcr++
                }
            }

            val rms = sqrt(energy / FRAME_SIZE)
            if (rms > 0.015) { // Voiced/active speech frame only
                voicedFrames++
                val mag = computeHalfSpectrum(frame)

                val bandLog = FloatArray(NUM_BANDS)
                var totalSpec = 0.0
                var weightedFreq = 0.0
                for (b in 0 until NUM_BANDS) {
                    val startBin = binBounds[b]
                    val endBin = max(startBin + 1, binBounds[b + 1])
                    var bandEnergy = 1e-6
                    for (k in startBin until endBin) {
                        bandEnergy += mag[k]
                        totalSpec += mag[k]
                        weightedFreq += k * mag[k]
                    }
                    bandLog[b] = ln(bandEnergy).toFloat()
                }

                // Mean-normalize log band energies (makes embedding invariant to mic volume)
                val meanLog = bandLog.average().toFloat()
                for (b in 0 until NUM_BANDS) {
                    sumVec[b] += (bandLog[b] - meanLog)
                }

                // Spectral centroid (16), ZCR (17), Roll-off proxy (18), Pitch lag proxy (19)
                val centroid = if (totalSpec > 0) (weightedFreq / (totalSpec * 128.0)).toFloat() else 0f
                val zcrNorm = zcr.toFloat() / FRAME_SIZE
                val rolloff = computeRolloff(mag, totalSpec)
                val pitchProxy = computePitchProxy(floatSignal, pos, FRAME_SIZE)

                sumVec[16] += centroid
                sumVec[17] += zcrNorm
                sumVec[18] += rolloff
                sumVec[19] += pitchProxy
            }
            pos += HOP_SIZE
        }

        if (voicedFrames < 6) return null

        val avg = FloatArray(FEATURE_DIM) { sumVec[it] / voicedFrames }
        return l2Normalize(avg)
    }

    private fun computeHalfSpectrum(frame: FloatArray): DoubleArray {
        val n = frame.size
        val half = n / 2
        val mag = DoubleArray(half)
        for (k in 1 until half) {
            var re = 0.0
            var im = 0.0
            val angleStep = 2.0 * PI * k / n
            for (t in 0 until n) {
                val a = angleStep * t
                re += frame[t] * cos(a)
                im -= frame[t] * sin(a)
            }
            mag[k] = sqrt(re * re + im * im)
        }
        return mag
    }

    private fun computeRolloff(mag: DoubleArray, totalSpec: Double): Float {
        if (totalSpec <= 0.0) return 0f
        val target = totalSpec * 0.85
        var acc = 0.0
        for (k in 1 until mag.size) {
            acc += mag[k]
            if (acc >= target) return k.toFloat() / mag.size
        }
        return 1f
    }

    private fun computePitchProxy(signal: FloatArray, start: Int, len: Int): Float {
        // Autocorrelation lag between 45 (355 Hz) and 200 (80 Hz)
        val maxLag = min(200, signal.size - start - 1)
        if (maxLag <= 50) return 0f
        var bestLag = 80
        var bestCorr = -1.0
        val win = min(len, signal.size - start - maxLag)
        if (win <= 20) return 0f

        for (lag in 45 until maxLag) {
            var corr = 0.0
            for (i in 0 until win) {
                corr += signal[start + i] * signal[start + i + lag]
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        return (bestLag - 45f) / 155f
    }

    private fun l2Normalize(vec: FloatArray): FloatArray {
        var norm = 0.0
        for (v in vec) norm += v * v
        val denom = sqrt(norm).toFloat().coerceAtLeast(1e-6f)
        return FloatArray(vec.size) { vec[it] / denom }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot.coerceIn(0f, 1f)
    }
}
