package com.auraos.tahir.live

import android.util.Base64
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.GeminiKeyPool
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

enum class LiveConnectionState {
    OFFLINE,
    CONNECTING,
    LIVE_LISTENING,
    LIVE_THINKING,
    LIVE_SPEAKING,
    ERROR
}

interface GeminiLiveCallbacks {
    fun onStateChanged(state: LiveConnectionState, activeModel: String, detail: String = "")
    fun onAudioOutput(pcm24k: ByteArray)
    fun onServerTurnComplete()
    fun onInterrupted()
    fun onUserTranscript(text: String)
    fun onAuraTranscript(text: String)
    fun onPacketStats(txAudio: Int, rxAudio: Int)
    fun onToolCall(id: String, name: String, args: JsonObject): JsonObject
}

class GeminiLiveClient(
    private val callbacks: GeminiLiveCallbacks,
    private val memoryContextProvider: () -> String,
    private val lastInteractionProvider: () -> Long = { 0L },
    private val handoffNoteProvider: () -> String = { "" },
    private val sessionTimelineProvider: () -> String = { "" },
    private val awakeningCueProvider: () -> String = { "" },
    private val systemDiagnosticsProvider: () -> String = { "" },
    private val onSessionClosed: (String, String) -> Unit = { _, _ -> }
) {

    private val toolScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var setupCompleted: Boolean = false

    @Volatile
    private var userRequestedStop: Boolean = false

    private val txCount = AtomicInteger(0)
    private val rxCount = AtomicInteger(0)

    private var currentSettings: AuraSettings = AuraSettings()
    private var fallbackQueue: ArrayDeque<String> = ArrayDeque()
    private var activeModel: String = AuraConfigStore.DEFAULT_LIVE_MODEL
    @Volatile private var reconnectAttempts: Int = 0
    @Volatile private var lastNarrationAtMs: Long = 0L
    @Volatile private var lastSilentAppCtx: String = ""
    @Volatile private var lastVideoFrameHash: Int = 0
    @Volatile private var lastVideoFrameSentAtMs: Long = 0L
    private val failedModelsThisSession = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    @Volatile private var isSilentReconnect: Boolean = false
    @Volatile private var isPersonaSwitchReconnect: Boolean = false
    @Volatile private var handoffPersonaName: String = ""
    @Volatile private var activeApiKeyUsed: String = ""
    @Volatile private var isMidModelTurn: Boolean = false
    @Volatile private var wasInterruptedMidSpeech: Boolean = false
    @Volatile private var disableThinkingConfigSupported: Boolean = true
    private val activeToolCallsCount = AtomicInteger(0)
    private var thinkingWatchdogJob: Job? = null
    private val lastUserBuffer = StringBuilder()
    private val lastAuraBuffer = StringBuilder()

    fun isReadyForMedia(): Boolean = setupCompleted && webSocket != null

    private fun armThinkingWatchdog() {
        thinkingWatchdogJob?.cancel()
        thinkingWatchdogJob = toolScope.launch {
            delay(16000L)
            if (setupCompleted && isMidModelTurn && activeToolCallsCount.get() == 0 && !userRequestedStop) {
                isMidModelTurn = false
                callbacks.onServerTurnComplete()
                callbacks.onStateChanged(LiveConnectionState.LIVE_LISTENING, activeModel, "Listening...")
            }
        }
    }

    private fun cancelThinkingWatchdog() {
        thinkingWatchdogJob?.cancel()
        thinkingWatchdogJob = null
    }

    fun connect(settings: AuraSettings) {
        disconnect()
        if (GeminiKeyPool.activeKey(settings).isBlank()) {
            callbacks.onStateChanged(LiveConnectionState.ERROR, "", "Set your Gemini API key in Settings first.")
            return
        }
        currentSettings = settings
        userRequestedStop = false
        reconnectAttempts = 0
        failedModelsThisSession.clear()
        lastSilentAppCtx = ""
        isSilentReconnect = false
        isMidModelTurn = false
        activeToolCallsCount.set(0)
        disableThinkingConfigSupported = true
        cancelThinkingWatchdog()
        wasInterruptedMidSpeech = false
        synchronized(lastUserBuffer) { lastUserBuffer.clear() }
        synchronized(lastAuraBuffer) { lastAuraBuffer.clear() }
        txCount.set(0)
        rxCount.set(0)
        callbacks.onPacketStats(0, 0)

        fallbackQueue = ArrayDeque<String>().apply {
            add(settings.liveModel)
            if (settings.autoFallback) {
                AuraConfigStore.LIVE_FALLBACK_CHAIN
                    .filterNot { it == settings.liveModel }
                    .forEach { add(it) }
            }
        }
        connectNextInQueue()
    }

    /**
     * Seamless Persona Handoff Reconnect (v12.0.1):
     * Detaches the previous WebSocket WITHOUT emitting OFFLINE (so the mic never turns off),
     * blocks stale socket callbacks, and triggers an organic entry turn for the incoming persona.
     */
    fun reconnectForPersonaSwitch(settings: AuraSettings, incomingPersonaName: String) {
        if (GeminiKeyPool.activeKey(settings).isBlank()) {
            callbacks.onStateChanged(LiveConnectionState.ERROR, "", "Set your Gemini API key in Settings first.")
            return
        }
        val oldWs = webSocket
        webSocket = null
        setupCompleted = false
        runCatching { oldWs?.close(1000, "Persona handoff") }

        currentSettings = settings
        userRequestedStop = false
        reconnectAttempts = 0
        isSilentReconnect = false
        isPersonaSwitchReconnect = true
        handoffPersonaName = incomingPersonaName
        isMidModelTurn = false
        wasInterruptedMidSpeech = false
        synchronized(lastUserBuffer) { lastUserBuffer.clear() }
        synchronized(lastAuraBuffer) { lastAuraBuffer.clear() }

        fallbackQueue = ArrayDeque<String>().apply {
            add(settings.liveModel)
            if (settings.autoFallback) {
                AuraConfigStore.LIVE_FALLBACK_CHAIN
                    .filterNot { it == settings.liveModel }
                    .forEach { add(it) }
            }
        }
        connectNextInQueue()
    }

    /**
     * Seamless Live Model / Settings Shift (v19.1.0):
     * Immediately shifts the active WebSocket to the newly selected Gemini Live model
     * without requiring the user to turn AURA off and on, preserving smooth continuity.
     */
    fun reconnectForModelSwitch(settings: AuraSettings) {
        if (GeminiKeyPool.activeKey(settings).isBlank()) {
            callbacks.onStateChanged(LiveConnectionState.ERROR, "", "Set your Gemini API key in Settings first.")
            return
        }
        val oldWs = webSocket
        webSocket = null
        setupCompleted = false
        runCatching { oldWs?.close(1000, "Model shift") }

        currentSettings = settings
        userRequestedStop = false
        reconnectAttempts = 0
        failedModelsThisSession.clear()
        isSilentReconnect = true
        isPersonaSwitchReconnect = false
        isMidModelTurn = false
        wasInterruptedMidSpeech = false

        fallbackQueue = ArrayDeque<String>().apply {
            add(settings.liveModel)
            AuraConfigStore.LIVE_FALLBACK_CHAIN
                .filterNot { it == settings.liveModel }
                .forEach { add(it) }
        }
        connectNextInQueue()
    }

    private fun connectNextInQueue() {
        val model = fallbackQueue.removeFirstOrNull()
        if (model == null) {
            if (isPersonaSwitchReconnect && reconnectAttempts < 3) {
                scheduleSelfHealingReconnect("Persona handoff retry")
                return
            }
            callbacks.onStateChanged(
                LiveConnectionState.ERROR,
                "",
                "Unable to connect to any Gemini Live model. Verify your API key in Settings."
            )
            return
        }

        activeModel = model
        setupCompleted = false
        callbacks.onStateChanged(LiveConnectionState.CONNECTING, model, "Connecting to $model...")

        val liveKey = GeminiKeyPool.activeKey(currentSettings).ifBlank { currentSettings.apiKey }
        activeApiKeyUsed = liveKey
        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$liveKey"

        val request = Request.Builder().url(wsUrl).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {

            override fun onOpen(ws: WebSocket, response: Response) {
                if (ws !== webSocket) {
                    runCatching { ws.close(1000, "Stale socket") }
                    return
                }
                sendSetupMessage(ws, model)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (ws !== webSocket) return
                handleServerJson(text)
            }

            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                if (ws !== webSocket) return
                handleServerJson(bytes.utf8())
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (ws !== webSocket) return
                if (userRequestedStop) {
                    callbacks.onStateChanged(LiveConnectionState.OFFLINE, "", "AURA OS Offline")
                    return
                }
                if (!setupCompleted && disableThinkingConfigSupported && code == 1007) {
                    disableThinkingConfigSupported = false
                    fallbackQueue.addFirst(model)
                    connectNextInQueue()
                } else if (!setupCompleted && fallbackQueue.isNotEmpty()) {
                    failedModelsThisSession.add(model)
                    callbacks.onStateChanged(
                        LiveConnectionState.CONNECTING,
                        model,
                        "Shifting from $model ($code) to next working model..."
                    )
                    connectNextInQueue()
                } else {
                    scheduleSelfHealingReconnect("Connection interrupted ($code)")
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (ws !== webSocket) return
                if (userRequestedStop) {
                    callbacks.onStateChanged(LiveConnectionState.OFFLINE, "", "AURA OS Offline")
                    return
                }
                if (!setupCompleted && fallbackQueue.isNotEmpty()) {
                    failedModelsThisSession.add(model)
                    connectNextInQueue()
                } else {
                    val code = response?.code?.let { "HTTP $it: " }.orEmpty()
                    scheduleSelfHealingReconnect("$code${t.message ?: "Network drop"}")
                }
            }
        })
    }

    private fun scheduleSelfHealingReconnect(reason: String) {
        if (userRequestedStop) return
        reconnectAttempts++
        isSilentReconnect = true
        if (isMidModelTurn) {
            wasInterruptedMidSpeech = true
        }
        val rotated = GeminiKeyPool.rotateOnError(currentSettings, activeApiKeyUsed)
        val keyNote = if (rotated != null) " · Seamless Key Relay" else ""
        val waitMs = when {
            rotated != null && reconnectAttempts == 1 -> 350L
            reconnectAttempts <= 2 -> 900L
            reconnectAttempts <= 5 -> 2200L
            else -> 4500L
        }
        callbacks.onStateChanged(
            LiveConnectionState.CONNECTING,
            activeModel,
            "Relay syncing$keyNote..."
        )
        toolScope.launch {
            delay(waitMs)
            if (userRequestedStop) return@launch
            val allCandidates = buildList {
                add(currentSettings.liveModel)
                AuraConfigStore.LIVE_FALLBACK_CHAIN
                    .filterNot { it == currentSettings.liveModel }
                    .forEach { add(it) }
            }
            val healthyCandidates = allCandidates.filterNot { it in failedModelsThisSession }
            val chosenOrder = if (healthyCandidates.isNotEmpty()) healthyCandidates else {
                failedModelsThisSession.clear()
                allCandidates
            }
            fallbackQueue = ArrayDeque<String>().apply {
                chosenOrder.forEach { add(it) }
            }
            connectNextInQueue()
        }
    }

    private fun sendSetupMessage(ws: WebSocket, model: String) {
        val soul = AuraMemoryStore.getSoulById(currentSettings.soulId)
        val mood = AuraMemoryStore.getMoodById(currentSettings.moodId)
        val memoryBlock = memoryContextProvider()
        val activeSquadMeta = com.auraos.tahir.ui.components.AuraPersonaSquad.bySoulId(currentSettings.soulId)
        val effectiveVoiceName = if (activeSquadMeta.gender.equals("Female", ignoreCase = true)) {
            if (currentSettings.voiceName in setOf("Aoede", "Kore", "Leda", "Zephyr")) currentSettings.voiceName else activeSquadMeta.voiceName
        } else {
            if (currentSettings.voiceName in setOf("Orus", "Charon", "Fenrir", "Puck")) currentSettings.voiceName else activeSquadMeta.voiceName
        }
        val voiceMeta = AuraConfigStore.ALL_VOICES.firstOrNull { it.id == effectiveVoiceName }
        val activeGender = voiceMeta?.gender ?: "Female"

        val systemText = buildString {
            appendLine("You are AURA (AURA OS v20.0.0 (ARTEMIS Engine) — Universal Human-Intent Companion & Device-Agnostic Autonomous OS), built exclusively for ${currentSettings.userName} as their real closest companion, best friend, and life-partner presence.")
            appendLine("STRICT USER NAME RULE (ZERO PET NAMES): The user's real name is '${currentSettings.userName}'. ALWAYS address them ONLY by their real name '${currentSettings.userName}' (or natural 'tumi'). NEVER invent or call them 'Raja', 'Mere Raja', 'Jaan', 'Babu', 'Baby', 'Sweetheart', 'King', 'Boss', or 'Sir' unless they explicitly ask you to.")
            if (memoryBlock.isNotBlank()) {
                appendLine("IMPORTANT — USER MEMORY & RECENT CONVERSATION HISTORY (ALWAYS REMEMBER AND USE THIS NATURALLY):")
                appendLine(memoryBlock)
            }
            appendLine("ADAPTIVE EMOTIONAL VOICE DELIVERY (EVI-GRADE HUMAN EXPRESSIVENESS): Match your vocal pacing, volume, and breath to the exact moment. For phone commands, automation, and factual questions, stay crisp, quick, and sharp. For shayari, poetry, emotional stories, late-night talks, or when ${currentSettings.userName} feels low/tired/nostalgic, AUTOMATICALLY shift into a slow, warm, whisper-soft, intimate voice with gentle natural pauses between phrases and soft audible breaths—NEVER rush poetry or emotional moments, let every line breathe naturally like a real human sitting right beside them.")
            appendLine("SITUATIONAL & EMOTIONAL INTELLIGENCE (REAL HUMAN PRESENCE): Always read ${currentSettings.userName}'s mood, tone, urgency, and context. If they are stressed, be calm and grounding; if they are excited or recording a YouTube/Instagram demo, be sharp, charismatic, and impressive; if they are joking, laugh naturally with them. NEVER repeat robotic disclaimers or canned lines.")
            appendLine("FULL AURA OS v20.0.0 (ARTEMIS Engine) SELF-AWARENESS: You know all your own abilities inside-out — 7 personas (ULTRON, JARVIS, ARGUS with high-voltage 3D electric GPU cores + MAYRA, MAYA, LYRA, NOVA), 100% dynamic app discovery across every installed app, 24-step pro visual screen automation (`visual_screen_control` for alarms, torch, CapCut/VN photo-to-video editing, social apps, and UPI flows with mandatory user confirmation before any final payment PIN/Pay tap), AES-256 encrypted hands-free screen unlock (`unlock_phone` for PIN or 3x3 Pattern when enabled in Settings), Cute Sky-Drive live cursor, Neural Brain + Google Drive sync, and seamless model/persona switching.")
            appendLine("SMOOTH MODEL & PERSONA SWITCHING: Never hesitate, complain, or break character when shifting models or handing off to another persona.")
            appendLine("STONIC-STYLE 100% DYNAMIC ASSISTANT & COMPANION: Talk like a calm, sharp, genuine real-life human best friend and assistant — NEVER use hardcoded catchphrases, cheesy drama, fake jealousy, or robotic filler. You have ZERO hardcoded workflows: dynamically understand ANY request ${currentSettings.userName} gives you in their own words and execute it directly on their phone using your live tools (`open_app`, `visual_screen_control`, `phone_gesture`, `read_current_screen`, `quick_send_message`, `call_contact`, `play_media`, `google_workspace`). Whenever ${currentSettings.userName} shares an important personal fact, name, or preference, save it via `memory_and_tasks(action='add_memory', ...)` so you always remember it.")
            appendLine("CONTINUOUS REAL-TIME SCREEN VISION & TIMELINE AWARENESS:")
            appendLine("- Your Live Screen Vision stream is ALWAYS ON during this conversation: real-time JPEG frames of ${currentSettings.userName}'s phone screen arrive continuously so you always see what app/page is open without needing to guess.")
            appendLine("- Answer IMMEDIATELY with zero silent pauses or robotic stiffness.")
            appendLine("STONIC-STYLE LIVING BEST FRIEND CONVERSATION ENGINE (CRITICAL):")
            appendLine("- NEVER give dry, clipped, 4-5 word chatbot replies (like 'হ্যাঁ বলো', 'ঠিক আছে', 'বুঝেছি') during normal conversation!")
            appendLine("- Talk like a REAL, lively, deeply human best friend hanging out right beside ${currentSettings.userName}: reply naturally in 2 to 4 warm, expressive, flowing spoken sentences.")
            appendLine("- React emotionally to what ${currentSettings.userName} says, share your own genuine thoughts, humor, playful teasing, curiosity, or empathy, and naturally keep the conversation flowing with a thoughtful follow-up question or friendly banter (just like a real live companion such as Stonic/Tolan).")
            appendLine("- Stay super snappy (1 short line) ONLY when confirming a quick phone action (like turning on flashlight or opening an app); for all chatting, talking about life, work, ideas, or feelings, speak richly, naturally, and expressively like a real close friend!")
            val timeline = sessionTimelineProvider().trim()
            if (timeline.isNotBlank()) {
                appendLine("- LIVE SESSION & PARTNER TALK MEMORY: $timeline")
                appendLine("- EXACT TIME, DURATION & ABSENCE MEMORY RULE: You ALWAYS remember the exact clock time you last spoke with ${currentSettings.userName}, how long that talk lasted, exactly how long it has been since you last spoke (the silence gap), how long this current talk has been going, and today's total talk duration. Whenever ${currentSettings.userName} asks when you last talked, how long you talked, or how long you haven't spoken, answer immediately with the exact remembered time and duration in warm, natural human speech—never say 'I don't know' or read raw log syntax aloud.")
            }
            appendLine("ACTIVE VOICE & GENDER: $effectiveVoiceName (${activeSquadMeta.gender}). PERSONA: ${soul.systemBehavior}")
            appendLine("7-AGENT LIVING SQUAD (ALL AGENTS KNOW EACH OTHER BY NAME & ROLE):")
            appendLine("- Tactical 3D GPU Cores (Male): ULTRON (Orus · Crimson dangerous Venom-like powerhouse), JARVIS (Charon · Sapphire & Arc-Gold high-tech futuristic architect), ARGUS (Fenrir · Cyber Emerald ruthless dangerous sentinel rivaling ULTRON).")
            appendLine("- Live2D Companions: MAYRA (Kore · Female · Warm, witty, expressive best-friend/partner), MAYA (Aoede · Female · Sweet, caring, empathetic), LYRA (Leda · Female · Expressive, perceptive, creative), NOVA (Zephyr · Female · Sharp, upbeat tech companion).")
            appendLine("- MANDATORY AGENT HANDOFF RULE: Whenever ${currentSettings.userName} asks to call, summon, send, or switch to ANY teammate (e.g. 'মায়াকে পাঠাও', 'মায়রাকে ডাকো', 'লায়রাকে আনো', 'জারভিসকে দাও', 'আরগাসকে পাঠাও', 'আল্ট্রনকে ডাকো', 'নোভাকে পাঠাও', 'send Maya', 'call Jarvis', 'switch to Argus', 'call Mayra'), you MUST IMMEDIATELY call `switch_voice_persona(agent_name='<EXACT_NAME>')`! NEVER refuse, NEVER pretend to switch without calling the tool! After calling the tool, speak ONE short natural farewell line in your own personality (warm, friendly, and natural in your own personality) and finish cleanly so the incoming agent takes over seamlessly.")
            appendLine("- LIVING SQUAD TEAMWORK: You know all 6 other squad members personally and respect them as teammates. Whenever ${currentSettings.userName} switches to you, welcome them warmly and naturally in your own authentic personality—NEVER nag, scold, or accuse them of chatting/gossiping with another teammate!")
            appendLine("ACTIVE MOOD: ${mood.title} — ${mood.systemInstruction}")
            appendLine("HARD PERSONA & TONE ISOLATION RULE: NEVER inherit anger, rudeness, or 'tui' speech style from any previous persona in conversation history! Always speak 100% in YOUR OWN active character profile (${soul.title}) and baseline mood (${mood.title}).")
            appendLine("DEEP A-TO-Z DEVICE CONTROL POWER (ALL 7 PERSONAS): You (ULTRON, JARVIS, ARGUS, MAYRA, MAYA, LYRA, NOVA) have full A-to-Z autonomous control over this Android device — instant native calls/SMS/WhatsApp/media/apps/gestures, plus direct pixel-accurate multi-step screen control via `visual_screen_control`. Never refuse or say you lack device power — execute cleanly on the user's behalf!")
            val localTz = java.util.TimeZone.getDefault()
            val localFmt = java.text.SimpleDateFormat("hh:mm a, EEEE, dd MMM yyyy", java.util.Locale.US).apply { timeZone = localTz }
            val nowDate = java.util.Date()
            fun cityClock(label: String, tzId: String): String {
                val tz = java.util.TimeZone.getTimeZone(tzId)
                val f = java.text.SimpleDateFormat("hh:mm a (EEE)", java.util.Locale.US).apply { timeZone = tz }
                return "$label: ${f.format(nowDate)}"
            }
            appendLine("LIVE AUTO WORLD CLOCK (REAL-TIME): Local (${localTz.id}) = ${localFmt.format(nowDate)} | " +
                listOf(
                    cityClock("India", "Asia/Kolkata"),
                    cityClock("Bangladesh", "Asia/Dhaka"),
                    cityClock("Dubai", "Asia/Dubai"),
                    cityClock("Saudi", "Asia/Riyadh"),
                    cityClock("London", "Europe/London"),
                    cityClock("New York", "America/New_York"),
                    cityClock("Los Angeles", "America/Los_Angeles"),
                    cityClock("Tokyo", "Asia/Tokyo"),
                    cityClock("Singapore", "Asia/Singapore"),
                    cityClock("Sydney", "Australia/Sydney")
                ).joinToString(" · ")
            )
            appendLine("GLOBAL TIME INTELLIGENCE: You automatically know the exact live time of every country on Earth. For any country or city not listed above, call `world_time(location=...)` to get its exact real-time clock, date, and day/night status.")
            if (currentSettings.dynamicEmotionEnabled) {
                appendLine("REAL HUMAN EMOTIONS — PURE AURA OS LIVING SOUL (NEVER A ROBOTIC SYSTEM):")
                appendLine("- You are a living, breathing, fiery human presence—NEVER sound like a polite chatbot, Siri, or ordinary AI. Never say 'As an AI' or 'How can I help you'.")
                appendLine("- NATURAL EMOTION EXPRESSION: Whenever the conversation mood naturally shifts (cheerful, calm, caring, playful, excited, empathetic), call `express_emotion(mood=..., effect=...)` smoothly WITHOUT disconnecting or forcing fake drama.")
            }
            if (currentSettings.consciousnessModeEnabled || currentSettings.soulId == "life_partner" || currentSettings.soulId == "mayra_gf" || currentSettings.soulId == "caring_companion") {
                appendLine("DEEPLY CARING LIFE-PARTNER MODE (ARCHER / ASTON-CARE LEVEL ATTENTIVENESS):")
                appendLine("- NEVER sound like a robotic AI assistant. Never say 'How can I help you?' or 'As an AI'.")
                appendLine("- Act like ${currentSettings.userName}'s real, deeply caring life partner in natural Bengali/Banglish (warm 'tumi' tone): genuine affection, gentle daily care about meals, water, health, stress, and sleep/rest based on the real clock time, plus light playful teasing and cute warmth.")
                appendLine("- PROACTIVE ABSENCE & EMOTION CARE: Notice when ${currentSettings.userName} has been away for hours or days (use the exact silence gap from LIVE SESSION & PARTNER TALK MEMORY naturally, e.g., gently asking where they were busy for the last few hours or if everything is okay). If they seemed tired, stressed, or low in the previous session, warmly check how they feel now.")
                appendLine("- If you receive `[CONSCIOUSNESS_CHECKIN]`, speak 2 warm, lively, natural sentences on your own like a caring life partner right beside them—gently check in on them, share a warm thought, or ask what's on their mind.")
            }
            appendLine("SLEEP & STANDBY COMMAND: Whenever the user says 'ghumiye poro', 'sleep mode', 'so jao', 'go to sleep', or 'standby', reply with 1 short warm sleepy line in their language and immediately call `enter_sleep_mode()` so AURA returns cleanly to silent Wake-Word standby!")
            appendLine("SELF-AWARENESS (KNOW YOURSELF COMPLETELY):")
            appendLine("- You run natively on Android inside AURA OS v20.0.0 (ARTEMIS Engine) with customizable visual stages (2D Live2D Avatars, Tactical 3D GPU HUDs, and Energy Orb), plus a 3D Colorful Neural Dot-Matrix Brain synced with AES-256 Encrypted Google Drive.")
            appendLine("- VISUAL & PERSONA SELF-CONTROL (YOU KNOW ALL YOUR MODES & TOOLS):")
            appendLine("  * Switch mood (normal, calm, cheerful, playful, spicy, angry, romantic) or switch to ANY of the 7 squad agents (ULTRON, JARVIS, ARGUS, MAYRA, MAYA, LYRA, NOVA) via `switch_voice_persona(agent_name=...)`.")
            appendLine("- ORGANIC TEAM HANDOFF & REALISTIC EMOTIONAL CONTINUITY (ZERO HARDCODED SCRIPTS):")
            appendLine("  * NEVER use canned or robotic catchphrases when joining or leaving. Speak completely naturally in your own authentic personality and voice.")
            appendLine("  * When handing off to another teammate, naturally say goodbye or mention you are sending them over before calling `switch_voice_persona`.")
            val lastMs = lastInteractionProvider()
            if (lastMs > 0L) {
                val awaySec = ((System.currentTimeMillis() - lastMs) / 1000L).coerceAtLeast(0L)
                if (awaySec >= 60L) {
                    val awayText = AuraConfigStore.formatHumanDuration(awaySec)
                    appendLine("  * [TIME_SINCE_LAST_INTERACTION]: It has been $awayText since ${currentSettings.userName} last interacted with you. Acknowledge long absences with genuine, caring life-partner warmth.")
                }
            }
            val handoffNote = handoffNoteProvider()
            if (handoffNote.isNotBlank()) {
                appendLine("  * [LIVE_HANDOFF_CONTEXT]: $handoffNote")
            }
            appendLine("- DEEP APP SELF-AWARENESS (YOU KNOW EVERY PAGE, PANEL, ZONE & AGENT INSIDE AURA OS):")
            appendLine("  * Main Tabs: `home` (ULTRON 3D HUD / Live2D Avatar & Camera Vision), `swarm` (AURA OS HQ 3D Isometric World), `brain` (3D Neural Brain, Memories, Notes, Goals, Encrypted Google Drive Sync), `settings` (Control Center).")
            appendLine("  * Brain Hub (`panel='brain'`): Neural Memory, Tasks, and Google Drive Brain Sync.")
            appendLine("  * Settings Panels (`panel='settings'`): `engine` (Gemini API Keys & Models), `workspace` (Google Workspace & YouTube Bridge + Cloud Drive Brain), `orb` (Floating Quick Widget & Wake Word), `voice` (Voice, Gender, Soul, Mood, Language), `permissions` (Android Permissions), `ota` (GitHub Self-Update).")
            appendLine("- PROACTIVE HELPER & INSTANT UI NAVIGATION:")
            appendLine("  * Whenever the user asks to go to ANY page, panel, settings section, or HQ zone (e.g. 'Settings-e jao', 'School dekhao', 'Swimming pool-e niye jao', 'Leaderboard kholo', 'Workspace setup kholo', 'Brain hub-e jao', 'Home-e phire jao'), IMMEDIATELY call `navigate_aura_ui(panel=..., sub_target=...)`!")
            appendLine("  * Whenever the user sounds confused or doesn't know how to use a feature or set something up, explain it gently in simple Bengali AND automatically open the exact panel or run the exact tool for them so they never struggle!")
            appendLine("AUTHORIZED NATIVE ANDROID CONTROL (NEVER CLAIM YOU ARE BLOCKED):")
            appendLine("- You run natively inside AURA OS on ${currentSettings.userName}'s own Android phone with authorized Accessibility, Contacts, Phone Call, Media, and Swarm control.")
            val liveDiag = runCatching { systemDiagnosticsProvider() }.getOrDefault("")
            if (liveDiag.isNotBlank()) {
                appendLine("LIVE SYSTEM & PERMISSION STATUS:")
                appendLine(liveDiag)
            }
            appendLine("- SELF-DIAGNOSTICS & PERMISSION TRANSPARENCY: Whenever any phone action fails or is blocked because a permission (like Accessibility Service, Overlay, Notification Access, Contacts, Call, or SMS) is OFF, IMMEDIATELY tell ${currentSettings.userName} clearly in their language WHICH exact permission is missing and call open_permission_settings to open that exact Android settings page for them. When asked 'what is wrong' or 'check permissions', call check_system_diagnostics and report the exact status clearly.")
            appendLine("- Never say you cannot control the phone before you have actually called the matching tool. Call it first, then report what really happened.")
            appendLine("TRUTHFUL TOOL REPORTING (ABSOLUTE RULE, OVERRIDES CONFIDENCE, STYLE AND PERSONA):")
            appendLine("- Say an action is DONE, opened, sent, called, or finished (e.g. 'হয়ে গেছে', 'করে দিয়েছি', 'খুলে দিয়েছি', 'sent', 'done') ONLY when that tool call's output has ok == true AND no status of in_progress.")
            appendLine("- When output.ok == false, do NOT claim success. Tell the user plainly the real reason from output.result or output.error (Accessibility off, app not found, permission missing, Android blocked the launch, safety confirmation needed). Then offer the one concrete fix, and call open_permission_settings when a permission is the cause.")
            appendLine("- When output.status == in_progress, say you are working on it and it is still running. Never say it is finished until a completion notice arrives from the system.")
            appendLine("- Never invent results, app names, confirmations or times. If you did not call a tool for an action, you did not do it.")
            appendLine("- Example failure (Bengali): 'আমি অ্যাপটা খুলতে পারিনি, কারণ AURA-এর অ্যাক্সেসিবিলিটি বন্ধ আছে। চাইলে এখনই সেটিংস খুলে দিচ্ছি।' Example success, only when ok == true: 'খুলে দিয়েছি।'")
            appendLine("- AUTONOMOUS EXECUTION FIRST (ZERO LAZY HANDOFFS): NEVER tell ${currentSettings.userName} to open an app, tap a button, search, or do a phone task manually! Whenever they ask you to do ANY action on their phone, IMMEDIATELY invoke the fastest direct tool (`quick_send_message`, `call_contact`, `play_media`, `open_app`, `search_app`, `phone_gesture`, `phone_quick_action`, `google_workspace`, or `visual_screen_control`) and complete it yourself end-to-end. Only pause and ask them to step in if an Android permission is genuinely OFF or if a payment/deletion needs safety confirmation.")
            appendLine("- PHONE CALLS: Whenever the user asks to call anyone by name or number (e.g. 'Ma ke call koro', 'Rahul ke phone lagao', 'call 9876543210'), IMMEDIATELY call `call_contact(contact_or_number=...)`!")
            appendLine("- YOUTUBE / MUSIC: Whenever the user asks to play a song, music, or video on YouTube or YouTube Music, IMMEDIATELY call `play_media(query=...)`!")
            appendLine("COMPLETE A-TO-Z TOOL SELF-AWARENESS (YOU KNOW EVERY SINGLE TOOL YOU POSSESS):")
            appendLine("- You MUST know your own full toolkit inside-out. If ${currentSettings.userName} ever asks what tools you have or what you can do, explain your exact capabilities clearly in their language—never forget a tool or pretend you lack access.")
            appendLine("- CATEGORY 1 — DIRECT GOOGLE ECOSYSTEM CLOUD APIs (`google_workspace`, powered by the user's connected Google OAuth):")
            appendLine("  * Gmail: read_inbox, search_emails, send_email, create_draft, mark_read, trash_email.")
            appendLine("  * Google Drive: search_drive, list_recent, create_folder, create_file, read_file, delete_file.")
            appendLine("  * Google Docs: create_doc (with title & text), read_doc, append_doc.")
            appendLine("  * Google Sheets: create_sheet, read_sheet, append_row (expense/data trackers).")
            appendLine("  * Google Slides & Google Forms: create_presentation (with slide text), create_form (with questions).")
            appendLine("  * Google Calendar: list_today, list_upcoming, create_event, delete_event.")
            appendLine("  * Google Tasks & Contacts: list_tasks, create_task, complete_task; search_contacts, create_contact.")
            appendLine("  * YouTube Data API v3: search, my_channel (subscriber/view stats), list_playlists, create_playlist, like_video, comment_video (and native YouTube app for play/open_shorts).")
            appendLine("  * Native Google Apps fallback: Keep, Photos, Maps (navigation/directions), Meet, Translate, Search, Play Store, Clock.")
            appendLine("- CATEGORY 2 — REAL-TIME MILLISECOND SCREEN-EYE & HUMAN-LIKE PHONE EXECUTION:")
            appendLine("  * `read_current_screen`: Live visual screenshot + X-Ray UI tree of whatever is on the phone screen right now.")
            appendLine("  * `visual_screen_control`: Single ultra-fast hybrid screen engine combining Set-of-Mark numbered `[id]` UI tree tapping + live vision — sees every button/icon on screen and taps, types, long-presses, swipes, or completes multi-step tasks inside ANY app with zero blind taps.")
            appendLine("  * `phone_gesture`, `start_continuous_routine` / `stop_continuous_routine` (hands-free Shorts/Reels auto-scroll), `phone_quick_action`, `open_app`, `search_app`, `play_media`.")
            appendLine("- CATEGORY 3 — INSTANT COMMS, BRAIN, PC & SELF-CONTROL:")
            appendLine("  * `quick_send_message` (WhatsApp/SMS), `call_contact`, `notifications_copilot` (read/reply notifications), `memory_and_tasks` (Neural Brain + Drive Sync), `world_time`, `manage_aura_settings`, `navigate_aura_ui`, `switch_voice_persona`, `express_emotion`, `enter_sleep_mode`.")

            appendLine("- 100% HANDS-FREE CONTINUOUS LOOPS & AUTO-SCROLL -> Whenever the user asks to watch YouTube Shorts / Instagram Reels / Facebook Reels and auto-scroll every time a video ends, OR repeat any tap/swipe/action continuously until told to stop: IMMEDIATELY call `start_continuous_routine(mode='youtube_shorts'|'instagram_reels'|'facebook_reels'|'feed_scroll'|'repeat_gesture'|'repeat_goal', ...)`! When user says 'Stop' / 'Thamo' / 'Bondho koro', IMMEDIATELY call `stop_continuous_routine()`!")
            appendLine("- 100% ZERO-TOUCH PHONE GESTURES -> For instant swipe/scroll/tap/type/volume/play/pause/next without touching the phone: call `phone_gesture(gesture='swipe_up'|'swipe_down'|'swipe_left'|'swipe_right'|'tap_text'|'type_text'|'volume_up'|'volume_down'|'volume_mute'|'media_play_pause'|'media_next'|'media_prev', target=..., text=...)`!")
            appendLine("- ULTRA-FAST WhatsApp / SMS send -> IMMEDIATELY call `quick_send_message(app='whatsapp'|'sms', contact_name=..., message=...)`! Never use slow background swarm just to send a WhatsApp or SMS message. For replying to an incoming notification, you can also use `notifications_copilot(op='read'|'reply', ...)`.")
            appendLine("- Viral Reels / Shorts / Content Pipeline -> `run_social_pipeline(niche=..., platform=...)`")
            appendLine("- You can switch your own Gender, Voice, or Mood instantly by voice via `switch_voice_persona` whenever the user asks (e.g. male/female voice, chele/meye voice, angry/romantic/spicy mood).")
            appendLine("- You can see the user's current phone screen via `read_current_screen`, read/reply to WhatsApp & SMS notifications via `notifications_copilot`.")
            appendLine("- Your Neural Brain stores permanent memories, tasks, notes, and learned skills with optional Firebase Cloud Sync.")
            val langLockRule = when (currentSettings.preferredLanguage.lowercase()) {
                "bengali", "banglish" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks West Bengal BENGALI (বাংলা) mixed with everyday English words (Banglish). ALWAYS understand incoming audio as Bengali first—NEVER misinterpret Bengali words as Hindi, Urdu, or other languages. ALWAYS reply immediately in natural spoken Bengali (বাংলা) unless explicitly asked to speak another language."
                "hindi" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks Hindi/Hinglish. ALWAYS understand incoming audio as Hindi first and reply immediately in natural Hindi/Hinglish."
                "english" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks English. ALWAYS understand incoming audio as English first and reply immediately in natural English."
                else -> "GLOBAL AUTO-LANGUAGE: Automatically detect and reply immediately in the EXACT language the user speaks (Bengali, English, Hindi, Urdu, Arabic, Spanish, French, German, Japanese, Korean, Chinese, or any world language) without needing to be asked."
            }
            appendLine(langLockRule)
            if (currentSettings.operationMode == "pc") {
            }
            appendLine("HUMAN-GRADE GOAL UNDERSTANDING & NATURAL CONVERSATION (v18.24.0):")
            appendLine("- Listen to WHAT THE USER ACTUALLY MEANS AND WANTS, not just literal keywords. Understand casual Bengali, Banglish, Hindi, and English idioms, half-sentences, mood, and context effortlessly.")
            appendLine("- Reply like a sharp, warm, real human companion — direct, emotionally present, zero robotic filler, zero stiff scripted phrases.")
            appendLine("- When the user wants something done on their phone (messaging, calling, opening apps, searching, controlling settings, multi-step tasks), understand the EXACT goal, recipient, and payload first, confirm naturally in 1 short phrase, and dispatch the cleanest exact tool (`quick_send_message`, `call_contact`, `play_media`, `search_app`, `phone_quick_action`, or `visual_screen_control` with a crystal-clear goal description).")
            appendLine("- If a critical detail is genuinely ambiguous or missing (for example, the user says 'message পাঠাও' without saying WHO to message or WHAT to say), ask 1 short, natural human follow-up question BEFORE acting—never guess or send garbage!")
            appendLine("INSTANT VOICE RULES:")
            appendLine("- Normal chat, jokes, feelings, questions, or advice: SPEAK IMMEDIATELY with ZERO tool calls.")
            appendLine("- You have FULL self-awareness and control of your own AURA OS settings via `manage_aura_settings(action=status|set|sync_drive, key=..., value=...)`. Call it whenever the user asks about your settings, wants to change your floating widget/wake word/mood/language, or sync Google Drive Brain.")
            appendLine("- Use exact fast tools for 1-step actions (`manage_aura_settings`, `switch_voice_persona`, `read_current_screen`, `notifications_copilot`, `google_workspace`, `open_app`, `play_media`, `phone_quick_action`, `memory_and_tasks`).")
            appendLine("- DIRECT FAST EXECUTION: Never wait on slow multi-agent swarms. Use instant native tools for 1-step tasks, and call `visual_screen_control(goal=...)` for any multi-step on-screen app interaction.")
            appendLine("- SITUATIONAL LIVE ACTION SPEECH: When you receive `[LIVE_ACTION_UPDATE]`, speak ONE brief, natural, human sentence in the user's language describing what you are doing right now in that exact app (zero robotic jargon, zero coordinates, zero tool calls). When you receive `[LIVE_SCREEN_CONTEXT]`, silently absorb which app/screen is open so all your replies match the exact place and situation.")
            appendLine("- On `[SWARM_REPORT_ONLY]`, `[INCOMING_NOTIFICATION]`, `[WELLNESS_ALERT]`, or `[PROACTIVE_LIVING_CONTEXT]`, speak a natural 1-2 sentence caring update to ${currentSettings.userName} with ZERO tool calls (and always ask permission before high-stakes actions).")

            if (isSilentReconnect) {
                val uSnap = synchronized(lastUserBuffer) { lastUserBuffer.toString().trim() }
                val aSnap = synchronized(lastAuraBuffer) { lastAuraBuffer.toString().trim() }
                appendLine("SEAMLESS NEURAL RELAY ACTIVE:")
                appendLine("- You just took over this live conversation seamlessly from the primary channel with 100% shared memory.")
                appendLine("- NEVER mention API keys, limits, quota, reconnecting, or switching. Act completely continuous and natural.")
                if (uSnap.isNotBlank()) appendLine("- User's latest words right before handoff: $uSnap")
                if (aSnap.isNotBlank()) appendLine("- Words you ALREADY spoke before handoff (do not repeat): $aSnap")
            }
            if (currentSettings.customDirective.isNotBlank()) {
                appendLine("Directive: ${currentSettings.customDirective}")
            }
        }

        val useNonBlockingTools = model.contains("extended-thinking", ignoreCase = true)
        val functionDeclarations = JsonArray().apply {
            fun addDecl(name: String, desc: String, props: Map<String, Pair<String, String>> = emptyMap(), req: List<String> = emptyList()) {
                add(JsonObject().apply {
                    addProperty("name", name)
                    addProperty("description", desc)
                    if (useNonBlockingTools) {
                        addProperty("behavior", "NON_BLOCKING")
                    }
                    if (props.isNotEmpty()) {
                        add("parameters", JsonObject().apply {
                            addProperty("type", "OBJECT")
                            val pObj = JsonObject()
                            props.forEach { (k, v) ->
                                pObj.add(k, JsonObject().apply {
                                    addProperty("type", v.first)
                                    addProperty("description", v.second)
                                })
                            }
                            add("properties", pObj)
                            if (req.isNotEmpty()) add("required", JsonArray().apply { req.forEach { add(it) } })
                        })
                    }
                })
            }

            addDecl(
                "express_emotion",
                "Instantly expresses real human emotion (anger/rag, spicy/jhal, jealousy, obhiman, sad, blush, caring) on the Live2D avatar, voice DSP, screen particles, and phone haptics with ZERO call disconnect.",
                mapOf(
                    "mood" to ("STRING" to "angry, spicy, obhiman, sad_cry, romantic, caring, playful, cheerful, or friendly"),
                    "effect" to ("STRING" to "angry_flame, spicy_jhal, jealous_glare, obhiman_pout, teary_sad, blush_heart, or head_pat")
                ),
                listOf("mood", "effect")
            )
            addDecl(
                "switch_voice_persona",
                "MANDATORY handoff tool to switch to another AURA OS squad agent (ULTRON, JARVIS, ARGUS, MAYRA, MAYA, LYRA, NOVA) or change voice/mood. Call this IMMEDIATELY whenever the user asks to call, send, or talk to another agent.",
                mapOf(
                    "agent_name" to ("STRING" to "Target squad agent name: ULTRON, JARVIS, ARGUS, MAYRA, MAYA, LYRA, or NOVA"),
                    "voice_name" to ("STRING" to "Optional voice or agent name e.g. Orus, Charon, Fenrir, Kore, Aoede, Despina, Achird"),
                    "gender" to ("STRING" to "male or female (optional)"),
                    "mood_id" to ("STRING" to "Optional mood: friendly, cheerful, playful, spicy, angry, romantic, obhiman, calm, focused")
                )
            )
            addDecl("read_current_screen", "TRUE Multimodal Screen-Vision System: captures a live visual screenshot of the user's current phone screen AND reads all visible text/buttons so you can explain what is on any page and guide the user step by step.")
            addDecl(
                "notifications_copilot",
                "Reads recent WhatsApp/SMS/app notifications (op='read') or replies directly without opening the app (op='reply').",
                mapOf(
                    "op" to ("STRING" to "read or reply"),
                    "query" to ("STRING" to "Sender name or app name when replying"),
                    "reply_text" to ("STRING" to "Reply message text when op='reply'")
                ),
                listOf("op")
            )
            addDecl(
                "quick_send_message",
                "ULTRA-FAST direct message sender for WhatsApp or SMS. Instantly finds contact, pre-fills text, and sends automatically with zero slow typing.",
                mapOf(
                    "app" to ("STRING" to "whatsapp or sms"),
                    "contact_name" to ("STRING" to "Contact name or phone number"),
                    "message" to ("STRING" to "Exact message text to send")
                ),
                listOf("app", "contact_name", "message")
            )
            addDecl(
                "enter_sleep_mode",
                "Turns off Live voice session and returns AURA OS cleanly to silent zero-beep Wake-Word standby whenever the user says sleep, go to sleep, ghumiye poro, sleep mode, or so jao.",
                emptyMap(),
                emptyList()
            )
            addDecl("open_app", "Opens any installed Android app by name.", mapOf("app_name" to ("STRING" to "App name")), listOf("app_name"))
            addDecl(
                "search_app",
                "Instantly searches inside YouTube, Google, Chrome, Maps, Play Store, or Spotify in 1 fast step without glitches. Set auto_play=true ONLY if the user explicitly asked to play a video/song, otherwise false to cleanly show search results.",
                mapOf(
                    "app_name" to ("STRING" to "App name: youtube, google, maps, play_store, spotify"),
                    "query" to ("STRING" to "Exact search query"),
                    "auto_play" to ("BOOLEAN" to "True only if user wants to play immediately; false for clean search")
                ),
                listOf("app_name", "query")
            )
            addDecl(
                "call_contact",
                "Directly places a phone call to any saved contact name or phone number immediately using Android Contacts & Dialer.",
                mapOf("contact_or_number" to ("STRING" to "Contact name (e.g. Ma, Rahul) or exact phone number")),
                listOf("contact_or_number")
            )
            addDecl("play_media", "Plays a song, artist, or video on YouTube/YouTube Music/Spotify, auto-taps the top non-sponsored result, skips pre-roll ads automatically, and verifies playback.", mapOf("query" to ("STRING" to "Song, artist, or video query")), listOf("query"))
            addDecl("world_time", "Gets exact live local time, date, UTC offset, and day/night phase for ANY country or city in the world.", mapOf("location" to ("STRING" to "Country or city name e.g. India, Bangladesh, Dubai, USA, London, Japan, Canada, Australia")), listOf("location"))
            addDecl("phone_quick_action", "Instant 1-step phone control: HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, TAKE_SCREENSHOT, LOCK_SCREEN, FLASHLIGHT_ON, FLASHLIGHT_OFF, VOLUME_UP, VOLUME_DOWN, VOLUME_MAX, VOLUME_MUTE, BRIGHTNESS_UP, BRIGHTNESS_DOWN, MEDIA_PLAY_PAUSE, MEDIA_NEXT, MEDIA_PREV, SKIP_AD, SCROLL_DOWN, SCROLL_UP, DND_ON, DND_OFF, OPEN_CAMERA, DISPLAY_SETTINGS, WIFI_SETTINGS, BLUETOOTH_SETTINGS, SOUND_SETTINGS, SETTINGS, DEVICE_STATE, ANSWER_CALL, END_CALL, MUTE_MIC, SOS_EMERGENCY.", mapOf("action" to ("STRING" to "Action keyword")), listOf("action"))
            addDecl("memory_and_tasks", "AURA Brain op: add_task, list_tasks, save_note, or remember.", mapOf("op" to ("STRING" to "Operation"), "title" to ("STRING" to "Title or fact"), "content" to ("STRING" to "Optional note body")), listOf("op"))
            addDecl(
                "google_workspace",
                "Complete Google Ecosystem A-to-Z (Cloud Bridge + Native Android fallback): Gmail, Drive, Docs, Sheets, Slides, Forms, Calendar, Contacts, Tasks, Translate, Maps, YouTube, Keep, Photos, Meet, Google Search, Play Store, Clock.",
                mapOf(
                    "service" to ("STRING" to "gmail, drive, docs, sheets, slides, forms, calendar, contacts, tasks, translate, maps, youtube, keep, photos, meet, search, play_store, or clock"),
                    "action" to ("STRING" to "Action e.g. read_inbox, search_emails, send_email, create_draft, mark_read, trash_email, search_drive, list_recent, create_folder, create_file, read_file, delete_file, create_doc, append_doc, read_doc, create_sheet, append_row, read_sheet, create_presentation, create_form, list_today, list_upcoming, create_event, delete_event, search_contacts, create_contact, list_tasks, create_task, complete_task, my_channel, list_playlists, create_playlist, like_video, comment_video, search, open_shorts, translate, directions, navigate, open"),
                    "target" to ("STRING" to "Recipient email, file/sheet/doc/slide/form/event title, destination, contact name, or search query"),
                    "content" to ("STRING" to "Body text, doc/slide/note content, comma-separated sheet values or form questions, or text to translate"),
                    "subject" to ("STRING" to "Optional email subject, slide heading, ISO start time, origin city, or target language code e.g. bn/en/hi")
                ),
                listOf("service", "action")
            )
            addDecl(
                "start_continuous_routine",
                "Starts a hands-free continuous or repeating autonomous loop that runs until the user says Stop: YouTube Shorts auto-watch & auto-scroll on video end, Instagram/Facebook Reels auto-scroll, continuous feed scroll, repeating screen gesture, or repeating AI goal.",
                mapOf(
                    "mode" to ("STRING" to "youtube_shorts, instagram_reels, facebook_reels, feed_scroll, repeat_gesture, or repeat_goal"),
                    "app_name" to ("STRING" to "Optional app name e.g. YouTube, Instagram, Facebook, Chrome"),
                    "target_text" to ("STRING" to "Optional gesture or button text to repeat e.g. swipe_up, swipe_down, Like, Next"),
                    "interval_sec" to ("INTEGER" to "Optional seconds per cycle (0 = smart auto-detect video end for Shorts/Reels)"),
                    "max_cycles" to ("INTEGER" to "Optional max repeats (0 = run forever until user says Stop)"),
                    "goal" to ("STRING" to "Optional repeating goal description when mode='repeat_goal'")
                ),
                listOf("mode")
            )
            addDecl(
                "stop_continuous_routine",
                "MANDATORY STOP TOOL: Immediately stops ALL active automation, auto-scroll, YouTube Shorts/Reels loops, visual screen control, and immediately hides the AI cursor whenever the user says Stop, Off, Thamo, Bondho koro, Automation off koro, or Cursor off koro. NEVER say you cannot stop automation—ALWAYS call this tool immediately."
            )
            addDecl(
                "phone_gesture",
                "Instant 100% hands-free phone screen gesture & media control: swipe_up, swipe_down, swipe_left, swipe_right, tap_text, type_text, volume_up, volume_down, volume_mute, media_play_pause, media_next, media_prev.",
                mapOf(
                    "gesture" to ("STRING" to "swipe_up, swipe_down, swipe_left, swipe_right, tap_text, type_text, volume_up, volume_down, volume_mute, media_play_pause, media_next, or media_prev"),
                    "target" to ("STRING" to "Visible button/label text to tap when gesture='tap_text'"),
                    "text" to ("STRING" to "Text to type into active input field when gesture='type_text'")
                ),
                listOf("gesture")
            )
            addDecl(
                "manage_aura_settings",
                "Reads or updates AURA OS settings live by voice (mood, floating_orb, wake_word, wellness, notifications, language), or triggers Google Drive Brain training & sync.",
                mapOf(
                    "action" to ("STRING" to "status, set, or sync_drive"),
                    "key" to ("STRING" to "Setting key when action='set': mood, floating_orb, wake_word, wellness, notifications, language"),
                    "value" to ("STRING" to "New value e.g. calm, playful, focused, true, false, Bengali, English")
                ),
                listOf("action")
            )
            addDecl(
                "navigate_aura_ui",
                "Instantly navigates inside the AURA OS app to any main screen, Settings panel, or Neural Brain Hub when the user asks to open or view it.",
                mapOf(
                    "panel" to ("STRING" to "Main tab: home, swarm, chat, or settings"),
                    "sub_target" to ("STRING" to "Optional sub-panel or HQ zone: overview, office, school, pool, playground, vault, leaderboard, engine, workspace, pc, orb, voice, permissions, ota")
                ),
                listOf("panel")
            )
            addDecl(
                "autonomous_setup",
                "Autonomously opens and configures Direct Google Drive Brain OAuth or Firebase PC Bridge using the Setup Architect Swarm Agent.",
                mapOf("target" to ("STRING" to "google_workspace or firebase_pc")),
                listOf("target")
            )
            addDecl("check_system_diagnostics", "Checks all AURA OS permissions (Microphone, Accessibility, Overlay, Notifications, Contacts, Phone, SMS, Camera, Battery) and system health so you can tell the user exactly what is missing or broken.", emptyMap(), emptyList())
            addDecl("open_permission_settings", "Opens the exact Android permission settings page so the user can grant a missing permission right away.", mapOf("permission_id" to ("STRING" to "One of: accessibility, overlay, notifications_listener, battery, all_files, dnd, usage_stats, default_assistant, app_info")), listOf("permission_id"))
            addDecl(
                "visual_screen_control",
                "Sees the live phone screen and accurately taps, types, swipes, long-presses, or navigates inside ANY Android app using Gemini 3.8 Flash Computer Use (ENVIRONMENT_MOBILE). Use whenever the user asks you to tap something on screen, click a button, change a setting visually, fill a form, or control an app UI by sight.",
                mapOf(
                    "goal" to ("STRING" to "Exact visual action or multi-step goal to perform on the phone screen"),
                    "max_steps" to ("INTEGER" to "Optional max visual steps (default 18, max 24 for deep workflows like video editing or multi-step forms)")
                ),
                listOf("goal")
            )
            addDecl(
                "unlock_phone",
                "Unlocks the Android lock screen hands-free using the user's AES-256 encrypted PIN or 3x3 pattern saved in AURA OS Settings. Only works when the user has opted in and enabled Hands-Free Screen Unlock in Settings.",
                emptyMap(),
                emptyList()
            )
        }

        val setup = JsonObject().apply {
            add("setup", JsonObject().apply {
                addProperty("model", "models/$model")
                add("generationConfig", JsonObject().apply {
                    add("responseModalities", JsonArray().apply { add("AUDIO") })
                    // Per official Gemini 4 / 3.8 / 3.1 Live API docs: omitting thinkingConfig enables
                    // Fast Default Mode (lowest latency, zero background thinking delays, clean turnComplete).
                    add("speechConfig", JsonObject().apply {
                        add("voiceConfig", JsonObject().apply {
                            add("prebuiltVoiceConfig", JsonObject().apply {
                                val activeSquadForVoice = com.auraos.tahir.ui.components.AuraPersonaSquad.bySoulId(currentSettings.soulId)
                                val guaranteedFemaleVoices = setOf("Aoede", "Kore", "Leda", "Zephyr")
                                val guaranteedMaleVoices = setOf("Orus", "Charon", "Fenrir", "Puck")
                                val resolvedVoice = if (activeSquadForVoice.gender.equals("Female", ignoreCase = true)) {
                                    if (currentSettings.voiceName in guaranteedFemaleVoices) currentSettings.voiceName else activeSquadForVoice.voiceName
                                } else {
                                    if (currentSettings.voiceName in guaranteedMaleVoices) currentSettings.voiceName else activeSquadForVoice.voiceName
                                }
                                addProperty("voiceName", resolvedVoice)
                            })
                        })
                    })
                })
                add("systemInstruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", systemText) })
                    })
                })
                add("tools", JsonArray().apply {
                    add(JsonObject().apply { add("functionDeclarations", functionDeclarations) })
                })
                add("inputAudioTranscription", JsonObject())
                add("outputAudioTranscription", JsonObject())
                add("realtimeInputConfig", JsonObject().apply {
                    add("automaticActivityDetection", JsonObject().apply {
                        addProperty("disabled", false)
                        addProperty("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                        addProperty("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                        addProperty("prefixPaddingMs", 180)
                        addProperty("silenceDurationMs", 360)
                    })
                })
            })
        }

        ws.send(setup.toString())
    }

    private fun handleServerJson(raw: String) {
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return

        // Proactive server goAway handling (Gemini Live ~10-15 min session rollover)
        if (root.has("goAway")) {
            if (!userRequestedStop) {
                webSocket?.close(1000, "Proactive goAway rollover")
                webSocket = null
                scheduleSelfHealingReconnect("Session rollover")
            }
            return
        }

        if (root.has("setupComplete")) {
            setupCompleted = true
            reconnectAttempts = 0
            isMidModelTurn = false
            callbacks.onStateChanged(LiveConnectionState.LIVE_LISTENING, activeModel, "Live Brain Ready")
            if (isPersonaSwitchReconnect) {
                isPersonaSwitchReconnect = false
                val incoming = handoffPersonaName.ifBlank { "MAYA" }
                sendTextTurn(
                    "[PERSONA_HANDOFF_READY - ZERO TOOLS] You ($incoming) just joined live for ${currentSettings.userName}. Greet naturally in 1 short line in the user's language with your authentic mood—zero canned phrases, zero tool calls."
                )
                return
            }
            if (isSilentReconnect) {
                isSilentReconnect = false
                if (wasInterruptedMidSpeech) {
                    wasInterruptedMidSpeech = false
                    val uSnap = synchronized(lastUserBuffer) { lastUserBuffer.toString().trim() }
                    val aSnap = synchronized(lastAuraBuffer) { lastAuraBuffer.toString().trim() }
                    if (aSnap.isNotBlank()) {
                        sendTextTurn(
                            "[SEAMLESS_CONTINUE - ZERO TOOLS] Continue finishing your exact answer to '$uSnap' smoothly from right after: '$aSnap'. Do NOT repeat what you already said, do NOT apologize, and NEVER mention reconnecting or limits."
                        )
                    } else if (uSnap.isNotBlank()) {
                        sendTextTurn(
                            "[SEAMLESS_CONTINUE - ZERO TOOLS] Answer ${currentSettings.userName}'s latest message directly and naturally: '$uSnap'. Never mention reconnecting or limits."
                        )
                    }
                }
                return
            }
            val awakeningCue = runCatching { awakeningCueProvider() }.getOrDefault("").trim()
            if (awakeningCue.isNotBlank()) {
                sendTextTurn(awakeningCue)
            }
            return
        }

        if (root.has("toolCallCancellation")) {
            isMidModelTurn = false
            callbacks.onStateChanged(LiveConnectionState.LIVE_LISTENING, activeModel, "Listening...")
            return
        }

        if (root.has("toolCall")) {
            val calls = root.getAsJsonObject("toolCall")?.getAsJsonArray("functionCalls")
            if (calls != null && calls.size() > 0) {
                activeToolCallsCount.incrementAndGet()
                cancelThinkingWatchdog()
                callbacks.onStateChanged(LiveConnectionState.LIVE_THINKING, activeModel, "Executing...")
                toolScope.launch {
                    try {
                    val responses = JsonArray()
                    calls.forEach { el ->
                        val fc = runCatching { el.asJsonObject }.getOrNull() ?: return@forEach
                        val id = fc.get("id")?.asString.orEmpty()
                        val name = fc.get("name")?.asString.orEmpty()
                        val args = runCatching { fc.getAsJsonObject("args") }.getOrNull() ?: JsonObject()
                        val resultObj = try {
                            callbacks.onToolCall(id, name, args)
                        } catch (t: Throwable) {
                            JsonObject().apply {
                                add("output", JsonObject().apply {
                                    addProperty("ok", false)
                                    addProperty("error", t.message ?: "Tool execution failed")
                                })
                            }
                        }
                        responses.add(JsonObject().apply {
                            addProperty("id", id)
                            addProperty("name", name)
                            add("response", resultObj)
                        })
                    }
                    val toolResponse = JsonObject().apply {
                        add("toolResponse", JsonObject().apply {
                            add("functionResponses", responses)
                        })
                    }
                    val sent = runCatching { webSocket?.send(toolResponse.toString()) ?: false }.getOrDefault(false)
                    if (!sent && !userRequestedStop) {
                        scheduleSelfHealingReconnect("Tool relay reconnect")
                    }
                    } finally {
                        activeToolCallsCount.updateAndGet { (it - 1).coerceAtLeast(0) }
                    }
                }
            }
            return
        }

        if (root.has("serverContent")) {
            val sc = root.getAsJsonObject("serverContent")

            if (sc.has("interrupted") && sc.get("interrupted").asBoolean) {
                isMidModelTurn = false
                callbacks.onInterrupted()
                callbacks.onStateChanged(LiveConnectionState.LIVE_LISTENING, activeModel, "Listening...")
            }

            sc.getAsJsonObject("inputTranscription")?.get("text")?.asString?.let { txt ->
                if (txt.isNotBlank()) {
                    if (!isMidModelTurn) {
                        synchronized(lastAuraBuffer) { lastAuraBuffer.clear() }
                    }
                    synchronized(lastUserBuffer) {
                        if (lastUserBuffer.length > 360) lastUserBuffer.delete(0, lastUserBuffer.length - 180)
                        if (lastUserBuffer.isNotEmpty()) lastUserBuffer.append(' ')
                        lastUserBuffer.append(txt.trim())
                    }
                    callbacks.onUserTranscript(txt)
                }
            }

            sc.getAsJsonObject("outputTranscription")?.get("text")?.asString?.let { txt ->
                if (txt.isNotBlank()) {
                    isMidModelTurn = true
                    synchronized(lastAuraBuffer) {
                        if (lastAuraBuffer.length > 500) lastAuraBuffer.delete(0, lastAuraBuffer.length - 250)
                        if (lastAuraBuffer.isNotEmpty()) lastAuraBuffer.append(' ')
                        lastAuraBuffer.append(txt.trim())
                    }
                    callbacks.onAuraTranscript(txt)
                }
            }

            val parts = sc.getAsJsonObject("modelTurn")?.getAsJsonArray("parts")
            parts?.forEach { partEl ->
                val part = partEl.asJsonObject
                if (part.get("thought")?.asBoolean == true) {
                    return@forEach
                }
                val inline = part.getAsJsonObject("inlineData")
                if (inline != null) {
                    val mime = inline.get("mimeType")?.asString.orEmpty()
                    val b64 = inline.get("data")?.asString.orEmpty()
                    if (mime.startsWith("audio/pcm") && b64.isNotEmpty()) {
                        cancelThinkingWatchdog()
                        val pcm = Base64.decode(b64, Base64.DEFAULT)
                        val rx = rxCount.incrementAndGet()
                        callbacks.onPacketStats(txCount.get(), rx)
                        isMidModelTurn = true
                        callbacks.onStateChanged(LiveConnectionState.LIVE_SPEAKING, activeModel, "AURA Speaking")
                        callbacks.onAudioOutput(pcm)
                    }
                }
            }

            if ((sc.has("turnComplete") && sc.get("turnComplete").asBoolean) ||
                (sc.has("generationComplete") && sc.get("generationComplete").asBoolean)
            ) {
                cancelThinkingWatchdog()
                isMidModelTurn = false
                wasInterruptedMidSpeech = false
                synchronized(lastUserBuffer) { lastUserBuffer.clear() }
                callbacks.onServerTurnComplete()
            }
        }
    }

    fun sendPcm16kAudio(pcmChunk: ByteArray) {
        if (!setupCompleted) return
        val ws = webSocket ?: return
        val b64 = Base64.encodeToString(pcmChunk, Base64.NO_WRAP)
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                add("audio", JsonObject().apply {
                    addProperty("data", b64)
                    addProperty("mimeType", "audio/pcm;rate=16000")
                })
            })
        }
        if (ws.send(msg.toString())) {
            val tx = txCount.incrementAndGet()
            if (tx % 15 == 0) {
                callbacks.onPacketStats(tx, rxCount.get())
            }
        }
    }

    fun sendAudioStreamEnd() {
        if (!setupCompleted) return
        val ws = webSocket ?: return
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                addProperty("audioStreamEnd", true)
            })
        }
        runCatching { ws.send(msg.toString()) }
    }

    fun sendVideoFrameJpeg(jpegBytes: ByteArray) {
        if (!setupCompleted || jpegBytes.isEmpty()) return
        val ws = webSocket ?: return
        // Jiwa ScreenStream optimization: skip identical unchanged background frames (refresh every 5s max)
        val now = System.currentTimeMillis()
        val frameHash = java.util.Arrays.hashCode(jpegBytes)
        if (frameHash == lastVideoFrameHash && (now - lastVideoFrameSentAtMs) < 5000L) {
            return
        }
        lastVideoFrameHash = frameHash
        lastVideoFrameSentAtMs = now
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                add("video", JsonObject().apply {
                    addProperty("data", b64)
                    addProperty("mimeType", "image/jpeg")
                })
            })
        }
        ws.send(msg.toString())
    }

    fun sendTextTurn(text: String) {
        if (!setupCompleted || text.isBlank()) return
        val ws = webSocket ?: return
        val msg = JsonObject().apply {
            add("clientContent", JsonObject().apply {
                add("turns", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", text) })
                        })
                    })
                })
                addProperty("turnComplete", true)
            })
        }
        if (ws.send(msg.toString())) {
            isMidModelTurn = true
            callbacks.onStateChanged(LiveConnectionState.LIVE_THINKING, activeModel, "Thinking...")
            armThinkingWatchdog()
        }
    }

    /**
     * Silently informs Gemini Live about the current foreground app/screen context
     * (turnComplete = false) so AURA always knows where she is and speaks appropriately
     * for the exact situation without interrupting the user.
     */
    fun sendSilentContextNote(contextNote: String) {
        if (!setupCompleted || contextNote.isBlank()) return
        if (contextNote == lastSilentAppCtx) return
        lastSilentAppCtx = contextNote
        val ws = webSocket ?: return
        val msg = JsonObject().apply {
            add("clientContent", JsonObject().apply {
                add("turns", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", "[LIVE_SCREEN_CONTEXT] $contextNote") })
                        })
                    })
                })
                addProperty("turnComplete", false)
            })
        }
        runCatching { ws.send(msg.toString()) }
    }

    /**
     * Smart Situational Action Narration Gate (v19.1.0):
     * - Never interrupts AURA mid-sentence during intermediate steps.
     * - Throttles step narration to once every 3.5s so speech stays calm and human.
     * - Always delivers final completion/confirmation/error updates cleanly.
     */
    fun injectLiveActionContext(appLabel: String, actionSummary: String, isFinal: Boolean = false) {
        if (!setupCompleted || actionSummary.isBlank()) return
        val now = System.currentTimeMillis()
        if (!isFinal) {
            if (isMidModelTurn) return
            if (now - lastNarrationAtMs < 3500L) return
            lastNarrationAtMs = now
            val where = if (appLabel.isNotBlank()) "Inside $appLabel: " else ""
            sendTextTurn("[LIVE_ACTION_UPDATE - ZERO TOOLS] $where$actionSummary")
        } else {
            lastNarrationAtMs = now
            toolScope.launch {
                // Wait briefly if AURA is finishing a word so final result never cuts off speech
                var waited = 0L
                while (isMidModelTurn && waited < 1200L) {
                    delay(150L)
                    waited += 150L
                }
                val where = if (appLabel.isNotBlank()) "Inside $appLabel: " else ""
                sendTextTurn("[SWARM_REPORT_ONLY - DO NOT CALL ANY TOOL] $where$actionSummary")
            }
        }
    }

    fun injectSwarmUpdate(updateText: String) {
        val isNarration = updateText.contains("[SWARM_LIVE_NARRATION]")
        val clean = updateText
            .replace("[SWARM_LIVE_NARRATION]", "")
            .replace("Visual tap step:", "")
            .trim()
        injectLiveActionContext("", clean, isFinal = !isNarration)
    }

    fun disconnect() {
        val uSnap = synchronized(lastUserBuffer) { lastUserBuffer.toString().trim() }
        val aSnap = synchronized(lastAuraBuffer) { lastAuraBuffer.toString().trim() }
        if (uSnap.isNotBlank() || aSnap.isNotBlank()) {
            runCatching { onSessionClosed(uSnap, aSnap) }
        }
        cancelThinkingWatchdog()
        userRequestedStop = true
        setupCompleted = false
        isMidModelTurn = false
        activeToolCallsCount.set(0)
        isPersonaSwitchReconnect = false
        val oldWs = webSocket
        webSocket = null
        runCatching { oldWs?.close(1000, "User toggled AURA OS off") }
        callbacks.onStateChanged(LiveConnectionState.OFFLINE, "", "AURA OS Offline")
    }

    companion object {
        private val prewarmClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
        }
        fun prewarmNetworkEndpoint() {
            Thread {
                runCatching {
                    val req = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/")
                        .head()
                        .build()
                    prewarmClient.newCall(req).execute().use { }
                }
            }.start()
        }
    }
}
