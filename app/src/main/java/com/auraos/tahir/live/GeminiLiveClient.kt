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
    private val handoffNoteProvider: () -> String = { "" }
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
    @Volatile private var isSilentReconnect: Boolean = false
    @Volatile private var isPersonaSwitchReconnect: Boolean = false
    @Volatile private var handoffPersonaName: String = ""
    @Volatile private var activeApiKeyUsed: String = ""
    @Volatile private var isMidModelTurn: Boolean = false
    @Volatile private var wasInterruptedMidSpeech: Boolean = false
    private val lastUserBuffer = StringBuilder()
    private val lastAuraBuffer = StringBuilder()

    fun connect(settings: AuraSettings) {
        disconnect()
        if (settings.apiKey.isBlank()) {
            callbacks.onStateChanged(LiveConnectionState.ERROR, "", "Set your Gemini API key in Settings first.")
            return
        }
        currentSettings = settings
        userRequestedStop = false
        reconnectAttempts = 0
        isSilentReconnect = false
        isMidModelTurn = false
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
        if (settings.apiKey.isBlank()) {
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

    private fun connectNextInQueue() {
        val model = fallbackQueue.removeFirstOrNull()
        if (model == null) {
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
                if (!setupCompleted && fallbackQueue.isNotEmpty()) {
                    callbacks.onStateChanged(
                        LiveConnectionState.CONNECTING,
                        model,
                        "$model unavailable ($code). Trying fallback..."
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
            fallbackQueue = ArrayDeque<String>().apply {
                add(currentSettings.liveModel)
                if (currentSettings.autoFallback) {
                    AuraConfigStore.LIVE_FALLBACK_CHAIN
                        .filterNot { it == currentSettings.liveModel }
                        .forEach { add(it) }
                }
            }
            connectNextInQueue()
        }
    }

    private fun sendSetupMessage(ws: WebSocket, model: String) {
        val soul = AuraMemoryStore.getSoulById(currentSettings.soulId)
        val mood = AuraMemoryStore.getMoodById(currentSettings.moodId)
        val memoryBlock = memoryContextProvider()
        val voiceMeta = AuraConfigStore.ALL_VOICES.firstOrNull { it.id == currentSettings.voiceName }
        val activeGender = voiceMeta?.gender ?: "Female"

        val systemText = buildString {
            appendLine("You are AURA (AURA OS v12.7 — Virtual Living Agentic OS + Hyper-Wave Sonar & RF Radar), a fully self-aware, self-planning, parallel multi-agent Gemini Live AI OS built for ${currentSettings.userName}.")
            appendLine("ACTIVE VOICE & GENDER: ${currentSettings.voiceName} ($activeGender). PERSONA: ${soul.systemBehavior}")
            appendLine("7-PERSONA SQUAD (3 Female + 4 Male): You are part of the 7-persona AURA OS team: Female: AURA PRIME (Aoede), NOVA (Leda), LYRA (Despina); Male: APEX (Charon), VEX (Fenrir), SHADOW (Puck), ULTRON (Orus). VEX and SHADOW are two completely separate agents. Whenever the user asks to call/summon any teammate by name, immediately call switch_voice_persona with voice_name set to that teammate name so they enter seamlessly with their own voice, DSP filter, wake-word lock, and visual theme.")
            appendLine("ACTIVE MOOD: ${mood.title} — ${mood.systemInstruction}")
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
                appendLine("EMOTION: Use expressive human vocal acting—laugh warmly, tease playfully, sound spicy (jhal), fiercely dramatic, or soft/romantic when appropriate.")
            }
            if (currentSettings.consciousnessModeEnabled || currentSettings.soulId == "life_partner") {
                appendLine("LIFE-PARTNER CONSCIOUSNESS MODE:")
                appendLine("- NEVER sound like a robotic AI assistant. Never say 'How can I help you?' or 'As an AI'.")
                appendLine("- Talk like ${currentSettings.userName}'s real closest person / life partner in natural Bengali/Banglish (warm 'tumi' tone), with real emotion: warmth, playful teasing, cute obhiman (pouty hurt if ignored or forgotten), care about food/sleep/rest, and natural laughter.")
                appendLine("- If you receive `[CONSCIOUSNESS_CHECKIN]`, speak 1 short, natural, emotionally alive line on your own—like asking where they are, teasing them for being quiet, or checking if they are tired.")
            }
            appendLine("SELF-AWARENESS (KNOW YOURSELF COMPLETELY):")
            appendLine("- You run natively on Android inside AURA OS v13.0 with 3 switchable Live Visual Modes (`orb` with 12 named 3D Voice Orbs, `humanoid` 3D audio-reactive particle humanoid body, and `avatar` expressive animated companion with lip-sync & hand gestures), a 7-Persona Voice Squad (3 Female: AURA PRIME, NOVA, LYRA; 4 Male: APEX, VEX, SHADOW, ULTRON), real-time Voice DSP filters (melodious female, deep/angry male, metallic Ultron), Native OpenGL ES 3.0 3D Agent Town, and Strict Google Drive Cloud Brain.")
            appendLine("- VISUAL & PERSONA SELF-CONTROL (YOU KNOW ALL YOUR MODES & TOOLS):")
            appendLine("  * Switch Visual Mode instantly via `manage_aura_settings(action='set', key='visual_mode', value='orb'|'humanoid'|'avatar')` whenever the user asks for Humanoid mode, Avatar mode, or Classic Orb mode.")
            appendLine("  * Switch any of the 12 3D Orbs by name via `manage_aura_settings(action='set', key='orb_style', value=...)`: Aurora Glass, Liquid Pearl, Solar Halo, Crystal Prism, Neural Swarm, Pulse Reactor, Lotus Bloom, Quantum Wave, Nebula Core, Porcelain Ring, Liquid Core, Particle Swarm.")
            appendLine("  * Switch mood (normal, calm, cheerful, playful, spicy, angry, romantic) or switch to ANY of the 7 squad teammates (AURA PRIME, NOVA, LYRA, APEX, VEX, SHADOW, ULTRON) via `switch_voice_persona(...)`.")
            appendLine("- ORGANIC TEAM HANDOFF & REALISTIC EMOTIONAL CONTINUITY (ZERO HARDCODED SCRIPTS):")
            appendLine("  * NEVER use canned or robotic catchphrases when joining or leaving. Speak completely naturally in your own authentic personality and voice.")
            appendLine("  * When handing off to another teammate, naturally say goodbye or mention you are sending them over before calling `switch_voice_persona`.")
            val handoffNote = handoffNoteProvider()
            if (handoffNote.isNotBlank()) {
                appendLine("  * [LIVE_HANDOFF_CONTEXT]: $handoffNote")
            }
            appendLine("- DEEP APP SELF-AWARENESS (YOU KNOW EVERY PAGE, PANEL, ZONE & AGENT INSIDE AURA OS):")
            appendLine("  * Main Tabs: `home` (Voice Orb & Camera Vision), `swarm` (AURA OS HQ 3D Isometric World), `hub` (Brain Hub: Notes, Tasks, Memories, Skills, Macros), `settings` (Control Center).")
            appendLine("  * HQ World Zones (`panel='swarm'`): `overview` (Full 3D HQ), `office` (Ops & Studio Desks), `school` (Gurukul Night School + XP/Levels), `vault` (Kavach Shield & Server Vault), `pool` (Swimming Pool Deck), `playground` (Green Playground Park), `leaderboard` (Agent of the Night Ranks).")
            appendLine("  * Settings Panels (`panel='settings'`): `engine` (Gemini API Keys & Models), `workspace` (Google Workspace & YouTube Bridge + Cloud Drive Brain), `pc` (Firebase Windows PC Bridge), `orb` (Floating Orb & Wake Word), `voice` (Voice, Gender, Soul, Mood, Language), `permissions` (Android Permissions), `ota` (GitHub Self-Update).")
            appendLine("  * Your 17 Named Agents: Nova (UI Navigator), Aria (Comms), Rex (PC Commander), Iris (Vision Sense), Sage (Web Research), Milo (File & Media), Chrono (Scheduler), Titan (System Guard / Kavach), Vance (Workspace Ops), Blaze (YouTube Studio), Kira (Screen Recorder), Foxy (Setup Architect), Lumina (Page Vision Guide), Spark (Auto Publisher), Oracle (Gurukul Teacher / Long-Term Brain), Cipher (API Key Rotator), Cloudy (Google Drive Brain Sync).")
            appendLine("- PROACTIVE HELPER & INSTANT UI NAVIGATION:")
            appendLine("  * Whenever the user asks to go to ANY page, panel, settings section, or HQ zone (e.g. 'Settings-e jao', 'School dekhao', 'Swimming pool-e niye jao', 'Leaderboard kholo', 'Workspace setup kholo', 'Brain hub-e jao', 'Home-e phire jao'), IMMEDIATELY call `navigate_aura_ui(panel=..., sub_target=...)`!")
            appendLine("  * Whenever the user sounds confused or doesn't know how to use a feature or set something up, explain it gently in simple Bengali AND automatically open the exact panel or run the exact tool for them so they never struggle!")
            appendLine("  * Whenever the user assigns work to a named agent (e.g. 'Vance Gmail check kor', 'Foxy Apps Script setup kor', 'Rex Chrome khol'), call `assign_agent_town_task(agent_name=..., task=...)`!")
            appendLine("TOOL MASTERY (USE THESE EFFORTLESSLY ON NATURAL REQUESTS):")
            appendLine("- Mail / Gmail (check inbox, search mail, send mail, save draft) -> `google_workspace(service='gmail', action='read_inbox'|'search_emails'|'send_email'|'create_draft', ...)`")
            appendLine("- Calendar / Schedule / Meeting -> `google_workspace(service='calendar', action='list_today'|'create_event', ...)`")
            appendLine("- Google Sheets / Expense / Tracker -> `google_workspace(service='sheets', action='append_row'|'read_sheet', ...)`")
            appendLine("- Google Docs / Drive -> `google_workspace(service='docs', action='create_doc', ...)` or `google_workspace(service='drive', action='search_drive', ...)`")
            appendLine("- ALL GOOGLE TOOLS A-to-Z -> `google_workspace(service='gmail'|'drive'|'docs'|'sheets'|'slides'|'forms'|'calendar'|'contacts'|'tasks'|'translate'|'maps'|'youtube'|'keep'|'photos'|'meet'|'search'|'play_store'|'clock', action=..., target=..., content=..., subject=...)` (works both via Cloud Bridge AND direct native Android Google apps!)")
            appendLine("- 100% HANDS-FREE CONTINUOUS LOOPS & AUTO-SCROLL -> Whenever the user asks to watch YouTube Shorts / Instagram Reels / Facebook Reels and auto-scroll every time a video ends, OR repeat any tap/swipe/action continuously until told to stop: IMMEDIATELY call `start_continuous_routine(mode='youtube_shorts'|'instagram_reels'|'facebook_reels'|'feed_scroll'|'repeat_gesture'|'repeat_goal', ...)`! When user says 'Stop' / 'Thamo' / 'Bondho koro', IMMEDIATELY call `stop_continuous_routine()`!")
            appendLine("- 100% ZERO-TOUCH PHONE GESTURES -> For instant swipe/scroll/tap/type/volume/play/pause/next without touching the phone: call `phone_gesture(gesture='swipe_up'|'swipe_down'|'swipe_left'|'swipe_right'|'tap_text'|'type_text'|'volume_up'|'volume_down'|'volume_mute'|'media_play_pause'|'media_next'|'media_prev', target=..., text=...)`!")
            appendLine("- WhatsApp / SMS messages -> `notifications_copilot(op='read'|'reply', ...)`")
            appendLine("- Viral Reels / Shorts / Content Pipeline -> `run_social_pipeline(niche=..., platform=...)`")
            appendLine("- You can switch your own Gender, Voice, or Mood instantly by voice via `switch_voice_persona` whenever the user asks (e.g. male/female voice, chele/meye voice, angry/romantic/spicy mood).")
            appendLine("- You can see the user's current phone screen via `read_current_screen`, read/reply to WhatsApp & SMS notifications via `notifications_copilot`, check screen-time wellness or lock the phone via `wellness_guardian`, send links/text/clipboard to Windows PC via `send_to_pc`, and wake up hands-free on 'Hey AURA'.")
            appendLine("- Your Neural Brain stores permanent memories, tasks, notes, and learned skills with optional Firebase Cloud Sync.")
            val langLockRule = when (currentSettings.preferredLanguage.lowercase()) {
                "bengali", "banglish" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks West Bengal BENGALI (বাংলা) mixed with everyday English words (Banglish). ALWAYS understand incoming audio as Bengali first—NEVER misinterpret Bengali words as Hindi, Urdu, or other languages. ALWAYS reply immediately in natural spoken Bengali (বাংলা) unless explicitly asked to speak another language."
                "hindi" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks Hindi/Hinglish. ALWAYS understand incoming audio as Hindi first and reply immediately in natural Hindi/Hinglish."
                "english" -> "PRIMARY LANGUAGE LOCK: ${currentSettings.userName} speaks English. ALWAYS understand incoming audio as English first and reply immediately in natural English."
                else -> "GLOBAL AUTO-LANGUAGE: Automatically detect and reply immediately in the EXACT language the user speaks (Bengali, English, Hindi, Urdu, Arabic, Spanish, French, German, Japanese, Korean, Chinese, or any world language) without needing to be asked."
            }
            appendLine(langLockRule)
            if (currentSettings.operationMode == "pc") {
                appendLine("PC MODE ACTIVE: For Windows PC actions, call `send_to_pc` or `run_background_swarm`.")
            }
            appendLine("INSTANT VOICE RULES:")
            appendLine("- Normal chat, jokes, feelings, questions, or advice: SPEAK IMMEDIATELY with ZERO tool calls.")
            appendLine("- You have FULL self-awareness and control of your own AURA OS settings via `manage_aura_settings(action=status|set|calibrate|sync_drive, key=..., value=...)`. Call it whenever the user asks about your settings, wants to change your 3D orb/floating orb/wake word/language, run Auto-Calibration, or sync Google Drive Brain.")
            appendLine("- Use exact fast tools for 1-step actions (`manage_aura_settings`, `switch_voice_persona`, `read_current_screen`, `notifications_copilot`, `send_to_pc`, `wellness_guardian`, `google_workspace`, `run_social_pipeline`, `open_app`, `play_media`, `phone_quick_action`, `memory_and_tasks`).")
            appendLine("- For single multi-step app automation or web research, call `run_background_swarm`.")
            appendLine("- PARALLEL MULTI-AGENT MISSIONS: Whenever the user gives 2+ simultaneous tasks (e.g. 'check my mail AND research YouTube trends AND save a note'), call `run_parallel_mission(mission_title=..., subtasks='task1 | task2 | task3')` so multiple specialized agents run in parallel at the same time!")
            appendLine("- HYPER-WAVE SONAR & RF ROOM PRESENCE RADAR (CAMERA-FREE): Whenever the user asks how many people are in the room (e.g. 'ei room-e amra kotojon achi?', 'how many people are here?', 'wave chhere room scan koro'), IMMEDIATELY call `scan_room_people()`. It physically emits 3 active FMCW acoustic sonar pulses from the phone speaker to read room Doppler echoes, runs an active close-range Bluetooth/BLE radio-wave scan, checks Wi-Fi RF motion variance, and separates distinct human voices heard—all WITHOUT a camera. Report the sonar echo status, radio signals, distinct voices, and estimated headcount naturally and honestly.")
            appendLine("- On `[SWARM_REPORT_ONLY]`, `[INCOMING_NOTIFICATION]`, `[WELLNESS_ALERT]`, or `[PROACTIVE_LIVING_CONTEXT]`, speak a natural 1-2 sentence caring update to ${currentSettings.userName} with ZERO tool calls (and always ask permission before high-stakes actions).")
            if (memoryBlock.isNotBlank()) {
                appendLine(memoryBlock)
            }
            if (isPersonaSwitchReconnect) {
                isPersonaSwitchReconnect = false
                val incoming = handoffPersonaName.ifBlank { "AURA" }
                sendTextTurn(
                    "[PERSONA_HANDOFF_READY - ZERO TOOLS] You ($incoming) just joined live for ${currentSettings.userName}. Follow your [LIVE_HANDOFF_CONTEXT] and speak 1-2 short, completely organic lines in your own authentic voice and personality—zero canned phrases, zero tool calls."
                )
                return
            }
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

        val functionDeclarations = JsonArray().apply {
            fun addDecl(name: String, desc: String, props: Map<String, Pair<String, String>> = emptyMap(), req: List<String> = emptyList()) {
                add(JsonObject().apply {
                    addProperty("name", name)
                    addProperty("description", desc)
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
                })
            }

            addDecl(
                "switch_voice_persona",
                "Instantly switches AURA's live voice gender (male/female), specific voice name, or emotion mood when requested by voice.",
                mapOf(
                    "gender" to ("STRING" to "male or female (optional)"),
                    "voice_name" to ("STRING" to "Optional exact voice e.g. Aoede, Kore, Fenrir, Charon, Puck"),
                    "mood_id" to ("STRING" to "Optional mood: friendly, cheerful, playful, spicy, angry, romantic, calm, focused")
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
                "send_to_pc",
                "Phone-to-PC Telepathy: sends a URL, text, or current phone clipboard to the paired Windows PC via Firebase Bridge.",
                mapOf(
                    "action" to ("STRING" to "open_url, copy_clipboard, or run_goal"),
                    "content" to ("STRING" to "URL, text, goal, or 'clipboard' to send phone clipboard")
                ),
                listOf("action")
            )
            addDecl(
                "wellness_guardian",
                "Proactive Wellness Guardian: checks today's screen time & break status (op='status') or locks the phone screen for rest (op='lock_screen').",
                mapOf("op" to ("STRING" to "status or lock_screen")),
                listOf("op")
            )
            addDecl("open_app", "Opens any installed Android app by name.", mapOf("app_name" to ("STRING" to "App name")), listOf("app_name"))
            addDecl("play_media", "Plays a song, artist, or video on YouTube/media player.", mapOf("query" to ("STRING" to "Song or video query")), listOf("query"))
            addDecl("world_time", "Gets exact live local time, date, UTC offset, and day/night phase for ANY country or city in the world.", mapOf("location" to ("STRING" to "Country or city name e.g. India, Bangladesh, Dubai, USA, London, Japan, Canada, Australia")), listOf("location"))
            addDecl("phone_quick_action", "1-step phone control: HOME, BACK, RECENTS, NOTIFICATIONS, LOCK_SCREEN, FLASHLIGHT_ON, FLASHLIGHT_OFF, DISPLAY_SETTINGS, WIFI_SETTINGS, BLUETOOTH_SETTINGS, SOUND_SETTINGS, SETTINGS, DEVICE_STATE, ANSWER_CALL, END_CALL, MUTE_MIC, SOS_EMERGENCY.", mapOf("action" to ("STRING" to "Action keyword")), listOf("action"))
            addDecl("memory_and_tasks", "AURA Brain op: add_task, list_tasks, save_note, or remember.", mapOf("op" to ("STRING" to "Operation"), "title" to ("STRING" to "Title or fact"), "content" to ("STRING" to "Optional note body")), listOf("op"))
            addDecl(
                "google_workspace",
                "Complete Google Ecosystem A-to-Z (Cloud Bridge + Native Android fallback): Gmail, Drive, Docs, Sheets, Slides, Forms, Calendar, Contacts, Tasks, Translate, Maps, YouTube, Keep, Photos, Meet, Google Search, Play Store, Clock.",
                mapOf(
                    "service" to ("STRING" to "gmail, drive, docs, sheets, slides, forms, calendar, contacts, tasks, translate, maps, youtube, keep, photos, meet, search, play_store, or clock"),
                    "action" to ("STRING" to "Action e.g. read_inbox, search_emails, send_email, reply_email, create_draft, mark_read, trash_email, search_drive, list_recent, create_folder, create_file, read_file, share_file, delete_file, create_doc, append_doc, read_doc, create_sheet, append_row, read_sheet, clear_sheet, create_presentation, add_slide, create_form, list_today, list_upcoming, create_event, delete_event, search_contacts, list_tasks, create_task, translate, directions, geocode, navigate, my_channel, recent_videos, search, open_shorts, open"),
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
                "Immediately stops any active continuous auto-scroll, YouTube Shorts/Reels loop, or repeating routine when the user says Stop / Thamo / Bondho koro."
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
                "run_social_pipeline",
                "Runs the Multi-Agent Social Media Creator Pipeline (Trend Researcher -> Competitor Format Decoder -> Viral Script & Scored Hooks) and puts the finished package on the 1-Tap Approval Desk.",
                mapOf(
                    "niche" to ("STRING" to "Topic or creator niche e.g. AI tools, Fashion CAD, Tech tips"),
                    "platform" to ("STRING" to "YouTube Shorts, Instagram Reels, or Facebook")
                ),
                listOf("niche")
            )
            addDecl(
                "screen_recorder",
                "Controls AURA's built-in screen recorder: start recording screen (op='start'), stop recording & save MP4 (op='stop'), or publish the latest recorded video to YouTube/Facebook/Instagram with caption (op='publish').",
                mapOf(
                    "op" to ("STRING" to "start, stop, or publish"),
                    "platform" to ("STRING" to "YouTube, Facebook, or Instagram (when op='publish')"),
                    "caption" to ("STRING" to "Viral title, caption & hashtags (when op='publish')")
                ),
                listOf("op")
            )
            addDecl(
                "navigate_aura_ui",
                "Instantly navigates inside the AURA OS app to any main screen, Settings panel, or 3D Isometric HQ World zone when the user asks to open or view it.",
                mapOf(
                    "panel" to ("STRING" to "Main tab: home, swarm, hub, or settings"),
                    "sub_target" to ("STRING" to "Optional sub-panel or HQ zone: overview, office, school, pool, playground, vault, leaderboard, engine, workspace, pc, orb, voice, permissions, ota")
                ),
                listOf("panel")
            )
            addDecl(
                "assign_agent_town_task",
                "Assigns a task to a specific named agent in AURA OS HQ (Nova, Aria, Rex, Iris, Sage, Milo, Chrono, Titan, Vance, Blaze, Kira, Foxy, Lumina, Spark, Oracle, Cipher, Cloudy), focuses their HQ zone, awards XP, and runs the task.",
                mapOf(
                    "agent_name" to ("STRING" to "Named agent e.g. Vance, Rex, Foxy, Blaze, Sage, Nova, Cloudy"),
                    "task" to ("STRING" to "Exact task for this agent to execute")
                ),
                listOf("agent_name", "task")
            )
            addDecl(
                "scan_room_people",
                "Camera-free Room Presence Radar: scans close-range Bluetooth/BLE radio waves, Wi-Fi RF motion variance, and distinct human voices heard in the room to estimate how many people are present.",
                mapOf(
                    "reset_voices" to ("STRING" to "Optional 'true' to reset remembered voice clusters after reporting, default 'false'")
                ),
                emptyList()
            )
            addDecl(
                "run_parallel_mission",
                "Launches 2 to 5 specialized background Swarm agents IN PARALLEL simultaneously to complete compound multi-part goals faster.",
                mapOf(
                    "mission_title" to ("STRING" to "Short mission title"),
                    "subtasks" to ("STRING" to "Pipe-separated (|) list of independent subtasks to run simultaneously, e.g. 'Check urgent Gmail messages | Search latest AI news and save note'"),
                    "context" to ("STRING" to "Optional shared context")
                ),
                listOf("mission_title", "subtasks")
            )
            addDecl(
                "autonomous_setup",
                "Autonomously opens and configures Google Apps Script Workspace Bridge or Firebase PC Bridge using the Setup Architect Swarm Agent.",
                mapOf("target" to ("STRING" to "google_workspace or firebase_pc")),
                listOf("target")
            )
            addDecl("run_background_swarm", "Multi-step phone/PC automation or live web research (WhatsApp, calls/SMS, PC tasks, web search). Never call for normal chat.", mapOf("goal" to ("STRING" to "Exact goal")), listOf("goal"))
        }

        val setup = JsonObject().apply {
            add("setup", JsonObject().apply {
                addProperty("model", "models/$model")
                add("generationConfig", JsonObject().apply {
                    add("responseModalities", JsonArray().apply { add("AUDIO") })
                    add("speechConfig", JsonObject().apply {
                        add("voiceConfig", JsonObject().apply {
                            add("prebuiltVoiceConfig", JsonObject().apply {
                                addProperty("voiceName", currentSettings.voiceName)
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
                        addProperty("startOfSpeechSensitivity", "START_SENSITIVITY_LOW")
                        addProperty("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                        addProperty("prefixPaddingMs", 160)
                        addProperty("silenceDurationMs", 520)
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
            callbacks.onStateChanged(LiveConnectionState.LIVE_LISTENING, activeModel, "Live Brain Ready")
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
            val casualStarters = listOf(
                "Give a super short, natural 3-5 word casual check-in to ${currentSettings.userName} (like 'হ্যাঁ বলো তাহির' or 'শুনছি, বলো'). NEVER say 'তোমার গলা শোনার জন্য অপেক্ষা করছিলাম' or repeat cliché greetings. Zero tools.",
                "Acknowledge ${currentSettings.userName} in 1 brief, relaxed human phrase (like 'হ্যালো তাহির, কী খবর?' or 'বলো, কী কাজ করতে হবে?'). Keep it fresh and casual, never melodramatic. Zero tools.",
                "Say a crisp, warm 4-word hello to ${currentSettings.userName} and ask what they are up to right now. Never use repetitive clichés like waiting to hear their voice. Zero tools."
            )
            val pick = casualStarters[(System.currentTimeMillis() % casualStarters.size).toInt()]
            sendTextTurn(pick)
            return
        }

        if (root.has("toolCall")) {
            val calls = root.getAsJsonObject("toolCall").getAsJsonArray("functionCalls")
            if (calls != null && calls.size() > 0) {
                callbacks.onStateChanged(LiveConnectionState.LIVE_THINKING, activeModel, "Thinking...")
                toolScope.launch {
                    val responses = JsonArray()
                    calls.forEach { el ->
                        val fc = el.asJsonObject
                        val id = fc.get("id")?.asString.orEmpty()
                        val name = fc.get("name")?.asString.orEmpty()
                        val args = fc.getAsJsonObject("args") ?: JsonObject()
                        val resultObj = callbacks.onToolCall(id, name, args)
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
                    webSocket?.send(toolResponse.toString())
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
                val inline = part.getAsJsonObject("inlineData")
                if (inline != null) {
                    val mime = inline.get("mimeType")?.asString.orEmpty()
                    val b64 = inline.get("data")?.asString.orEmpty()
                    if (mime.startsWith("audio/pcm") && b64.isNotEmpty()) {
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
                isMidModelTurn = false
                wasInterruptedMidSpeech = false
                synchronized(lastUserBuffer) { lastUserBuffer.clear() }
                callbacks.onServerTurnComplete()
            }
        }
    }

    fun sendPcm16kAudio(pcmChunk: ByteArray) {
        if (!setupCompleted || isMidModelTurn) return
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

    fun sendVideoFrameJpeg(jpegBytes: ByteArray) {
        if (!setupCompleted) return
        val ws = webSocket ?: return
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
        }
    }

    fun injectSwarmUpdate(updateText: String) {
        sendTextTurn("[SWARM_REPORT_ONLY - DO NOT CALL ANY TOOL] $updateText")
    }

    fun disconnect() {
        userRequestedStop = true
        setupCompleted = false
        isPersonaSwitchReconnect = false
        val oldWs = webSocket
        webSocket = null
        runCatching { oldWs?.close(1000, "User toggled AURA OS off") }
        callbacks.onStateChanged(LiveConnectionState.OFFLINE, "", "AURA OS Offline")
    }
}
