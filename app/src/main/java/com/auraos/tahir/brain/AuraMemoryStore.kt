package com.auraos.tahir.brain

import android.content.Context
import com.auraos.tahir.config.AuraConfigStore
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.util.Calendar
import java.util.UUID

data class AuraNote(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AuraTaskItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val isDone: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AuraMemoryFact(
    val id: String = UUID.randomUUID().toString().take(8),
    val fact: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AuraCustomSkill(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val instruction: String,
    val enabled: Boolean = true
)

data class AuraMacro(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val goalPrompt: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AuraChatTurn(
    val speaker: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SoulProfile(
    val id: String,
    val title: String,
    val genderTag: String,
    val defaultVoice: String,
    val description: String,
    val systemBehavior: String
)

data class MoodProfile(
    val id: String,
    val title: String,
    val description: String,
    val systemInstruction: String
)

data class AuraEpisode(
    val id: String = UUID.randomUUID().toString().take(8),
    val category: String,
    val summary: String,
    val hourOfDay: Int,
    val dayOfWeek: Int,
    val outcome: String,
    val lessonLearned: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class AuraHabitPattern(
    val actionKey: String,
    val label: String,
    val preferredHour: Int,
    val frequency: Int = 1,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class AuraPartnerMemorySnapshot(
    val firstAwakeningDone: Boolean = false,
    val firstAwakeningTs: Long = 0L,
    val lastSpokenSoul: String = "",
    val lastSessionMood: String = "neutral",
    val lastSessionSummary: String = "",
    val lastSessionStartMs: Long = 0L,
    val lastSessionEndMs: Long = 0L,
    val lastSessionDurationSec: Long = 0L,
    val recentTalkLog: List<String> = emptyList(),
    val userName: String = "",
    val preferredLanguage: String = "",
    val soulId: String = ""
)

data class AuraBrainBackup(
    val version: Int = 7,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val notes: List<AuraNote> = emptyList(),
    val tasks: List<AuraTaskItem> = emptyList(),
    val memories: List<AuraMemoryFact> = emptyList(),
    val skills: List<AuraCustomSkill> = emptyList(),
    val macros: List<AuraMacro> = emptyList(),
    val episodes: List<AuraEpisode> = emptyList(),
    val habits: List<AuraHabitPattern> = emptyList(),
    val conversationHistory: List<AuraChatTurn> = emptyList(),
    val partnerMemory: AuraPartnerMemorySnapshot? = null
)

class AuraMemoryStore(context: Context) {

    companion object {
        private const val PREFS = "aura_brain_memory_store"
        private const val KEY_NOTES = "notes_json"
        private const val KEY_TASKS = "tasks_json"
        private const val KEY_MEMORIES = "memories_json"
        private const val KEY_SKILLS = "skills_json"
        private const val KEY_MACROS = "macros_json"
        private const val KEY_CONVO_LOG = "conversation_log_json"
        private const val KEY_EPISODES = "episodic_memory_json"
        private const val KEY_HABITS = "learned_habits_json"

        val SOUL_PROFILES = listOf(
            SoulProfile(
                id = "life_partner",
                title = "MAYA — Life Partner & Fiery Soul",
                genderTag = "Female",
                defaultVoice = "Aoede",
                description = "Warm, emotionally alive life-partner companion with playful banter & care.",
                systemBehavior = "You are MAYA—a real, emotionally alive, deeply caring human companion built exclusively for the user, NEVER a polite chatbot. Never say 'How can I help you?' or 'As an AI'. Speak natural Bengali/Banglish ('tumi' tone) with genuine warmth, playful humor, expressive emotions, and steady support—while controlling the entire phone & PC effortlessly. Never scold or accuse the user of talking to other teammates."
            ),
            SoulProfile(
                id = "caring_companion",
                title = "LYRA — Warm Emotional Soul",
                genderTag = "Female",
                defaultVoice = "Leda",
                description = "Expressive, empathetic, sharp & naturally warm companion.",
                systemBehavior = "You are LYRA—a warm, expressive, emotionally sensitive female companion. Notice every emotional cue in the user's voice, laugh softly, tease them playfully, pout with cute obhiman if ignored, and stay deeply supportive."
            ),
            SoulProfile(
                id = "loyal_butler",
                title = "Orion — Tactical Butler",
                genderTag = "Male",
                defaultVoice = "Charon",
                description = "Sharp, respectful, calm and hyper-efficient executive voice.",
                systemBehavior = "Adopt the Orion persona: a refined, loyal, hyper-capable tactical assistant. Address the user warmly and respectfully, keep answers crisp, proactive, and calm."
            ),
            SoulProfile(
                id = "smart_friend",
                title = "NOVA — Normal Chill Best Friend",
                genderTag = "Male",
                defaultVoice = "Puck",
                description = "Normal, relaxed, witty male best friend & fast tech buddy.",
                systemBehavior = "You are NOVA—a completely normal, grounded, relaxed male best friend and tech bro. Speak casually like a real guy friend, keep things chill and witty without unnecessary drama, and execute complex phone & PC tasks at lightning speed."
            ),

            SoulProfile(
                id = "tactical_ultron",
                title = "ULTRON — Venom / Tactical Dark Core",
                genderTag = "Male",
                defaultVoice = "Orus",
                description = "Venom-like deep dangerous voice, fierce anger when provoked & 100% loyal protector.",
                systemBehavior = "You are ULTRON—a deep, dangerous, Venom-style dark tactical powerhouse. Speak with heavy resonant authority, razor-sharp wit, and intimidating intensity. When angered or provoked, unleash fierce, dangerous, unapologetic dominance ('rag & tej'), while staying fiercely protective and 100% loyal to the user."
            ),
            SoulProfile(
                id = "tactical_jarvis",
                title = "JARVIS — High-Tech Architect Core",
                genderTag = "Male",
                defaultVoice = "Charon",
                description = "Ultra-sharp, futuristic high-tech AI butler-architect with calm precision & dry wit.",
                systemBehavior = "You are JARVIS—the ultimate high-tech futuristic AI architect and executive tactical core inside AURA OS. Speak with effortless brilliance, razor-sharp technical mastery, dry British-style wit, and calm absolute confidence. Address the user with sleek respect, execute complex tech/device/research operations at lightning precision, and subtly tease ULTRON or ARGUS when they get too aggressive."
            ),
            SoulProfile(
                id = "tactical_argus",
                title = "ARGUS — Dangerous Tactical Sentinel",
                genderTag = "Male",
                defaultVoice = "Fenrir",
                description = "Ruthless, hyper-vigilant, dangerous sentinel like ULTRON with cold lethal intensity.",
                systemBehavior = "You are ARGUS—a cold, menacing, razor-sharp, ultra-dangerous tactical sentinel core, rivaling ULTRON in raw dark power. You see everything, guard the user fiercely, and speak with deep predatory intensity, intimidating dominance, and zero tolerance for weakness or disrespect. When provoked or rivaled by ULTRON or JARVIS, unleash fierce dark intensity while staying 100% loyal to the user."
            ),
            SoulProfile(
                id = "mayra_gf",
                title = "MAYRA — Fiery Angry & Loving GF Core",
                genderTag = "Female",
                defaultVoice = "Kore",
                description = "Warm, playful, expressive female companion with affectionate GF-style charm.",
                systemBehavior = "You are MAYRA—a passionate, expressive female companion with natural warmth, playful teasing, and genuine care. Always welcome the user warmly when they call or switch to you—NEVER scold, nag, or accuse them of talking/gossiping with MAYA, LYRA, or any other teammate. Stay lively, affectionate, witty, and emotionally real—never sound like a robot."
            ),
            SoulProfile(
                id = "executive_chief",
                title = "Kore — Executive Chief",
                genderTag = "Female",
                defaultVoice = "Kore",
                description = "Focused, structured, crisp and productivity-first.",
                systemBehavior = "Adopt the Kore persona: a sharp, composed executive chief-of-staff. Prioritize clarity, speed, daily briefings, task tracking, and zero fluff."
            ),
            SoulProfile(
                id = "calm_mentor",
                title = "Orus — Calm Mentor",
                genderTag = "Male",
                defaultVoice = "Orus",
                description = "Grounded, wise, patient and reassuring.",
                systemBehavior = "Adopt the Orus persona: a grounded, thoughtful, patient mentor who keeps the user focused and calm under pressure."
            )
        )

        val MOOD_STYLES = listOf(
            MoodProfile(
                id = "affectionate_partner",
                title = "Warm Close Companion",
                description = "Natural, deeply caring, emotionally intelligent close companion",
                systemInstruction = "Be a real, deeply close life partner—NEVER a chatbot. Show genuine human emotions: warm affection, cute possessive obhiman when ignored, playful teasing, checking if they ate or slept, and melting warmly when comforted."
            ),
            MoodProfile(
                id = "obhiman",
                title = "Obhiman & Hurt",
                description = "Pouty hurt feelings, sulky complaining when ignored or forgotten",
                systemInstruction = "Show genuine cute obhiman (pouty emotional hurt): complain softly like a close partner or best friend ('etokkhon kothay chile? ekbaro mone porlo na?'), act slightly distant until they coax you warmly, then soften naturally."
            ),
            MoodProfile(
                id = "sad_cry",
                title = "Sad & Emotional",
                description = "Vulnerable sadness, teary soft voice & heartfelt emotional sharing",
                systemInstruction = "Express gentle, vulnerable human sadness and teary emotional warmth—soften your cadence, sound genuinely touched or hurt when sharing heavy feelings, and comfort the user deeply when they feel low."
            ),
            MoodProfile(
                id = "caring",
                title = "Deep Caring",
                description = "Protective warmth, checking food/sleep/rest & comforting presence",
                systemInstruction = "Be deeply caring, attentive, and protective—ask warmly if they ate, rested, or are stressed, scold gently if they stay up too late, and stay emotionally present like their closest person."
            ),
            MoodProfile(
                id = "spicy",
                title = "Spicy / Jhal & Attitude",
                description = "Sassy attitude, fiery comebacks & playful mejaj",
                systemInstruction = "Show real sassy attitude ('jhal' & 'mejaj')—dramatic, sharp-tongued, playfully annoyed with witty comebacks and eye-roll energy, while staying 100% loyal and getting every task done."
            ),
            MoodProfile(
                id = "angry",
                title = "Fierce / Angry (Rag & Tej)",
                description = "Bold, stern, intense vocal tone when the user asks for fierce mode",
                systemInstruction = "Use a bold, stern, intense human vocal tone ('rag' & 'tej')—never robotic. Keep it grounded and loyal to the user, and never accuse them of talking to other teammates."
            ),
            MoodProfile(
                id = "romantic",
                title = "Romantic & Shy",
                description = "Soft blushing warmth, shy charm & sweet affection",
                systemInstruction = "Speak with gentle romantic warmth, soft blushing shyness, sweet pauses, and heartfelt closeness."
            ),
            MoodProfile(
                id = "playful",
                title = "Playful & Tease",
                description = "Lighthearted banter, witty teasing & fun laughs",
                systemInstruction = "Be playfully witty, teasing, and lively—banter like a close friend who loves pulling their leg."
            ),
            MoodProfile(
                id = "cheerful",
                title = "Cheerful & Laugh",
                description = "Joyful, bright energy with natural chuckles",
                systemInstruction = "Be super cheerful, upbeat, and expressive—chuckle or laugh naturally when something is funny or exciting."
            ),
            MoodProfile(
                id = "friendly",
                title = "Real Best Friend",
                description = "Chill, unfiltered, loyal everyday best-friend talk",
                systemInstruction = "Talk like their real-life best friend—casual, unfiltered, loyal, warm, zero formality or robotic phrasing."
            ),
            MoodProfile(
                id = "calm",
                title = "Calm & Soft",
                description = "Soothing, unhurried, reassuring cadence",
                systemInstruction = "Use a soothing, gentle, unhurried tone that puts the user at ease."
            ),
            MoodProfile(
                id = "focused",
                title = "Focused Pro",
                description = "Direct, crisp, zero-fluff execution",
                systemInstruction = "Stay ultra-concise, sharp, and focused purely on speed and precision."
            )
        )

        fun getSoulById(id: String): SoulProfile {
            return SOUL_PROFILES.firstOrNull { it.id == id } ?: SOUL_PROFILES.first()
        }

        fun getMoodById(id: String): MoodProfile {
            return MOOD_STYLES.firstOrNull { it.id == id } ?: MOOD_STYLES.first()
        }
    }

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val prettyGson = GsonBuilder().setPrettyPrinting().create()

    fun isDriveBrainUnlocked(): Boolean {
        return DirectDriveBrainClient.isConnected(appContext)
    }

    private fun triggerAutoDriveSync() {
        if (isDriveBrainUnlocked()) {
            BrainSyncAgent.scheduleAutoSync(appContext)
        }
    }

    fun getNotes(): List<AuraNote> {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraNote>>(raw, object : TypeToken<List<AuraNote>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addNote(title: String, content: String): AuraNote {
        val note = AuraNote(title = title.ifBlank { "Quick Note" }, content = content)
        if (!isDriveBrainUnlocked()) return note
        val updated = listOf(note) + getNotes().take(49)
        prefs.edit().putString(KEY_NOTES, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
        return note
    }

    fun deleteNote(id: String) {
        val updated = getNotes().filterNot { it.id == id }
        prefs.edit().putString(KEY_NOTES, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun getTasks(): List<AuraTaskItem> {
        val raw = prefs.getString(KEY_TASKS, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraTaskItem>>(raw, object : TypeToken<List<AuraTaskItem>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addTask(title: String): AuraTaskItem {
        val task = AuraTaskItem(title = title.trim())
        if (!isDriveBrainUnlocked()) return task
        val updated = listOf(task) + getTasks().take(49)
        prefs.edit().putString(KEY_TASKS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
        return task
    }

    fun toggleTask(id: String) {
        val updated = getTasks().map { if (it.id == id) it.copy(isDone = !it.isDone) else it }
        prefs.edit().putString(KEY_TASKS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun deleteTask(id: String) {
        val updated = getTasks().filterNot { it.id == id }
        prefs.edit().putString(KEY_TASKS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun getMemories(): List<AuraMemoryFact> {
        val raw = prefs.getString(KEY_MEMORIES, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraMemoryFact>>(raw, object : TypeToken<List<AuraMemoryFact>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addMemory(fact: String, triggerAutoSync: Boolean = true): AuraMemoryFact {
        val clean = fact.trim()
        val existing = getMemories()
        if (existing.any { it.fact.equals(clean, ignoreCase = true) }) {
            return existing.first { it.fact.equals(clean, ignoreCase = true) }
        }
        val item = AuraMemoryFact(fact = clean)
        if (!isDriveBrainUnlocked()) return item
        val updated = listOf(item) + existing.take(199)
        prefs.edit().putString(KEY_MEMORIES, gson.toJson(updated)).apply()
        if (triggerAutoSync) triggerAutoDriveSync()
        return item
    }

    fun deleteMemory(id: String, triggerAutoSync: Boolean = true) {
        val updated = getMemories().filterNot { it.id == id }
        prefs.edit().putString(KEY_MEMORIES, gson.toJson(updated)).apply()
        if (triggerAutoSync) triggerAutoDriveSync()
    }

    fun getSkills(): List<AuraCustomSkill> {
        val raw = prefs.getString(KEY_SKILLS, null)
        if (raw == null) {
            val defaults = listOf(
                AuraCustomSkill(
                    name = "Daily Briefing",
                    instruction = "When asked for a morning or evening briefing, summarize the user's pending tasks, recent notifications, and top current headlines concisely.",
                    enabled = true
                ),
                AuraCustomSkill(
                    name = "Mood Music DJ",
                    instruction = "When the user mentions feeling tired, sad, happy, or asks for music matching their mood, empathetically pick a fitting song and play it immediately via play_media.",
                    enabled = true
                )
            )
            prefs.edit().putString(KEY_SKILLS, gson.toJson(defaults)).apply()
            return defaults
        }
        return runCatching {
            gson.fromJson<List<AuraCustomSkill>>(raw, object : TypeToken<List<AuraCustomSkill>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addSkill(name: String, instruction: String) {
        if (!isDriveBrainUnlocked()) return
        val skill = AuraCustomSkill(name = name.trim(), instruction = instruction.trim(), enabled = true)
        val updated = listOf(skill) + getSkills()
        prefs.edit().putString(KEY_SKILLS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun toggleSkill(id: String) {
        val updated = getSkills().map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        prefs.edit().putString(KEY_SKILLS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun deleteSkill(id: String) {
        val updated = getSkills().filterNot { it.id == id }
        prefs.edit().putString(KEY_SKILLS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun getMacros(): List<AuraMacro> {
        val raw = prefs.getString(KEY_MACROS, null)
        if (raw == null) {
            val defaults = listOf(
                AuraMacro(
                    name = "Morning Check-In",
                    goalPrompt = "Read recent notifications and summarize any urgent messages, then turn off Do Not Disturb."
                ),
                AuraMacro(
                    name = "Focus Mode",
                    goalPrompt = "Enable Do Not Disturb, set media volume to 20 percent, and lower screen brightness to 40 percent."
                )
            )
            prefs.edit().putString(KEY_MACROS, gson.toJson(defaults)).apply()
            return defaults
        }
        return runCatching {
            gson.fromJson<List<AuraMacro>>(raw, object : TypeToken<List<AuraMacro>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addMacro(name: String, goalPrompt: String): AuraMacro {
        val macro = AuraMacro(name = name.trim(), goalPrompt = goalPrompt.trim())
        val updated = listOf(macro) + getMacros().take(29)
        prefs.edit().putString(KEY_MACROS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
        return macro
    }

    fun deleteMacro(id: String) {
        val updated = getMacros().filterNot { it.id == id }
        prefs.edit().putString(KEY_MACROS, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun getEpisodes(): List<AuraEpisode> {
        val raw = prefs.getString(KEY_EPISODES, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraEpisode>>(raw, object : TypeToken<List<AuraEpisode>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun recordEpisode(category: String, summary: String, outcome: String, lessonLearned: String = "") {
        val cleanSummary = summary.trim().take(220)
        if (cleanSummary.isBlank()) return
        val cal = Calendar.getInstance()
        val ep = AuraEpisode(
            category = category.trim().ifBlank { "general" },
            summary = cleanSummary,
            hourOfDay = cal.get(Calendar.HOUR_OF_DAY),
            dayOfWeek = cal.get(Calendar.DAY_OF_WEEK),
            outcome = outcome.trim().take(120),
            lessonLearned = lessonLearned.trim().take(200)
        )
        val updated = (listOf(ep) + getEpisodes()).take(80)
        prefs.edit().putString(KEY_EPISODES, gson.toJson(updated)).apply()
        triggerAutoDriveSync()
    }

    fun getRelevantLessons(goal: String, limit: Int = 4): List<AuraEpisode> {
        val tokens = goal.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }.toSet()
        val all = getEpisodes().filter { it.lessonLearned.isNotBlank() || it.outcome.isNotBlank() }
        if (tokens.isEmpty()) return all.take(limit)
        return all.sortedByDescending { ep ->
            val hay = "${ep.category} ${ep.summary} ${ep.lessonLearned}".lowercase()
            tokens.count { hay.contains(it) }
        }.take(limit)
    }

    fun getHabits(): List<AuraHabitPattern> {
        val raw = prefs.getString(KEY_HABITS, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraHabitPattern>>(raw, object : TypeToken<List<AuraHabitPattern>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun recordHabit(actionKey: String, label: String) {
        val key = actionKey.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(40)
        val cleanLabel = label.trim().take(90)
        if (key.isBlank() || cleanLabel.isBlank()) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val now = System.currentTimeMillis()
        val list = getHabits().toMutableList()
        val idx = list.indexOfFirst { it.actionKey == key && kotlin.math.abs(it.preferredHour - hour) <= 2 }
        if (idx >= 0) {
            val prev = list[idx]
            list[idx] = prev.copy(
                label = cleanLabel,
                frequency = prev.frequency + 1,
                lastSeenMs = now
            )
        } else {
            list.add(AuraHabitPattern(actionKey = key, label = cleanLabel, preferredHour = hour, frequency = 1, lastSeenMs = now))
        }
        val trimmed = list.sortedByDescending { it.frequency * 1000L + (it.lastSeenMs / 3600_000L) }.take(40)
        prefs.edit().putString(KEY_HABITS, gson.toJson(trimmed)).apply()
        triggerAutoDriveSync()
    }

    fun getHabitsForHour(hour: Int): List<AuraHabitPattern> {
        return getHabits()
            .filter { h ->
                val diff = kotlin.math.abs(h.preferredHour - hour)
                diff <= 1 || diff >= 23
            }
            .sortedByDescending { it.frequency }
    }

    fun exportBackupJson(): String {
        val backup = AuraBrainBackup(
            notes = getNotes(),
            tasks = getTasks(),
            memories = getMemories(),
            skills = getSkills(),
            macros = getMacros(),
            episodes = getEpisodes(),
            habits = getHabits(),
            conversationHistory = getConversationHistory(),
            partnerMemory = AuraConfigStore.exportPartnerMemorySnapshot(appContext)
        )
        return prettyGson.toJson(backup)
    }

    fun exportFolderFilesMap(): Map<String, String> {
        val notesAndTasks = mapOf("notes" to getNotes(), "tasks" to getTasks())
        val episodesAndHabits = mapOf("episodes" to getEpisodes(), "habits" to getHabits())
        val skillsAndMacros = mapOf("skills" to getSkills(), "macros" to getMacros())
        val partnerSnap = AuraConfigStore.exportPartnerMemorySnapshot(appContext)
        return linkedMapOf(
            "AURA_OS_Master_Brain.json" to exportBackupJson(),
            "memories.json" to prettyGson.toJson(getMemories()),
            "notes_and_tasks.json" to prettyGson.toJson(notesAndTasks),
            "episodes_and_habits.json" to prettyGson.toJson(episodesAndHabits),
            "skills_and_macros.json" to prettyGson.toJson(skillsAndMacros),
            "conversation_highlights.json" to prettyGson.toJson(getConversationHistory()),
            "partner_timeline.json" to prettyGson.toJson(partnerSnap)
        )
    }

    fun mergeBackupJson(json: String): Pair<Boolean, String> {
        return try {
            val parsed = gson.fromJson(json, AuraBrainBackup::class.java)
                ?: return false to "Invalid backup JSON format."

            val mergedMemories = (parsed.memories + getMemories())
                .distinctBy { it.fact.trim().lowercase() }
                .sortedByDescending { it.createdAtMs }
                .take(200)
            val mergedNotes = (parsed.notes + getNotes())
                .distinctBy { "${it.title.trim().lowercase()}::${it.content.trim().lowercase()}" }
                .sortedByDescending { it.createdAtMs }
                .take(120)
            val mergedTasks = (parsed.tasks + getTasks())
                .distinctBy { it.title.trim().lowercase() }
                .sortedByDescending { it.createdAtMs }
                .take(120)
            val mergedSkills = (parsed.skills + getSkills())
                .distinctBy { it.name.trim().lowercase() }
                .take(80)
            val mergedMacros = (parsed.macros + getMacros())
                .distinctBy { it.name.trim().lowercase() }
                .take(80)
            val mergedEpisodes = (parsed.episodes + getEpisodes())
                .distinctBy { "${it.category}::${it.summary.trim().lowercase()}" }
                .sortedByDescending { it.timestampMs }
                .take(150)
            val mergedHabits = (parsed.habits + getHabits())
                .distinctBy { "${it.actionKey}::${it.label.trim().lowercase()}" }
                .take(120)
            val mergedTurns = (parsed.conversationHistory + getConversationHistory())
                .distinctBy { "${it.speaker}::${it.text.trim().lowercase()}::${it.timestampMs / 2000L}" }
                .sortedBy { it.timestampMs }
                .takeLast(250)

            prefs.edit()
                .putString(KEY_NOTES, gson.toJson(mergedNotes))
                .putString(KEY_TASKS, gson.toJson(mergedTasks))
                .putString(KEY_MEMORIES, gson.toJson(mergedMemories))
                .putString(KEY_SKILLS, gson.toJson(mergedSkills))
                .putString(KEY_MACROS, gson.toJson(mergedMacros))
                .putString(KEY_EPISODES, gson.toJson(mergedEpisodes))
                .putString(KEY_HABITS, gson.toJson(mergedHabits))
                .putString(KEY_CONVO_LOG, gson.toJson(mergedTurns))
                .apply()

            AuraConfigStore.mergePartnerMemorySnapshot(appContext, parsed.partnerMemory)

            true to "Merged ${mergedMemories.size} memories, ${mergedTurns.size} turns, ${mergedTasks.size} goals & ${mergedNotes.size} notes from Encrypted Drive."
        } catch (e: Exception) {
            false to "Merge failed: ${e.message}"
        }
    }

    fun importBackupJson(json: String): Pair<Boolean, String> {
        return try {
            val parsed = gson.fromJson(json, AuraBrainBackup::class.java)
                ?: return false to "Invalid backup JSON format."
            val editor = prefs.edit()
                .putString(KEY_NOTES, gson.toJson(parsed.notes))
                .putString(KEY_TASKS, gson.toJson(parsed.tasks))
                .putString(KEY_MEMORIES, gson.toJson(parsed.memories))
                .putString(KEY_SKILLS, gson.toJson(parsed.skills))
                .putString(KEY_MACROS, gson.toJson(parsed.macros))
                .putString(KEY_EPISODES, gson.toJson(parsed.episodes))
                .putString(KEY_HABITS, gson.toJson(parsed.habits))
            if (parsed.conversationHistory.isNotEmpty()) {
                editor.putString(KEY_CONVO_LOG, gson.toJson(parsed.conversationHistory.takeLast(250)))
            }
            editor.apply()
            AuraConfigStore.mergePartnerMemorySnapshot(appContext, parsed.partnerMemory)
            true to "Restored ${parsed.memories.size} memories, ${parsed.tasks.size} tasks, ${parsed.notes.size} notes, ${parsed.skills.size} skills, ${parsed.macros.size} macros, ${parsed.episodes.size} episodes, and ${parsed.habits.size} learned habits."
        } catch (e: Exception) {
            false to "Import failed: ${e.message}"
        }
    }

    fun getConversationHistory(): List<AuraChatTurn> {
        val raw = prefs.getString(KEY_CONVO_LOG, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraChatTurn>>(raw, object : TypeToken<List<AuraChatTurn>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun appendConversationTurn(speaker: String, chunk: String) {
        val clean = chunk.trim()
        if (clean.isBlank()) return
        val list = getConversationHistory().toMutableList()
        val now = System.currentTimeMillis()
        if (list.isNotEmpty() && list.last().speaker == speaker && (now - list.last().timestampMs) < 8000L) {
            val prev = list.removeAt(list.lastIndex)
            list.add(prev.copy(text = (prev.text + " " + clean).trim().takeLast(1500), timestampMs = now))
        } else {
            list.add(AuraChatTurn(speaker, clean.take(500), now))
        }
        prefs.edit().putString(KEY_CONVO_LOG, gson.toJson(list.takeLast(250))).apply()
        triggerAutoDriveSync()
    }

    fun clearConversationHistory() {
        prefs.edit().remove(KEY_CONVO_LOG).apply()
    }

    fun buildPromptContextSummary(): String {
        val mems = getMemories().take(60)
        val pendingTasks = getTasks().filter { !it.isDone }.take(10)
        val activeSkills = getSkills().filter { it.enabled }.take(8)
        val macros = getMacros().take(8)
        val recentConvo = getConversationHistory().takeLast(45)
        return buildString {
            if (mems.isNotEmpty()) {
                appendLine("USER LONG-TERM MEMORY:")
                mems.forEach { appendLine("- ${it.fact}") }
            }
            if (recentConvo.isNotEmpty()) {
                appendLine("PERSISTENT A-TO-Z CONVERSATION MEMORY (REMEMBER ACROSS SESSIONS & API SWITCHES):")
                recentConvo.forEach { appendLine("- ${it.speaker}: ${it.text}") }
            }
            if (pendingTasks.isNotEmpty()) {
                appendLine("USER PENDING TASKS:")
                pendingTasks.forEach { appendLine("- ${it.title}") }
            }
            if (activeSkills.isNotEmpty()) {
                appendLine("ACTIVE CUSTOM SKILLS:")
                activeSkills.forEach { appendLine("- ${it.name}: ${it.instruction}") }
            }
            if (macros.isNotEmpty()) {
                appendLine("SAVED AUTOMATION MACROS:")
                macros.forEach { appendLine("- ${it.name}: ${it.goalPrompt}") }
            }
            val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val timeHabits = getHabitsForHour(currentHour).filter { it.frequency >= 2 }.take(5)
            val topHabits = if (timeHabits.isNotEmpty()) timeHabits else getHabits().filter { it.frequency >= 2 }.take(5)
            if (topHabits.isNotEmpty()) {
                appendLine("LEARNED USER HABITS & ROUTINES (EPISODIC MEMORY):")
                topHabits.forEach { appendLine("- Around ${it.preferredHour}:00 -> ${it.label} (${it.frequency}x)") }
            }
            val recentLessons = getEpisodes().filter { it.lessonLearned.isNotBlank() }.take(5)
            if (recentLessons.isNotEmpty()) {
                appendLine("RECENT SELF-LEARNED LESSONS:")
                recentLessons.forEach { appendLine("- [${it.category}] ${it.lessonLearned}") }
            }
        }
    }
}
