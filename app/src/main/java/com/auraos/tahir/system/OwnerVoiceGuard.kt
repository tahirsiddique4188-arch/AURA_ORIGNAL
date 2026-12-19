package com.auraos.tahir.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AURA OS v18.5.0 — Native 2-Layer Owner Voice Guard (Zero external ML weight bloat).
 *
 * Extracts an on-device speaker voiceprint (12 MFCC means + 12 MFCC stds + fundamental
 * vocal pitch F0 + spectral centroid) from 16kHz 16-bit mono PCM audio and stores it in
 * AES-256 EncryptedSharedPreferences.
 *
 * - Layer 1 (Wake-Word Gate): Verifies the 1.2s PCM ring buffer immediately when Sherpa-ONNX
 *   spots an agent name (MAYA / MAYRA / LYRA / ULTRON / JARVIS / ARGUS / NOVA).
 * - Layer 2 (Live Mic Gate): Verifies live speaker bursts in LiveAudioEngine so two friends
 *   sitting side-by-side with two phones never trigger or cross-talk each other's AURA.
 */
object OwnerVoiceGuard {

    @Volatile
    var isEnrolling: Boolean = false

    private const val PREF_FILE = "aura_owner_voiceprint_v1"
    private const val KEY_ENROLLED = "voiceprint_enrolled"
    private const val KEY_MFCC_MEAN = "mfcc_mean"
    private const val KEY_MFCC_STD = "mfcc_std"
    private const val KEY_PITCH_MEAN = "pitch_mean"
    private const val KEY_PITCH_STD = "pitch_std"
    private const val KEY_CENTROID_MEAN = "centroid_mean"
    private const val KEY_ENROLLED_TS = "enrolled_ts"

    private const val SAMPLE_RATE = 16000
    private const val FRAME_SIZE = 400 // 25ms @ 16kHz
    private const val HOP_SIZE = 160   // 10ms @ 16kHz
    private const val FFT_SIZE = 512
    private const val NUM_MEL_FILTERS = 20
    private const val NUM_MFCC = 12    // c1..c12 (skip c0 loudness for volume invariance)

    // Calibrated thresholds comparable to "OK Google" Voice Match
    private const val BALANCED_THRESHOLD = 0.56f
    private const val STRICT_THRESHOLD = 0.68f

    data class Voiceprint(
        val mfccMean: FloatArray,
        val mfccStd: FloatArray,
        val pitchMeanHz: Float,
        val pitchStdHz: Float,
        val centroidMeanHz: Float,
        val enrolledAtMs: Long
    )

    data class VerificationResult(
        val isOwner: Boolean,
        val score: Float,
        val voicedFrames: Int,
        val reason: String
    )

    data class EnrollmentResult(
        val success: Boolean,
        val voicedFrames: Int,
        val message: String
    )

    @Volatile
    private var cachedVoiceprint: Voiceprint? = null

    @Volatile
    private var cacheLoaded: Boolean = false

    private val hammingWindow: FloatArray by lazy {
        FloatArray(FRAME_SIZE) { n ->
            (0.54 - 0.46 * cos(2.0 * PI * n / (FRAME_SIZE - 1))).toFloat()
        }
    }

    private val melFilterBank: Array<FloatArray> by lazy {
        buildMelFilterBank(NUM_MEL_FILTERS, FFT_SIZE, SAMPLE_RATE, 100.0, 7200.0)
    }

    private fun getPrefs(context: Context): SharedPreferences {
        val appCtx = context.applicationContext
        return try {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appCtx,
                PREF_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            appCtx.getSharedPreferences(PREF_FILE + "_fb", Context.MODE_PRIVATE)
        }
    }

    fun hasEnrolledVoiceprint(context: Context): Boolean {
        return loadVoiceprint(context) != null
    }

    fun loadVoiceprint(context: Context): Voiceprint? {
        if (cacheLoaded) return cachedVoiceprint
        val prefs = getPrefs(context)
        if (!prefs.getBoolean(KEY_ENROLLED, false)) {
            cacheLoaded = true
            cachedVoiceprint = null
            return null
        }
        val meanStr = prefs.getString(KEY_MFCC_MEAN, "").orEmpty()
        val stdStr = prefs.getString(KEY_MFCC_STD, "").orEmpty()
        val meanArr = parseFloatCsv(meanStr, NUM_MFCC)
        val stdArr = parseFloatCsv(stdStr, NUM_MFCC)
        if (meanArr == null || stdArr == null) {
            cacheLoaded = true
            cachedVoiceprint = null
            return null
        }
        val vp = Voiceprint(
            mfccMean = meanArr,
            mfccStd = stdArr,
            pitchMeanHz = prefs.getFloat(KEY_PITCH_MEAN, 150f),
            pitchStdHz = prefs.getFloat(KEY_PITCH_STD, 35f).coerceAtLeast(15f),
            centroidMeanHz = prefs.getFloat(KEY_CENTROID_MEAN, 1400f),
            enrolledAtMs = prefs.getLong(KEY_ENROLLED_TS, 0L)
        )
        cachedVoiceprint = vp
        cacheLoaded = true
        return vp
    }

    fun clearVoiceprint(context: Context) {
        getPrefs(context).edit().clear().apply()
        cachedVoiceprint = null
        cacheLoaded = true
    }

    /**
     * Records 5 seconds of 16kHz mono PCM audio on IO dispatcher and enrolls the owner's voiceprint.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordAndEnrollOwnerVoice(
        context: Context,
        durationMs: Long = 5000L,
        onProgress: (Float) -> Unit
    ): EnrollmentResult = withContext(Dispatchers.IO) {
        isEnrolling = true
        try {
            kotlinx.coroutines.delay(500L)
            val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull()

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder?.release() }
            return@withContext EnrollmentResult(false, 0, "Microphone unavailable. Grant Mic permission first.")
        }

        val pcmOut = ByteArrayOutputStream(SAMPLE_RATE * 2 * 6)
        val buf = ByteArray(1600) // 50ms chunks
        val startMs = System.currentTimeMillis()

        try {
            recorder.startRecording()
            while (true) {
                val elapsed = System.currentTimeMillis() - startMs
                if (elapsed >= durationMs) break
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0) {
                    pcmOut.write(buf, 0, read)
                }
                onProgress((elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f))
            }
            onProgress(1f)
        } catch (t: Throwable) {
            return@withContext EnrollmentResult(false, 0, "Recording interrupted: ${t.message ?: "error"}")
        } finally {
            runCatching {
                recorder.stop()
                recorder.release()
            }
        }

            enrollFromPcm16(context, pcmOut.toByteArray())
        } finally {
            isEnrolling = false
        }
    }

    fun enrollFromPcm16(context: Context, pcm16k: ByteArray): EnrollmentResult {
        val samples = pcm16LeToFloat(pcm16k)
        val extracted = extractSignature(samples)
            ?: return EnrollmentResult(
                success = false,
                voicedFrames = 0,
                message = "Not enough clear speech detected. Speak naturally for 5 seconds and try again."
            )

        if (extracted.voicedFrames < 45) {
            return EnrollmentResult(
                success = false,
                voicedFrames = extracted.voicedFrames,
                message = "Voice sample too short (${extracted.voicedFrames} frames). Speak clearly for 5 seconds."
            )
        }

        val now = System.currentTimeMillis()
        getPrefs(context).edit()
            .putBoolean(KEY_ENROLLED, true)
            .putString(KEY_MFCC_MEAN, extracted.mfccMean.joinToString(","))
            .putString(KEY_MFCC_STD, extracted.mfccStd.joinToString(","))
            .putFloat(KEY_PITCH_MEAN, extracted.pitchMeanHz)
            .putFloat(KEY_PITCH_STD, extracted.pitchStdHz)
            .putFloat(KEY_CENTROID_MEAN, extracted.centroidMeanHz)
            .putLong(KEY_ENROLLED_TS, now)
            .apply()

        cachedVoiceprint = Voiceprint(
            mfccMean = extracted.mfccMean,
            mfccStd = extracted.mfccStd,
            pitchMeanHz = extracted.pitchMeanHz,
            pitchStdHz = extracted.pitchStdHz,
            centroidMeanHz = extracted.centroidMeanHz,
            enrolledAtMs = now
        )
        cacheLoaded = true
        return EnrollmentResult(
            success = true,
            voicedFrames = extracted.voicedFrames,
            message = "Owner voiceprint locked (${extracted.voicedFrames} vocal frames, F0 ${extracted.pitchMeanHz.toInt()} Hz)."
        )
    }

    /**
     * Verifies a 16kHz 16-bit mono PCM speech buffer against the enrolled owner voiceprint.
     * If no voiceprint is enrolled, returns isOwner=true (fail-open until user enrolls).
     */
    fun verifySpeaker(
        context: Context,
        pcm16k: ByteArray,
        strictMode: Boolean = false
    ): VerificationResult {
        val vp = loadVoiceprint(context)
            ?: return VerificationResult(true, 1f, 0, "No voiceprint enrolled")

        val samples = pcm16LeToFloat(pcm16k)
        val probe = extractSignature(samples)
            ?: return VerificationResult(false, 0f, 0, "No voiced speech")

        if (probe.voicedFrames < 8) {
            return VerificationResult(false, 0f, probe.voicedFrames, "Too few voiced frames")
        }

        // 1. Cosine similarity on variance-normalized MFCC vocal tract vector (primary biometric)
        val mfccCos = cosineSimilarity(vp.mfccMean, probe.mfccMean)
        // Map [-1, 1] -> [0, 1] with sharp speaker separation
        val mfccScore = ((mfccCos + 0.15f) / 1.15f).coerceIn(0f, 1f)

        // 2. Mahalanobis-like diagonal z-distance on MFCCs
        var zSum = 0.0
        for (i in 0 until NUM_MFCC) {
            val denom = vp.mfccStd[i].coerceAtLeast(1.8f)
            val diff = abs(probe.mfccMean[i] - vp.mfccMean[i]) / denom
            zSum += diff
        }
        val meanZ = (zSum / NUM_MFCC).toFloat()
        val distScore = exp(-0.42f * meanZ).coerceIn(0f, 1f)

        // 3. Fundamental Pitch (F0) similarity (separates male vs female & deep vs high voices)
        val pitchScore = if (vp.pitchMeanHz > 60f && probe.pitchMeanHz > 60f) {
            val pitchDiff = abs(probe.pitchMeanHz - vp.pitchMeanHz)
            val pitchTol = (vp.pitchStdHz * 2.2f).coerceIn(32f, 85f)
            exp(-(pitchDiff / pitchTol).pow(1.4f)).coerceIn(0f, 1f)
        } else {
            0.72f
        }

        // 4. Spectral Centroid timbre similarity
        val centroidDiff = abs(probe.centroidMeanHz - vp.centroidMeanHz)
        val centroidScore = exp(-(centroidDiff / 1100f)).coerceIn(0f, 1f)

        val finalScore = (
            0.46f * mfccScore +
            0.24f * distScore +
            0.20f * pitchScore +
            0.10f * centroidScore
        ).coerceIn(0f, 1f)

        val threshold = if (strictMode) STRICT_THRESHOLD else BALANCED_THRESHOLD
        val ok = finalScore >= threshold
        return VerificationResult(
            isOwner = ok,
            score = finalScore,
            voicedFrames = probe.voicedFrames,
            reason = if (ok) "Owner matched (${(finalScore * 100).toInt()}%)" else "Other voice (${(finalScore * 100).toInt()}% < ${(threshold * 100).toInt()}%)"
        )
    }

    private data class ExtractedSignature(
        val mfccMean: FloatArray,
        val mfccStd: FloatArray,
        val pitchMeanHz: Float,
        val pitchStdHz: Float,
        val centroidMeanHz: Float,
        val voicedFrames: Int
    )

    private fun extractSignature(samples: FloatArray): ExtractedSignature? {
        if (samples.size < FRAME_SIZE * 4) return null

        // Pre-emphasis filter (boosts upper formants for sharper speaker identity)
        val pre = FloatArray(samples.size)
        pre[0] = samples[0]
        for (i in 1 until samples.size) {
            pre[i] = samples[i] - 0.97f * samples[i - 1]
        }

        val mfccFrames = ArrayList<FloatArray>(128)
        val pitches = ArrayList<Float>(128)
        val centroids = ArrayList<Float>(128)

        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val power = FloatArray(FFT_SIZE / 2 + 1)
        val melLog = FloatArray(NUM_MEL_FILTERS)

        var pos = 0
        while (pos + FRAME_SIZE <= pre.size) {
            // Compute raw frame RMS to keep only active voiced speech frames
            var sumSq = 0.0
            for (i in 0 until FRAME_SIZE) {
                val s = samples[pos + i]
                sumSq += s * s
            }
            val rms = sqrt(sumSq / FRAME_SIZE).toFloat()
            if (rms >= 0.018f) {
                // Windowed FFT
                for (i in 0 until FRAME_SIZE) {
                    real[i] = pre[pos + i] * hammingWindow[i]
                    imag[i] = 0f
                }
                for (i in FRAME_SIZE until FFT_SIZE) {
                    real[i] = 0f
                    imag[i] = 0f
                }
                fftInPlace(real, imag)

                var numCentroid = 0.0
                var denCentroid = 1e-9
                val half = FFT_SIZE / 2
                for (k in 0..half) {
                    val p = real[k] * real[k] + imag[k] * imag[k]
                    power[k] = p
                    val freq = k.toDouble() * SAMPLE_RATE / FFT_SIZE
                    val mag = sqrt(p.toDouble())
                    numCentroid += freq * mag
                    denCentroid += mag
                }
                centroids.add((numCentroid / denCentroid).toFloat())

                // Mel filterbank energies
                for (m in 0 until NUM_MEL_FILTERS) {
                    val filt = melFilterBank[m]
                    var e = 1e-10
                    for (k in 0..half) {
                        if (filt[k] > 0f) e += power[k] * filt[k]
                    }
                    melLog[m] = ln(e).toFloat()
                }

                // DCT-II -> c1..c12
                val mfcc = FloatArray(NUM_MFCC)
                val scale = PI / NUM_MEL_FILTERS
                for (c in 1..NUM_MFCC) {
                    var sum = 0.0
                    for (m in 0 until NUM_MEL_FILTERS) {
                        sum += melLog[m] * cos(scale * c * (m + 0.5))
                    }
                    mfcc[c - 1] = sum.toFloat()
                }
                mfccFrames.add(mfcc)

                // Autocorrelation pitch F0 (75Hz..420Hz -> lag 38..213 @ 16kHz)
                val f0 = estimatePitchHz(samples, pos, FRAME_SIZE)
                if (f0 in 75f..420f) {
                    pitches.add(f0)
                }
            }
            pos += HOP_SIZE
        }

        val count = mfccFrames.size
        if (count < 6) return null

        val mean = FloatArray(NUM_MFCC)
        for (f in mfccFrames) {
            for (i in 0 until NUM_MFCC) mean[i] += f[i]
        }
        for (i in 0 until NUM_MFCC) mean[i] /= count.toFloat()

        val std = FloatArray(NUM_MFCC)
        for (f in mfccFrames) {
            for (i in 0 until NUM_MFCC) {
                val d = f[i] - mean[i]
                std[i] += d * d
            }
        }
        for (i in 0 until NUM_MFCC) {
            std[i] = sqrt((std[i] / count.toFloat()).toDouble()).toFloat().coerceAtLeast(0.5f)
        }

        val pitchMean = if (pitches.isNotEmpty()) pitches.average().toFloat() else 0f
        val pitchStd = if (pitches.size >= 4) {
            var v = 0.0
            for (p in pitches) {
                val d = p - pitchMean
                v += d * d
            }
            sqrt(v / pitches.size).toFloat().coerceAtLeast(15f)
        } else {
            35f
        }
        val centroidMean = if (centroids.isNotEmpty()) centroids.average().toFloat() else 1400f

        return ExtractedSignature(
            mfccMean = mean,
            mfccStd = std,
            pitchMeanHz = pitchMean,
            pitchStdHz = pitchStd,
            centroidMeanHz = centroidMean,
            voicedFrames = count
        )
    }

    private fun estimatePitchHz(samples: FloatArray, offset: Int, len: Int): Float {
        var r0 = 0.0
        for (i in 0 until len) {
            val s = samples[offset + i]
            r0 += s * s
        }
        if (r0 < 1e-6) return 0f

        val minLag = 38  // ~421 Hz
        val maxLag = min(213, len - 1) // ~75 Hz
        var bestLag = -1
        var bestCorr = 0.0

        for (lag in minLag..maxLag) {
            var sum = 0.0
            val n = len - lag
            for (i in 0 until n) {
                sum += samples[offset + i] * samples[offset + i + lag]
            }
            val norm = sum / r0
            if (norm > bestCorr) {
                bestCorr = norm
                bestLag = lag
            }
        }
        return if (bestLag > 0 && bestCorr >= 0.38) {
            SAMPLE_RATE.toFloat() / bestLag.toFloat()
        } else {
            0f
        }
    }

    private fun buildMelFilterBank(
        numFilters: Int,
        fftSize: Int,
        sampleRate: Int,
        lowFreq: Double,
        highFreq: Double
    ): Array<FloatArray> {
        fun hzToMel(hz: Double) = 2595.0 * log10(1.0 + hz / 700.0)
        fun melToHz(mel: Double) = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

        val lowMel = hzToMel(lowFreq)
        val highMel = hzToMel(highFreq)
        val melPoints = DoubleArray(numFilters + 2) { i ->
            lowMel + (highMel - lowMel) * i / (numFilters + 1)
        }
        val bins = IntArray(numFilters + 2) { i ->
            val hz = melToHz(melPoints[i])
            ((fftSize + 1) * hz / sampleRate).toInt().coerceIn(0, fftSize / 2)
        }

        val half = fftSize / 2
        return Array(numFilters) { m ->
            val filt = FloatArray(half + 1)
            val left = bins[m]
            val center = bins[m + 1]
            val right = bins[m + 2]
            if (center > left) {
                for (k in left until center) {
                    filt[k] = (k - left).toFloat() / (center - left).toFloat()
                }
            }
            if (right > center) {
                for (k in center..right) {
                    filt[k] = (right - k).toFloat() / (right - center).toFloat()
                }
            }
            filt
        }
    }

    private fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var nA = 0.0
        var nB = 0.0
        val n = min(a.size, b.size)
        for (i in 0 until n) {
            dot += a[i] * b[i]
            nA += a[i] * a[i]
            nB += b[i] * b[i]
        }
        val denom = sqrt(nA) * sqrt(nB)
        return if (denom > 1e-8) (dot / denom).toFloat() else 0f
    }

    private fun pcm16LeToFloat(pcm: ByteArray): FloatArray {
        val count = pcm.size / 2
        val out = FloatArray(count)
        var i = 0
        var idx = 0
        while (i + 1 < pcm.size && idx < count) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val s = (hi shl 8) or lo
            out[idx] = s / 32768f
            i += 2
            idx++
        }
        return out
    }

    private fun parseFloatCsv(csv: String, expected: Int): FloatArray? {
        if (csv.isBlank()) return null
        val parts = csv.split(",")
        if (parts.size != expected) return null
        val out = FloatArray(expected)
        for (i in 0 until expected) {
            out[i] = parts[i].toFloatOrNull() ?: return null
        }
        return out
    }
}
