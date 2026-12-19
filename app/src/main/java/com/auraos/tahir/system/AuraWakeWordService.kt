package com.auraos.tahir.system

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.auraos.tahir.AuraApplication
import com.auraos.tahir.MainActivity
import com.auraos.tahir.R
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.GeminiKeyPool
import com.auraos.tahir.live.AuraLiveForegroundService
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraSquadPersona
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.getFeatureConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * AURA OS v18.5.0 — Offline Sherpa-ONNX English Direct-Name Wake-Word Engine + Owner Voice Guard.
 *
 * - 100% offline Sherpa-ONNX Zipformer KWS (GigaSpeech 3.3M int8, ~5 MB): zero internet, zero API cost, zero system beep.
 * - Direct English agent names ONLY — NO "Hey" / "Hi" required:
 *   MAYA | MAYRA | LYRA | ULTRON | JARVIS | ARGUS | NOVA
 *   Saying just the name (or with any natural prefix like "Hey Maya", "Oye Ultron") instantly wakes
 *   FULL Gemini Live AND switches straight to that exact agent!
 * - Layer 1 Owner Voice Guard: checks the last 1.4s PCM ring buffer against the enrolled owner voiceprint
 *   before accepting any wake trigger, preventing friends or nearby people from waking your phone.
 * - Graceful automatic fallback to silent VAD if KWS assets are ever unavailable.
 */
class AuraWakeWordService : Service() {

    companion object {
        private const val NOTIFICATION_ID = 4109
        private const val SAMPLE_RATE = 16000
        private const val KWS_CHUNK_SAMPLES = 1280 // 80ms @ 16kHz
        private const val RING_CHUNKS = 18         // ~1.44s ring buffer for Owner Voice Guard
        private const val WAKE_COOLDOWN_MS = 2800L

        // Fallback silent VAD constants
        private const val FRAME_SAMPLES = 640
        private const val VAD_START_RMS = 0.012f
        private const val VAD_CONTINUE_RMS = 0.007f
        private const val PRE_ROLL_FRAMES = 8
        private const val MIN_SPEECH_FRAMES = 5
        private const val MAX_SPEECH_FRAMES = 48
        private const val SILENCE_END_FRAMES = 7

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            if (!PermissionManager.hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
                isRunning = false
                AuraRuntimeHub.pushAgentActivity("Wake Word paused: grant Microphone permission in Settings.")
                return
            }
            val intent = Intent(context, AuraWakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AuraWakeWordService::class.java))
        }
    }

    private val destroyed = AtomicBoolean(false)
    private var listenThread: Thread? = null
    @Volatile
    private var lastNotifiedLabel: String = ""
    @Volatile
    private var lastWakeMs: Long = 0L

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!PermissionManager.hasPermission(applicationContext, android.Manifest.permission.RECORD_AUDIO)) {
            isRunning = false
            AuraRuntimeHub.pushAgentActivity("Wake Word paused: grant Microphone permission in Settings.")
            stopSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        destroyed.set(false)
        val settings = AuraConfigStore(applicationContext).load()
        val label = buildStandbyStatusLabel(settings)
        lastNotifiedLabel = label
        if (!startForegroundSafe(label)) {
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        startWakeEngineLoop()
        return START_STICKY
    }

    private fun buildStandbyStatusLabel(settings: AuraSettings): String {
        val guardActive = settings.ownerVoiceLockEnabled && OwnerVoiceGuard.hasEnrolledVoiceprint(applicationContext)
        return if (guardActive) "Sherpa Offline KWS · Owner Voice Guard ON" else "Sherpa Offline KWS · Direct Name Wake"
    }

    private fun initSherpaSpotter(strictMode: Boolean): Pair<KeywordSpotter, OnlineStream>? {
        return runCatching {
            val config = KeywordSpotterConfig(
                featConfig = getFeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "sherpa_kws/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                        decoder = "sherpa_kws/decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                        joiner = "sherpa_kws/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
                    ),
                    tokens = "sherpa_kws/tokens.txt",
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                    modelType = "zipformer2"
                ),
                keywordsFile = "sherpa_kws/keywords.txt",
                keywordsScore = 2.0f,
                keywordsThreshold = if (strictMode) 0.22f else 0.16f,
                numTrailingBlanks = 1
            )
            val spotter = KeywordSpotter(assetManager = applicationContext.assets, config = config)
            val stream = spotter.createStream()
            spotter to stream
        }.onFailure { e ->
            AuraRuntimeHub.pushAgentActivity(
                "Sherpa-ONNX model not loaded (${e.javaClass.simpleName}: ${e.message?.take(80)}). Using fallback wake mode."
            )
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun startWakeEngineLoop() {
        if (listenThread?.isAlive == true) return
        listenThread = Thread {
            val initialSettings = AuraConfigStore(applicationContext).load()
            val sherpaPair = initSherpaSpotter(initialSettings.ownerVoiceStrictMode)
            if (sherpaPair != null) {
                AuraRuntimeHub.pushAgentActivity("Sherpa-ONNX Offline Wake · Listening for AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS, NOVA")
                runSherpaOfflineLoop(sherpaPair.first, sherpaPair.second)
            } else {
                AuraRuntimeHub.pushAgentActivity("Silent Wake-Word Standby · Fallback Mode")
                runFallbackSilentVadLoop()
            }
        }.apply {
            name = "AuraSherpaWakeWord"
            isDaemon = true
            start()
        }
    }

    @SuppressLint("MissingPermission")
    private fun runSherpaOfflineLoop(spotter: KeywordSpotter, stream: OnlineStream) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(KWS_CHUNK_SAMPLES * 4)

        val pcmRing = ArrayDeque<ByteArray>(RING_CHUNKS + 1)
        val shortBuf = ShortArray(KWS_CHUNK_SAMPLES)
        val floatBuf = FloatArray(KWS_CHUNK_SAMPLES)
        var recorder: AudioRecord? = null

        try {
            while (!destroyed.get()) {
                try {
                    // Release mic completely while Live Core is already active
                    if (liveHoldsMic()) {
                        runCatching { recorder?.stop(); recorder?.release() }
                        recorder = null
                        pcmRing.clear()
                        spotter.reset(stream)
                        Thread.sleep(450L)
                        continue
                    }

                    val settings = AuraConfigStore(applicationContext).load()
                    if (!settings.wakeWordEnabled) {
                        stopSelf()
                        return
                    }

                    val label = buildStandbyStatusLabel(settings)
                    if (label != lastNotifiedLabel) {
                        lastNotifiedLabel = label
                        updateNotification(label)
                    }

                    if (recorder == null) {
                        val rec = AudioRecord(
                            MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            SAMPLE_RATE,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf * 2
                        )
                        if (rec.state != AudioRecord.STATE_INITIALIZED) {
                            rec.release()
                            Thread.sleep(1000L)
                            continue
                        }
                        rec.startRecording()
                        recorder = rec
                    }

                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read < 0) {
                        runCatching { recorder?.stop(); recorder?.release() }
                        recorder = null
                        Thread.sleep(400L)
                        continue
                    }
                    if (read == 0) {
                        Thread.sleep(25L)
                        continue
                    }

                    // Convert to float [-1, 1] for Sherpa-ONNX and store PCM16 bytes in ring buffer for Owner Voice Guard
                    val chunkBytes = ByteArray(read * 2)
                    val feedSamples = if (read == KWS_CHUNK_SAMPLES) floatBuf else FloatArray(read)
                    for (i in 0 until read) {
                        val s = shortBuf[i].toInt()
                        feedSamples[i] = s / 32768.0f
                        chunkBytes[i * 2] = (s and 0xFF).toByte()
                        chunkBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                    }
                    if (pcmRing.size >= RING_CHUNKS) pcmRing.removeFirst()
                    pcmRing.addLast(chunkBytes)

                    stream.acceptWaveform(feedSamples, sampleRate = SAMPLE_RATE)

                    while (spotter.isReady(stream)) {
                        spotter.decode(stream)
                        val result = spotter.getResult(stream)
                        val rawKw = result.keyword.trim()
                        if (rawKw.isNotBlank()) {
                            spotter.reset(stream)
                            val now = System.currentTimeMillis()
                            if (now - lastWakeMs < WAKE_COOLDOWN_MS) continue

                            val matchedPersona = resolveDetectedKeywordToPersona(rawKw)
                            if (matchedPersona != null) {
                                val latestSettings = AuraConfigStore(applicationContext).load()
                                // LAYER 1 OWNER VOICE GUARD CHECK
                                if (latestSettings.ownerVoiceLockEnabled &&
                                    OwnerVoiceGuard.hasEnrolledVoiceprint(applicationContext)
                                ) {
                                    val ringPcm = flattenRingBuffer(pcmRing)
                                    val verdict = OwnerVoiceGuard.verifySpeaker(
                                        context = applicationContext,
                                        pcm16k = ringPcm,
                                        strictMode = latestSettings.ownerVoiceStrictMode
                                    )
                                    if (!verdict.isOwner) {
                                        AuraRuntimeHub.pushAgentActivity(
                                            "Voice Guard · Blocked non-owner '${matchedPersona.name}' (${verdict.reason})"
                                        )
                                        pcmRing.clear()
                                        continue
                                    }
                                }

                                lastWakeMs = now
                                // Release mic BEFORE starting Live Core so AudioRecord never collides!
                                runCatching { recorder?.stop(); recorder?.release() }
                                recorder = null
                                pcmRing.clear()

                                wakeAgentIntoFullLive(matchedPersona, latestSettings)
                                Thread.sleep(1600L)
                                break
                            }
                        }
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    runCatching { recorder?.stop(); recorder?.release() }
                    recorder = null
                    runCatching { Thread.sleep(600L) }
                }
            }
        } finally {
            runCatching { recorder?.stop(); recorder?.release() }
            runCatching { stream.release() }
            runCatching { spotter.release() }
        }
    }

    private fun resolveDetectedKeywordToPersona(rawKeyword: String): AuraSquadPersona? {
        val clean = rawKeyword
            .uppercase()
            .substringAfter("@", rawKeyword.uppercase())
            .replace("_", " ")
            .trim()
        return when {
            clean.contains("AURA") -> AuraPersonaSquad.bySoulId(AuraConfigStore(applicationContext).load().soulId)
            clean.contains("MAYRA") || clean.contains("MYRA") -> AuraPersonaSquad.bySoulId("mayra_gf")
            clean.contains("MAYA") -> AuraPersonaSquad.bySoulId("life_partner")
            clean.contains("LYRA") || clean.contains("LIRA") -> AuraPersonaSquad.bySoulId("caring_companion")
            clean.contains("ULTRON") || clean.contains("ALTRON") || clean.contains("আলট্রন") -> AuraPersonaSquad.bySoulId("tactical_ultron")
            clean.contains("JARVIS") || clean.contains("JARVISH") || clean.contains("জারভিস") -> AuraPersonaSquad.bySoulId("tactical_jarvis")
            clean.contains("ARGUS") || clean.contains("ARCUS") || clean.contains("ARKAS") || clean.contains("ARGOS") || clean.contains("ARAGUS") || clean.contains("আরগাস") -> AuraPersonaSquad.bySoulId("tactical_argus")
            clean.contains("NOVA") -> AuraPersonaSquad.bySoulId("smart_friend")
            else -> AuraPersonaSquad.resolveByKeyword(clean)
        }
    }

    private fun wakeAgentIntoFullLive(persona: AuraSquadPersona, currentSettings: AuraSettings) {
        val store = AuraConfigStore(applicationContext)
        val defaultMood = when (persona.soulId) {
            "tactical_ultron", "tactical_argus", "tactical_jarvis" -> "focused"
            "mayra_gf", "life_partner" -> "affectionate_partner"
            "caring_companion" -> "caring"
            else -> "friendly"
        }
        val updated = currentSettings.copy(
            soulId = persona.soulId,
            voiceName = persona.voiceName,
            moodId = defaultMood
        )
        store.save(updated)
        AuraRuntimeHub.notifySettingsChanged()
        AuraRuntimeHub.triggerPersonaTransition(persona)

        store.setLastHandoffNote(
            "The user (${updated.userName}) just woke you (${persona.name}) up directly by calling your name. " +
                "Immediately greet them in 1 short, natural, energetic line in their language " +
                "(for example: 'হ্যাঁ, আমি রেডি আছি—বলো কী করতে হবে?' or 'Haan, main ready hoon, bolo kya karna hai?') " +
                "and then listen for their command."
        )
        runCatching { AuraHaptics.play(applicationContext, AuraPhysicalGesture.BACK_TAP) }
        AuraRuntimeHub.pushAgentActivity("${persona.name} · Direct Wake-Up -> FULL Live ON")
        AuraLiveForegroundService.startLive(applicationContext)
    }

    private fun liveHoldsMic(): Boolean {
        if (OwnerVoiceGuard.isEnrolling || com.auraos.tahir.live.LiveAudioEngine.isMicRequested) return true
        val st = AuraRuntimeHub.connectionState.value
        return st != LiveConnectionState.OFFLINE && st != LiveConnectionState.ERROR
    }

    private fun flattenRingBuffer(ring: ArrayDeque<ByteArray>): ByteArray {
        val total = ring.sumOf { it.size }
        val out = ByteArray(total)
        var offset = 0
        for (chunk in ring) {
            System.arraycopy(chunk, 0, out, offset, chunk.size)
            offset += chunk.size
        }
        return out
    }

    @SuppressLint("MissingPermission")
    private fun runFallbackSilentVadLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        val preRoll = ArrayDeque<ByteArray>(PRE_ROLL_FRAMES + 1)
        val speechBuf = ByteArrayOutputStream(SAMPLE_RATE * 2 * 3)
        var recorder: AudioRecord? = null

        while (!destroyed.get()) {
            try {
                if (liveHoldsMic()) {
                    runCatching { recorder?.stop(); recorder?.release() }
                    recorder = null
                    Thread.sleep(500L)
                    continue
                }

                val settings = AuraConfigStore(applicationContext).load()
                if (!settings.wakeWordEnabled) {
                    stopSelf()
                    return
                }

                if (recorder == null) {
                    val rec = runCatching {
                        AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            SAMPLE_RATE,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf * 2
                        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                    }.getOrNull() ?: AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                    if (rec.state != AudioRecord.STATE_INITIALIZED) {
                        rec.release()
                        Thread.sleep(1000L)
                        continue
                    }
                    rec.startRecording()
                    recorder = rec
                }

                val frameBytes = ByteArray(FRAME_SAMPLES * 2)
                var inSpeech = false
                var deadRecorder = false
                var speechFrames = 0
                var silenceFrames = 0
                preRoll.clear()
                speechBuf.reset()

                while (!destroyed.get() && !liveHoldsMic()) {
                    val read = recorder.read(frameBytes, 0, frameBytes.size)
                    if (read < 0) {
                        deadRecorder = true
                        break
                    }
                    if (read == 0) {
                        Thread.sleep(30L)
                        continue
                    }
                    val rms = computeRms(frameBytes, read)

                    if (!inSpeech) {
                        val copy = frameBytes.copyOf(read)
                        if (preRoll.size >= PRE_ROLL_FRAMES) preRoll.removeFirst()
                        preRoll.addLast(copy)

                        if (rms >= VAD_START_RMS) {
                            inSpeech = true
                            speechFrames = 1
                            silenceFrames = 0
                            speechBuf.reset()
                            for (p in preRoll) speechBuf.write(p)
                        }
                    } else {
                        speechBuf.write(frameBytes, 0, read)
                        speechFrames++
                        if (rms < VAD_CONTINUE_RMS) {
                            silenceFrames++
                        } else {
                            silenceFrames = 0
                        }
                        if (silenceFrames >= SILENCE_END_FRAMES || speechFrames >= MAX_SPEECH_FRAMES) {
                            break
                        }
                    }
                }

                if (deadRecorder) {
                    runCatching { recorder?.stop(); recorder?.release() }
                    recorder = null
                    Thread.sleep(400L)
                    continue
                }
                if (destroyed.get() || liveHoldsMic()) {
                    continue
                }

                if (inSpeech && speechFrames >= MIN_SPEECH_FRAMES) {
                    val pcm = speechBuf.toByteArray()
                    val latestSettings = AuraConfigStore(applicationContext).load()
                    if (latestSettings.ownerVoiceLockEnabled &&
                        OwnerVoiceGuard.hasEnrolledVoiceprint(applicationContext)
                    ) {
                        val verdict = OwnerVoiceGuard.verifySpeaker(
                            applicationContext,
                            pcm,
                            latestSettings.ownerVoiceStrictMode
                        )
                        if (!verdict.isOwner) continue
                    }
                    val detectedName = verifyWakeNameViaCloudFallback(pcm, latestSettings)
                    val matchedPersona = detectedName?.let { resolveDetectedKeywordToPersona(it) }
                    if (matchedPersona != null) {
                        runCatching { recorder?.stop(); recorder?.release() }
                        recorder = null
                        wakeAgentIntoFullLive(matchedPersona, latestSettings)
                        Thread.sleep(1500L)
                    }
                }
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                runCatching { recorder?.stop(); recorder?.release() }
                recorder = null
                runCatching { Thread.sleep(600L) }
            }
        }
        runCatching { recorder?.stop(); recorder?.release() }
    }

    private fun verifyWakeNameViaCloudFallback(pcm16k: ByteArray, settings: AuraSettings): String? {
        val apiKey = GeminiKeyPool.activeKey(settings).trim()
        if (apiKey.isBlank()) return null

        val wavBytes = wrapPcmAsWav(pcm16k, SAMPLE_RATE, 1, 16)
        val audioB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)

        val prompt = "Strict wake-word detector. Did the speaker call any of these exact agent names: " +
            "AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS, NOVA (with or without Hey/Hi/Oye)? " +
            "If YES, reply with ONLY that single uppercase name (e.g. MAYA). " +
            "Otherwise reply NO."

        val bodyJson = JsonObject().apply {
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", prompt) })
                        add(JsonObject().apply {
                            add("inline_data", JsonObject().apply {
                                addProperty("mime_type", "audio/wav")
                                addProperty("data", audioB64)
                            })
                        })
                    })
                })
            })
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", 0.0)
                addProperty("maxOutputTokens", 8)
            })
        }

        val models = listOf(settings.fastSwarmModel, settings.swarmModel, "gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-4-hydrogen").distinct().filter { it.isNotBlank() }
        for (model in models) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                val req = Request.Builder()
                    .url(url)
                    .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val txt = resp.body?.string().orEmpty()
                    val root = JsonParser.parseString(txt).asJsonObject
                    val reply = root.getAsJsonArray("candidates")
                        ?.firstOrNull()?.asJsonObject
                        ?.getAsJsonObject("content")
                        ?.getAsJsonArray("parts")
                        ?.firstOrNull()?.asJsonObject
                        ?.get("text")?.asString?.trim()?.uppercase().orEmpty()
                    if (reply.isBlank() || reply.startsWith("NO")) return null
                    return reply
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun computeRms(buf: ByteArray, len: Int): Float {
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < len) {
            val lo = buf[i].toInt() and 0xFF
            val hi = buf[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toFloat() / 32768f
            sumSq += sample * sample
            count++
            i += 2
        }
        return if (count > 0) sqrt(sumSq / count).toFloat() else 0f
    }

    private fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val dataSize = pcm.size
        val chunkSize = 36 + dataSize
        val out = ByteArray(44 + dataSize)

        fun writeStr(offset: Int, s: String) {
            for (i in s.indices) out[offset + i] = s[i].code.toByte()
        }
        fun writeIntLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
            out[offset + 2] = ((v shr 16) and 0xFF).toByte()
            out[offset + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun writeShortLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
        }

        writeStr(0, "RIFF")
        writeIntLE(4, chunkSize)
        writeStr(8, "WAVE")
        writeStr(12, "fmt ")
        writeIntLE(16, 16)
        writeShortLE(20, 1)
        writeShortLE(22, channels)
        writeIntLE(24, sampleRate)
        writeIntLE(28, byteRate)
        writeShortLE(32, channels * bitsPerSample / 8)
        writeShortLE(34, bitsPerSample)
        writeStr(36, "data")
        writeIntLE(40, dataSize)
        System.arraycopy(pcm, 0, out, 44, dataSize)
        return out
    }

    private fun buildNotification(statusLabel: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, AuraApplication.CHANNEL_LIVE_BRAIN)
            .setContentTitle("AURA OS · $statusLabel")
            .setContentText("Say AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS or NOVA to wake Live")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateNotification(statusLabel: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(statusLabel))
        }
    }

    private fun startForegroundSafe(statusLabel: String): Boolean {
        val notif = buildNotification(statusLabel)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
            true
        }.getOrDefault(false)
    }

    override fun onDestroy() {
        destroyed.set(true)
        isRunning = false
        listenThread?.interrupt()
        listenThread = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
