package com.auraos.tahir.config

import android.content.Context
import com.auraos.tahir.brain.AuraPartnerMemorySnapshot
import com.auraos.tahir.brain.BrainSyncAgent
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.auraos.tahir.BuildConfig

data class ModelOption(
    val id: String,
    val label: String,
    val note: String
)

data class VoiceOption(
    val id: String,
    val gender: String,
    val tone: String
)

data class OrbStyleOption(
    val id: String,
    val label: String,
    val subtitle: String
)

data class AuraSettings(
    val apiKey: String = "",
    val liveModel: String = AuraConfigStore.DEFAULT_LIVE_MODEL,
    val swarmModel: String = AuraConfigStore.DEFAULT_SWARM_MODEL,
    val fastSwarmModel: String = AuraConfigStore.DEFAULT_FAST_SWARM_MODEL,
    val smartModelSplit: Boolean = true,
    val voiceName: String = "Orus",
    val autoFallback: Boolean = true,
    val floatingOrbEnabled: Boolean = true,
    val userName: String = "Tahir",
    val customDirective: String = "",
    val updateRepo: String = BuildConfig.UPDATE_REPO,
    val soulId: String = "tactical_ultron",
    val moodId: String = "focused",
    val dynamicEmotionEnabled: Boolean = true,
    val sosContactName: String = "",
    val sosContactNumber: String = "",
    val operationMode: String = "mobile",
    val firebaseDbUrl: String = "",
    val pcPairCode: String = "AURA-PC-01",
    val firebaseAuthToken: String = "",
    val brainCloudSyncEnabled: Boolean = false,
    val brainFirebaseUrl: String = "",
    val brainFirebaseToken: String = "",
    val wakeWordEnabled: Boolean = false,
    val wellnessGuardianEnabled: Boolean = false,
    val wellnessLimitMinutes: Int = 60,
    val autoAnnounceNotifications: Boolean = true,
    val consciousnessModeEnabled: Boolean = true,
    val preferredLanguage: String = "Bengali",
    val backupApiKeys: String = "",
    val workspaceBridgeUrl: String = "",
    val workspaceBridgeToken: String = "",
    val creatorNiche: String = "AI & Tech",
    val strictDriveMemoryOnly: Boolean = true,
    val voiceFilter: String = "natural",
    val directDriveOAuthClientId: String = BuildConfig.DRIVE_OAUTH_CLIENT_ID.ifBlank { com.auraos.tahir.brain.DirectDriveBrainClient.DEFAULT_CLIENT_ID },
    val directDriveOAuthClientSecret: String = AuraOAuthVault.resolveInstalledSecret(),
    val ownerVoiceLockEnabled: Boolean = false,
    val ownerVoiceStrictMode: Boolean = false,
    val updateReleaseToken: String = "",
    val avatarVisualMode: String = "auto",
    val orbStyle: String = "silk_wave",
    val aiCursorEnabled: Boolean = true,
    val aiCursorSizeDp: Float = 24f,
    val unlockAssistEnabled: Boolean = false,
    val unlockMode: String = "pin",
    val unlockSecret: String = "",
    val liveCallAudioMode: Boolean = true
) {
    fun hasActiveApiKey(): Boolean {
        return apiKey.isNotBlank() || backupApiKeys.isNotBlank()
    }
}

class AuraConfigStore(context: Context) {

    companion object {
        private const val PREFS_AWAKENING = "aura_os_v175_awakening_prefs"
        private const val KEY_FIRST_AWAKENING_DONE = "first_awakening_done_v175"
        private const val KEY_FIRST_AWAKENING_TS = "first_awakening_ts_v175"
        private const val KEY_LAST_SESSION_MOOD = "last_session_mood_v175"
        private const val KEY_LAST_SESSION_SUMMARY = "last_session_summary_v175"
        private const val KEY_LAST_SPOKEN_SOUL = "last_spoken_soul_v175"
        private const val KEY_LAST_SESSION_START_MS = "last_session_start_ms_v1995"
        private const val KEY_LAST_SESSION_END_MS = "last_session_end_ms_v1995"
        private const val KEY_LAST_SESSION_DURATION_SEC = "last_session_dur_sec_v1995"
        private const val KEY_RECENT_TALK_LOG = "recent_talk_log_v1995"

        fun isFirstAwakeningDone(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
                .getBoolean(KEY_FIRST_AWAKENING_DONE, false)
        }

        fun markFirstAwakeningDone(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_FIRST_AWAKENING_DONE, false)) {
                prefs.edit()
                    .putBoolean(KEY_FIRST_AWAKENING_DONE, true)
                    .putLong(KEY_FIRST_AWAKENING_TS, System.currentTimeMillis())
                    .apply()
            }
        }

        fun formatHumanDuration(totalSec: Long): String {
            val sec = totalSec.coerceAtLeast(0L)
            if (sec < 60L) return "${sec}s"
            val totalMin = sec / 60L
            if (totalMin < 60L) {
                val remSec = sec % 60L
                return if (totalMin < 2L && remSec > 0L) "$totalMin min ${remSec}s" else "$totalMin min"
            }
            val totalHours = totalMin / 60L
            val remMin = totalMin % 60L
            if (totalHours < 24L) {
                return if (remMin > 0L) "$totalHours hours $remMin minutes" else "$totalHours hours"
            }
            val days = totalHours / 24L
            val remHours = totalHours % 24L
            return if (remHours > 0L) "$days days $remHours hours" else "$days days"
        }

        private fun formatRelativeDateTime(tsMs: Long): String {
            val nowCal = java.util.Calendar.getInstance()
            val targetCal = java.util.Calendar.getInstance().apply { timeInMillis = tsMs }
            val timeFmt = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US)
            val dateFmt = java.text.SimpleDateFormat("dd MMM, hh:mm a", java.util.Locale.US)
            val sameYear = nowCal.get(java.util.Calendar.YEAR) == targetCal.get(java.util.Calendar.YEAR)
            val dayDiff = nowCal.get(java.util.Calendar.DAY_OF_YEAR) - targetCal.get(java.util.Calendar.DAY_OF_YEAR)
            return when {
                sameYear && dayDiff == 0 -> "Today at ${timeFmt.format(java.util.Date(tsMs))}"
                sameYear && dayDiff == 1 -> "Yesterday at ${timeFmt.format(java.util.Date(tsMs))}"
                else -> dateFmt.format(java.util.Date(tsMs))
            }
        }

        fun recordSessionClosing(
            context: Context,
            soulId: String,
            lastUserText: String,
            lastAuraText: String,
            sessionStartMs: Long = 0L
        ) {
            val prefs = context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            val nowMs = System.currentTimeMillis()
            val prevEndMs = prefs.getLong(KEY_LAST_SESSION_END_MS, 0L)
            val prevStartMs = prefs.getLong(KEY_LAST_SESSION_START_MS, 0L)
            if (sessionStartMs > 0L && prevStartMs == sessionStartMs && (nowMs - prevEndMs) in 0L..4_000L && lastUserText.isBlank()) {
                return
            }

            val effectiveStartMs = if (sessionStartMs > 0L && sessionStartMs <= nowMs) sessionStartMs else nowMs
            val durationSec = ((nowMs - effectiveStartMs) / 1000L).coerceAtLeast(1L)

            val combined = "$lastUserText $lastAuraText".lowercase()
            val angryKeys = listOf(
                "angry", "shut up", "bad", "hate", "annoyed", "useless", "stupid", "pagol",
                "রাগ", "বিরক্ত", "চুপ", "বাজে", "কথা বলব না", "যাও", "খারাপ", "ঝগড়া"
            )
            val tiredOrSadKeys = listOf(
                "tired", "exhausted", "sad", "lonely", "sick", "headache", "fever", "stress", "depressed", "crying", "hurt",
                "ক্লান্ত", "মন খারাপ", "শরীর খারাপ", "মাথা ব্যথা", "জ্বর", "একা", "চিন্তা", "দুঃখ", "কষ্ট", "ঘুম পাচ্ছে"
            )
            val warmKeys = listOf(
                "love", "thanks", "thank", "good", "sweet", "nice", "miss", "bye", "happy",
                "ভালো", "ধন্যবাদ", "ভালোবাস", "মিস", "টাটা", "সুন্দর", "দারুণ", "খুশি"
            )
            val mood = when {
                angryKeys.any { combined.contains(it) } -> "angry"
                tiredOrSadKeys.any { combined.contains(it) } -> "tired_or_low"
                warmKeys.any { combined.contains(it) } -> "warm"
                else -> "neutral"
            }
            val rawSummary = listOf(lastUserText.trim().take(85), lastAuraText.trim().take(85))
                .filter { it.isNotBlank() }
                .joinToString(" -> ")
            val safeSummary = rawSummary.replace("|", " ").replace("\n", " ").trim()
            val finalSummary = if (safeSummary.isNotBlank()) safeSummary else prefs.getString(KEY_LAST_SESSION_SUMMARY, "").orEmpty()

            val existingLog = prefs.getString(KEY_RECENT_TALK_LOG, "").orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toMutableList()
            if (existingLog.isNotEmpty() && sessionStartMs > 0L && existingLog.last().startsWith("$effectiveStartMs|")) {
                existingLog.removeAt(existingLog.lastIndex)
            }
            val logEntry = "$effectiveStartMs|$nowMs|$durationSec|$soulId|$mood|$safeSummary"
            existingLog.add(logEntry)
            val trimmedLog = existingLog.takeLast(8).joinToString("\n")

            prefs.edit()
                .putString(KEY_LAST_SESSION_MOOD, mood)
                .putString(KEY_LAST_SESSION_SUMMARY, finalSummary)
                .putString(KEY_LAST_SPOKEN_SOUL, soulId)
                .putLong(KEY_LAST_SESSION_START_MS, effectiveStartMs)
                .putLong(KEY_LAST_SESSION_END_MS, nowMs)
                .putLong(KEY_LAST_SESSION_DURATION_SEC, durationSec)
                .putString(KEY_RECENT_TALK_LOG, trimmedLog)
                .apply()
            BrainSyncAgent.scheduleAutoSync(context.applicationContext)
        }

        fun exportPartnerMemorySnapshot(context: Context): AuraPartnerMemorySnapshot {
            val prefs = context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            val cfg = AuraConfigStore(context.applicationContext).load()
            val logs = prefs.getString(KEY_RECENT_TALK_LOG, "").orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .takeLast(12)
            return AuraPartnerMemorySnapshot(
                firstAwakeningDone = prefs.getBoolean(KEY_FIRST_AWAKENING_DONE, false),
                firstAwakeningTs = prefs.getLong(KEY_FIRST_AWAKENING_TS, 0L),
                lastSpokenSoul = prefs.getString(KEY_LAST_SPOKEN_SOUL, "").orEmpty(),
                lastSessionMood = prefs.getString(KEY_LAST_SESSION_MOOD, "neutral").orEmpty(),
                lastSessionSummary = prefs.getString(KEY_LAST_SESSION_SUMMARY, "").orEmpty(),
                lastSessionStartMs = prefs.getLong(KEY_LAST_SESSION_START_MS, 0L),
                lastSessionEndMs = prefs.getLong(KEY_LAST_SESSION_END_MS, 0L),
                lastSessionDurationSec = prefs.getLong(KEY_LAST_SESSION_DURATION_SEC, 0L),
                recentTalkLog = logs,
                userName = cfg.userName,
                preferredLanguage = cfg.preferredLanguage,
                soulId = cfg.soulId
            )
        }

        fun mergePartnerMemorySnapshot(context: Context, cloud: AuraPartnerMemorySnapshot?) {
            if (cloud == null) return
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            val localDone = prefs.getBoolean(KEY_FIRST_AWAKENING_DONE, false)
            val localAwakeTs = prefs.getLong(KEY_FIRST_AWAKENING_TS, 0L)
            val localEndMs = prefs.getLong(KEY_LAST_SESSION_END_MS, 0L)
            val localLogs = prefs.getString(KEY_RECENT_TALK_LOG, "").orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }

            val mergedLogMap = linkedMapOf<String, String>()
            (localLogs + cloud.recentTalkLog).forEach { entry ->
                val clean = entry.trim()
                if (clean.isNotBlank()) {
                    val key = clean.substringBefore("|")
                    val prev = mergedLogMap[key]
                    if (prev == null || clean.length >= prev.length) {
                        mergedLogMap[key] = clean
                    }
                }
            }
            val mergedLogs = mergedLogMap.values
                .sortedBy { it.substringBefore("|").toLongOrNull() ?: 0L }
                .takeLast(12)

            val editor = prefs.edit()
            if (localDone || cloud.firstAwakeningDone) {
                editor.putBoolean(KEY_FIRST_AWAKENING_DONE, true)
            }
            val bestAwakeTs = listOf(localAwakeTs, cloud.firstAwakeningTs).filter { it > 0L }.minOrNull() ?: 0L
            if (bestAwakeTs > 0L) {
                editor.putLong(KEY_FIRST_AWAKENING_TS, bestAwakeTs)
            }
            if (cloud.lastSessionEndMs > localEndMs) {
                if (cloud.lastSpokenSoul.isNotBlank()) editor.putString(KEY_LAST_SPOKEN_SOUL, cloud.lastSpokenSoul)
                if (cloud.lastSessionMood.isNotBlank()) editor.putString(KEY_LAST_SESSION_MOOD, cloud.lastSessionMood)
                if (cloud.lastSessionSummary.isNotBlank()) editor.putString(KEY_LAST_SESSION_SUMMARY, cloud.lastSessionSummary)
                editor.putLong(KEY_LAST_SESSION_START_MS, cloud.lastSessionStartMs)
                editor.putLong(KEY_LAST_SESSION_END_MS, cloud.lastSessionEndMs)
                editor.putLong(KEY_LAST_SESSION_DURATION_SEC, cloud.lastSessionDurationSec)
            }
            if (mergedLogs.isNotEmpty()) {
                editor.putString(KEY_RECENT_TALK_LOG, mergedLogs.joinToString("\n"))
            }
            editor.apply()

            // Also restore user identity (name, language, partner soul) on fresh install if cloud has saved values
            runCatching {
                val store = AuraConfigStore(appCtx)
                val cur = store.load()
                val restoredName = if (cur.userName.isBlank() || cur.userName.equals("Friend", true)) {
                    cloud.userName.ifBlank { cur.userName }
                } else cur.userName
                val restoredLang = if (cur.preferredLanguage.isBlank() && cloud.preferredLanguage.isNotBlank()) {
                    cloud.preferredLanguage
                } else cur.preferredLanguage
                val restoredSoul = if (cur.soulId.isBlank() && cloud.soulId.isNotBlank()) {
                    cloud.soulId
                } else cur.soulId
                if (restoredName != cur.userName || restoredLang != cur.preferredLanguage || restoredSoul != cur.soulId) {
                    store.save(
                        cur.copy(
                            userName = restoredName,
                            preferredLanguage = restoredLang,
                            soulId = restoredSoul
                        )
                    )
                }
            }
        }

        fun buildPartnerTimelineMemory(
            context: Context,
            currentSessionStartMs: Long,
            todayTotalMin: Long
        ): String {
            val prefs = context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            val nowMs = System.currentTimeMillis()
            val startMs = if (currentSessionStartMs > 0L) currentSessionStartMs else nowMs
            val fmt = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US)
            val activeSec = ((nowMs - startMs) / 1000L).coerceAtLeast(0L)
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val dayPhase = when (hour) {
                in 5..8 -> "Early Morning"
                in 9..11 -> "Morning"
                in 12..16 -> "Afternoon"
                in 17..20 -> "Evening"
                in 21..23 -> "Night"
                else -> "Late Night"
            }

            val lastStartMs = prefs.getLong(KEY_LAST_SESSION_START_MS, 0L)
            val lastEndMs = prefs.getLong(KEY_LAST_SESSION_END_MS, 0L)
            val lastDurSec = prefs.getLong(KEY_LAST_SESSION_DURATION_SEC, 0L)
            val lastMood = prefs.getString(KEY_LAST_SESSION_MOOD, "neutral").orEmpty()
            val lastSummary = prefs.getString(KEY_LAST_SESSION_SUMMARY, "").orEmpty()

            return buildString {
                append("Current session started at ${fmt.format(java.util.Date(startMs))}, current time ${fmt.format(java.util.Date(nowMs))} ($dayPhase), active talk duration ${formatHumanDuration(activeSec)}, today's total talk ${todayTotalMin} min.")
                if (lastEndMs > 0L && lastEndMs < startMs) {
                    val gapSec = ((startMs - lastEndMs) / 1000L).coerceAtLeast(0L)
                    val lastWhen = formatRelativeDateTime(lastStartMs.takeIf { it > 0L } ?: lastEndMs)
                    val lastEndedClock = fmt.format(java.util.Date(lastEndMs))
                    append(" | LAST TALKED: $lastWhen (ended $lastEndedClock), lasted ${formatHumanDuration(lastDurSec)}, mood was '$lastMood'.")
                    append(" | SILENCE GAP SINCE LAST TALK: ${formatHumanDuration(gapSec)} ago.")
                    if (lastSummary.isNotBlank()) {
                        append(" | LAST TOPIC: $lastSummary.")
                    }
                } else {
                    append(" | LAST TALKED: First recorded session so far.")
                }

                val recentEntries = prefs.getString(KEY_RECENT_TALK_LOG, "").orEmpty()
                    .split("\n")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .takeLast(5)
                if (recentEntries.isNotEmpty()) {
                    val formattedHistory = recentEntries.mapNotNull { row ->
                        val parts = row.split("|")
                        if (parts.size < 5) return@mapNotNull null
                        val rStart = parts[0].toLongOrNull() ?: return@mapNotNull null
                        val rEnd = parts[1].toLongOrNull() ?: rStart
                        val rDur = parts[2].toLongOrNull() ?: 0L
                        val rMood = parts[4]
                        val rSum = parts.getOrNull(5).orEmpty().take(55)
                        val span = "${formatRelativeDateTime(rStart)}-${fmt.format(java.util.Date(rEnd))} (${formatHumanDuration(rDur)}, $rMood)"
                        if (rSum.isNotBlank()) "$span: $rSum" else span
                    }
                    if (formattedHistory.isNotEmpty()) {
                        append(" | RECENT TALK LOG: ${formattedHistory.joinToString(" ; ")}")
                    }
                }
            }
        }

        fun buildAwakeningCue(context: Context, currentSoulId: String, userName: String): String {
            val prefs = context.getSharedPreferences(PREFS_AWAKENING, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_FIRST_AWAKENING_DONE, false)) {
                markFirstAwakeningDone(context)
                return ""
            }
            val lastSoul = prefs.getString(KEY_LAST_SPOKEN_SOUL, "").orEmpty()
            if (lastSoul.isNotBlank() && lastSoul != currentSoulId) {
                prefs.edit().putString(KEY_LAST_SPOKEN_SOUL, currentSoulId).apply()
            }
            val lastEndMs = prefs.getLong(KEY_LAST_SESSION_END_MS, 0L)
            if (lastEndMs <= 0L) return ""
            val nowMs = System.currentTimeMillis()
            val gapSec = ((nowMs - lastEndMs) / 1000L).coerceAtLeast(0L)
            val gapMin = gapSec / 60L
            val lastMood = prefs.getString(KEY_LAST_SESSION_MOOD, "neutral").orEmpty()
            val lastDurSec = prefs.getLong(KEY_LAST_SESSION_DURATION_SEC, 0L)

            if (gapMin < 30L && lastMood != "tired_or_low" && lastMood != "angry") {
                return ""
            }

            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val careHint = when (hour) {
                in 5..10 -> "gently check if they slept well and had breakfast"
                in 12..15 -> "warmly check if they had lunch or got too busy"
                in 17..20 -> "check how their day went and if they are tired"
                in 21..23 -> "ask if they had dinner and are getting ready to rest"
                in 0..4 -> "gently care about why they are still awake so late and remind them to rest"
                else -> "warmly check how they are feeling right now"
            }
            val moodFollowup = when (lastMood) {
                "tired_or_low" -> " Last time they seemed tired or low, so gently ask if they feel better now."
                "angry" -> " Last time they sounded stressed or upset, so greet them softly and warmly."
                else -> ""
            }
            val gapHuman = formatHumanDuration(gapSec)
            val lastDurHuman = formatHumanDuration(lastDurSec)
            return "[CARING_PARTNER_GREETING - ZERO TOOLS] Greet $userName in 2 warm, natural, affectionate spoken sentences like a deeply caring life partner. Naturally notice it has been $gapHuman since your last talk (which lasted $lastDurHuman), $careHint.$moodFollowup Never sound robotic or mention logs/timestamps mechanically."
        }

        const val DEFAULT_LIVE_MODEL = "gemini-3.8-live"
        const val DEFAULT_SWARM_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_FAST_SWARM_MODEL = "gemini-3.5-flash-lite"

        val VOICE_FILTER_PRESETS = listOf(
            "natural" to "Natural Studio (Clean)",
            "aura_warm" to "Studio Warm",
            "aura_sweet" to "Soft Clarity",
            "whisper_close" to "Close Mic",
            "ultron_deep" to "Deep Bass"
        )

        val LIVE_MODEL_PRESETS = listOf(
            ModelOption("gemini-3.8-live", "Gemini 3.8 Live (Recommended)", "Ultra-fast native Live TTS audio-to-audio & vision multimodal dialogue"),
            ModelOption("gemini-4-live", "Gemini 4 Live (Flagship)", "Fast default responses, Proactive Video & 128K context"),
            ModelOption("gemini-3.8-live-extended-thinking", "Gemini 3.8 Live Deep (Pro)", "Background reasoning Live API with async non-blocking tools"),
            ModelOption("gemini-3.1-flash-live-preview", "Gemini 3.1 Flash Live (Backup)", "Reliable Free & Paid tier Live API fallback")
        )

        val LIVE_FALLBACK_CHAIN = listOf(
            "gemini-3.8-live",
            "gemini-4-live",
            "gemini-3.1-flash-live-preview",
            "gemini-3.8-live-extended-thinking"
        )

        val SWARM_MODEL_PRESETS = listOf(
            ModelOption("gemini-helium", "Gemini Helium (Computer Use Flagship)", "Official pixel-accurate mobile Computer Use & fast agentic control"),
            ModelOption("gemini-4-hydrogen", "Gemini 4 Hydrogen (Recommended)", "Free & Paid 1M-context agentic planner & computer use"),
            ModelOption("gemini-3.8-flash", "Gemini 3.8 Flash (Fast Agentic)", "Rapid multi-step tool execution & reasoning"),
            ModelOption("gemini-4-neon", "Gemini 4 Neon (Frontier)", "Deep multi-step reasoning for complex workflows"),
            ModelOption("gemini-4-carbon", "Gemini 4 Carbon (Flagship)", "Maximum reasoning power, 1M unified context"),
            ModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite (Ultra Fast)", "Lowest latency & cost for high-frequency loops")
        )

        val FAST_SWARM_MODEL_PRESETS = listOf(
            ModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite (Recommended)", "Fastest, lowest-cost high-throughput routing & UI loops"),
            ModelOption("gemini-3.8-flash", "Gemini 3.8 Flash (Smart Fast)", "High-accuracy fast agentic execution"),
            ModelOption("gemini-4-hydrogen", "Gemini 4 Hydrogen (Unified)", "Full Hydrogen intelligence on every step")
        )

        val ALL_VOICES = listOf(
            // Female Voices (13)
            VoiceOption("Aoede", "Female", "Breezy & warm"),
            VoiceOption("Kore", "Female", "Firm & crisp"),
            VoiceOption("Leda", "Female", "Youthful & bright"),
            VoiceOption("Zephyr", "Female", "Bright & airy"),
            VoiceOption("Autonoe", "Female", "Upbeat & radiant"),
            VoiceOption("Callirrhoe", "Female", "Easy-going"),
            VoiceOption("Despina", "Female", "Smooth & silky"),
            VoiceOption("Erinome", "Female", "Clear & poised"),
            VoiceOption("Gacrux", "Female", "Mature & warm"),
            VoiceOption("Laomedeia", "Female", "Lively & bright"),
            VoiceOption("Pulcherrima", "Female", "Expressive"),
            VoiceOption("Sulafat", "Female", "Soft & warm"),
            VoiceOption("Vindemiatrix", "Female", "Gentle & calm"),
            // Male Voices (16)
            VoiceOption("Puck", "Male", "Upbeat & witty"),
            VoiceOption("Charon", "Male", "Deep & informative"),
            VoiceOption("Fenrir", "Male", "Bold & intense"),
            VoiceOption("Orus", "Male", "Firm & steady"),
            VoiceOption("Achird", "Male", "Friendly & open"),
            VoiceOption("Algenib", "Male", "Gravelly & rich"),
            VoiceOption("Algieba", "Male", "Smooth & calm"),
            VoiceOption("Alnilam", "Male", "Confident & firm"),
            VoiceOption("Enceladus", "Male", "Soft & breathy"),
            VoiceOption("Iapetus", "Male", "Clear & direct"),
            VoiceOption("Rasalgethi", "Male", "Measured & sharp"),
            VoiceOption("Sadachbia", "Male", "Lively & energetic"),
            VoiceOption("Sadaltager", "Male", "Knowledgeable"),
            VoiceOption("Schedar", "Male", "Balanced & even"),
            VoiceOption("Umbriel", "Male", "Relaxed & easy"),
            VoiceOption("Zubenelgenubi", "Male", "Casual & natural")
        )

        val VOICE_PRESETS = ALL_VOICES.map { it.id }
        val LANGUAGE_PRESETS = listOf("Bengali", "Banglish", "Hindi", "English", "Auto")


        val ORB_STYLES = listOf(
            OrbStyleOption("silk_wave", "Ethereal Silk Wave", "Full-width flowing translucent aurora sound-wave ribbons"),
            OrbStyleOption("aurora_glass", "Aurora Glass", "Translucent glass sphere & silk ribbons"),
            OrbStyleOption("liquid_pearl", "Liquid Pearl", "Iridescent pearl-mint morphing 3D droplet"),
            OrbStyleOption("solar_halo", "Solar Halo", "Warm peach-gold 3D orb & frosted rings"),
            OrbStyleOption("crystal_prism", "Crystal Prism", "Faceted pastel crystal gem with refraction"),
            OrbStyleOption("neural_swarm", "Neural Swarm", "3D interconnected glowing constellation"),
            OrbStyleOption("pulse_reactor", "Pulse Reactor", "3D gyroscope rings & cyan reactor core"),
            OrbStyleOption("lotus_bloom", "Lotus Bloom", "Layered frosted 3D petals & rose core"),
            OrbStyleOption("quantum_wave", "Quantum Wave", "Concentric 3D spherical acoustic ripples"),
            OrbStyleOption("nebula_core", "Nebula Core", "Swirling pastel pink & blue 3D galaxy"),
            OrbStyleOption("porcelain_ring", "Porcelain Ring", "Matte porcelain sphere & cyan halo ring"),
            OrbStyleOption("liquid_core", "Liquid Core", "Classic morphing plasma sphere glow"),
            OrbStyleOption("particle_swarm", "Particle Swarm", "Classic orbiting neural star particles"),
    OrbStyleOption("jarvis_particle", "Jarvis Particle", "3D gold, cyan & coral dot-matrix voice orb"),
    OrbStyleOption("ultron_particle", "Ultron Particle", "3D crimson & amber aggressive arc orb"),
    OrbStyleOption("argus_particle", "Argus Particle", "3D emerald & teal radar-sweep scanner orb")
        )

        private const val PREF_FILE = "aura_secure_prefs"
        private const val KEY_API = "gemini_api_key"
        private const val KEY_LIVE_MODEL = "live_model"
        private const val KEY_SWARM_MODEL = "swarm_model"
        private const val KEY_FAST_SWARM_MODEL = "fast_swarm_model"
        private const val KEY_SMART_SPLIT = "smart_model_split"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_FALLBACK = "auto_fallback"
        private const val KEY_FLOATING_ORB = "floating_orb"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_DIRECTIVE = "custom_directive"
        private const val KEY_UPDATE_REPO = "update_repo"
        private const val KEY_INSTALLED_STAMP = "installed_build_stamp"
        private const val KEY_SOUL_ID = "soul_id"
        private const val KEY_MOOD_ID = "mood_id"
        private const val KEY_DYNAMIC_EMOTION = "dynamic_emotion"
        private const val KEY_ORB_STYLE = "orb_style"
        private const val KEY_SOS_NAME = "sos_contact_name"
        private const val KEY_SOS_NUMBER = "sos_contact_number"
        private const val KEY_OPERATION_MODE = "operation_mode"
        private const val KEY_FIREBASE_URL = "firebase_db_url"
        private const val KEY_PC_PAIR_CODE = "pc_pair_code"
        private const val KEY_FIREBASE_AUTH = "firebase_auth_token"
        private const val KEY_BRAIN_SYNC = "brain_cloud_sync"
        private const val KEY_BRAIN_URL = "brain_firebase_url"
        private const val KEY_BRAIN_TOKEN = "brain_firebase_token"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_WELLNESS_GUARD = "wellness_guardian_enabled"
        private const val KEY_WELLNESS_LIMIT = "wellness_limit_minutes"
        private const val KEY_AUTO_ANNOUNCE_NOTIF = "auto_announce_notifications"
        private const val KEY_CONSCIOUSNESS_MODE = "consciousness_mode_enabled"
        private const val KEY_LAST_INTERACTION_MS = "last_interaction_ms"
        private const val KEY_PREFERRED_LANG = "preferred_language"
        private const val KEY_BACKUP_API_KEYS = "backup_gemini_api_keys"
        private const val KEY_WORKSPACE_URL = "workspace_bridge_url"
        private const val KEY_WORKSPACE_TOKEN = "workspace_bridge_token"
        private const val KEY_CREATOR_NICHE = "creator_niche"
        private const val KEY_VISUAL_MODE = "visual_mode"
        private const val KEY_STRICT_DRIVE_MEMORY = "strict_drive_memory_only"
        private const val KEY_VOICE_FILTER = "voice_filter"
        private const val KEY_LAST_HANDOFF_NOTE = "last_persona_handoff_note"
        private const val KEY_DIRECT_DRIVE_CLIENT_ID = "direct_drive_oauth_client_id"
        private const val KEY_DIRECT_DRIVE_CLIENT_SECRET = "direct_drive_oauth_client_secret"
        private const val KEY_TALK_DAY_KEY = "talk_day_key"
        private const val KEY_TALK_SECONDS_TODAY = "talk_seconds_today"
        private const val KEY_OWNER_VOICE_LOCK = "owner_voice_lock_enabled"
        private const val KEY_OWNER_VOICE_STRICT = "owner_voice_strict_mode"
        private const val KEY_UPDATE_RELEASE_TOKEN = "update_release_token"
        private const val KEY_AVATAR_VISUAL_MODE = "avatar_visual_mode"
        private const val KEY_AI_CURSOR_ENABLED = "ai_cursor_enabled"
        private const val KEY_AI_CURSOR_SIZE_DP = "ai_cursor_size_dp"
        private const val KEY_UNLOCK_ASSIST_ENABLED = "unlock_assist_enabled"
        private const val KEY_UNLOCK_MODE = "unlock_mode"
        private const val KEY_UNLOCK_SECRET = "unlock_secret"
        private const val KEY_LIVE_CALL_AUDIO_MODE = "live_call_audio_mode"
    }

    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREF_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences(PREF_FILE + "_fallback", Context.MODE_PRIVATE)
    }

    fun load(): AuraSettings {
        fun isDeprecatedModel(m: String): Boolean {
            val l = m.lowercase()
            return l.startsWith("gemini-2.5") || l.startsWith("gemini-2.0") || l.startsWith("gemini-1.") ||
                l.contains("translate") || l.contains("transcribe")
        }
        val storedLive = prefs.getString(KEY_LIVE_MODEL, DEFAULT_LIVE_MODEL).orEmpty().ifBlank { DEFAULT_LIVE_MODEL }
        val safeLive = if (isDeprecatedModel(storedLive) || storedLive == "gemini-live-1") DEFAULT_LIVE_MODEL else storedLive
        val storedSwarm = prefs.getString(KEY_SWARM_MODEL, DEFAULT_SWARM_MODEL).orEmpty().ifBlank { DEFAULT_SWARM_MODEL }
        val safeSwarm = if (isDeprecatedModel(storedSwarm)) DEFAULT_SWARM_MODEL else storedSwarm
        val storedFast = prefs.getString(KEY_FAST_SWARM_MODEL, DEFAULT_FAST_SWARM_MODEL).orEmpty().ifBlank { DEFAULT_FAST_SWARM_MODEL }
        val safeFast = if (isDeprecatedModel(storedFast)) DEFAULT_FAST_SWARM_MODEL else storedFast
        val storedRepo = prefs.getString(KEY_UPDATE_REPO, "").orEmpty().trim()
        val effectiveRepo = storedRepo.ifBlank { BuildConfig.UPDATE_REPO }
        return AuraSettings(
            apiKey = prefs.getString(KEY_API, "")?.trim().orEmpty(),
            liveModel = safeLive,
            swarmModel = safeSwarm,
            fastSwarmModel = safeFast,
            smartModelSplit = prefs.getBoolean(KEY_SMART_SPLIT, true),
            voiceName = prefs.getString(KEY_VOICE, "Orus").orEmpty().ifBlank { "Orus" },
            autoFallback = prefs.getBoolean(KEY_FALLBACK, true),
            floatingOrbEnabled = prefs.getBoolean(KEY_FLOATING_ORB, true),
            userName = prefs.getString(KEY_USER_NAME, "Tahir").orEmpty().ifBlank { "Tahir" },
            customDirective = prefs.getString(KEY_DIRECTIVE, "").orEmpty(),
            updateRepo = effectiveRepo,
            soulId = prefs.getString(KEY_SOUL_ID, "tactical_ultron").orEmpty().ifBlank { "tactical_ultron" },
            moodId = prefs.getString(KEY_MOOD_ID, "focused").orEmpty().ifBlank { "focused" },
            dynamicEmotionEnabled = prefs.getBoolean(KEY_DYNAMIC_EMOTION, true),
            sosContactName = prefs.getString(KEY_SOS_NAME, "")?.trim().orEmpty(),
            sosContactNumber = prefs.getString(KEY_SOS_NUMBER, "")?.trim().orEmpty(),
            operationMode = prefs.getString(KEY_OPERATION_MODE, "mobile").orEmpty().ifBlank { "mobile" },
            firebaseDbUrl = prefs.getString(KEY_FIREBASE_URL, "")?.trim().orEmpty(),
            pcPairCode = prefs.getString(KEY_PC_PAIR_CODE, "AURA-PC-01").orEmpty().ifBlank { "AURA-PC-01" },
            firebaseAuthToken = prefs.getString(KEY_FIREBASE_AUTH, "")?.trim().orEmpty(),
            brainCloudSyncEnabled = prefs.getBoolean(KEY_BRAIN_SYNC, false),
            brainFirebaseUrl = prefs.getString(KEY_BRAIN_URL, "")?.trim().orEmpty(),
            brainFirebaseToken = prefs.getString(KEY_BRAIN_TOKEN, "")?.trim().orEmpty(),
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD, false),
            wellnessGuardianEnabled = prefs.getBoolean(KEY_WELLNESS_GUARD, false),
            wellnessLimitMinutes = prefs.getInt(KEY_WELLNESS_LIMIT, 60),
            autoAnnounceNotifications = prefs.getBoolean(KEY_AUTO_ANNOUNCE_NOTIF, true),
            consciousnessModeEnabled = prefs.getBoolean(KEY_CONSCIOUSNESS_MODE, true),
            preferredLanguage = prefs.getString(KEY_PREFERRED_LANG, "Bengali").orEmpty().ifBlank { "Bengali" },
            backupApiKeys = prefs.getString(KEY_BACKUP_API_KEYS, "")?.trim().orEmpty(),
            workspaceBridgeUrl = prefs.getString(KEY_WORKSPACE_URL, "")?.trim().orEmpty(),
            workspaceBridgeToken = prefs.getString(KEY_WORKSPACE_TOKEN, "")?.trim().orEmpty(),
            creatorNiche = prefs.getString(KEY_CREATOR_NICHE, "AI & Tech").orEmpty().ifBlank { "AI & Tech" },
            strictDriveMemoryOnly = prefs.getBoolean(KEY_STRICT_DRIVE_MEMORY, true),
            voiceFilter = prefs.getString(KEY_VOICE_FILTER, "natural").orEmpty().let { if (it.isBlank() || it == "ultron_metallic") "natural" else it },
            directDriveOAuthClientId = prefs.getString(KEY_DIRECT_DRIVE_CLIENT_ID, "")?.trim().orEmpty()
                .let { saved -> if (saved == com.auraos.tahir.brain.DirectDriveBrainClient.DEFAULT_CLIENT_ID) "" else saved }
                .ifBlank { BuildConfig.DRIVE_OAUTH_CLIENT_ID.ifBlank { com.auraos.tahir.brain.DirectDriveBrainClient.DEFAULT_CLIENT_ID } },
            directDriveOAuthClientSecret = prefs.getString(KEY_DIRECT_DRIVE_CLIENT_SECRET, "")?.trim().orEmpty()
                .ifBlank { AuraOAuthVault.resolveInstalledSecret() },
            ownerVoiceLockEnabled = prefs.getBoolean(KEY_OWNER_VOICE_LOCK, false),
            ownerVoiceStrictMode = prefs.getBoolean(KEY_OWNER_VOICE_STRICT, false),
            updateReleaseToken = prefs.getString(KEY_UPDATE_RELEASE_TOKEN, "")?.trim().orEmpty(),
            avatarVisualMode = prefs.getString(KEY_AVATAR_VISUAL_MODE, "auto").orEmpty().ifBlank { "auto" },
            orbStyle = prefs.getString(KEY_ORB_STYLE, "silk_wave").orEmpty().ifBlank { "silk_wave" },
            aiCursorEnabled = prefs.getBoolean(KEY_AI_CURSOR_ENABLED, true),
            aiCursorSizeDp = prefs.getFloat(KEY_AI_CURSOR_SIZE_DP, 24f).coerceIn(14f, 42f),
            unlockAssistEnabled = prefs.getBoolean(KEY_UNLOCK_ASSIST_ENABLED, false),
            unlockMode = prefs.getString(KEY_UNLOCK_MODE, "pin").orEmpty().ifBlank { "pin" },
            unlockSecret = prefs.getString(KEY_UNLOCK_SECRET, "").orEmpty(),
            liveCallAudioMode = prefs.getBoolean(KEY_LIVE_CALL_AUDIO_MODE, true)
        )
    }

    fun save(settings: AuraSettings) {
        prefs.edit()
            .putString(KEY_API, settings.apiKey.trim())
            .putString(KEY_LIVE_MODEL, settings.liveModel.trim().ifBlank { DEFAULT_LIVE_MODEL })
            .putString(KEY_SWARM_MODEL, settings.swarmModel.trim().ifBlank { DEFAULT_SWARM_MODEL })
            .putString(KEY_FAST_SWARM_MODEL, settings.fastSwarmModel.trim().ifBlank { DEFAULT_FAST_SWARM_MODEL })
            .putBoolean(KEY_SMART_SPLIT, settings.smartModelSplit)
            .putString(KEY_VOICE, settings.voiceName.trim().ifBlank { "Orus" })
            .putBoolean(KEY_FALLBACK, settings.autoFallback)
            .putBoolean(KEY_FLOATING_ORB, settings.floatingOrbEnabled)
            .putString(KEY_USER_NAME, settings.userName.trim().ifBlank { "Tahir" })
            .putString(KEY_DIRECTIVE, settings.customDirective.trim())
            .putString(KEY_UPDATE_REPO, settings.updateRepo.trim())
            .putString(KEY_SOUL_ID, settings.soulId.trim().ifBlank { "tactical_ultron" })
            .putString(KEY_MOOD_ID, settings.moodId.trim().ifBlank { "focused" })
            .putBoolean(KEY_DYNAMIC_EMOTION, settings.dynamicEmotionEnabled)
            .putString(KEY_SOS_NAME, settings.sosContactName.trim())
            .putString(KEY_SOS_NUMBER, settings.sosContactNumber.trim())
            .putString(KEY_OPERATION_MODE, settings.operationMode.trim().ifBlank { "mobile" })
            .putString(KEY_FIREBASE_URL, settings.firebaseDbUrl.trim())
            .putString(KEY_PC_PAIR_CODE, settings.pcPairCode.trim().ifBlank { "AURA-PC-01" })
            .putString(KEY_FIREBASE_AUTH, settings.firebaseAuthToken.trim())
            .putBoolean(KEY_BRAIN_SYNC, settings.brainCloudSyncEnabled)
            .putString(KEY_BRAIN_URL, settings.brainFirebaseUrl.trim())
            .putString(KEY_BRAIN_TOKEN, settings.brainFirebaseToken.trim())
            .putBoolean(KEY_WAKE_WORD, settings.wakeWordEnabled)
            .putBoolean(KEY_WELLNESS_GUARD, settings.wellnessGuardianEnabled)
            .putInt(KEY_WELLNESS_LIMIT, settings.wellnessLimitMinutes)
            .putBoolean(KEY_AUTO_ANNOUNCE_NOTIF, settings.autoAnnounceNotifications)
            .putBoolean(KEY_CONSCIOUSNESS_MODE, settings.consciousnessModeEnabled)
            .putString(KEY_PREFERRED_LANG, settings.preferredLanguage.trim().ifBlank { "Bengali" })
            .putString(KEY_BACKUP_API_KEYS, settings.backupApiKeys.trim())
            .putString(KEY_WORKSPACE_URL, settings.workspaceBridgeUrl.trim())
            .putString(KEY_WORKSPACE_TOKEN, settings.workspaceBridgeToken.trim())
            .putString(KEY_CREATOR_NICHE, settings.creatorNiche.trim().ifBlank { "AI & Tech" })
            .putBoolean(KEY_STRICT_DRIVE_MEMORY, settings.strictDriveMemoryOnly)
            .putString(KEY_VOICE_FILTER, settings.voiceFilter.trim().ifBlank { "natural" })
            .putString(KEY_DIRECT_DRIVE_CLIENT_ID, settings.directDriveOAuthClientId.trim())
            .putString(KEY_DIRECT_DRIVE_CLIENT_SECRET, settings.directDriveOAuthClientSecret.trim())
            .putBoolean(KEY_OWNER_VOICE_LOCK, settings.ownerVoiceLockEnabled)
            .putBoolean(KEY_OWNER_VOICE_STRICT, settings.ownerVoiceStrictMode)
            .putString(KEY_UPDATE_RELEASE_TOKEN, settings.updateReleaseToken.trim())
            .putString(KEY_AVATAR_VISUAL_MODE, settings.avatarVisualMode.trim().ifBlank { "auto" })
            .putString(KEY_ORB_STYLE, settings.orbStyle.trim().ifBlank { "pulse_reactor" })
            .putBoolean(KEY_AI_CURSOR_ENABLED, settings.aiCursorEnabled)
            .putFloat(KEY_AI_CURSOR_SIZE_DP, settings.aiCursorSizeDp.coerceIn(14f, 42f))
            .putBoolean(KEY_UNLOCK_ASSIST_ENABLED, settings.unlockAssistEnabled)
            .putString(KEY_UNLOCK_MODE, settings.unlockMode.trim().lowercase().ifBlank { "pin" })
            .putString(KEY_UNLOCK_SECRET, settings.unlockSecret.filter { it.isDigit() }.take(12))
            .putBoolean(KEY_LIVE_CALL_AUDIO_MODE, settings.liveCallAudioMode)
            .apply()
    }

    fun getInstalledBuildStamp(): String = prefs.getString(KEY_INSTALLED_STAMP, "").orEmpty()

    fun setInstalledBuildStamp(stamp: String) {
        prefs.edit().putString(KEY_INSTALLED_STAMP, stamp).apply()
    }

    fun getLastInteractionMs(): Long = prefs.getLong(KEY_LAST_INTERACTION_MS, 0L)

    fun markInteractionNow() {
        prefs.edit().putLong(KEY_LAST_INTERACTION_MS, System.currentTimeMillis()).apply()
    }

    fun getLastHandoffNote(): String = prefs.getString(KEY_LAST_HANDOFF_NOTE, "").orEmpty()

    fun setLastHandoffNote(note: String) {
        prefs.edit().putString(KEY_LAST_HANDOFF_NOTE, note).apply()
    }

    fun recordTalkDurationSeconds(seconds: Long) {
        if (seconds <= 0L) return
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val prevDay = prefs.getString(KEY_TALK_DAY_KEY, "").orEmpty()
        val prevSec = if (prevDay == today) prefs.getLong(KEY_TALK_SECONDS_TODAY, 0L) else 0L
        prefs.edit()
            .putString(KEY_TALK_DAY_KEY, today)
            .putLong(KEY_TALK_SECONDS_TODAY, prevSec + seconds)
            .apply()
    }

    fun getTodayTalkMinutes(): Long {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val prevDay = prefs.getString(KEY_TALK_DAY_KEY, "").orEmpty()
        val sec = if (prevDay == today) prefs.getLong(KEY_TALK_SECONDS_TODAY, 0L) else 0L
        return sec / 60L
    }
}
