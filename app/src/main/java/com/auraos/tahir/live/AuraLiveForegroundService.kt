package com.auraos.tahir.live

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Base64
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.auraos.tahir.AuraApplication
import com.auraos.tahir.MainActivity
import com.auraos.tahir.R
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.brain.BrainSyncAgent
import com.auraos.tahir.brain.DirectDriveBrainClient
import com.auraos.tahir.brain.GoogleEcosystemClient
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.swarm.AutonomousRoutineEngine
import com.auraos.tahir.swarm.DeviceActionExecutor
import com.auraos.tahir.swarm.SwarmOrchestrator
import com.auraos.tahir.swarm.SwarmTaskState
import com.auraos.tahir.swarm.SwarmTaskStatus
import com.auraos.tahir.system.AuraAccessibilityService
import com.auraos.tahir.system.AuraNotificationListener
import com.auraos.tahir.system.FloatingOrbService
import com.auraos.tahir.system.ProactiveContextEngine
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraSquadPersona
import com.auraos.tahir.ui.components.PersonaTransitionEvent
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class AuraUiNavRequest(
    val panel: String,
    val subTarget: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class TranscriptEntry(
    val speaker: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

object AuraRuntimeHub {
    private val _connectionState = MutableStateFlow(LiveConnectionState.OFFLINE)
    val connectionState: StateFlow<LiveConnectionState> = _connectionState.asStateFlow()

    private val _activeModel = MutableStateFlow("")
    val activeModel: StateFlow<String> = _activeModel.asStateFlow()

    private val _statusMessage = MutableStateFlow("Tap the core to activate AURA Live")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _inputAmplitude = MutableStateFlow(0f)
    val inputAmplitude: StateFlow<Float> = _inputAmplitude.asStateFlow()

    private val _outputAmplitude = MutableStateFlow(0f)
    val outputAmplitude: StateFlow<Float> = _outputAmplitude.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isVisionActive = MutableStateFlow(false)
    val isVisionActive: StateFlow<Boolean> = _isVisionActive.asStateFlow()

    private val _txAudioCount = MutableStateFlow(0)
    val txAudioCount: StateFlow<Int> = _txAudioCount.asStateFlow()

    private val _rxAudioCount = MutableStateFlow(0)
    val rxAudioCount: StateFlow<Int> = _rxAudioCount.asStateFlow()

    private val _transcript = MutableStateFlow<List<TranscriptEntry>>(emptyList())
    val transcript: StateFlow<List<TranscriptEntry>> = _transcript.asStateFlow()

    private val _swarmTasks = MutableStateFlow<List<SwarmTaskState>>(emptyList())
    val swarmTasks: StateFlow<List<SwarmTaskState>> = _swarmTasks.asStateFlow()

    private val _brainVersion = MutableStateFlow(0L)
    val brainVersion: StateFlow<Long> = _brainVersion.asStateFlow()

    private val _settingsVersion = MutableStateFlow(0L)
    val settingsVersion: StateFlow<Long> = _settingsVersion.asStateFlow()


    private val _socialStageMsg = MutableStateFlow("")
    val socialStageMsg: StateFlow<String> = _socialStageMsg.asStateFlow()

    private val _isRunningSocial = MutableStateFlow(false)
    val isRunningSocial: StateFlow<Boolean> = _isRunningSocial.asStateFlow()

    private val _liveAgentFeed = MutableStateFlow(
        listOf(
            "AURA Town Standby · Add Gemini API Key in Settings to wake all 17 Universal Agents"
        )
    )
    val liveAgentFeed: StateFlow<List<String>> = _liveAgentFeed.asStateFlow()

    private val _uiNavRequest = MutableStateFlow<AuraUiNavRequest?>(null)
    val uiNavRequest: StateFlow<AuraUiNavRequest?> = _uiNavRequest.asStateFlow()

    private val _agentXpBonus = MutableStateFlow<Map<String, Int>>(emptyMap())
    val agentXpBonus: StateFlow<Map<String, Int>> = _agentXpBonus.asStateFlow()

    private val _personaTransitionEvent = MutableStateFlow<PersonaTransitionEvent?>(null)
    val personaTransitionEvent: StateFlow<PersonaTransitionEvent?> = _personaTransitionEvent.asStateFlow()


    private val _emotionBurstEvent = MutableStateFlow<Pair<String, Long>?>(null)
    val emotionBurstEvent: StateFlow<Pair<String, Long>?> = _emotionBurstEvent.asStateFlow()

    fun triggerEmotionBurst(effectId: String) {
        _emotionBurstEvent.value = effectId to System.currentTimeMillis()
    }

    fun triggerPersonaTransition(persona: AuraSquadPersona) {
        _personaTransitionEvent.value = PersonaTransitionEvent(persona = persona)
    }

    fun clearPersonaTransition() {
        _personaTransitionEvent.value = null
    }


    fun requestUiNavigation(panel: String, subTarget: String = "") {
        _uiNavRequest.value = AuraUiNavRequest(panel = panel.lowercase().trim(), subTarget = subTarget.lowercase().trim())
    }

    fun awardAgentXp(agentId: String, points: Int = 5) {
        val m = _agentXpBonus.value.toMutableMap()
        m[agentId] = (m[agentId] ?: 0) + points
        _agentXpBonus.value = m
    }

    fun pushAgentActivity(entry: String) {
        val current = _liveAgentFeed.value.toMutableList()
        current.add(0, entry)
        _liveAgentFeed.value = current.distinct().take(8)
    }



    internal fun updateConnection(state: LiveConnectionState, model: String, msg: String) {
        _connectionState.value = state
        if (model.isNotBlank() || state == LiveConnectionState.OFFLINE) {
            _activeModel.value = model
        }
        if (msg.isNotBlank()) {
            _statusMessage.value = msg
        }
    }

    internal fun updateAmplitudes(input: Float? = null, output: Float? = null) {
        if (input != null) _inputAmplitude.value = input
        if (output != null) _outputAmplitude.value = output
    }

    internal fun updateMuted(muted: Boolean) {
        _isMuted.value = muted
    }

    internal fun updateVision(active: Boolean) {
        _isVisionActive.value = active
    }

    internal fun updatePacketStats(tx: Int, rx: Int) {
        _txAudioCount.value = tx
        _rxAudioCount.value = rx
    }

    internal fun notifyBrainChanged() {
        _brainVersion.value = System.currentTimeMillis()
    }

    internal fun notifySettingsChanged() {
        _settingsVersion.value = System.currentTimeMillis()
    }

    internal fun appendTranscript(speaker: String, chunk: String) {
        val current = _transcript.value.toMutableList()
        if (current.isNotEmpty() && current.last().speaker == speaker &&
            System.currentTimeMillis() - current.last().timestampMs < 4000L
        ) {
            val prev = current.removeAt(current.lastIndex)
            current.add(prev.copy(text = (prev.text + " " + chunk).trim(), timestampMs = System.currentTimeMillis()))
        } else {
            current.add(TranscriptEntry(speaker, chunk.trim()))
        }
        _transcript.value = current.takeLast(24)
    }

    internal fun updateSwarmTasks(tasks: List<SwarmTaskState>) {
        _swarmTasks.value = tasks
    }
}

class AuraLiveForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.auraos.tahir.ACTION_START_LIVE"
        const val ACTION_STOP = "com.auraos.tahir.ACTION_STOP_LIVE"
        const val ACTION_TOGGLE_MUTE = "com.auraos.tahir.ACTION_TOGGLE_MUTE"
        const val ACTION_TOGGLE_VISION = "com.auraos.tahir.ACTION_TOGGLE_VISION"
        const val ACTION_CANCEL_SWARM = "com.auraos.tahir.ACTION_CANCEL_SWARM"
        const val ACTION_SEND_TEXT = "com.auraos.tahir.ACTION_SEND_TEXT"
        const val ACTION_DISPATCH_SWARM = "com.auraos.tahir.ACTION_DISPATCH_SWARM"
        const val ACTION_SWITCH_PERSONA = "com.auraos.tahir.ACTION_SWITCH_PERSONA"
        const val ACTION_RELOAD_CONFIG = "com.auraos.tahir.ACTION_RELOAD_CONFIG"
        const val EXTRA_SOUL_ID = "extra_soul_id"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_GOAL = "extra_goal"
        private const val NOTIFICATION_ID = 4101

        fun reloadLiveConfig(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, AuraLiveForegroundService::class.java).apply {
                        action = ACTION_RELOAD_CONFIG
                    }
                )
            }
        }

        fun startLive(context: Context) {
            val intent = Intent(context, AuraLiveForegroundService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopLive(context: Context) {
            context.startService(Intent(context, AuraLiveForegroundService::class.java).apply { action = ACTION_STOP })
        }

        fun toggleMute(context: Context) {
            context.startService(Intent(context, AuraLiveForegroundService::class.java).apply { action = ACTION_TOGGLE_MUTE })
        }

        fun toggleVision(context: Context) {
            context.startService(Intent(context, AuraLiveForegroundService::class.java).apply { action = ACTION_TOGGLE_VISION })
        }

        fun cancelSwarm(context: Context) {
            context.startService(Intent(context, AuraLiveForegroundService::class.java).apply { action = ACTION_CANCEL_SWARM })
        }

        fun sendText(context: Context, text: String) {
            context.startService(Intent(context, AuraLiveForegroundService::class.java).apply {
                action = ACTION_SEND_TEXT
                putExtra(EXTRA_TEXT, text)
            })
        }

        fun switchPersona(context: Context, soulId: String) {
            val intent = Intent(context, AuraLiveForegroundService::class.java).apply {
                action = ACTION_SWITCH_PERSONA
                putExtra(EXTRA_SOUL_ID, soulId)
            }
            runCatching { context.startService(intent) }
        }

        fun dispatchManualSwarm(context: Context, goal: String) {
            val intent = Intent(context, AuraLiveForegroundService::class.java).apply {
                action = ACTION_DISPATCH_SWARM
                putExtra(EXTRA_GOAL, goal)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private lateinit var configStore: AuraConfigStore
    private lateinit var memoryStore: AuraMemoryStore
    private lateinit var deviceExecutor: DeviceActionExecutor
    private lateinit var swarmOrchestrator: SwarmOrchestrator
    private lateinit var routineEngine: AutonomousRoutineEngine
    private lateinit var liveClient: GeminiLiveClient
    private lateinit var audioEngine: LiveAudioEngine
    private lateinit var visionStreamer: CameraVisionStreamer

    private var swarmObserverThread: Thread? = null
    private var liveWakeLock: PowerManager.WakeLock? = null
    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastAnnouncedNotifMs: Long = 0L

    @Volatile
    private var lastUserActivityMs: Long = System.currentTimeMillis()

    @Volatile
    private var lastProactiveCheckInMs: Long = 0L

    @Volatile
    private var personaActiveSinceMs: Long = System.currentTimeMillis()
    @Volatile
    private var sessionStartedAtMs: Long = 0L
    @Volatile
    private var sessionClosedRecorded: Boolean = false
    @Volatile
    private var lastLiveActivityMs: Long = System.currentTimeMillis()
    private var autoSleepJob: kotlinx.coroutines.Job? = null
    private var screenVisionJob: kotlinx.coroutines.Job? = null
    private var thinkingRevertJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var isSwitchingPersona: Boolean = false

    private fun buildSessionTimelineSummary(): String {
        val startMs = if (sessionStartedAtMs > 0L) sessionStartedAtMs else System.currentTimeMillis()
        val elapsedMin = ((System.currentTimeMillis() - startMs) / 60_000L).coerceAtLeast(0L)
        val todayTotalMin = configStore.getTodayTalkMinutes() + elapsedMin
        return com.auraos.tahir.config.AuraConfigStore.buildPartnerTimelineMemory(
            applicationContext,
            startMs,
            todayTotalMin
        )
    }

    private fun startContinuousScreenVision() {
        screenVisionJob?.cancel()
        screenVisionJob = bridgeScope.launch {
            var lastHash = 0
            var lastSentMs = 0L
            var lastSeenUiEventMs = 0L
            while (true) {
                delay(500L)
                val state = AuraRuntimeHub.connectionState.value
                if (state == LiveConnectionState.OFFLINE || state == LiveConnectionState.ERROR) break
                if (state == LiveConnectionState.LIVE_SPEAKING) continue
                if (!liveClient.isReadyForMedia()) continue
                val svc = AuraAccessibilityService.instance ?: continue
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm?.isInteractive == false) continue

                // Skip background screen uploads while user is simply chatting on AURA OS home screen
                val activePkg = runCatching { svc.rootInActiveWindow?.packageName?.toString().orEmpty() }.getOrDefault("")
                if (activePkg == packageName) continue

                val now = System.currentTimeMillis()
                val uiEv = AuraAccessibilityService.lastUiEventMs
                val uiChanged = uiEv > lastSeenUiEventMs && (now - lastSentMs) >= 1400L
                val periodicRefresh = (now - lastSentMs) >= 10000L
                if (!uiChanged && !periodicRefresh) continue

                val b64 = runCatching { svc.captureScreenJpegBase64(maxWidth = 420, quality = 44) }.getOrNull() ?: continue
                val h = b64.hashCode()
                if (h != lastHash) {
                    val jpeg = runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }.getOrNull() ?: continue
                    liveClient.sendVideoFrameJpeg(jpeg)
                    lastHash = h
                    lastSentMs = now
                    lastSeenUiEventMs = uiEv
                    AuraRuntimeHub.updateVision(true)
                }
            }
        }
    }

    private fun startAutoSleepWatchdog() {
        autoSleepJob?.cancel()
        lastLiveActivityMs = System.currentTimeMillis()
        autoSleepJob = bridgeScope.launch {
            while (true) {
                delay(5000L)
                if (AuraRuntimeHub.connectionState.value != LiveConnectionState.OFFLINE) acquireLiveWakeLock()
                val st = configStore.load()
                if (!st.wakeWordEnabled) continue
                val state = AuraRuntimeHub.connectionState.value
                if (state == LiveConnectionState.OFFLINE) break
                if (state == LiveConnectionState.LIVE_SPEAKING || state == LiveConnectionState.LIVE_THINKING || audioEngine.isCurrentlySpeaking()) {
                    lastLiveActivityMs = System.currentTimeMillis()
                    continue
                }
                val idleMs = System.currentTimeMillis() - lastLiveActivityMs
                if (idleMs >= 115_000L) {
                    AuraRuntimeHub.pushAgentActivity("Auto-Sleep (2m idle) · Returning to Silent Wake-Word")
                    shutdownSession()
                    stopSelf()
                    break
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        configStore = AuraConfigStore(applicationContext)
        memoryStore = AuraMemoryStore(applicationContext)
        bridgeScope.launch {
            if (com.auraos.tahir.brain.DirectDriveBrainClient.isConnected(applicationContext)) {
                BrainSyncAgent.restoreFromGoogleDriveIfEmpty(configStore.load(), memoryStore, applicationContext)
            }
        }
        deviceExecutor = DeviceActionExecutor(applicationContext)
        routineEngine = AutonomousRoutineEngine(applicationContext, deviceExecutor) { speech ->
            liveClient.injectSwarmUpdate(speech)
        }

        swarmOrchestrator = SwarmOrchestrator(
            context = applicationContext,
            onTaskFinished = { taskId, goal, summary, success ->
                AuraRuntimeHub.updateSwarmTasks(swarmOrchestrator.tasks.value)
                val tag = if (success) "[SWARM_COMPLETE]" else "[SWARM_ISSUE]"
                liveClient.injectSwarmUpdate("$tag Task $taskId ($goal): $summary")
            },
            onLiveNarration = { stepNote ->
                liveClient.injectSwarmUpdate("[SWARM_LIVE_NARRATION] $stepNote")
            }
        )

        audioEngine = LiveAudioEngine(
            context = applicationContext,
            onPcmInputChunk = { pcm -> liveClient.sendPcm16kAudio(pcm) },
            onInputAmplitude = { amp ->
                if (amp > 0.04f) { lastLiveActivityMs = System.currentTimeMillis() }
                AuraRuntimeHub.updateAmplitudes(input = amp) },
            onOutputAmplitude = { amp -> AuraRuntimeHub.updateAmplitudes(output = amp) },
            onPlaybackStateChanged = { isSpeaking ->
                val cur = AuraRuntimeHub.connectionState.value
                if (cur != LiveConnectionState.OFFLINE && cur != LiveConnectionState.ERROR) {
                    if (isSpeaking) {
                        AuraRuntimeHub.updateConnection(LiveConnectionState.LIVE_SPEAKING, "", "AURA Speaking")
                    } else {
                        AuraRuntimeHub.updateConnection(LiveConnectionState.LIVE_LISTENING, "", "Listening...")
                    }
                }
            },
            onUserSpeechPauseDetected = {
                if (AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_LISTENING &&
                    !audioEngine.isCurrentlySpeaking()
                ) {
                    AuraRuntimeHub.updateConnection(LiveConnectionState.LIVE_THINKING, "", "Thinking...")
                    thinkingRevertJob?.cancel()
                    thinkingRevertJob = bridgeScope.launch {
                        delay(4500L)
                        if (AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_THINKING &&
                            !audioEngine.isCurrentlySpeaking()
                        ) {
                            AuraRuntimeHub.updateConnection(LiveConnectionState.LIVE_LISTENING, "", "Listening...")
                        }
                    }
                }
            },
            onAudioError = { err ->
                AuraRuntimeHub.updateConnection(LiveConnectionState.ERROR, "", err)
                audioEngine.stop()
            }
        )

        visionStreamer = CameraVisionStreamer(
            context = applicationContext,
            onJpegFrame = { jpeg -> liveClient.sendVideoFrameJpeg(jpeg) },
            onError = { err ->
                AuraRuntimeHub.updateVision(false)
                AuraRuntimeHub.appendTranscript("AURA", err)
            }
        )

        // Proactive WhatsApp & Messaging Notification Co-Pilot Hook
        AuraNotificationListener.onNewNotificationCallback = { notif ->
            val st = configStore.load()
            val now = System.currentTimeMillis()
            val isLive = AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_LISTENING
            val isMessagingApp = notif.packageName.contains("whatsapp", ignoreCase = true) ||
                notif.packageName.contains("messaging", ignoreCase = true) ||
                notif.packageName.contains("mms", ignoreCase = true) ||
                notif.packageName.contains("telegram", ignoreCase = true)
            if (st.autoAnnounceNotifications &&
                isLive &&
                isMessagingApp &&
                notif.packageName != packageName &&
                !audioEngine.isCurrentlySpeaking() &&
                (now - lastAnnouncedNotifMs) > 6500L
            ) {
                lastAnnouncedNotifMs = now
                liveClient.sendTextTurn(
                    "[INCOMING_NOTIFICATION - DO NOT CALL ANY TOOL] New message from ${notif.title}: ${notif.text}. Briefly announce who messaged and ask if ${st.userName} wants to reply."
                )
            }
        }

        liveClient = GeminiLiveClient(
            callbacks = object : GeminiLiveCallbacks {
                override fun onStateChanged(state: LiveConnectionState, activeModel: String, detail: String) {
                    if (state == LiveConnectionState.LIVE_LISTENING && audioEngine.isCurrentlySpeaking()) {
                        return
                    }
                    AuraRuntimeHub.updateConnection(state, activeModel, detail)
                    when (state) {
                        LiveConnectionState.LIVE_LISTENING -> {
                            thinkingRevertJob?.cancel()
                            audioEngine.setCallSpeakerMode(configStore.load().liveCallAudioMode)
                            audioEngine.start()
                            if (screenVisionJob?.isActive != true) {
                                startContinuousScreenVision()
                            }
                        }
                        LiveConnectionState.LIVE_SPEAKING -> {
                            thinkingRevertJob?.cancel()
                        }
                        LiveConnectionState.OFFLINE, LiveConnectionState.ERROR -> {
                            thinkingRevertJob?.cancel()
                            screenVisionJob?.cancel()
                            audioEngine.stop()
                            visionStreamer.stop()
                            AuraRuntimeHub.updateVision(false)
                        }
                        else -> {}
                    }
                }

                override fun onAudioOutput(pcm24k: ByteArray) {
                    audioEngine.markServerTurnStarted()
                    audioEngine.playPcm24k(pcm24k)
                }

                override fun onServerTurnComplete() {
                    audioEngine.markServerTurnComplete()
                }

                override fun onInterrupted() {
                    audioEngine.flushPlayback()
                }

                override fun onUserTranscript(text: String) {
                    lastUserActivityMs = System.currentTimeMillis()
                    configStore.markInteractionNow()
                    AuraRuntimeHub.appendTranscript("YOU", text)
                    memoryStore.appendConversationTurn("USER", text)
                    val low = text.lowercase()
                    if (isStopCommand(text)) {
                        // v19.7.0: act on "stop" right now, locally. Waiting for Gemini to call
                        // stop_continuous_routine costs a full network round-trip while auto-scroll runs.
                        runCatching { com.auraos.tahir.swarm.GeminiMobileComputerUseEngine.stopActiveTask() }
                        runCatching { routineEngine.stopRoutine(silent = true) }
                        runCatching { swarmOrchestrator.cancelAll() }
                        com.auraos.tahir.system.AuraAiCursorOverlay.hide()
                    }
                    val askedSleep = low.contains("go to sleep") ||
                        low.contains("sleep now") ||
                        low.contains("sleep mode") ||
                        low.contains("ghumiye poro") ||
                        low.contains("ghumao") ||
                        low.contains("so jao") ||
                        text.contains("ঘুমিয়ে পড়ো") ||
                        text.contains("ঘুমিয়ে পড়ো") ||
                        text.contains("ঘুমিয়ে পরো") ||
                        text.contains("ঘুমাও")
                    if (askedSleep) {
                        bridgeScope.launch {
                            delay(5500L)
                            if (AuraRuntimeHub.connectionState.value != LiveConnectionState.OFFLINE) {
                                val cur = configStore.load()
                                if (!cur.wakeWordEnabled) {
                                    configStore.save(cur.copy(wakeWordEnabled = true))
                                    AuraRuntimeHub.notifySettingsChanged()
                                }
                                val waitStart = System.currentTimeMillis()
                                while (audioEngine.isCurrentlySpeaking() && (System.currentTimeMillis() - waitStart) < 3500L) {
                                    delay(150L)
                                }
                                AuraRuntimeHub.pushAgentActivity("Voice Sleep · Returned to Wake Standby")
                                shutdownSession()
                                stopSelf()
                            }
                        }
                    }
                }

                override fun onAuraTranscript(text: String) {
                    AuraRuntimeHub.appendTranscript("AURA", text)
                    memoryStore.appendConversationTurn("AURA", text)
                    if (memoryStore.getConversationHistory().size % 4 == 0) {
                        bridgeScope.launch {
                            BrainSyncAgent.compressAndSyncIfNeeded(configStore.load(), memoryStore, force = false, context = applicationContext)
                        }
                    }
                }

                override fun onPacketStats(txAudio: Int, rxAudio: Int) {
                    AuraRuntimeHub.updatePacketStats(txAudio, rxAudio)
                }

                override fun onToolCall(id: String, name: String, args: JsonObject): JsonObject {
                    val settings = configStore.load()
                    val out = JsonObject()
                    try {
                    when (name) {
                        "visual_screen_control" -> {
                            val goal = args.get("goal")?.asString?.trim().orEmpty()
                            val maxSteps = args.get("max_steps")?.asInt ?: 18
                            if (goal.isBlank()) {
                                out.addProperty("ok", false)
                                out.addProperty("result", "Please specify what visual action to perform on screen.")
                            } else if (!com.auraos.tahir.system.AuraAccessibilityService.isRunning()) {
                                out.addProperty("ok", false)
                                out.addProperty("result", "Accessibility Service is off. Tell the user to enable AURA OS Accessibility in Settings so you can see and tap the screen.")
                            } else {
                                bridgeScope.launch {
                                    val res = com.auraos.tahir.swarm.GeminiMobileComputerUseEngine.executeGoal(
                                        context = applicationContext,
                                        apiKey = settings.apiKey,
                                        backupApiKeysRaw = settings.backupApiKeys,
                                        goal = goal,
                                        fallbackBrainModel = settings.swarmModel,
                                        fastModel = settings.fastSwarmModel,
                                        deviceExecutor = deviceExecutor,
                                        maxSteps = maxSteps.coerceIn(1, 24),
                                        onStepProgress = { stepLabel ->
                                            val curPkg = com.auraos.tahir.system.AuraAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString().orEmpty()
                                            val appLabel = if (curPkg.isNotBlank()) {
                                                runCatching {
                                                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(curPkg, 0)).toString()
                                                }.getOrDefault("")
                                            } else ""
                                            liveClient.injectLiveActionContext(appLabel, stepLabel, isFinal = false)
                                        }
                                    )
                                    val curPkg = com.auraos.tahir.system.AuraAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString().orEmpty()
                                    val appLabel = if (curPkg.isNotBlank()) {
                                        runCatching {
                                            packageManager.getApplicationLabel(packageManager.getApplicationInfo(curPkg, 0)).toString()
                                        }.getOrDefault("")
                                    } else ""
                                    val finalText = when {
                                        res.requiresUserConfirmation -> "Paused for your confirmation: ${res.confirmationReason.ifBlank { res.summary }}"
                                        res.success -> "Done (${res.stepsExecuted} steps): ${res.summary}"
                                        else -> "Could not finish: ${res.summary}"
                                    }
                                    if (res.success) {
                                        audioEngine.playSoftBellChime("done")
                                    }
                                    liveClient.injectLiveActionContext(appLabel, finalText, isFinal = true)
                                }
                                // v19.7.0 honesty: this call only STARTS the background loop. ok=true would
                                // let the model announce "done" before anything happened. status=in_progress
                                // tells it to say it is working on it; the real outcome arrives as a notice.
                                out.addProperty("ok", false)
                                out.addProperty("status", "in_progress")
                                out.addProperty("result", "Visual control started for: $goal. NOT finished yet. Say you are working on it; do not say it is done until a completion notice arrives.")
                            }
                        }
                        "unlock_phone" -> {
                            out.addProperty("ok", false)
                            out.addProperty("result", "Automated lock-screen PIN/Pattern entry is disabled for Android security. Please unlock your phone manually.")
                        }
                        "check_system_diagnostics" -> {
                            val report = buildSystemDiagnosticsSummary()
                            out.addProperty("ok", true)
                            out.addProperty("result", report)
                        }
                        "open_permission_settings" -> {
                            val pid = args.get("permission_id")?.asString?.trim()?.lowercase().orEmpty().ifBlank { "app_info" }
                            com.auraos.tahir.system.PermissionManager.openSpecialPermissionSettings(applicationContext, pid)
                            out.addProperty("ok", true)
                            out.addProperty("result", "Opened Android settings for permission: $pid.")
                        }
                        "quick_send_message" -> {
                            val app = args.get("app")?.asString?.trim().orEmpty().ifBlank { "whatsapp" }
                            val contact = args.get("contact_name")?.asString?.trim().orEmpty()
                            val msgText = args.get("message")?.asString?.trim().orEmpty()
                            if (contact.isBlank() || msgText.isBlank()) {
                                out.addProperty("ok", false)
                                out.addProperty("result", "Please provide both contact name and message text.")
                            } else {
                                bridgeScope.launch {
                                    val (ok, summary) = try {
                                        deviceExecutor.quickSendMessage(app, contact, msgText)
                                    } catch (e: Exception) {
                                        false to "Quick send error: ${e.message}"
                                    }
                                    val tag = if (ok) "[SWARM_COMPLETE]" else "[SWARM_ISSUE]"
                                    liveClient.injectSwarmUpdate("$tag QuickSend ($app -> $contact): $summary")
                                }
                                out.addProperty("ok", true)
                                out.addProperty("result", "Sending $app message to $contact right now.")
                            }
                        }
                        "express_emotion" -> {
                            val reqMood = args.get("mood")?.asString?.trim()?.lowercase().orEmpty()
                            val reqEffect = args.get("effect")?.asString?.trim()?.lowercase().orEmpty()
                            val validMood = AuraMemoryStore.MOOD_STYLES.firstOrNull {
                                it.id.equals(reqMood, ignoreCase = true) || (reqMood.isNotBlank() && it.title.lowercase().contains(reqMood))
                            }?.id ?: when {
                                reqMood.contains("jealous") || reqMood.contains("rag") -> "angry"
                                reqMood.contains("jhal") || reqMood.contains("attitude") -> "spicy"
                                reqMood.contains("pout") -> "obhiman"
                                reqMood.contains("sad") || reqMood.contains("cry") -> "sad_cry"
                                reqMood.contains("blush") || reqMood.contains("love") -> "romantic"
                                else -> settings.moodId
                            }
                            val persona = AuraPersonaSquad.bySoulId(settings.soulId)
                            val updated = settings.copy(moodId = validMood)
                            configStore.save(updated)
                            AuraRuntimeHub.notifySettingsChanged()
                            audioEngine.setVoiceDspProfile(persona.dspProfile, validMood)

                            val effectId = reqEffect.ifBlank {
                                when (validMood) {
                                    "angry" -> "angry_flame"
                                    "spicy" -> "spicy_jhal"
                                    "obhiman" -> "obhiman_pout"
                                    "sad_cry" -> "teary_sad"
                                    "romantic", "caring", "affectionate_partner" -> "blush_heart"
                                    else -> "poke_tickle"
                                }
                            }
                            AuraRuntimeHub.triggerEmotionBurst(effectId)
                            out.addProperty("ok", true)
                            out.addProperty("mood", validMood)
                            out.addProperty("effect", effectId)
                            out.addProperty("result", "Expressed emotion $validMood ($effectId) live with zero disconnect.")
                        }
                        "switch_voice_persona" -> {
                            if (isSwitchingPersona) {
                                out.addProperty("ok", false)
                                out.addProperty("result", "A voice handoff is already in progress. Let the current agent finish, then ask again.")
                                return JsonObject().apply { add("output", out) }
                            }
                            val reqAgent = args.get("agent_name")?.asString?.trim().orEmpty()
                                .ifBlank { args.get("persona")?.asString?.trim().orEmpty() }
                                .ifBlank { args.get("target")?.asString?.trim().orEmpty() }
                            val reqGender = args.get("gender")?.asString?.trim()?.lowercase().orEmpty()
                            val reqVoice = args.get("voice_name")?.asString?.trim().orEmpty()
                            val reqMood = args.get("mood_id")?.asString?.trim()?.lowercase().orEmpty()

                            var newVoice = settings.voiceName
                            var newSoul = settings.soulId
                            var newMood = settings.moodId

                            val squadMatch = AuraPersonaSquad.resolveByKeyword("$reqAgent $reqVoice $reqMood")
                            if (squadMatch != null) {
                                if (reqMood.isBlank()) {
                                    newMood = when (squadMatch.soulId) {
                                        "tactical_ultron", "tactical_argus", "tactical_jarvis" -> "focused"
                                        "mayra_gf", "life_partner" -> "affectionate_partner"
                                        "caring_companion" -> "caring"
                                        "smart_friend" -> "friendly"
                                        else -> "friendly"
                                    }
                                }
                                newVoice = squadMatch.voiceName
                                newSoul = squadMatch.soulId
                            } else if (reqVoice.isNotBlank()) {
                                val exact = AuraConfigStore.ALL_VOICES.firstOrNull { it.id.equals(reqVoice, ignoreCase = true) }
                                if (exact != null) {
                                    newVoice = exact.id
                                    newSoul = if (exact.gender == "Male") "tactical_jarvis" else "caring_companion"
                                }
                            } else if (reqGender.contains("male") && !reqGender.contains("female")) {
                                newVoice = "Achird"
                                newSoul = "smart_friend"
                            } else if (reqGender.contains("female") || reqGender.contains("girl") || reqGender.contains("woman")) {
                                newVoice = "Aoede"
                                newSoul = "life_partner"
                            }

                            if (squadMatch == null && (reqMood.contains("partner") || reqMood.contains("girlfriend") || reqMood.contains("consciousness") || reqMood.contains("obhiman"))) {
                                newSoul = "mayra_gf"
                                newMood = "affectionate_partner"
                            } else if (reqMood.isNotBlank()) {
                                val validMood = AuraMemoryStore.MOOD_STYLES.firstOrNull {
                                    it.id.equals(reqMood, ignoreCase = true) || (reqMood.isNotBlank() && it.title.lowercase().contains(reqMood))
                                }
                                if (validMood != null) {
                                    newMood = validMood.id
                                }
                            }

                            val prevPersona = AuraPersonaSquad.bySoulId(settings.soulId)
                            val nextPersona = AuraPersonaSquad.bySoulId(newSoul)
                            val spentSec = ((System.currentTimeMillis() - personaActiveSinceMs) / 1000L).toInt().coerceAtLeast(1)
                            personaActiveSinceMs = System.currentTimeMillis()

                            if (prevPersona.id != nextPersona.id) {
                                val dynamicContext = "The user just switched to you (${nextPersona.name}) from ${prevPersona.name}. Greet ${settings.userName} warmly and naturally in your own authentic personality and voice—NEVER complain, nag, or act jealous about them talking to ${prevPersona.name}."
                                configStore.setLastHandoffNote(dynamicContext)
                            }

                            val updated = settings.copy(
                                voiceName = newVoice,
                                soulId = newSoul,
                                moodId = newMood
                            )

                            // ZERO-CUTOFF CINEMATIC HANDOFF:
                            // Let the outgoing agent finish speaking their COMPLETE farewell sentence FIRST,
                            // THEN switch UI + trigger the portal arrival animation + reconnect incoming voice!
                            if (!isSwitchingPersona) {
                                isSwitchingPersona = true
                                bridgeScope.launch {
                                    try {
                                        // 1. Wait up to 1.8s for outgoing agent to START speaking their farewell after toolResponse
                                        val startWait = System.currentTimeMillis()
                                        while (!audioEngine.isCurrentlySpeaking() && (System.currentTimeMillis() - startWait) < 1800L) {
                                            delay(90L)
                                        }
                                        // 2. Wait until outgoing agent FINISHES speaking completely (up to 5.5s safety ceiling)
                                        val speakWait = System.currentTimeMillis()
                                        while (audioEngine.isCurrentlySpeaking() && (System.currentTimeMillis() - speakWait) < 5500L) {
                                            delay(110L)
                                        }
                                        // 3. Clean natural breath gap before portal arrival
                                        delay(240L)

                                        // 4. NOW commit incoming persona settings & launch smooth portal arrival animation!
                                        configStore.save(updated)
                                        AuraRuntimeHub.notifySettingsChanged()
                                        AuraRuntimeHub.triggerPersonaTransition(nextPersona)

                                        audioEngine.prepareForPersonaSwitch(quietMs = 850L)
                                        audioEngine.setVoiceFilter(updated.voiceFilter)
                                        audioEngine.setVoiceDspProfile(nextPersona.dspProfile, newMood)
                                        audioEngine.playHandoffTransitionChime()
                                        liveClient.reconnectForPersonaSwitch(updated, nextPersona.name)
                                    } catch (t: Throwable) {
                                        AuraRuntimeHub.pushAgentActivity("Persona switch recovered: ${t.message ?: "retrying"}")
                                    } finally {
                                        delay(600L)
                                        isSwitchingPersona = false
                                    }
                                }
                            }

                            out.addProperty("ok", true)
                            out.addProperty("voice", newVoice)
                            out.addProperty("mood", newMood)
                            out.addProperty("result", "Switched live voice to $newVoice ($newMood). Reconnecting now.")
                        }

                        "read_current_screen" -> {
                            val acc = AuraAccessibilityService.instance
                            if (acc == null) {
                                out.addProperty("ok", false)
                                out.addProperty("result", "Accessibility service is not enabled. Enable AURA Accessibility in Control Center for Screen Vision.")
                            } else {
                                val summary = acc.readVisibleScreenSummary(65)
                                bridgeScope.launch {
                                    val b64Shot = runCatching {
                                        acc.captureScreenJpegBase64(maxWidth = 540, quality = 55)
                                    }.getOrNull()
                                    if (!b64Shot.isNullOrBlank()) {
                                        runCatching {
                                            val jpegBytes = Base64.decode(b64Shot, Base64.DEFAULT)
                                            liveClient.sendVideoFrameJpeg(jpegBytes)
                                        }
                                    }
                                }
                                AuraRuntimeHub.pushAgentActivity("Page Vision Guide · Captured live screen & UI text")
                                out.addProperty("ok", true)
                                out.addProperty("visual_frame_sent", true)
                                out.addProperty("screen_text", summary)
                            }
                        }

                        "notifications_copilot" -> {
                            val op = args.get("op")?.asString?.trim()?.lowercase().orEmpty()
                            when (op) {
                                "read" -> {
                                    if (!AuraNotificationListener.isConnected) {
                                        out.addProperty("ok", false)
                                        out.addProperty("result", "Notification Listener is not enabled in Permissions.")
                                    } else {
                                        val list = AuraNotificationListener.getRecent(8)
                                        val arr = JsonArray()
                                        list.forEach { n ->
                                            arr.add(JsonObject().apply {
                                                addProperty("app", n.packageName.substringAfterLast("."))
                                                addProperty("sender", n.title)
                                                addProperty("message", n.text)
                                                addProperty("can_reply", n.replyPendingIntent != null)
                                            })
                                        }
                                        out.addProperty("ok", true)
                                        out.add("notifications", arr)
                                    }
                                }
                                "reply" -> {
                                    val q = args.get("query")?.asString.orEmpty()
                                    val msg = args.get("reply_text")?.asString.orEmpty()
                                    val (ok, res) = AuraNotificationListener.replyToLatestNotification(applicationContext, q, msg)
                                    out.addProperty("ok", ok)
                                    out.addProperty("result", res)
                                }
                                else -> out.addProperty("error", "Use op='read' or op='reply'")
                            }
                        }

                        "world_time" -> {
                            val loc = args.get("location")?.asString.orEmpty()
                            val (ok, msg) = deviceExecutor.getWorldTimeForLocation(loc)
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }
                        "enter_sleep_mode" -> {
                            val cur = configStore.load()
                            if (!cur.wakeWordEnabled) {
                                configStore.save(cur.copy(wakeWordEnabled = true))
                                AuraRuntimeHub.notifySettingsChanged()
                            }
                            out.addProperty("ok", true)
                            out.addProperty("result", "Entering silent wake-word sleep mode after finishing goodbye.")
                            bridgeScope.launch {
                                delay(900L)
                                val waitStart = System.currentTimeMillis()
                                while (audioEngine.isCurrentlySpeaking() && (System.currentTimeMillis() - waitStart) < 4500L) {
                                    delay(150L)
                                }
                                delay(350L)
                                AuraRuntimeHub.pushAgentActivity("Sleep Mode · Returned to Silent Wake-Word Standby")
                                shutdownSession()
                                stopSelf()
                            }
                        }
                        "open_app" -> {
                            val app = args.get("app_name")?.asString.orEmpty()
                            val (ok, msg) = deviceExecutor.openAppDynamic(app)
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }
                        "search_app" -> {
                            val app = args.get("app_name")?.asString.orEmpty().ifBlank { "youtube" }
                            val q = args.get("query")?.asString.orEmpty()
                            val autoPlay = args.get("auto_play")?.asBoolean ?: false
                            val (ok, msg) = deviceExecutor.searchInApp(app, q, autoPlay)
                            if (ok && autoPlay) {
                                bridgeScope.launch {
                                    delay(2200L)
                                    AuraAccessibilityService.instance?.tapFirstSearchResultIfNotPlaying()
                                }
                            }
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }
                        "call_contact" -> {
                            val target = args.get("contact_or_number")?.asString.orEmpty()
                            val (ok, msg) = deviceExecutor.callContactOrNumber(target)
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }
                        "play_media" -> {
                            val q = args.get("query")?.asString.orEmpty()
                            val (ok, msg) = kotlinx.coroutines.runBlocking {
                                deviceExecutor.playYouTubeAndVerify(q)
                            }
                            val svc = AuraAccessibilityService.instance
                            val verifiedPlaying = ok && (svc?.isYouTubePlayerActive() == true)
                            var finalMsg = msg
                            if (!verifiedPlaying && svc != null) {
                                swarmOrchestrator.dispatchTask(
                                    goal = "On the currently open media app, find and tap the exact non-sponsored video '$q' using tap_node, skip any Skip Ad button if it appears, and verify the video player is actively playing.",
                                    extraContext = "Search query was '$q'. Do NOT finish until the video player is visibly open and playing.",
                                    settings = configStore.load()
                                )
                                finalMsg = "VERIFIED_PLAYING=false: Opened search for '$q'. Visual Swarm is selecting the exact video and skipping ads right now."
                            } else if (verifiedPlaying) {
                                finalMsg = "VERIFIED_PLAYING=true: '$q' is now open and playing (ads auto-skipped)."
                            }
                            out.addProperty("ok", ok || svc != null)
                            out.addProperty("verified_playing", verifiedPlaying)
                            out.addProperty("result", finalMsg)
                        }
                        "phone_quick_action" -> {
                            val act = args.get("action")?.asString.orEmpty().uppercase()
                            val (ok, msg) = when (act) {
                                "HOME", "BACK", "RECENTS", "NOTIFICATIONS", "QUICK_SETTINGS", "LOCK_SCREEN", "TAKE_SCREENSHOT" ->
                                    deviceExecutor.globalAction(act)
                                "FLASHLIGHT_ON", "TORCH_ON" -> deviceExecutor.controlSystem("flashlight", "on")
                                "FLASHLIGHT_OFF", "TORCH_OFF" -> deviceExecutor.controlSystem("flashlight", "off")
                                "VOLUME_UP" -> deviceExecutor.adjustMediaControl("volume_up")
                                "VOLUME_DOWN" -> deviceExecutor.adjustMediaControl("volume_down")
                                "VOLUME_MUTE", "MUTE" -> deviceExecutor.adjustMediaControl("volume_mute")
                                "MEDIA_NEXT", "NEXT" -> deviceExecutor.adjustMediaControl("media_next")
                                "MEDIA_PREV", "PREVIOUS" -> deviceExecutor.adjustMediaControl("media_prev")
                                "MEDIA_PLAY_PAUSE", "PLAY_PAUSE", "PAUSE", "PLAY" -> deviceExecutor.adjustMediaControl("media_play_pause")
                                "DND_ON" -> deviceExecutor.controlSystem("dnd", "on")
                                "DND_OFF" -> deviceExecutor.controlSystem("dnd", "off")
                                "OPEN_CAMERA", "CAMERA" -> deviceExecutor.openAppDynamic("camera")
                                "DISPLAY_SETTINGS" -> deviceExecutor.openSystemSettingsSection("display")
                                "WIFI_SETTINGS" -> deviceExecutor.openSystemSettingsSection("wifi")
                                "BLUETOOTH_SETTINGS" -> deviceExecutor.openSystemSettingsSection("bluetooth")
                                "SOUND_SETTINGS" -> deviceExecutor.openSystemSettingsSection("sound")
                                "DEVICE_STATE" -> true to deviceExecutor.getDeviceTelemetryJson()
                                "ANSWER_CALL" -> deviceExecutor.answerPhoneCall()
                                "END_CALL" -> deviceExecutor.endPhoneCall()
                                "SKIP_AD", "SKIP_ADS" -> kotlinx.coroutines.runBlocking { deviceExecutor.skipYouTubeAds() }
                                "SCROLL_DOWN", "SWIPE_UP" -> kotlinx.coroutines.runBlocking { deviceExecutor.swipeDirection("UP") }
                                "SCROLL_UP", "SWIPE_DOWN" -> kotlinx.coroutines.runBlocking { deviceExecutor.swipeDirection("DOWN") }
                                "VOLUME_MAX" -> deviceExecutor.controlSystem("volume", "100")
                                "BRIGHTNESS_UP" -> deviceExecutor.controlSystem("brightness", "up")
                                "BRIGHTNESS_DOWN" -> deviceExecutor.controlSystem("brightness", "down")
                                "WIFI_ON", "WIFI_OFF" -> deviceExecutor.controlSystem("wifi_panel", "on")
                                "BLUETOOTH_ON", "BLUETOOTH_OFF" -> deviceExecutor.controlSystem("bluetooth_panel", "on")
                                "MUTE_MIC" -> {
                                    AuraRuntimeHub.updateMuted(true)
                                    audioEngine.setMuted(true)
                                    true to "Microphone muted."
                                }
                                "SOS_EMERGENCY" -> deviceExecutor.triggerSosEmergency(settings.sosContactName, settings.sosContactNumber)
                                else -> {
                                    val clean = act.lowercase().replace("_", " ")
                                    deviceExecutor.openAppDynamic(clean).let { res ->
                                        if (res.first) res else deviceExecutor.openSystemSettingsSection(clean)
                                    }
                                }
                            }
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }
                        "memory_and_tasks" -> {
                            val op = args.get("op")?.asString.orEmpty().lowercase()
                            val title = args.get("title")?.asString.orEmpty()
                            val content = args.get("content")?.asString.orEmpty()
                            val writeOps = setOf("add_task", "save_note", "remember")
                            if (op in writeOps && !memoryStore.isDriveBrainUnlocked()) {
                                out.addProperty("ok", false)
                                out.addProperty(
                                    "result",
                                    "Cloud Brain is locked until you connect Google Drive in the Brain tab (or Settings -> Brain & Memory). Connect Google Drive first so AURA encrypts and remembers everything permanently."
                                )
                            } else {
                                when (op) {
                                    "add_task" -> {
                                        val saved = memoryStore.addTask(title)
                                        AuraRuntimeHub.notifyBrainChanged()
                                        bridgeScope.launch { BrainSyncAgent.compressAndSyncIfNeeded(settings, memoryStore, force = true, context = applicationContext) }
                                        out.addProperty("ok", true)
                                        out.addProperty("result", "Added task & synced to Google Drive: ${saved.title}")
                                    }
                                    "list_tasks" -> {
                                        val arr = JsonArray()
                                        memoryStore.getTasks().filter { !it.isDone }.forEach { arr.add(it.title) }
                                        out.addProperty("ok", true)
                                        out.add("pending_tasks", arr)
                                    }
                                    "save_note" -> {
                                        val saved = memoryStore.addNote(title, content.ifBlank { title })
                                        AuraRuntimeHub.notifyBrainChanged()
                                        bridgeScope.launch { BrainSyncAgent.compressAndSyncIfNeeded(settings, memoryStore, force = true, context = applicationContext) }
                                        out.addProperty("ok", true)
                                        out.addProperty("result", "Saved note & synced to Google Drive: ${saved.title}")
                                    }
                                    "remember" -> {
                                        val saved = memoryStore.addMemory(title.ifBlank { content })
                                        AuraRuntimeHub.notifyBrainChanged()
                                        bridgeScope.launch { BrainSyncAgent.compressAndSyncIfNeeded(settings, memoryStore, force = true, context = applicationContext) }
                                        out.addProperty("ok", true)
                                        out.addProperty("result", "Remembered & synced to Google Drive: ${saved.fact}")
                                    }
                                    else -> out.addProperty("error", "Unknown op: $op")
                                }
                            }
                        }
                        "google_workspace" -> {
                            val service = args.get("service")?.asString?.trim()?.lowercase().orEmpty()
                            val action = args.get("action")?.asString?.trim()?.lowercase().orEmpty()
                            val target = args.get("target")?.asString?.trim().orEmpty()
                            val content = args.get("content")?.asString?.trim().orEmpty()
                            val subject = args.get("subject")?.asString?.trim().orEmpty()

                            val useDirectApi = GoogleEcosystemClient.isApiBackedService(service, action) &&
                                DirectDriveBrainClient.isConnected(this@AuraLiveForegroundService)

                            if (useDirectApi) {
                                bridgeScope.launch {
                                    val (apiOk, apiMsg) = GoogleEcosystemClient.execute(
                                        context = this@AuraLiveForegroundService,
                                        serviceRaw = service,
                                        actionRaw = action,
                                        target = target,
                                        content = content,
                                        subject = subject
                                    )
                                    val tag = if (apiOk) "[SWARM_COMPLETE]" else "[SWARM_ISSUE]"
                                    liveClient.injectSwarmUpdate("$tag Google $service ($action): $apiMsg")
                                }
                                out.addProperty("ok", true)
                                out.addProperty("result", "Executing Google $service ($action) via direct Google API right now.")
                            } else {
                                val (ok, msg) = when {
                                    service == "tasks" && action.contains("create") -> {
                                        val saved = memoryStore.addTask(target.ifBlank { content.ifBlank { "AURA Task" } })
                                        AuraRuntimeHub.notifyBrainChanged()
                                        true to "Added task '${saved.title}' to AURA Brain Tasks."
                                    }
                                    service == "tasks" && action.contains("list") -> {
                                        val list = memoryStore.getTasks().filter { !it.isDone }.joinToString(", ") { it.title }
                                        true to if (list.isBlank()) "No pending tasks." else "Pending tasks: $list"
                                    }
                                    service == "contacts" -> {
                                        val q = target.ifBlank { content }
                                        if (q.isNotBlank()) deviceExecutor.searchContacts(q)
                                        else deviceExecutor.openAppDynamic("Contacts")
                                    }
                                    else -> deviceExecutor.openGoogleAppOrIntent(service, action, target, content, subject)
                                }
                                out.addProperty("ok", ok)
                                out.addProperty("result", msg)
                            }
                        }

                        "start_continuous_routine" -> {
                            val mode = args.get("mode")?.asString?.trim().orEmpty().ifBlank { "youtube_shorts" }
                            val appName = args.get("app_name")?.asString?.trim().orEmpty()
                            val targetText = args.get("target_text")?.asString?.trim().orEmpty()
                            val intervalSec = args.get("interval_sec")?.asInt ?: 0
                            val maxCycles = args.get("max_cycles")?.asInt ?: 0
                            val goal = args.get("goal")?.asString?.trim().orEmpty()
                            val (ok, msg) = routineEngine.startRoutine(
                                mode = mode,
                                appName = appName,
                                targetText = targetText,
                                intervalSec = intervalSec,
                                maxCycles = maxCycles,
                                goal = goal,
                                settings = settings,
                                swarmOrchestrator = swarmOrchestrator
                            )
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }

                        "stop_continuous_routine" -> {
                            com.auraos.tahir.swarm.GeminiMobileComputerUseEngine.stopActiveTask()
                            val msg = routineEngine.stopRoutine(silent = true)
                            runCatching { swarmOrchestrator.cancelAll() }
                            com.auraos.tahir.system.AuraAiCursorOverlay.hide()
                            out.addProperty("ok", true)
                            out.addProperty("result", "Stopped all active automation, auto-scroll, and hid the AI cursor. ($msg)")
                        }

                        "phone_gesture" -> {
                            val gesture = args.get("gesture")?.asString?.trim()?.lowercase().orEmpty()
                            val target = args.get("target")?.asString?.trim().orEmpty()
                            val text = args.get("text")?.asString?.trim().orEmpty()
                            val (ok, msg) = when (gesture) {
                                "swipe_up", "scroll_down" -> runBlocking { deviceExecutor.swipeDirection("up") }
                                "swipe_down", "scroll_up" -> runBlocking { deviceExecutor.swipeDirection("down") }
                                "swipe_left" -> runBlocking { deviceExecutor.swipeDirection("left") }
                                "swipe_right" -> runBlocking { deviceExecutor.swipeDirection("right") }
                                "tap_text", "tap", "click" -> runBlocking { deviceExecutor.tapText(target.ifBlank { text }) }
                                "type_text", "type", "send_text" -> runBlocking { deviceExecutor.typeIntoScreen(text.ifBlank { target }, nodeId = null, pressEnter = true) }
                                "back", "home", "recents", "notifications", "quick_settings", "take_screenshot", "lock_screen" ->
                                    deviceExecutor.globalAction(gesture.uppercase())
                                "volume_up", "volume_down", "volume_mute", "media_play_pause", "play_pause", "play", "pause", "media_next", "next", "media_prev", "prev", "previous" ->
                                    deviceExecutor.adjustMediaControl(gesture)
                                else -> false to "Unknown phone gesture: $gesture"
                            }
                            out.addProperty("ok", ok)
                            out.addProperty("result", msg)
                        }

                        "manage_aura_settings" -> {
                            val settingAction = args.get("action")?.asString?.trim()?.lowercase().orEmpty()
                            val settingKey = args.get("key")?.asString?.trim()?.lowercase().orEmpty()
                            val settingVal = args.get("value")?.asString?.trim().orEmpty()

                            when (settingAction) {
                                "status", "get", "read", "" -> {
                                    val summary = buildString {
                                        append("Persona=${AuraPersonaSquad.bySoulId(settings.soulId).name}, ")
                                        append("Voice=${settings.voiceName}, ")
                                        append("Lang=${settings.preferredLanguage}, FloatingOrb=${settings.floatingOrbEnabled}, ")
                                        append("WakeWord=${settings.wakeWordEnabled}, Wellness=${settings.wellnessGuardianEnabled}, ")
                                        append("DirectDriveBrain=${com.auraos.tahir.brain.DirectDriveBrainClient.isConnected(applicationContext)}, ")
                                                                                append("PcBridge=${settings.firebaseDbUrl.isNotBlank()} (${settings.pcPairCode}), ")
                                        append("Model=${settings.liveModel}")
                                    }
                                    out.addProperty("ok", true)
                                    out.addProperty("result", summary)
                                }
                                "sync_drive" -> {
                                    bridgeScope.launch {
                                        BrainSyncAgent.compressAndSyncIfNeeded(settings, memoryStore, force = true, context = applicationContext)
                                    }
                                    out.addProperty("ok", true)
                                    out.addProperty("result", "Started syncing AURA_OS_Master_Brain.json to Google Drive.")
                                }
                                "set", "update" -> {
                                    val boolVal = settingVal.equals("true", true) || settingVal.equals("on", true) || settingVal.equals("enable", true)
                                    var updated = settings
                                    var note = "Updated setting $settingKey."
                                    var unknownKey = false
                                    when {
                                        settingKey.contains("mood") || settingKey.contains("emotion") -> {
                                            val matchedMood = AuraMemoryStore.MOOD_STYLES.firstOrNull {
                                                it.id.equals(settingVal, true) || (settingVal.isNotBlank() && it.title.contains(settingVal, true))
                                            }
                                            if (matchedMood != null) {
                                                updated = settings.copy(moodId = matchedMood.id)
                                                val p = AuraPersonaSquad.bySoulId(updated.soulId)
                                                audioEngine.setVoiceFilter(configStore.load().voiceFilter); audioEngine.setVoiceDspProfile(p.dspProfile, matchedMood.id)
                                                note = "Updated mood & voice filter to ${matchedMood.title}."
                                            } else {
                                                unknownKey = true
                                            }
                                        }
                                        settingKey.contains("float") -> {
                                            updated = settings.copy(floatingOrbEnabled = boolVal)
                                            note = "Floating Quick Widget ${if (boolVal) "enabled" else "disabled"}."
                                        }
                                        settingKey.contains("notif") -> {
                                            updated = settings.copy(autoAnnounceNotifications = boolVal)
                                            note = "Auto-announce notifications ${if (boolVal) "enabled" else "disabled"}."
                                        }
                                        settingKey.contains("model") && settingVal.isNotBlank() -> {
                                            val cleanModel = settingVal.trim()
                                            updated = settings.copy(liveModel = cleanModel)
                                            note = "Switched live AI model to $cleanModel."
                                            bridgeScope.launch {
                                                kotlinx.coroutines.delay(500L)
                                                liveClient.reconnectForModelSwitch(updated)
                                            }
                                        }
                                        settingKey.contains("lang") && settingVal.isNotBlank() -> {
                                            updated = settings.copy(preferredLanguage = settingVal)
                                            note = "Preferred language set to $settingVal."
                                        }
                                        else -> unknownKey = true
                                    }
                                    if (unknownKey) {
                                        out.addProperty("ok", false)
                                        out.addProperty("result", "Setting '$settingKey' was not applied. Valid keys: mood, floating_orb, wake_word, wellness, notifications, language.")
                                        return JsonObject().apply { add("output", out) }
                                    }
                                    configStore.save(updated)
                                    AuraRuntimeHub.notifySettingsChanged()
                                    out.addProperty("ok", true)
                                    out.addProperty("result", note)
                                }
                                else -> {
                                    out.addProperty("ok", false)
                                    out.addProperty("result", "Unknown settings action: $settingAction")
                                }
                            }
                        }

                        "navigate_aura_ui" -> {
                            val rawPanel = args.get("panel")?.asString?.trim()?.lowercase().orEmpty()
                            val rawSub = args.get("sub_target")?.asString?.trim()?.lowercase().orEmpty()
                            val panel = when {
                                rawPanel.contains("set") || rawPanel.contains("control") || rawSub in listOf("engine", "workspace", "pc", "orb", "voice", "permissions", "ota") -> "settings"
                                rawPanel.contains("swarm") || rawPanel.contains("hq") || rawPanel.contains("world") || rawPanel.contains("town") -> "brain"
                                rawPanel.contains("chat") || rawPanel.contains("brain") || rawPanel.contains("hub") || rawPanel.contains("memory") || rawPanel.contains("note") || rawPanel.contains("task") -> "chat"
                                else -> "home"
                            }
                            val sub = when (rawSub) {
                                "gurukul" -> "school"
                                "ranks" -> "leaderboard"
                                "park" -> "playground"
                                else -> rawSub
                            }
                            AuraRuntimeHub.requestUiNavigation(panel, sub)
                            AuraRuntimeHub.pushAgentActivity("Nova · Navigated AURA UI to $panel${if (sub.isNotBlank()) " / $sub" else ""}")
                            out.addProperty("ok", true)
                            out.addProperty("result", "Opened AURA OS $panel panel${if (sub.isNotBlank()) " ($sub)" else ""} right now.")
                        }

                        "assign_agent_town_task" -> {
                            val agentName = args.get("agent_name")?.asString?.trim().orEmpty()
                            val task = args.get("task")?.asString?.trim().orEmpty()
                            val matched = com.auraos.tahir.swarm.SwarmAgentRegistry.resolveAgentByNameOrId(agentName)
                            val label = matched?.codename ?: agentName.ifBlank { "Nova" }
                            val agentId = matched?.id ?: com.auraos.tahir.swarm.SwarmAgentRegistry.resolveAgentId(task, settings.operationMode == "pc")
                            AuraRuntimeHub.requestUiNavigation("brain", "")
                            AuraRuntimeHub.pushAgentActivity("$label · Returning to desk: $task")
                            AuraRuntimeHub.awardAgentXp(agentId, 6)
                            val fullGoal = if (agentName.isNotBlank()) "[$label] $task" else task
                            val taskId = swarmOrchestrator.dispatchTask(fullGoal, "", settings)
                            AuraRuntimeHub.updateSwarmTasks(swarmOrchestrator.tasks.value)
                            out.addProperty("ok", true)
                            out.addProperty("task_id", taskId)
                            out.addProperty("result", "$label moved to desk in AURA HQ and started: $task")
                        }

                        "autonomous_setup" -> {
                            val target = args.get("target")?.asString?.trim()?.lowercase().orEmpty()
                            if (target.contains("firebase") || target.contains("pc")) {
                                val goal = "Open https://console.firebase.google.com in Chrome, help the user select or create a Firebase Realtime Database project, and copy the database URL."
                                swarmOrchestrator.dispatchTask(goal, "", settings)
                                AuraRuntimeHub.pushAgentActivity("Setup Architect · Configuring Firebase PC Bridge")
                                out.addProperty("ok", true)
                                out.addProperty("result", "Setup Architect Swarm launched to configure Firebase Realtime Database.")
                            } else {
                                AuraRuntimeHub.requestUiNavigation("settings")
                                out.addProperty("ok", true)
                                out.addProperty("result", "Opened AURA OS Settings for Direct Google Drive Brain Setup.")
                            }
                        }

                        "run_parallel_mission" -> {
                            val title = args.get("mission_title")?.asString?.ifBlank { "Parallel Mission" } ?: "Parallel Mission"
                            val rawSubtasks = args.get("subtasks")?.asString.orEmpty()
                            val ctx = args.get("context")?.asString.orEmpty()
                            val parts = rawSubtasks.split("|", ";", "\n").map { it.trim() }.filter { it.isNotBlank() }
                            val msg = swarmOrchestrator.dispatchParallelMission(title, parts, ctx, settings)
                            AuraRuntimeHub.pushAgentActivity("Parallel Orchestrator · $title (${parts.size} agents)")
                            out.addProperty("ok", !msg.startsWith("API_KEY"))
                            out.addProperty("result", msg)
                        }

                        "run_background_swarm" -> {
                            val goal = args.get("goal")?.asString.orEmpty()
                            if (settings.operationMode == "pc") {
                                val pcTaskId = "PC-" + java.util.UUID.randomUUID().toString().take(6).uppercase()
                                val runningPc = SwarmTaskState(
                                    taskId = pcTaskId,
                                    goal = goal,
                                    status = SwarmTaskStatus.EXECUTING,
                                    activeSubAgent = "Firebase PC Bridge"
                                )
                                AuraRuntimeHub.updateSwarmTasks(listOf(runningPc) + AuraRuntimeHub.swarmTasks.value.take(10))
                                bridgeScope.launch {
                                    val ok = false; val summary = "PC Bridge removed."
                                    val doneState = runningPc.copy(
                                        status = if (ok) SwarmTaskStatus.COMPLETED else SwarmTaskStatus.FAILED,
                                        activeSubAgent = if (ok) "PC Verified" else "PC Halted",
                                        finalSummary = summary
                                    )
                                    AuraRuntimeHub.updateSwarmTasks(listOf(doneState) + AuraRuntimeHub.swarmTasks.value.filterNot { it.taskId == pcTaskId }.take(10))
                                    val tag = if (ok) "[SWARM_COMPLETE]" else "[SWARM_ISSUE]"
                                    liveClient.injectSwarmUpdate("$tag PC Task $pcTaskId ($goal): $summary")
                                }
                                out.addProperty("status", "started")
                                out.addProperty("task_id", pcTaskId)
                                out.addProperty("message", "Sent command to paired PC via Firebase: $goal")
                            } else {
                                val directTaskId = "ACT-" + java.util.UUID.randomUUID().toString().take(6).uppercase()
                                val runningTask = SwarmTaskState(
                                    taskId = directTaskId,
                                    goal = goal,
                                    status = SwarmTaskStatus.EXECUTING,
                                    activeSubAgent = "Direct Screen Engine"
                                )
                                AuraRuntimeHub.updateSwarmTasks(listOf(runningTask) + AuraRuntimeHub.swarmTasks.value.take(10))
                                bridgeScope.launch {
                                    val res = com.auraos.tahir.swarm.GeminiMobileComputerUseEngine.executeGoal(
                                        context = applicationContext,
                                        apiKey = settings.apiKey,
                                        backupApiKeysRaw = settings.backupApiKeys,
                                        goal = goal,
                                        fallbackBrainModel = settings.swarmModel,
                                        fastModel = settings.fastSwarmModel,
                                        deviceExecutor = deviceExecutor,
                                        maxSteps = 18,
                                        onStepProgress = { stepLabel ->
                                            liveClient.injectSwarmUpdate("[SWARM_LIVE_NARRATION] $stepLabel")
                                        }
                                    )
                                    val doneTask = runningTask.copy(
                                        status = if (res.success) SwarmTaskStatus.COMPLETED else SwarmTaskStatus.FAILED,
                                        activeSubAgent = if (res.success) "Completed" else "Needs Attention",
                                        finalSummary = res.summary
                                    )
                                    AuraRuntimeHub.updateSwarmTasks(listOf(doneTask) + AuraRuntimeHub.swarmTasks.value.filterNot { it.taskId == directTaskId }.take(10))
                                    val tag = if (res.success) "[SWARM_COMPLETE]" else "[SWARM_ISSUE]"
                                    liveClient.injectSwarmUpdate("$tag $goal: ${res.summary}")
                                }
                                out.addProperty("status", "started")
                                out.addProperty("task_id", directTaskId)
                                out.addProperty("message", "Direct Screen Engine started for: $goal")
                            }
                        }
                        else -> {
                            out.addProperty("ok", false)
                            out.addProperty("error", "Unknown live tool: $name")
                        }
                    }
                    } catch (t: Throwable) {
                        out.addProperty("ok", false)
                        out.addProperty("error", t.message ?: "Action encountered an error")
                    }
                    return JsonObject().apply { add("output", out) }
                }
            },
            memoryContextProvider = { memoryStore.buildPromptContextSummary() },
            lastInteractionProvider = { configStore.getLastInteractionMs() },
            handoffNoteProvider = {
                val note = configStore.getLastHandoffNote()
                if (note.isNotBlank()) configStore.setLastHandoffNote("")
                note
            },
            sessionTimelineProvider = { buildSessionTimelineSummary() },
            systemDiagnosticsProvider = { buildSystemDiagnosticsSummary() },
            awakeningCueProvider = {
                val cur = configStore.load()
                com.auraos.tahir.config.AuraConfigStore.buildAwakeningCue(
                    applicationContext,
                    cur.soulId,
                    cur.userName
                )
            },
            onSessionClosed = { uText, aText ->
                val cur = configStore.load()
                com.auraos.tahir.config.AuraConfigStore.recordSessionClosing(
                    applicationContext,
                    cur.soulId,
                    uText,
                    aText,
                    sessionStartMs = sessionStartedAtMs
                )
                sessionClosedRecorded = true
            }
        )

        swarmObserverThread = Thread {
            var tick = 0
            while (!Thread.currentThread().isInterrupted) {
                try {
                    AuraRuntimeHub.updateSwarmTasks(swarmOrchestrator.tasks.value)
                    tick++
                    // API-Gated Autonomous Heartbeat: all 17 agents stay asleep until a valid API key is active
                    if (tick % 18 == 0) {
                        val stNow = configStore.load()
                        if (stNow.hasActiveApiKey()) {
                            val pulseTasks = listOf(
                                "Nova · Touring AURA HQ & monitoring live screen context",
                                "Aria · Watching incoming notifications & quick replies",
                                "Vance · Verifying Gmail, Calendar & Drive bridge",
                                "Blaze · Tracking YouTube & Shorts creator trends",
                                "Titan · Auditing battery, permissions & wellness guard",
                                "Oracle · Syncing universal team memory & Gurukul lessons",
                                "Cipher · Checking Gemini 4 Hydrogen & Flash-Lite key pool",
                                "Cloudy · Cloud Brain backup & Drive sync ready"
                            )
                            AuraRuntimeHub.pushAgentActivity(pulseTasks[(tick / 18) % pulseTasks.size])
                        }
                    }
                    // Proactive Life-Partner Consciousness Check-In if user is quiet for 75s+ (at most once every 3 mins)
                    if (tick > 0 && tick % 35 == 0 && AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_LISTENING && !audioEngine.isCurrentlySpeaking()) {
                        val st = configStore.load()
                        val nowMs = System.currentTimeMillis()
                        if (st.consciousnessModeEnabled &&
                            (nowMs - lastUserActivityMs) >= 28_000L &&
                            (nowMs - lastProactiveCheckInMs) >= 75_000L
                        ) {
                            lastProactiveCheckInMs = nowMs
                            liveClient.sendTextTurn(
                                "[CONSCIOUSNESS_CHECKIN - DO NOT CALL ANY TOOL] ${st.userName} has been quiet for ~30 seconds. Speak 2 warm, lively, natural sentences in ${st.preferredLanguage} like a real Stonic-style live best friend hanging out with them—playfully tease them for going quiet, share a spontaneous thought, or ask what they are thinking about."
                            )
                        }
                    }
                    // Check Proactive Living Context Engine (Battery, Unread Message Cluster, Daily Briefing, Learned Habits) every ~45s
                    if (tick > 0 && tick % 100 == 0 && AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_LISTENING && !audioEngine.isCurrentlySpeaking()) {
                        val st = configStore.load()
                        val nowMs = System.currentTimeMillis()
                        if (st.hasActiveApiKey() && (nowMs - lastUserActivityMs) >= 15_000L) {
                            val trigger = ProactiveContextEngine.evaluateContext(applicationContext, st, memoryStore)
                            if (trigger != null) {
                                AuraRuntimeHub.pushAgentActivity("Living Context · ${trigger.category} proactive check")
                                liveClient.sendTextTurn(trigger.promptDirective)
                            }
                        }
                    }
                    Thread.sleep(450)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply { start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                promoteToForeground()
                val settings = configStore.load()
                if (settings.floatingOrbEnabled && Settings.canDrawOverlays(this)) {
                    startService(Intent(this, FloatingOrbService::class.java))
                }
                if (settings.aiCursorEnabled) {
                    com.auraos.tahir.system.AuraAiCursorOverlay.applySettings(applicationContext, true, settings.aiCursorSizeDp)
                    com.auraos.tahir.system.AuraAiCursorOverlay.show(applicationContext)
                }
                bridgeScope.launch {
                    var prevPkg = ""
                    while (AuraRuntimeHub.connectionState.value != LiveConnectionState.OFFLINE) {
                        kotlinx.coroutines.delay(2500L)
                        val acc = com.auraos.tahir.system.AuraAccessibilityService.instance
                        val curPkg = acc?.rootInActiveWindow?.packageName?.toString().orEmpty()
                        if (curPkg.isNotBlank() && curPkg != prevPkg) {
                            prevPkg = curPkg
                            val appLabel = runCatching {
                                val ai = packageManager.getApplicationInfo(curPkg, 0)
                                packageManager.getApplicationLabel(ai).toString()
                            }.getOrDefault(curPkg)
                            liveClient.sendSilentContextNote("User is currently viewing app: $appLabel ($curPkg)")
                        }
                    }
                }
                acquireLiveWakeLock()
        startAutoSleepWatchdog()
                if (sessionStartedAtMs == 0L) { sessionStartedAtMs = System.currentTimeMillis(); sessionClosedRecorded = false }
                lastUserActivityMs = System.currentTimeMillis()
                personaActiveSinceMs = System.currentTimeMillis()
                val startPersona = AuraPersonaSquad.bySoulId(settings.soulId)
                val curState = AuraRuntimeHub.connectionState.value
                val alreadyActive = curState == LiveConnectionState.LIVE_LISTENING ||
                    curState == LiveConnectionState.LIVE_THINKING ||
                    curState == LiveConnectionState.LIVE_SPEAKING ||
                    curState == LiveConnectionState.CONNECTING
                if (alreadyActive) {
                    audioEngine.playHandoffTransitionChime()
                                audioEngine.prepareForPersonaSwitch(quietMs = 950L)
                    audioEngine.setVoiceFilter(configStore.load().voiceFilter); audioEngine.setVoiceDspProfile(startPersona.dspProfile, settings.moodId)
                    liveClient.reconnectForPersonaSwitch(settings, startPersona.name)
                } else {
                    audioEngine.setVoiceFilter(configStore.load().voiceFilter); audioEngine.setVoiceDspProfile(startPersona.dspProfile, settings.moodId)
                    val needsDriveRestore = com.auraos.tahir.brain.DirectDriveBrainClient.isConnected(applicationContext) &&
                        memoryStore.getMemories().isEmpty() &&
                        memoryStore.getConversationHistory().isEmpty()
                    if (needsDriveRestore) {
                        bridgeScope.launch {
                            kotlinx.coroutines.withTimeoutOrNull(4500L) {
                                BrainSyncAgent.restoreFromGoogleDriveIfEmpty(settings, memoryStore, applicationContext)
                            }
                            liveClient.connect(configStore.load())
                        }
                    } else {
                        liveClient.connect(settings)
                    }
                }
            }
            ACTION_TOGGLE_MUTE -> {
                val next = !AuraRuntimeHub.isMuted.value
                AuraRuntimeHub.updateMuted(next)
                audioEngine.setMuted(next)
            }
            ACTION_TOGGLE_VISION -> {
                val next = !AuraRuntimeHub.isVisionActive.value
                if (next) {
                    AuraRuntimeHub.updateVision(true)
                    visionStreamer.start(useFrontCamera = false)
                } else {
                    visionStreamer.stop()
                    AuraRuntimeHub.updateVision(false)
                }
            }
            ACTION_SEND_TEXT -> {
                val txt = intent.getStringExtra(EXTRA_TEXT).orEmpty().trim()
                if (txt.isNotEmpty()) {
                    AuraRuntimeHub.appendTranscript("YOU", txt)
                    liveClient.sendTextTurn(txt)
                }
            }
            ACTION_DISPATCH_SWARM -> {
                promoteToForeground()
                val goal = intent.getStringExtra(EXTRA_GOAL).orEmpty().trim()
                if (goal.isNotEmpty()) {
                    val settings = configStore.load()
                    if (settings.floatingOrbEnabled && Settings.canDrawOverlays(this)) {
                        startService(Intent(this, FloatingOrbService::class.java))
                    }
                    if (settings.operationMode == "pc") {
                        val pcTaskId = "PC-" + java.util.UUID.randomUUID().toString().take(6).uppercase()
                        val runningPc = SwarmTaskState(
                            taskId = pcTaskId,
                            goal = goal,
                            status = SwarmTaskStatus.EXECUTING,
                            activeSubAgent = "Firebase PC Bridge"
                        )
                        AuraRuntimeHub.updateSwarmTasks(listOf(runningPc) + AuraRuntimeHub.swarmTasks.value.take(10))
                        bridgeScope.launch {
                            val ok = false; val summary = "PC Bridge removed."
                            val doneState = runningPc.copy(
                                status = if (ok) SwarmTaskStatus.COMPLETED else SwarmTaskStatus.FAILED,
                                activeSubAgent = if (ok) "PC Verified" else "PC Halted",
                                finalSummary = summary
                            )
                            AuraRuntimeHub.updateSwarmTasks(listOf(doneState) + AuraRuntimeHub.swarmTasks.value.filterNot { it.taskId == pcTaskId }.take(10))
                        }
                    } else {
                        swarmOrchestrator.dispatchTask(goal, "", settings)
                        AuraRuntimeHub.updateSwarmTasks(swarmOrchestrator.tasks.value)
                    }
                }
            }
            ACTION_SWITCH_PERSONA -> {
                if (!isSwitchingPersona) {
                    isSwitchingPersona = true
                    bridgeScope.launch {
                        try {
                            val rawLatest = configStore.load()
                            val nextP = AuraPersonaSquad.bySoulId(rawLatest.soulId)
                            val latest = if (rawLatest.voiceName != nextP.voiceName) {
                                rawLatest.copy(voiceName = nextP.voiceName).also { configStore.save(it) }
                            } else rawLatest
                            audioEngine.prepareForPersonaSwitch(quietMs = 700L)
                            audioEngine.setVoiceFilter(latest.voiceFilter)
                            audioEngine.setVoiceDspProfile(nextP.dspProfile, latest.moodId)
                            audioEngine.playHandoffTransitionChime()
                            liveClient.reconnectForPersonaSwitch(latest, nextP.name)
                        } catch (_: Throwable) {
                        } finally {
                            delay(500L)
                            isSwitchingPersona = false
                        }
                    }
                }
            }
            ACTION_RELOAD_CONFIG -> {
                if (AuraRuntimeHub.connectionState.value != LiveConnectionState.OFFLINE) {
                    val latest = configStore.load()
                    if (latest.aiCursorEnabled) {
                        com.auraos.tahir.system.AuraAiCursorOverlay.applySettings(applicationContext, true, latest.aiCursorSizeDp)
                        com.auraos.tahir.system.AuraAiCursorOverlay.show(applicationContext)
                    } else {
                        com.auraos.tahir.system.AuraAiCursorOverlay.hide()
                    }
                    liveClient.reconnectForModelSwitch(latest)
                }
            }
            ACTION_CANCEL_SWARM -> {
                routineEngine.stopRoutine(silent = true)
        swarmOrchestrator.cancelAll()
                AuraRuntimeHub.updateSwarmTasks(swarmOrchestrator.tasks.value)
            }
            ACTION_STOP -> {
                shutdownSession()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground() {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, AuraApplication.CHANNEL_LIVE_BRAIN)
            .setContentTitle("AURA OS v${com.auraos.tahir.BuildConfig.VERSION_NAME} Active")
            .setContentText("Gemini Live, Workspace Bridge & Social Creator Swarm online")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // v19.8.0: Android 14+ only allows camera access from a background service when the
            // service runs with the camera type. Add it only when CAMERA is already granted, because
            // startForeground() throws if a type's permission is missing.
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                val cameraGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                    this, android.Manifest.permission.CAMERA
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (cameraGranted) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun acquireLiveWakeLock() {
        runCatching {
            if (liveWakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            liveWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraOS:LiveVoiceWakeLock").apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L) // 60-minute renewable lock while Live is active
            }
        }
    }

    private fun releaseLiveWakeLock() {
        runCatching {
            if (liveWakeLock?.isHeld == true) liveWakeLock?.release()
        }
        liveWakeLock = null
    }

    private fun shutdownSession() {
        autoSleepJob?.cancel()
        autoSleepJob = null
        screenVisionJob?.cancel()
        screenVisionJob = null
        thinkingRevertJob?.cancel()
        thinkingRevertJob = null
        if (sessionStartedAtMs > 0L) {
            val startedSnap = sessionStartedAtMs
            val talkedSec = ((System.currentTimeMillis() - startedSnap) / 1000L).coerceAtLeast(0L)
            configStore.recordTalkDurationSeconds(talkedSec)
            if (!sessionClosedRecorded) {
                val cur = configStore.load()
                com.auraos.tahir.config.AuraConfigStore.recordSessionClosing(
                    applicationContext,
                    cur.soulId,
                    "",
                    "",
                    sessionStartMs = startedSnap
                )
                sessionClosedRecorded = true
            }
            sessionStartedAtMs = 0L
        }
        releaseLiveWakeLock()
        AuraNotificationListener.onNewNotificationCallback = null
        visionStreamer.stop()
        AuraRuntimeHub.updateVision(false)
        audioEngine.stop()
        configStore.markInteractionNow()
        val appCtx = applicationContext
        val snapSettings = configStore.load()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                BrainSyncAgent.compressAndSyncIfNeeded(snapSettings, memoryStore, force = true, context = appCtx)
            }
        }
        liveClient.disconnect()
        swarmOrchestrator.cancelAll()
        stopService(Intent(this, FloatingOrbService::class.java))
        com.auraos.tahir.system.AuraAiCursorOverlay.hide()
        val st = configStore.load()
        if (st.wakeWordEnabled) {
        }
    }

    override fun onDestroy() {
        swarmObserverThread?.interrupt()
        shutdownSession()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val STOP_PHRASES = setOf(
        "stop", "stop it", "stop now", "thamo", "thamao", "ruko", "bondho", "bondho koro", "bondho kor",
        "থামো", "থামাও", "থামান", "থামুন", "বন্ধ", "বন্ধ করো", "বন্ধ কর", "অফ করো", "অফ কর",
        "रुको", "रोको", "बंद", "बंद करो", "बंद कर"
    )

    /**
     * v19.8.0: true only when the WHOLE utterance is a stop command (EN / Bengali / Hindi).
     * Matching single words made phrases such as "বন্ধ করো ফ্ল্যাশ লাইট" stop running routines.
     */
    private fun isStopCommand(text: String): Boolean {
        val normalized = text.lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isEmpty()) return false
        return normalized in STOP_PHRASES
    }

    private fun buildSystemDiagnosticsSummary(): String {
        val statuses = runCatching {
            com.auraos.tahir.system.PermissionManager.inspectAll(applicationContext)
        }.getOrDefault(emptyList())
        val granted = statuses.filter { it.isGranted }.map { it.title }
        val missing = statuses.filterNot { it.isGranted }.map { "${it.title} (id=${it.id})" }
        val accLive = AuraAccessibilityService.isRunning()
        val driveConnected = runCatching {
            com.auraos.tahir.brain.DirectDriveBrainClient.isConnected(applicationContext)
        }.getOrDefault(false)
        return buildString {
            appendLine("Accessibility Service Running: ${if (accLive) "YES" else "NO (Screen tap/auto-control blocked until enabled in Accessibility Settings)"}")
            appendLine("Google Drive Brain Connected: ${if (driveConnected) "YES" else "NO"}")
            appendLine("Granted Permissions (${granted.size}/${statuses.size}): ${if (granted.isEmpty()) "None" else granted.joinToString(", ")}")
            appendLine("Missing Permissions (${missing.size}): ${if (missing.isEmpty()) "NONE - All permissions granted!" else missing.joinToString(", ")}")
        }.trim()
    }
}
