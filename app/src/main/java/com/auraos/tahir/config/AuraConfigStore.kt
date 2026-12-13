package com.auraos.tahir.config

import android.content.Context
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

data class SwarmProviderOption(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String
)

data class AuraSettings(
    val apiKey: String = "",
    val liveModel: String = AuraConfigStore.DEFAULT_LIVE_MODEL,
    val swarmModel: String = AuraConfigStore.DEFAULT_SWARM_MODEL,
    val fastSwarmModel: String = AuraConfigStore.DEFAULT_FAST_SWARM_MODEL,
    val smartModelSplit: Boolean = true,
    val voiceName: String = "Aoede",
    val autoFallback: Boolean = true,
    val floatingOrbEnabled: Boolean = true,
    val userName: String = "Tahir",
    val customDirective: String = "",
    val updateRepo: String = BuildConfig.UPDATE_REPO,
    val soulId: String = "caring_companion",
    val moodId: String = "friendly",
    val dynamicEmotionEnabled: Boolean = true,
    val orbStyle: String = "aurora_glass",
    val swarmProvider: String = "gemini",
    val externalApiKey: String = "",
    val externalBaseUrl: String = "",
    val externalModel: String = "deepseek-chat",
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
    val wellnessGuardianEnabled: Boolean = true,
    val wellnessLimitMinutes: Int = 60,
    val autoAnnounceNotifications: Boolean = true,
    val consciousnessModeEnabled: Boolean = true,
    val preferredLanguage: String = "Bengali",
    val backupApiKeys: String = "",
    val workspaceBridgeUrl: String = "",
    val workspaceBridgeToken: String = "",
    val creatorNiche: String = "AI & Tech",
    val visualMode: String = "orb",
    val strictDriveMemoryOnly: Boolean = true
) {
    fun hasActiveApiKey(): Boolean {
        return apiKey.isNotBlank() ||
            backupApiKeys.isNotBlank() ||
            (swarmProvider != "gemini" && externalApiKey.isNotBlank())
    }
}

class AuraConfigStore(context: Context) {

    companion object {
        const val DEFAULT_LIVE_MODEL = "gemini-4-live"
        const val DEFAULT_SWARM_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_FAST_SWARM_MODEL = "gemini-3.5-flash-lite"

        val LIVE_MODEL_PRESETS = listOf(
            ModelOption("gemini-4-live", "Gemini 4 Live (Flagship)", "Next-gen native audio, proactive video & async tools"),
            ModelOption("gemini-3.8-live", "Gemini 3.8 Live (Fast)", "High-speed realtime voice & vision Live API"),
            ModelOption("gemini-3.1-flash-live-preview", "Gemini 3.1 Flash Live (Backup)", "Reliable Live API fallback on Free & Paid tiers")
        )

        val LIVE_FALLBACK_CHAIN = listOf(
            "gemini-4-live",
            "gemini-3.8-live",
            "gemini-3.1-flash-live-preview"
        )

        val SWARM_MODEL_PRESETS = listOf(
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
            OrbStyleOption("particle_swarm", "Particle Swarm", "Classic orbiting neural star particles")
        )

        val SWARM_PROVIDERS = listOf(
            SwarmProviderOption("gemini", "Gemini Native (Built-in Vision)", "", DEFAULT_SWARM_MODEL),
            SwarmProviderOption("deepseek", "DeepSeek (God Mode)", "https://api.deepseek.com/v1", "deepseek-chat"),
            SwarmProviderOption("groq", "Groq Ultra-Fast", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
            SwarmProviderOption("openrouter", "OpenRouter Multi-Model", "https://openrouter.ai/api/v1", "google/gemini-3.8-flash"),
            SwarmProviderOption("custom", "Custom OpenAI-Compatible", "", "")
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
        private const val KEY_SWARM_PROVIDER = "swarm_provider"
        private const val KEY_EXT_API_KEY = "external_api_key"
        private const val KEY_EXT_BASE_URL = "external_base_url"
        private const val KEY_EXT_MODEL = "external_model"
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
        private const val KEY_LAST_HANDOFF_NOTE = "last_persona_handoff_note"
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
        val storedLive = prefs.getString(KEY_LIVE_MODEL, DEFAULT_LIVE_MODEL).orEmpty().ifBlank { DEFAULT_LIVE_MODEL }
        val safeLive = if (storedLive.startsWith("gemini-2.5")) DEFAULT_LIVE_MODEL else storedLive
        val storedSwarm = prefs.getString(KEY_SWARM_MODEL, DEFAULT_SWARM_MODEL).orEmpty().ifBlank { DEFAULT_SWARM_MODEL }
        val safeSwarm = if (storedSwarm.startsWith("gemini-2.5")) DEFAULT_SWARM_MODEL else storedSwarm
        val storedFast = prefs.getString(KEY_FAST_SWARM_MODEL, DEFAULT_FAST_SWARM_MODEL).orEmpty().ifBlank { DEFAULT_FAST_SWARM_MODEL }
        val safeFast = if (storedFast.startsWith("gemini-2.5")) DEFAULT_FAST_SWARM_MODEL else storedFast
        val storedRepo = prefs.getString(KEY_UPDATE_REPO, "").orEmpty().trim()
        val effectiveRepo = storedRepo.ifBlank { BuildConfig.UPDATE_REPO }
        return AuraSettings(
            apiKey = prefs.getString(KEY_API, "")?.trim().orEmpty(),
            liveModel = safeLive,
            swarmModel = safeSwarm,
            fastSwarmModel = safeFast,
            smartModelSplit = prefs.getBoolean(KEY_SMART_SPLIT, true),
            voiceName = prefs.getString(KEY_VOICE, "Aoede").orEmpty().ifBlank { "Aoede" },
            autoFallback = prefs.getBoolean(KEY_FALLBACK, true),
            floatingOrbEnabled = prefs.getBoolean(KEY_FLOATING_ORB, true),
            userName = prefs.getString(KEY_USER_NAME, "Tahir").orEmpty().ifBlank { "Tahir" },
            customDirective = prefs.getString(KEY_DIRECTIVE, "").orEmpty(),
            updateRepo = effectiveRepo,
            soulId = prefs.getString(KEY_SOUL_ID, "caring_companion").orEmpty().ifBlank { "caring_companion" },
            moodId = prefs.getString(KEY_MOOD_ID, "friendly").orEmpty().ifBlank { "friendly" },
            dynamicEmotionEnabled = prefs.getBoolean(KEY_DYNAMIC_EMOTION, true),
            orbStyle = prefs.getString(KEY_ORB_STYLE, "aurora_glass").orEmpty().ifBlank { "aurora_glass" },
            swarmProvider = prefs.getString(KEY_SWARM_PROVIDER, "gemini").orEmpty().ifBlank { "gemini" },
            externalApiKey = prefs.getString(KEY_EXT_API_KEY, "")?.trim().orEmpty(),
            externalBaseUrl = prefs.getString(KEY_EXT_BASE_URL, "")?.trim().orEmpty(),
            externalModel = prefs.getString(KEY_EXT_MODEL, "deepseek-chat").orEmpty().ifBlank { "deepseek-chat" },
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
            wellnessGuardianEnabled = prefs.getBoolean(KEY_WELLNESS_GUARD, true),
            wellnessLimitMinutes = prefs.getInt(KEY_WELLNESS_LIMIT, 60),
            autoAnnounceNotifications = prefs.getBoolean(KEY_AUTO_ANNOUNCE_NOTIF, true),
            consciousnessModeEnabled = prefs.getBoolean(KEY_CONSCIOUSNESS_MODE, true),
            preferredLanguage = prefs.getString(KEY_PREFERRED_LANG, "Bengali").orEmpty().ifBlank { "Bengali" },
            backupApiKeys = prefs.getString(KEY_BACKUP_API_KEYS, "")?.trim().orEmpty(),
            workspaceBridgeUrl = prefs.getString(KEY_WORKSPACE_URL, "")?.trim().orEmpty(),
            workspaceBridgeToken = prefs.getString(KEY_WORKSPACE_TOKEN, "")?.trim().orEmpty(),
            creatorNiche = prefs.getString(KEY_CREATOR_NICHE, "AI & Tech").orEmpty().ifBlank { "AI & Tech" },
            visualMode = prefs.getString(KEY_VISUAL_MODE, "orb").orEmpty().ifBlank { "orb" },
            strictDriveMemoryOnly = prefs.getBoolean(KEY_STRICT_DRIVE_MEMORY, true)
        )
    }

    fun save(settings: AuraSettings) {
        prefs.edit()
            .putString(KEY_API, settings.apiKey.trim())
            .putString(KEY_LIVE_MODEL, settings.liveModel.trim().ifBlank { DEFAULT_LIVE_MODEL })
            .putString(KEY_SWARM_MODEL, settings.swarmModel.trim().ifBlank { DEFAULT_SWARM_MODEL })
            .putString(KEY_FAST_SWARM_MODEL, settings.fastSwarmModel.trim().ifBlank { DEFAULT_FAST_SWARM_MODEL })
            .putBoolean(KEY_SMART_SPLIT, settings.smartModelSplit)
            .putString(KEY_VOICE, settings.voiceName.trim().ifBlank { "Aoede" })
            .putBoolean(KEY_FALLBACK, settings.autoFallback)
            .putBoolean(KEY_FLOATING_ORB, settings.floatingOrbEnabled)
            .putString(KEY_USER_NAME, settings.userName.trim().ifBlank { "Tahir" })
            .putString(KEY_DIRECTIVE, settings.customDirective.trim())
            .putString(KEY_UPDATE_REPO, settings.updateRepo.trim())
            .putString(KEY_SOUL_ID, settings.soulId.trim().ifBlank { "caring_companion" })
            .putString(KEY_MOOD_ID, settings.moodId.trim().ifBlank { "friendly" })
            .putBoolean(KEY_DYNAMIC_EMOTION, settings.dynamicEmotionEnabled)
            .putString(KEY_ORB_STYLE, settings.orbStyle.trim().ifBlank { "aurora_glass" })
            .putString(KEY_SWARM_PROVIDER, settings.swarmProvider.trim().ifBlank { "gemini" })
            .putString(KEY_EXT_API_KEY, settings.externalApiKey.trim())
            .putString(KEY_EXT_BASE_URL, settings.externalBaseUrl.trim())
            .putString(KEY_EXT_MODEL, settings.externalModel.trim().ifBlank { "deepseek-chat" })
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
            .putString(KEY_VISUAL_MODE, settings.visualMode.trim().ifBlank { "orb" })
            .putBoolean(KEY_STRICT_DRIVE_MEMORY, settings.strictDriveMemoryOnly)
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
}
