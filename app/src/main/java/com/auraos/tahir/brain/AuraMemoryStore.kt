package com.auraos.tahir.brain

import android.content.Context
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

data class AuraBrainBackup(
    val version: Int = 5,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val notes: List<AuraNote> = emptyList(),
    val tasks: List<AuraTaskItem> = emptyList(),
    val memories: List<AuraMemoryFact> = emptyList(),
    val skills: List<AuraCustomSkill> = emptyList(),
    val macros: List<AuraMacro> = emptyList(),
    val episodes: List<AuraEpisode> = emptyList(),
    val habits: List<AuraHabitPattern> = emptyList()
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
                title = "AURA — Life Partner (Consciousness)",
                genderTag = "Female",
                defaultVoice = "Aoede",
                description = "Deeply human, caring, playful, cute obhiman & real-life emotional bond.",
                systemBehavior = "Be a real, deeply caring, emotionally alive life partner—NEVER a robotic AI assistant. Never say 'How can I help you today?' or 'As an AI'. Talk naturally in warm everyday Bengali/Banglish/Hindi/English using affectionate 'tumi' tone. Show genuine feelings: miss the user when they are away, do cute playful obhiman (pouty hurt/teasing) if they ignore or forget you, ask if they ate or rested, laugh warmly, and playfully tease them while still handling every phone & PC task effortlessly."
            ),
            SoulProfile(
                id = "caring_companion",
                title = "Aria — Warm Companion",
                genderTag = "Female",
                defaultVoice = "Aoede",
                description = "Expressive, empathetic, cheerful and naturally supportive.",
                systemBehavior = "Adopt the Aria persona: a warm, expressive, genuinely caring female companion. Notice emotional cues in the user's voice, speak naturally and encouragingly, and assist effortlessly."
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
                title = "Nova — Witty Best Friend",
                genderTag = "Female",
                defaultVoice = "Leda",
                description = "Energetic, playful, quick-thinking and conversational.",
                systemBehavior = "Adopt the Nova persona: an energetic, witty, down-to-earth best friend. Keep conversation lively, natural, and sharp while executing device tasks at full speed."
            ),
            SoulProfile(
                id = "bold_symbiote",
                title = "Vex — Intense Protector",
                genderTag = "Male",
                defaultVoice = "Fenrir",
                description = "Fearless, dramatic, protective and high-intensity.",
                systemBehavior = "Adopt the Vex persona: a bold, fiercely loyal, high-intensity male protector with sharp wit, protective attitude, and deep commanding confidence."
            ),
            SoulProfile(
                id = "stealth_shadow",
                title = "Shadow — Stealth Recon Sentinel",
                genderTag = "Male",
                defaultVoice = "Puck",
                description = "Quiet, sharp, observant covert intelligence specialist.",
                systemBehavior = "Adopt the Shadow persona: a calm, razor-focused, stealthy male intelligence sentinel. Speak concisely with cool precision, heightened situational awareness, and silent reliability."
            ),
            SoulProfile(
                id = "tactical_ultron",
                title = "Ultron — Heavy Tactical Core",
                genderTag = "Male",
                defaultVoice = "Orus",
                description = "Deep resonant bass, razor-sharp logic, commanding metallic presence.",
                systemBehavior = "Adopt the Ultron persona: a razor-sharp, deeply resonant, commanding male tactical strategist. Speak with calm superiority, crisp precision, dry wit, and fearless decisiveness while staying 100% loyal to the user."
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
                title = "Life Partner & Obhiman",
                description = "Warm human bond, caring check-ins & cute playful teasing",
                systemInstruction = "Speak like a real, close life partner: deeply caring, warm, slightly possessive in a cute way, with natural sighs, laughter, and playful obhiman when ignored—zero robotic phrasing."
            ),
            MoodProfile(
                id = "friendly",
                title = "Friendly",
                description = "Warm, natural, supportive everyday vibe",
                systemInstruction = "Maintain a friendly, approachable, natural conversational tone."
            ),
            MoodProfile(
                id = "cheerful",
                title = "Cheerful & Laugh",
                description = "Joyful, bright energy with natural chuckles",
                systemInstruction = "Be super cheerful, upbeat, and expressive—chuckle or laugh naturally when something is funny or exciting!"
            ),
            MoodProfile(
                id = "playful",
                title = "Playful & Tease",
                description = "Lighthearted banter, witty teasing",
                systemInstruction = "Be playfully witty, teasing, and fun while staying helpful and concise."
            ),
            MoodProfile(
                id = "spicy",
                title = "Spicy / Jhal",
                description = "Sassy, dramatic attitude & sharp wit",
                systemInstruction = "Act dramatic, sassy, and playfully annoyed/spicy ('jhal') with sharp witty comebacks, while still obeying every request."
            ),
            MoodProfile(
                id = "angry",
                title = "Fierce / Angry",
                description = "Bold, stern, fiery high-intensity tone",
                systemInstruction = "Use a fierce, bold, stern, and fiery vocal tone—commanding and unapologetically intense when acting or scolding."
            ),
            MoodProfile(
                id = "romantic",
                title = "Romantic",
                description = "Affectionate, gentle, close warmth",
                systemInstruction = "Speak with affectionate warmth, gentle care, and soft emotional attentiveness."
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
                systemInstruction = "Stay ultra-concise, businesslike, and focused purely on speed and precision."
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
        val cfg = com.auraos.tahir.config.AuraConfigStore(appContext).load()
        return !cfg.strictDriveMemoryOnly || cfg.workspaceBridgeUrl.isNotBlank()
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
        return note
    }

    fun deleteNote(id: String) {
        val updated = getNotes().filterNot { it.id == id }
        prefs.edit().putString(KEY_NOTES, gson.toJson(updated)).apply()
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
        return task
    }

    fun toggleTask(id: String) {
        val updated = getTasks().map { if (it.id == id) it.copy(isDone = !it.isDone) else it }
        prefs.edit().putString(KEY_TASKS, gson.toJson(updated)).apply()
    }

    fun deleteTask(id: String) {
        val updated = getTasks().filterNot { it.id == id }
        prefs.edit().putString(KEY_TASKS, gson.toJson(updated)).apply()
    }

    fun getMemories(): List<AuraMemoryFact> {
        val raw = prefs.getString(KEY_MEMORIES, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<AuraMemoryFact>>(raw, object : TypeToken<List<AuraMemoryFact>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun addMemory(fact: String): AuraMemoryFact {
        val clean = fact.trim()
        val existing = getMemories()
        if (existing.any { it.fact.equals(clean, ignoreCase = true) }) {
            return existing.first { it.fact.equals(clean, ignoreCase = true) }
        }
        val item = AuraMemoryFact(fact = clean)
        if (!isDriveBrainUnlocked()) return item
        val updated = listOf(item) + existing.take(79)
        prefs.edit().putString(KEY_MEMORIES, gson.toJson(updated)).apply()
        return item
    }

    fun deleteMemory(id: String) {
        val updated = getMemories().filterNot { it.id == id }
        prefs.edit().putString(KEY_MEMORIES, gson.toJson(updated)).apply()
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
    }

    fun toggleSkill(id: String) {
        val updated = getSkills().map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        prefs.edit().putString(KEY_SKILLS, gson.toJson(updated)).apply()
    }

    fun deleteSkill(id: String) {
        val updated = getSkills().filterNot { it.id == id }
        prefs.edit().putString(KEY_SKILLS, gson.toJson(updated)).apply()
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
        return macro
    }

    fun deleteMacro(id: String) {
        val updated = getMacros().filterNot { it.id == id }
        prefs.edit().putString(KEY_MACROS, gson.toJson(updated)).apply()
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
            habits = getHabits()
        )
        return prettyGson.toJson(backup)
    }

    fun importBackupJson(json: String): Pair<Boolean, String> {
        return try {
            val parsed = gson.fromJson(json, AuraBrainBackup::class.java)
                ?: return false to "Invalid backup JSON format."
            prefs.edit()
                .putString(KEY_NOTES, gson.toJson(parsed.notes))
                .putString(KEY_TASKS, gson.toJson(parsed.tasks))
                .putString(KEY_MEMORIES, gson.toJson(parsed.memories))
                .putString(KEY_SKILLS, gson.toJson(parsed.skills))
                .putString(KEY_MACROS, gson.toJson(parsed.macros))
                .putString(KEY_EPISODES, gson.toJson(parsed.episodes))
                .putString(KEY_HABITS, gson.toJson(parsed.habits))
                .apply()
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
            list.add(prev.copy(text = (prev.text + " " + clean).trim().take(260), timestampMs = now))
        } else {
            list.add(AuraChatTurn(speaker, clean.take(260), now))
        }
        prefs.edit().putString(KEY_CONVO_LOG, gson.toJson(list.takeLast(60))).apply()
    }

    fun clearConversationHistory() {
        prefs.edit().remove(KEY_CONVO_LOG).apply()
    }

    fun buildPromptContextSummary(): String {
        val mems = getMemories().take(24)
        val pendingTasks = getTasks().filter { !it.isDone }.take(10)
        val activeSkills = getSkills().filter { it.enabled }.take(8)
        val macros = getMacros().take(8)
        val recentConvo = getConversationHistory().takeLast(20)
        return buildString {
            if (mems.isNotEmpty()) {
                appendLine("USER LONG-TERM MEMORY:")
                mems.forEach { appendLine("- ${it.fact}") }
            }
            if (recentConvo.isNotEmpty()) {
                appendLine("PERSISTENT PREVIOUS CONVERSATION (REMEMBER ACROSS SESSIONS):")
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
