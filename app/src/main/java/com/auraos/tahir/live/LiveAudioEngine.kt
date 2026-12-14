package com.auraos.tahir.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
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
        private const val DAC_DRAIN_MS = 260L // Wait for Android 4x AudioTrack buffer to physically finish playing
        private const val SPEAKER_ECHO_DECAY_MS = 480L // Loudspeaker room reverb decay guard (zero self-hearing)
        private const val HEADPHONE_ECHO_DECAY_MS = 260L // Tighter guard when headphones are connected
        private const val POST_SPEAK_DISCARD_FRAMES = 3 // Flush 150ms of stale AudioRecord kernel buffer on mic reopen
        private const val USER_SPEECH_RMS_THRESHOLD = 0.026f // Real human voice threshold (blocks room hiss & echo clicks)
        private const val SPEECH_GATE_HANG_MS = 650L // Keep mic open 650ms after user stops speaking for natural phrase endings
        private const val USER_SPEECH_MIN_MS = 80L
        private const val USER_PAUSE_THINKING_MS = 420L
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
    private var lastPlaybackEndMs: Long = 0L

    @Volatile
    private var voiceDspProfile: String = "female_melodious"

    @Volatile
    private var voiceMoodId: String = "friendly"

    private var dspLowPassState: Float = 0f
    private var dspPrevSample: Float = 0f
    private var dspPhase: Double = 0.0
    @Volatile
    private var handoffQuietUntilMs: Long = 0L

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
    fun setVoiceDspProfile(profile: String, moodId: String) {
        voiceDspProfile = profile.trim().lowercase()
        voiceMoodId = moodId.trim().lowercase()
        applyPlaybackPitch(audioTrack)
    }

    private fun applyPlaybackPitch(track: AudioTrack?) {
        if (track == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val isAngry = voiceMoodId.contains("angry") || voiceMoodId.contains("fierce")
        val pitch = when (voiceDspProfile) {
            "ultron_metallic" -> if (isAngry) 0.87f else 0.90f
            "male_heavy_intense" -> if (isAngry) 0.90f else 0.94f
            "male_deep" -> if (isAngry) 0.92f else 0.96f
            "female_melodious" -> 1.03f
            "female_bright" -> 1.04f
            "female_warm" -> 1.01f
            else -> 1.0f
        }
        runCatching {
            val params = track.playbackParams
            params.pitch = pitch
            params.speed = 1.0f
            track.playbackParams = params
        }
    }

    private fun processVoiceDsp(rawPcm: ByteArray): ByteArray {
        if (rawPcm.size < 2) return rawPcm
        val out = ByteArray(rawPcm.size)
        val isAngry = voiceMoodId.contains("angry") || voiceMoodId.contains("fierce")
        val isMaleHeavy = voiceDspProfile == "male_heavy_intense" || voiceDspProfile == "male_deep" || voiceDspProfile == "ultron_metallic"
        val isUltron = voiceDspProfile == "ultron_metallic"
        val isFemale = voiceDspProfile.startsWith("female")

        val bassGain = when {
            isUltron -> 0.52f
            voiceDspProfile == "male_heavy_intense" -> if (isAngry) 0.48f else 0.34f
            voiceDspProfile == "male_deep" -> 0.26f
            else -> 0.08f
        }
        val presenceGain = when {
            isFemale -> 0.16f
            isAngry -> 0.14f
            else -> 0.05f
        }
        val lpAlpha = 0.085f // ~320Hz low-shelf crossover @ 24kHz

        var i = 0
        while (i + 1 < rawPcm.size) {
            val lo = rawPcm[i].toInt() and 0xFF
            val hi = rawPcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toFloat() / 32768f

            // 1-pole low-pass for smooth bass warmth
            dspLowPassState += lpAlpha * (sample - dspLowPassState)
            val highDiff = sample - dspPrevSample
            dspPrevSample = sample

            var processed = sample + (dspLowPassState * bassGain) + (highDiff * presenceGain)

            if (isUltron) {
                // Subtle metallic harmonic ring shimmer (keeps speech 100% intelligible!)
                dspPhase += (2.0 * Math.PI * 58.0) / OUTPUT_SAMPLE_RATE
                if (dspPhase > 2.0 * Math.PI) dspPhase -= 2.0 * Math.PI
                val mod = 0.88f + 0.12f * kotlin.math.sin(dspPhase).toFloat()
                processed *= mod
            } else if (isMaleHeavy && isAngry) {
                // Slight commanding drive saturation
                processed *= 1.12f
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
        isRunning = true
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

        val recorder = createCleanMicRecord(inMinBuf * 2)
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

            while (isActive && isRunning) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0 && !isMuted) {
                    val now = System.currentTimeMillis()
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
                    if (rms >= USER_SPEECH_RMS_THRESHOLD) {
                        onInputAmplitude(rms)
                        if (speechStartMs == 0L) speechStartMs = now
                        lastLoudMs = now
                        thinkingNotified = false
                        if (!gateOpen) {
                            gateOpen = true
                            trailingSilenceLeft = 3
                            // Send pre-roll so the first syllable of Bengali/English speech is never clipped
                            while (preRoll.isNotEmpty()) {
                                onPcmInputChunk(preRoll.removeFirst())
                            }
                        }
                        RoomPresenceRadar.ingestHumanSpeechPcm(chunk, rms)
                        onPcmInputChunk(chunk)
                    } else if (gateOpen) {
                        val silentDuration = now - lastLoudMs
                        if (silentDuration <= SPEECH_GATE_HANG_MS) {
                            onInputAmplitude(rms * 0.4f)
                            onPcmInputChunk(chunk)
                            if (speechStartMs > 0L && !thinkingNotified &&
                                (lastLoudMs - speechStartMs) >= USER_SPEECH_MIN_MS &&
                                silentDuration >= USER_PAUSE_THINKING_MS
                            ) {
                                thinkingNotified = true
                                speechStartMs = 0L
                                onUserSpeechPauseDetected()
                            }
                        } else if (trailingSilenceLeft > 0) {
                            // Send clean digital zero-silence frames so Gemini VAD cleanly closes the user turn
                            trailingSilenceLeft--
                            onInputAmplitude(0f)
                            onPcmInputChunk(ByteArray(read))
                        } else {
                            gateOpen = false
                            speechStartMs = 0L
                            onInputAmplitude(0f)
                        }
                    } else {
                        // Ears resting quietly (zero ambient hiss sent to Gemini -> zero phantom self-talk!)
                        onInputAmplitude(0f)
                        if (preRoll.size >= 3) preRoll.removeFirst()
                        preRoll.addLast(chunk)
                    }
                } else if (isMuted) {
                    gateOpen = false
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
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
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
