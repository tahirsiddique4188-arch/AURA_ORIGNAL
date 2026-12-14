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
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.auraos.tahir.AuraApplication
import com.auraos.tahir.MainActivity
import com.auraos.tahir.R
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.live.AuraLiveForegroundService
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.live.LiveConnectionState
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * AURA OS v12.8 — 100% Silent VAD-Gated + Strict Dynamic Persona-Locked Wake-Word Engine.
 * - ZERO repetitive "ting-ting" chimes (silent 16kHz AudioRecord VAD ear + 450ms beep-stream mute).
 * - STRICT PERSONA WAKE-WORD LOCK: Automatically locks ONLY to the currently active squad persona:
 *   * AURA PRIME (Aoede) -> ONLY "Hey AURA" / "AURA" / "অরা"
 *   * NOVA (Leda)        -> ONLY "Hey NOVA" / "NOVA" / "নোভা"
 *   * LYRA (Despina)     -> ONLY "Hey LYRA" / "LYRA" / "লাইরা"
 *   * APEX (Charon)      -> ONLY "Hey APEX" / "APEX" / "এপেক্স"
 *   * VEX (Fenrir)       -> ONLY "Hey VEX" / "VEX" / "ভেক্স"
 *   * SHADOW (Puck)      -> ONLY "Hey SHADOW" / "SHADOW" / "শ্যাডো"
 *   * ULTRON (Orus)      -> ONLY "Hey ULTRON" / "ULTRON" / "আল্ট্রন"
 *   Calling any other persona's name will NOT wake it up!
 */
class AuraWakeWordService : Service() {

    private data class PersonaWakeProfile(
        val displayName: String,
        val primaryCue: String,
        val phrases: List<String>
    )

    companion object {
        private const val NOTIFICATION_ID = 4109
        private const val VAD_SAMPLE_RATE = 16000
        private const val VAD_SPEECH_RMS_THRESHOLD = 0.048f

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private val isCheckingSpeech = AtomicBoolean(false)
    private val destroyed = AtomicBoolean(false)
    private var vadThread: Thread? = null
    private var beepMuted = false
    @Volatile
    private var lastNotifiedPersonaName: String = ""

    private val unmuteBeepRunnable = Runnable {
        restoreBeepStreams()
    }

    private fun resolveActiveWakeProfile(settings: AuraSettings): PersonaWakeProfile {
        val voice = settings.voiceName.trim().lowercase()
        val soul = settings.soulId.trim().lowercase()
        return when {
            voice == "orus" || soul == "tactical_ultron" -> PersonaWakeProfile(
                displayName = "ULTRON",
                primaryCue = "Hey ULTRON",
                phrases = listOf(
                    "hey ultron", "hi ultron", "hello ultron", "ok ultron", "ultron", "altron", "oltron",
                    "আল্ট্রন", "আল্ট্ররন", "আলট্রন", "হেই আল্ট্রন", "হ্যালো আল্ট্রন", "হে আল্ট্রন"
                )
            )
            voice == "leda" -> PersonaWakeProfile(
                displayName = "NOVA",
                primaryCue = "Hey NOVA",
                phrases = listOf(
                    "hey nova", "hi nova", "hello nova", "ok nova", "nova", "noba",
                    "নোভা", "নোবা", "হেই নোভা", "হ্যালো নোভা", "হে নোভা"
                )
            )
            voice == "despina" -> PersonaWakeProfile(
                displayName = "LYRA",
                primaryCue = "Hey LYRA",
                phrases = listOf(
                    "hey lyra", "hi lyra", "hello lyra", "ok lyra", "lyra", "laira", "lara",
                    "লাইরা", "লায়রা", "হেই লাইরা", "হ্যালো লাইরা", "হে লাইরা"
                )
            )
            voice == "charon" -> PersonaWakeProfile(
                displayName = "APEX",
                primaryCue = "Hey APEX",
                phrases = listOf(
                    "hey apex", "hi apex", "hello apex", "ok apex", "apex", "apeks",
                    "এপেক্স", "অ্যাপেক্স", "হেই এপেক্স", "হ্যালো এপেক্স", "হে এপেক্স"
                )
            )
            voice == "fenrir" || soul == "bold_symbiote" -> PersonaWakeProfile(
                displayName = "VEX",
                primaryCue = "Hey VEX",
                phrases = listOf(
                    "hey vex", "hi vex", "hello vex", "ok vex", "vex", "bex",
                    "ভেক্স", "হেই ভেক্স", "হ্যালো ভেক্স", "হে ভেক্স"
                )
            )
            voice == "puck" || soul == "stealth_shadow" -> PersonaWakeProfile(
                displayName = "SHADOW",
                primaryCue = "Hey SHADOW",
                phrases = listOf(
                    "hey shadow", "hi shadow", "hello shadow", "ok shadow", "shadow", "shado",
                    "শ্যাডো", "স্যাডো", "হেই শ্যাডো", "হ্যালো শ্যাডো", "হে শ্যাডো"
                )
            )
            else -> PersonaWakeProfile(
                displayName = "AURA",
                primaryCue = "Hey AURA",
                phrases = listOf(
                    "hey aura", "hi aura", "hello aura", "ok aura", "aura", "hey ora", "ora",
                    "অরা", "ওরা", "হেই অরা", "হ্যালো অরা", "হে অরা"
                )
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val profile = resolveActiveWakeProfile(AuraConfigStore(applicationContext).load())
        lastNotifiedPersonaName = profile.displayName
        promoteToForeground(profile)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = AuraConfigStore(applicationContext).load()
        if (!settings.wakeWordEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateNotificationIfPersonaChanged(settings)
        startSilentVadLoop()
        return START_STICKY
    }

    private fun updateNotificationIfPersonaChanged(settings: AuraSettings) {
        val profile = resolveActiveWakeProfile(settings)
        if (profile.displayName != lastNotifiedPersonaName) {
            lastNotifiedPersonaName = profile.displayName
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, buildNotification(profile))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startSilentVadLoop() {
        if (vadThread?.isAlive == true) return
        vadThread = Thread {
            var recorder: AudioRecord? = null
            val minBuf = AudioRecord.getMinBufferSize(
                VAD_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val buffer = ByteArray(1600)
            var consecutiveVoiceFrames = 0

            try {
                while (!destroyed.get() && !Thread.currentThread().isInterrupted) {
                    val settings = AuraConfigStore(applicationContext).load()
                    if (!settings.wakeWordEnabled) {
                        mainHandler.post { stopSelf() }
                        break
                    }
                    // Keep notification & active wake-word instantly synced whenever persona switches
                    updateNotificationIfPersonaChanged(settings)

                    val liveState = AuraRuntimeHub.connectionState.value
                    val liveBusy = liveState != LiveConnectionState.OFFLINE && liveState != LiveConnectionState.ERROR
                    if (liveBusy || isCheckingSpeech.get()) {
                        if (recorder != null) {
                            runCatching { recorder.stop() }
                            runCatching { recorder.release() }
                            recorder = null
                        }
                        consecutiveVoiceFrames = 0
                        Thread.sleep(450L)
                        continue
                    }

                    if (recorder == null) {
                        recorder = runCatching {
                            AudioRecord(
                                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                                VAD_SAMPLE_RATE,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                minBuf
                            )
                        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                        if (recorder != null) {
                            runCatching { recorder.startRecording() }
                        } else {
                            Thread.sleep(1500L)
                            continue
                        }
                    }

                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) {
                        Thread.sleep(120L)
                        continue
                    }

                    val rms = computeRms(buffer, read)
                    if (rms >= VAD_SPEECH_RMS_THRESHOLD) {
                        consecutiveVoiceFrames++
                        if (consecutiveVoiceFrames >= 3) {
                            consecutiveVoiceFrames = 0
                            runCatching { recorder.stop() }
                            runCatching { recorder.release() }
                            recorder = null
                            if (isCheckingSpeech.compareAndSet(false, true)) {
                                mainHandler.post { runSingleSilentWakeCheck() }
                            }
                            Thread.sleep(300L)
                        }
                    } else {
                        consecutiveVoiceFrames = 0
                    }
                }
            } catch (_: InterruptedException) {
                // Clean shutdown
            } catch (_: Exception) {
                // Safe exit
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
            }
        }.apply {
            name = "AuraSilentWakeVad"
            start()
        }
    }

    private fun computeRms(pcm: ByteArray, length: Int): Float {
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toDouble() / 32768.0
            sumSq += sample * sample
            count++
            i += 2
        }
        return if (count > 0) sqrt(sumSq / count).toFloat() else 0f
    }

    private fun muteBeepStreamsBriefly() {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (!beepMuted) {
                am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
                am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
                if (!am.isMusicActive) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                }
                beepMuted = true
            }
            mainHandler.removeCallbacks(unmuteBeepRunnable)
            mainHandler.postDelayed(unmuteBeepRunnable, 450L)
        }
    }

    private fun restoreBeepStreams() {
        if (!beepMuted) return
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        }
        beepMuted = false
    }

    private fun runSingleSilentWakeCheck() {
        if (destroyed.get()) {
            isCheckingSpeech.set(false)
            return
        }
        val liveState = AuraRuntimeHub.connectionState.value
        if (liveState != LiveConnectionState.OFFLINE && liveState != LiveConnectionState.ERROR) {
            isCheckingSpeech.set(false)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
            isCheckingSpeech.set(false)
            return
        }

        try {
            releaseRecognizer()
            muteBeepStreamsBriefly()

            val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    mainHandler.postDelayed(unmuteBeepRunnable, 120L)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    muteBeepStreamsBriefly()
                }

                override fun onError(error: Int) {
                    muteBeepStreamsBriefly()
                    releaseRecognizer()
                    mainHandler.postDelayed({ isCheckingSpeech.set(false) }, 900L)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    releaseRecognizer()
                    if (checkStrictPersonaWakeMatches(matches)) {
                        triggerAuraLive()
                    } else {
                        mainHandler.postDelayed({ isCheckingSpeech.set(false) }, 600L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    if (checkStrictPersonaWakeMatches(partial)) {
                        releaseRecognizer()
                        triggerAuraLive()
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            speechRecognizer = sr
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            }
            sr.startListening(intent)
        } catch (_: Exception) {
            releaseRecognizer()
            restoreBeepStreams()
            mainHandler.postDelayed({ isCheckingSpeech.set(false) }, 1200L)
        }
    }

    /**
     * Strictly matches ONLY the currently active squad persona's wake phrases.
     * Example: When ULTRON is active, ONLY "Ultron" / "আল্ট্রন" wakes it up; "Aura" is ignored.
     */
    private fun checkStrictPersonaWakeMatches(candidates: List<String>): Boolean {
        val activeProfile = resolveActiveWakeProfile(AuraConfigStore(applicationContext).load())
        return candidates.any { raw ->
            val clean = raw.lowercase().trim()
            activeProfile.phrases.any { phrase -> clean.contains(phrase) }
        }
    }

    private fun triggerAuraLive() {
        restoreBeepStreams()
        val settings = AuraConfigStore(applicationContext).load()
        if (settings.apiKey.isNotBlank()) {
            AuraLiveForegroundService.startLive(applicationContext)
        }
        mainHandler.postDelayed({ isCheckingSpeech.set(false) }, 3500L)
    }

    private fun releaseRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun buildNotification(profile: PersonaWakeProfile): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, AuraApplication.CHANNEL_LIVE_BRAIN)
            .setContentTitle("${profile.displayName} Silent Wake-Word Active")
            .setContentText("Say \"${profile.primaryCue}\" to wake up (Strict Persona Lock)")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setSilent(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    private fun promoteToForeground(profile: PersonaWakeProfile) {
        val notification = buildNotification(profile)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        destroyed.set(true)
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        vadThread?.interrupt()
        vadThread = null
        releaseRecognizer()
        restoreBeepStreams()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
