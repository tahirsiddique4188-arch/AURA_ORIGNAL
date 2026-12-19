package com.auraos.tahir.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import com.auraos.tahir.system.OwnerVoiceGuard
import com.auraos.tahir.system.RoomPresenceRadar
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * Ultra-Low-Latency Synced Zero-Echo Gemini Live Voice Engine (v4.5).
 * - 20ms PCM streaming chunks (640 bytes @ 16kHz) for instant voice pickup.
 * - AudioTrack PERFORMANCE_MODE_LOW_LATENCY + 1x minimum buffer for instant playback.
 * - Hardware AcousticEchoCanceler + NoiseSuppressor + AutomaticGainControl.
 * - Tightened loudspeaker turnaround (110ms DAC drain + 180ms echo decay) so replies feel live.
 * - Strictly MODE_NORMAL + USAGE_MEDIA (zero phone-call mode).
 */
class LiveAudioEngine(
    private val context: Context,
    private val onPcmInputChunk: (ByteArray) -> Unit,
    private val onInputAmplitude: (Float) -> Unit,
    private val onOutputAmplitude: (Float) -> Unit,
    private val onPlaybackStateChanged: (isSpeakingOutLoud: Boolean) -> Unit,
    private val onUserSpeechPauseDetected: () -> Unit,
    private val onAudioError: (String) -> Unit
) {
    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
        private const val INPUT_CHUNK_BYTES = 1600 // 50ms @ 16kHz 16-bit mono
        private const val DAC_DRAIN_MS = 160L // Fast DAC drain so mic reopens quickly
        private const val SPEAKER_ECHO_DECAY_MS = 280L // Tight loudspeaker reverb guard
        private const val HEADPHONE_ECHO_DECAY_MS = 160L // Tighter guard when headphones are connected
        private const val POST_SPEAK_DISCARD_FRAMES = 2 // Flush 100ms of stale AudioRecord kernel buffer on mic reopen
        private const val USER_SPEECH_RMS_THRESHOLD = 0.012f // Calibrated voice threshold (with NoiseSuppressor ON, hears normal Bengali/English clearly)
        private const val SERVER_TURN_STALE_TIMEOUT_MS = 3000L

        @Volatile
        var isMicRequested: Boolean = false
        private const val SPEECH_GATE_HANG_MS = 560L // Keep mic open 560ms after user stops speaking
        private const val USER_SPEECH_MIN_MS = 150L
        private const val USER_PAUSE_THINKING_MS = 480L
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var recordJob: Job? = null
    private var playJob: Job? = null
    private var drainJob: Job? = null
    private var playbackChannel = Channel<ByteArray>(Channel.UNLIMITED)

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var autoGain: AutomaticGainControl? = null
    private var focusRequest: AudioFocusRequest? = null

    private val pendingAudioChunks = AtomicInteger(0)

    @Volatile
    private var isMuted: Boolean = false

    @Volatile
    private var isRunning: Boolean = false

    @Volatile
    private var isPlayingOutLoud: Boolean = false

    @Volatile
    private var serverTurnCompleted: Boolean = true

    @Volatile
    private var serverTurnStartedMs: Long = 0L

    @Volatile
    private var lastPlaybackEndMs: Long = 0L

    @Volatile
    private var voiceDspProfile: String = "female_melodious"

    @Volatile
    private var voiceMoodId: String = "friendly"

    @Volatile
    private var voiceFilterId: String = "aura_sweet"

    private val reverbBuf = FloatArray(528) // ~22ms studio room reflection @ 24kHz
    private var reverbIdx = 0
    private var compEnv = 0.08f

    private var dspLowPassState: Float = 0f
    private var dspPrevSample: Float = 0f
    private var dspPhase: Double = 0.0
    @Volatile
    private var handoffQuietUntilMs: Long = 0L

    @Volatile
    private var ownerVoiceLockEnabled: Boolean = false

    @Volatile
    private var ownerVoiceStrictMode: Boolean = false

    fun setOwnerVoiceGuard(enabled: Boolean, strictMode: Boolean) {
        ownerVoiceLockEnabled = enabled
        ownerVoiceStrictMode = strictMode
    }

    /**
     * Flushes stale playback chunks & DSP filter states during a persona handoff
     * WITHOUT stopping AudioRecord/AudioTrack, and briefly shields the mic from room echo
     * so residual audio from the outgoing persona never causes garbled babbling.
     */
    fun prepareForPersonaSwitch(quietMs: Long = 1100L) {
        handoffQuietUntilMs = System.currentTimeMillis() + quietMs
        drainJob?.cancel()
        while (playbackChannel.tryReceive().isSuccess) { /* drain stale chunks */ }
        pendingAudioChunks.set(0)
        serverTurnCompleted = true
        isPlayingOutLoud = false
        dspLowPassState = 0f
        dspPrevSample = 0f
        dspPhase = 0.0
        lastPlaybackEndMs = System.currentTimeMillis()
        onOutputAmplitude(0f)
        onInputAmplitude(0f)
    }

    /**
     * Real-time Voice DSP Filtering for 7-Persona Squad:
     * - female_melodious / female_bright / female_warm: smooth presence & warm clarity EQ
     * - male_deep / male_heavy_intense: rich bass boost + lower pitch (even deeper in angry mode)
     * - ultron_metallic: heavy sub-bass + subtle metallic tactical resonance
     */
    fun setVoiceFilter(filterId: String) {
        voiceFilterId = filterId.trim().lowercase().ifBlank { "aura_sweet" }
        applyPlaybackPitch(audioTrack)
    }

    fun setVoiceDspProfile(profile: String, moodId: String) {
        voiceDspProfile = profile.trim().lowercase()
        voiceMoodId = moodId.trim().lowercase()
        applyPlaybackPitch(audioTrack)
    }

    /**
     * Synthesizes a silky 0.45s dual-harmonic sci-fi transition chime directly on AudioTrack
     * during agent handoff — zero external MP3 bloat, masks voice-switch reconnect cleanly.
     */
    fun playHandoffTransitionChime() {
        // Safely enqueue a soft 0.25s chime through playbackChannel so ONLY one thread ever writes to AudioTrack
        runCatching {
            val totalSamples = (OUTPUT_SAMPLE_RATE * 0.25).toInt()
            val pcm = ByteArray(totalSamples * 2)
            for (n in 0 until totalSamples) {
                val t = n.toDouble() / OUTPUT_SAMPLE_RATE
                val env = kotlin.math.sin(Math.PI * n.toDouble() / totalSamples) *
                    kotlin.math.exp(-t * 4.0)
                val f1 = 540.0 + 320.0 * (n.toDouble() / totalSamples)
                val s = (0.18 * kotlin.math.sin(2.0 * Math.PI * f1 * t)) * env
                val v = (s * 32767.0).toInt().coerceIn(-32768, 32767)
                pcm[n * 2] = (v and 0xFF).toByte()
                pcm[n * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            playbackChannel.trySend(pcm)
        }
    }

    private fun applyPlaybackPitch(track: AudioTrack?) {
        if (track == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (track.state != AudioTrack.STATE_INITIALIZED) return
        val isAngry = voiceMoodId.contains("angry") || voiceMoodId.contains("fierce")
        val basePitch = when (voiceDspProfile) {
            "ultron_metallic" -> if (isAngry) 0.92f else 0.94f
            "argus_sentinel" -> if (isAngry) 0.91f else 0.93f
            "jarvis_hologram" -> 0.975f
            "male_heavy_intense" -> if (isAngry) 0.93f else 0.96f
            "male_deep", "male_bright" -> if (isAngry) 0.95f else 0.98f
            "mayra_silky" -> if (isAngry) 1.04f else 1.02f
            "female_melodious" -> 1.025f
            "female_bright" -> 1.035f
            "female_warm" -> 1.01f
            else -> 1.0f
        }
        val pitch = when (voiceFilterId) {
            "aura_sweet" -> if (voiceDspProfile.startsWith("female")) (basePitch + 0.015f).coerceAtMost(1.05f) else basePitch
            "ultron_deep" -> if (voiceDspProfile.startsWith("female") || voiceDspProfile == "mayra_silky") basePitch else (basePitch - 0.02f).coerceAtLeast(0.92f)
            "whisper_close" -> basePitch
            "natural" -> 1.0f
            else -> basePitch
        }.coerceIn(0.92f, 1.05f)
        runCatching {
            val params = track.playbackParams
            params.pitch = pitch
            params.speed = 1.0f
            track.playbackParams = params
        }
    }

    private fun processVoiceDsp(rawPcm: ByteArray): ByteArray {
        if (rawPcm.size < 2 || voiceFilterId == "natural") return rawPcm
        val out = ByteArray(rawPcm.size)
        val isAngry = voiceMoodId.contains("angry") || voiceMoodId.contains("fierce")
        val isUltron = voiceDspProfile == "ultron_metallic" || voiceDspProfile == "argus_sentinel"
        val isFemale = voiceDspProfile.startsWith("female") || voiceDspProfile == "mayra_silky"

        val bassGain = when (voiceFilterId) {
            "aura_sweet" -> if (isFemale) 0.14f else 0.24f
            "aura_warm" -> 0.22f
            "ultron_deep" -> 0.42f
            "whisper_close" -> 0.18f
            else -> if (isUltron) 0.46f else 0.12f
        }
        val presenceGain = when (voiceFilterId) {
            "aura_sweet" -> 0.24f
            "aura_warm" -> 0.16f
            "ultron_deep" -> 0.18f
            "whisper_close" -> 0.28f
            else -> if (isFemale) 0.16f else 0.10f
        }
        val reverbMix = when (voiceFilterId) {
            "aura_sweet" -> 0.11f
            "aura_warm" -> 0.08f
            "ultron_deep" -> 0.06f
            "whisper_close" -> 0.05f
            else -> 0.0f
        }
        val lpAlpha = 0.082f

        var i = 0
        while (i + 1 < rawPcm.size) {
            val lo = rawPcm[i].toInt() and 0xFF
            val hi = rawPcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toFloat() / 32768f

            // 1. Studio Warmth & Silky Air EQ
            dspLowPassState += lpAlpha * (sample - dspLowPassState)
            val highDiff = sample - dspPrevSample
            dspPrevSample = sample
            var processed = sample + (dspLowPassState * bassGain) + (highDiff * presenceGain)

            // 2. Soft Vocal Compressor (smooths whispers & loud peaks like studio mic)
            val absS = kotlin.math.abs(processed)
            compEnv += (if (absS > compEnv) 0.04f else 0.004f) * (absS - compEnv)
            val compGain = if (compEnv > 0.22f) (0.22f + (compEnv - 0.22f) * 0.45f) / compEnv else 1.06f
            processed *= compGain

            // 3. Subtle 22ms Studio Room Ambience Reverb
            if (reverbMix > 0f) {
                val delayed = reverbBuf[reverbIdx]
                reverbBuf[reverbIdx] = processed * 0.55f + delayed * 0.25f
                reverbIdx = (reverbIdx + 1) % reverbBuf.size
                processed += delayed * reverbMix
            }

            if (isUltron) {
                dspPhase += (2.0 * Math.PI * 58.0) / OUTPUT_SAMPLE_RATE
                if (dspPhase > 2.0 * Math.PI) dspPhase -= 2.0 * Math.PI
                processed *= (0.90f + 0.10f * kotlin.math.sin(dspPhase).toFloat())
            } else if (isAngry) {
                processed *= 1.08f
            }

            // Soft-clipping limiter to guarantee zero harsh digital clipping
            val limited = kotlin.math.tanh(processed.toDouble()).toFloat()
            val intSample = (limited * 32767f).toInt().coerceIn(-32768, 32767)
            out[i] = (intSample and 0xFF).toByte()
            out[i + 1] = ((intSample shr 8) and 0xFF).toByte()
            i += 2
        }
        return out
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) onInputAmplitude(0f)
    }

    fun isCurrentlySpeaking(): Boolean = isPlayingOutLoud || pendingAudioChunks.get() > 0 || !serverTurnCompleted

    fun markServerTurnStarted() {
        serverTurnCompleted = false
        serverTurnStartedMs = System.currentTimeMillis()
        lastPlaybackEndMs = System.currentTimeMillis() + 120L
    }

    private fun isUsingHeadphones(): Boolean {
        return runCatching {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRunning) return
        isMicRequested = true
        isRunning = true
        serverTurnStartedMs = 0L
        if (com.auraos.tahir.system.AuraWakeWordService.isRunning) {
            runCatching { Thread.sleep(320L) }
        }
        isPlayingOutLoud = false
        serverTurnCompleted = true
        pendingAudioChunks.set(0)

        requestMediaAudioFocus()

        val outMinBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3840)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                        }
                    }
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(outMinBuf * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            onAudioError("Audio output failed to initialize.")
            isRunning = false
            return
        }
        track.play()
        audioTrack = track
        applyPlaybackPitch(track)

        playbackChannel = Channel(Channel.UNLIMITED)
        playJob = scope.launch {
            while (isActive && isRunning) {
                val pcm = if (isPlayingOutLoud) {
                    withTimeoutOrNull(2200L) { playbackChannel.receiveCatching().getOrNull() }
                } else {
                    playbackChannel.receiveCatching().getOrNull()
                }
                if (pcm == null) {
                    if (!isRunning || playbackChannel.isClosedForReceive) break
                    // Watchdog: server stopped sending chunks without turnComplete -> release Speaking state cleanly
                    pendingAudioChunks.set(0)
                    serverTurnCompleted = true
                    if (isPlayingOutLoud) {
                        lastPlaybackEndMs = System.currentTimeMillis()
                        onOutputAmplitude(0f)
                        isPlayingOutLoud = false
                        onPlaybackStateChanged(false)
                    }
                    continue
                }
                try {
                    drainJob?.cancel()
                    if (!isPlayingOutLoud) {
                        isPlayingOutLoud = true
                        onPlaybackStateChanged(true)
                    }
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        runCatching { track.play() }
                    }
                    val shapedPcm = processVoiceDsp(pcm)
                    onOutputAmplitude(calculateNormalizedRms(shapedPcm))
                    val written = track.write(shapedPcm, 0, shapedPcm.size, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) {
                        runCatching {
                            track.pause()
                            track.flush()
                            track.play()
                        }
                    }
                    lastPlaybackEndMs = System.currentTimeMillis()
                } catch (_: Exception) {
                } finally {
                    val remaining = pendingAudioChunks.decrementAndGet().coerceAtLeast(0)
                    if (remaining == 0 && serverTurnCompleted) {
                        schedulePlaybackFinishedTransition()
                    }
                }
            }
        }

        val inMinBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(INPUT_CHUNK_BYTES * 4)

        var recorder = createCleanMicRecord(inMinBuf * 2)
        var retryAttempt = 0
        while (recorder == null && retryAttempt < 2) {
            retryAttempt++
            runCatching { Thread.sleep(260L) }
            recorder = createCleanMicRecord(inMinBuf * 2)
        }
        if (recorder == null) {
            onAudioError("Microphone failed to initialize. Check mic permission.")
            stop()
            return
        }
        audioRecord = recorder

        val sessionId = recorder.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (AutomaticGainControl.isAvailable()) {
            autoGain = runCatching {
                AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        recorder.startRecording()

        recordJob = scope.launch {
            val buffer = ByteArray(INPUT_CHUNK_BYTES)
            val preRoll = ArrayDeque<ByteArray>(4)
            var speechStartMs = 0L
            var lastLoudMs = 0L
            var thinkingNotified = false
            var wasSpeakerBusy = false
            var discardFramesLeft = 0
            var gateOpen = false
            var trailingSilenceLeft = 0
            var noiseFloor = 0.0030f
            val digitalZeroChunk = ByteArray(INPUT_CHUNK_BYTES)
            val guardPendingChunks = ArrayList<ByteArray>(10)
            var guardDecision = 0 // 0 = undecided, 1 = owner approved, -1 = non-owner blocked
            var lastGuardVerifyMs = 0L

            while (isActive && isRunning) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read < 0) {
                    onAudioError("Microphone input stopped (code $read). Restart Live to resume.")
                    break
                }
                if (read == 0) {
                    delay(5L)
                    continue
                }
                if (!isMuted) {
                    val now = System.currentTimeMillis()
                    if (!serverTurnCompleted && !isPlayingOutLoud && pendingAudioChunks.get() == 0 &&
                        serverTurnStartedMs > 0L && (now - serverTurnStartedMs) > SERVER_TURN_STALE_TIMEOUT_MS
                    ) {
                        serverTurnCompleted = true
                        serverTurnStartedMs = 0L
                    }
                    val echoDecayMs = if (isUsingHeadphones()) HEADPHONE_ECHO_DECAY_MS else SPEAKER_ECHO_DECAY_MS
                    // STRICT HALF-DUPLEX EARS-OFF GATE: Never listen while AURA is speaking, generating, or echoing!
                    val speakerBusy = isPlayingOutLoud ||
                        pendingAudioChunks.get() > 0 ||
                        !serverTurnCompleted ||
                        now < handoffQuietUntilMs ||
                        (now - lastPlaybackEndMs) < echoDecayMs

                    if (speakerBusy) {
                        wasSpeakerBusy = true
                        discardFramesLeft = POST_SPEAK_DISCARD_FRAMES
                        gateOpen = false
                        trailingSilenceLeft = 0
                        guardPendingChunks.clear()
                        guardDecision = 0
                        preRoll.clear()
                        onInputAmplitude(0f)
                        speechStartMs = 0L
                        lastLoudMs = 0L
                        thinkingNotified = false
                        continue
                    }

                    // Flush stale AudioRecord kernel buffer frames right after AURA stops speaking
                    if (wasSpeakerBusy && discardFramesLeft > 0) {
                        discardFramesLeft--
                        if (discardFramesLeft == 0) wasSpeakerBusy = false
                        onInputAmplitude(0f)
                        continue
                    }

                    val chunk = buffer.copyOf(read)
                    val rms = calculateNormalizedRms(chunk)

                    if (RoomPresenceRadar.isSonarListening.get()) {
                        RoomPresenceRadar.ingestSonarEchoPcm(chunk)
                        onInputAmplitude((rms * 1.4f).coerceIn(0.15f, 0.95f))
                        continue
                    }
                    val guardActive = ownerVoiceLockEnabled && OwnerVoiceGuard.hasEnrolledVoiceprint(context)
                    // Adaptive noise floor: hears soft whispers in quiet rooms AND ignores ceiling fans!
                    val adaptiveThreshold = (noiseFloor * 2.2f).coerceIn(0.0055f, 0.032f)
                    val isSpeechFrame = rms >= adaptiveThreshold
                    if (!isSpeechFrame && !gateOpen) {
                        noiseFloor = (noiseFloor * 0.96f + rms * 0.04f).coerceIn(0.0015f, 0.016f)
                    }
                    // Gentle boost ONLY on active quiet speech (never boost background room hiss!)
                    val voiceChunk = if (isSpeechFrame && rms < 0.045f) boostMicPcm(chunk, 1.38f) else chunk
                    val uiAmp = if (isSpeechFrame) (rms * 6.5f).coerceIn(0.08f, 1.0f) else 0f

                    if (!guardActive) {
                        if (isSpeechFrame) {
                            if (speechStartMs == 0L) speechStartMs = now
                            lastLoudMs = now
                            thinkingNotified = false
                            if (!gateOpen) {
                                gateOpen = true
                                while (preRoll.isNotEmpty()) {
                                    onPcmInputChunk(preRoll.removeFirst())
                                }
                            }
                            RoomPresenceRadar.ingestHumanSpeechPcm(voiceChunk, rms)
                            onInputAmplitude(uiAmp)
                            onPcmInputChunk(voiceChunk)
                        } else if (gateOpen) {
                            val silentDuration = now - lastLoudMs
                            if (silentDuration <= 460L) {
                                onInputAmplitude((rms * 2.5f).coerceIn(0f, 0.35f))
                                onPcmInputChunk(chunk)
                                if (speechStartMs > 0L && !thinkingNotified &&
                                    (lastLoudMs - speechStartMs) >= USER_SPEECH_MIN_MS &&
                                    silentDuration >= 400L
                                ) {
                                    thinkingNotified = true
                                    speechStartMs = 0L
                                    onUserSpeechPauseDetected()
                                }
                            } else {
                                gateOpen = false
                                speechStartMs = 0L
                                onInputAmplitude(0f)
                                // Stream pure digital zero silence so Gemini Live server VAD closes turn cleanly!
                                onPcmInputChunk(if (read == digitalZeroChunk.size) digitalZeroChunk else ByteArray(read))
                            }
                        } else {
                            onInputAmplitude(0f)
                            if (preRoll.size >= 3) preRoll.removeFirst()
                            preRoll.addLast(chunk)
                            // Continuous pure digital-zero silence keeps Gemini Live VAD 100% responsive with zero fan hiss
                            onPcmInputChunk(if (read == digitalZeroChunk.size) digitalZeroChunk else ByteArray(read))
                        }
                    } else {
                        // Optional Owner Voice Lock (only when explicitly enabled by user)
                        if (rms >= 0.0065f) {
                            if (speechStartMs == 0L) speechStartMs = now
                            lastLoudMs = now
                            thinkingNotified = false
                            if (!gateOpen) {
                                gateOpen = true
                                trailingSilenceLeft = 10
                                guardPendingChunks.clear()
                                guardDecision = 0
                                lastGuardVerifyMs = now
                                while (preRoll.isNotEmpty()) {
                                    guardPendingChunks.add(preRoll.removeFirst())
                                }
                            }
                            RoomPresenceRadar.ingestHumanSpeechPcm(voiceChunk, rms)
                            if (guardDecision == 1) {
                                onInputAmplitude(uiAmp)
                                onPcmInputChunk(voiceChunk)
                            } else if (guardDecision == 0) {
                                guardPendingChunks.add(voiceChunk)
                                if (guardPendingChunks.size >= 8) {
                                    val totalBytes = guardPendingChunks.sumOf { it.size }
                                    val merged = ByteArray(totalBytes)
                                    var off = 0
                                    for (c in guardPendingChunks) {
                                        System.arraycopy(c, 0, merged, off, c.size)
                                        off += c.size
                                    }
                                    val verdict = OwnerVoiceGuard.verifySpeaker(context, merged, ownerVoiceStrictMode)
                                    if (verdict.isOwner) {
                                        guardDecision = 1
                                        lastGuardVerifyMs = now
                                        onInputAmplitude(uiAmp)
                                        for (c in guardPendingChunks) onPcmInputChunk(c)
                                        guardPendingChunks.clear()
                                    } else {
                                        guardDecision = -1
                                        guardPendingChunks.clear()
                                        onInputAmplitude(0f)
                                    }
                                } else {
                                    onInputAmplitude(uiAmp * 0.35f)
                                }
                            } else {
                                onInputAmplitude(0f)
                            }
                        } else if (gateOpen) {
                            val silentDuration = now - lastLoudMs
                            if (silentDuration <= SPEECH_GATE_HANG_MS) {
                                if (guardDecision == 1) {
                                    onInputAmplitude(uiAmp * 0.4f)
                                    onPcmInputChunk(voiceChunk)
                                    if (speechStartMs > 0L && !thinkingNotified &&
                                        (lastLoudMs - speechStartMs) >= USER_SPEECH_MIN_MS &&
                                        silentDuration >= USER_PAUSE_THINKING_MS
                                    ) {
                                        thinkingNotified = true
                                        speechStartMs = 0L
                                        onUserSpeechPauseDetected()
                                    }
                                } else {
                                    onInputAmplitude(0f)
                                }
                            } else if (trailingSilenceLeft > 0) {
                                trailingSilenceLeft--
                                onInputAmplitude(0f)
                                if (guardDecision == 1) {
                                    onPcmInputChunk(ByteArray(read))
                                }
                            } else {
                                gateOpen = false
                                speechStartMs = 0L
                                guardPendingChunks.clear()
                                guardDecision = 0
                                onInputAmplitude(0f)
                            }
                        } else {
                            onInputAmplitude(0f)
                            if (preRoll.size >= 3) preRoll.removeFirst()
                            preRoll.addLast(voiceChunk)
                        }
                    }
                } else if (isMuted) {
                    gateOpen = false
                    guardPendingChunks.clear()
                    guardDecision = 0
                    preRoll.clear()
                    onInputAmplitude(0f)
                    speechStartMs = 0L
                    lastLoudMs = 0L
                    thinkingNotified = false
                }
            }
        }
    }

    private fun schedulePlaybackFinishedTransition() {
        drainJob?.cancel()
        drainJob = scope.launch {
            delay(DAC_DRAIN_MS)
            if (isRunning && pendingAudioChunks.get() == 0 && serverTurnCompleted) {
                lastPlaybackEndMs = System.currentTimeMillis()
                onOutputAmplitude(0f)
                if (isPlayingOutLoud) {
                    isPlayingOutLoud = false
                    onPlaybackStateChanged(false)
                }
            }
        }
    }

    fun markServerTurnComplete() {
        serverTurnCompleted = true
        serverTurnStartedMs = 0L
        if (pendingAudioChunks.get() == 0) {
            if (isPlayingOutLoud) {
                schedulePlaybackFinishedTransition()
            } else {
                onOutputAmplitude(0f)
                onPlaybackStateChanged(false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createCleanMicRecord(bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            rec?.release()
        }
        return null
    }

    private fun requestMediaAudioFocus() {
        runCatching {
            if (audioManager.mode != AudioManager.MODE_NORMAL) {
                audioManager.mode = AudioManager.MODE_NORMAL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .apply {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                                }
                            }
                            .build()
                    )
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }
    }

    fun playPcm24k(pcmBytes: ByteArray) {
        if (!isRunning || pcmBytes.isEmpty()) return
        if (serverTurnCompleted) serverTurnStartedMs = System.currentTimeMillis()
        serverTurnCompleted = false
        drainJob?.cancel()
        if (!isPlayingOutLoud) {
            isPlayingOutLoud = true
            onPlaybackStateChanged(true)
        }
        pendingAudioChunks.incrementAndGet()
        lastPlaybackEndMs = System.currentTimeMillis() + 60L
        playbackChannel.trySend(pcmBytes)
    }

    fun flushPlayback() {
        drainJob?.cancel()
        while (playbackChannel.tryReceive().isSuccess) {
            // Clear queued audio immediately on genuine barge-in
        }
        pendingAudioChunks.set(0)
        serverTurnCompleted = true
        isPlayingOutLoud = false
        lastPlaybackEndMs = 0L
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
            onOutputAmplitude(0f)
        }
        onPlaybackStateChanged(false)
    }

    fun stop() {
        isRunning = false
        isMicRequested = false
        serverTurnStartedMs = 0L
        isPlayingOutLoud = false
        serverTurnCompleted = true
        pendingAudioChunks.set(0)
        drainJob?.cancel()
        drainJob = null
        recordJob?.cancel()
        recordJob = null
        playJob?.cancel()
        playJob = null
        playbackChannel.close()

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { autoGain?.release() }
        autoGain = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null

        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            }
        }

        onInputAmplitude(0f)
        onOutputAmplitude(0f)
    }

    private fun boostMicPcm(raw: ByteArray, gain: Float): ByteArray {
        val out = ByteArray(raw.size)
        var i = 0
        while (i + 1 < raw.size) {
            val lo = raw[i].toInt() and 0xFF
            val hi = raw[i + 1].toInt()
            val s = ((hi shl 8) or lo).toFloat() / 32768f
            val boosted = kotlin.math.tanh((s * gain).toDouble()).toFloat()
            val v = (boosted * 32767f).toInt().coerceIn(-32768, 32767)
            out[i] = (v and 0xFF).toByte()
            out[i + 1] = ((v shr 8) and 0xFF).toByte()
            i += 2
        }
        return out
    }

    private fun calculateNormalizedRms(pcm16Le: ByteArray): Float {
        if (pcm16Le.size < 2) return 0f
        var sumSq = 0.0
        val sampleCount = pcm16Le.size / 2
        var i = 0
        while (i + 1 < pcm16Le.size) {
            val lo = pcm16Le[i].toInt() and 0xFF
            val hi = pcm16Le[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample * sample
            i += 2
        }
        val rms = sqrt(sumSq / sampleCount)
        return (rms / 7000.0).toFloat().coerceIn(0f, 1f)
    }
}
