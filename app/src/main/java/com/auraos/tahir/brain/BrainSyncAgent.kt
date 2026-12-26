package com.auraos.tahir.brain

import android.content.Context
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.GeminiKeyPool
import com.auraos.tahir.live.AuraRuntimeHub
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AURA OS v18.4.0 — 100% Automatic Continuous Encrypted Cloud Drive Brain Sync Agent.
 * - Pure Direct Google Drive OAuth (zero manual taps required once Drive is connected).
 * - Debounced automatic background sync on every memory, note, task, skill, habit, or chat turn.
 * - Automatic union-merge on app launch & resume with Zero-Data-Loss Empty-Push Guard.
 * - AES-256-GCM Encrypted upload/download for both Google Drive and optional Firebase Cloud.
 */
object BrainSyncAgent {

    private val isSyncing = AtomicBoolean(false)
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var autoSyncJob: Job? = null
    @Volatile
    private var lastAutoResumePullMs = 0L
    @Volatile
    private var lastCompressedTurnCount = 0

    private const val SYNC_STATE_PREFS = "aura_brain_sync_guard_v179"
    private const val KEY_MERGED_FROM_DRIVE = "has_merged_from_drive_once"
    private const val AUTO_SYNC_DEBOUNCE_MS = 2600L
    private const val RESUME_PULL_COOLDOWN_MS = 45_000L

    private val _isAutoSyncing = MutableStateFlow(false)
    val isAutoSyncing: StateFlow<Boolean> = _isAutoSyncing.asStateFlow()

    private val _liveSyncStatus = MutableStateFlow("")
    val liveSyncStatus: StateFlow<String> = _liveSyncStatus.asStateFlow()

    private val _lastSyncedAtMs = MutableStateFlow(0L)
    val lastSyncedAtMs: StateFlow<Long> = _lastSyncedAtMs.asStateFlow()

    private fun formatSyncClock(tsMs: Long): String {
        return runCatching {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(tsMs))
        }.getOrDefault("")
    }

    private fun hasMergedFromDrive(context: Context): Boolean =
        context.getSharedPreferences(SYNC_STATE_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_MERGED_FROM_DRIVE, false)

    private fun markMergedFromDrive(context: Context) {
        context.getSharedPreferences(SYNC_STATE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MERGED_FROM_DRIVE, true)
            .apply()
    }

    /**
     * Debounced 100% automatic background sync triggered whenever any memory, note, task,
     * skill, macro, habit, or conversation turn changes while Google Drive is connected.
     */
    fun scheduleAutoSync(context: Context, forceConsolidation: Boolean = false) {
        val appCtx = context.applicationContext
        if (!DirectDriveBrainClient.isConnected(appCtx)) return
        autoSyncJob?.cancel()
        autoSyncJob = syncScope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            if (!DirectDriveBrainClient.isConnected(appCtx)) return@launch
            val settings = AuraConfigStore(appCtx).load()
            val store = AuraMemoryStore(appCtx)
            compressAndSyncIfNeeded(
                settings = settings,
                memoryStore = store,
                force = forceConsolidation,
                context = appCtx
            )
        }
    }

    /**
     * Automatically pulls, union-merges, and syncs the Encrypted Drive Brain on app launch
     * and resume (throttled to once per 45s) so the user never has to tap Sync manually.
     */
    fun autoMergeOnLaunchOrResume(context: Context) {
        val appCtx = context.applicationContext
        if (!DirectDriveBrainClient.isConnected(appCtx)) return
        val now = System.currentTimeMillis()
        if (now - lastAutoResumePullMs < RESUME_PULL_COOLDOWN_MS) return
        lastAutoResumePullMs = now
        syncScope.launch {
            val settings = AuraConfigStore(appCtx).load()
            val store = AuraMemoryStore(appCtx)
            mergeFromDriveAndSync(settings, store, appCtx)
        }
    }

    /**
     * ALWAYS downloads & union-merges existing Encrypted Drive Brain FIRST before pushing,
     * so Clear Data / fresh installs can NEVER erase or overwrite your cloud memories.
     */
    suspend fun mergeFromDriveAndSync(
        settings: AuraSettings,
        memoryStore: AuraMemoryStore,
        context: Context
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!DirectDriveBrainClient.isConnected(context)) {
            return@withContext false to "Connect Google Drive first."
        }
        _isAutoSyncing.value = true
        try {
            var restoreNote = ""
            val (ok, payload) = DirectDriveBrainClient.loadMasterBrainFromDriveFolder(context)
            if (ok && payload.isNotBlank()) {
                val (mOk, mMsg) = memoryStore.mergeBackupJson(payload)
                if (mOk) {
                    markMergedFromDrive(context)
                    restoreNote = mMsg
                    AuraRuntimeHub.notifyBrainChanged()
                }
            } else if (payload.contains("No AURA_OS_Master_Brain.json found", ignoreCase = true)) {
                // Only mark merged if Drive genuinely has no prior backup file (brand new user)
                markMergedFromDrive(context)
            } else {
                // Network/token glitch during pull: DO NOT overwrite Cloud Drive with empty local data!
                val pauseMsg = "Auto-sync paused to protect Cloud Brain: $payload"
                _liveSyncStatus.value = pauseMsg
                return@withContext false to pauseMsg
            }
            val syncSummary = compressAndSyncIfNeeded(settings, memoryStore, force = true, context = context)
            val combined = if (restoreNote.isNotBlank()) "$restoreNote · $syncSummary" else syncSummary
            _liveSyncStatus.value = combined
            true to combined
        } finally {
            _isAutoSyncing.value = false
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private data class ConsolidationResult(
        val keepFacts: List<String>,
        val dropIds: List<String>
    )

    suspend fun compressAndSyncIfNeeded(
        settings: AuraSettings,
        memoryStore: AuraMemoryStore,
        force: Boolean = false,
        context: Context? = null
    ): String = withContext(Dispatchers.IO) {
        if (context != null && !DirectDriveBrainClient.isConnected(context)) {
            return@withContext "Connect Google Drive first to unlock Neural Brain auto-sync."
        }
        if (!isSyncing.compareAndSet(false, true)) return@withContext "Auto-Sync already running."
        _isAutoSyncing.value = true
        try {
            // SAFETY GUARD: Before first push on a fresh install / after Clear Data, pull & merge Cloud Drive first!
            if (context != null && DirectDriveBrainClient.isConnected(context) && !hasMergedFromDrive(context)) {
                val (pullOk, cloudPayload) = DirectDriveBrainClient.loadMasterBrainFromDriveFolder(context)
                if (pullOk && cloudPayload.isNotBlank()) {
                    memoryStore.mergeBackupJson(cloudPayload)
                    AuraRuntimeHub.notifyBrainChanged()
                    markMergedFromDrive(context)
                } else if (cloudPayload.contains("No AURA_OS_Master_Brain.json found", ignoreCase = true)) {
                    markMergedFromDrive(context)
                } else {
                    val guardMsg = "Auto-sync waiting ($cloudPayload) — protecting existing Cloud Brain."
                    _liveSyncStatus.value = guardMsg
                    return@withContext guardMsg
                }
            }
            // EMPTY-PUSH GUARD: Never overwrite Cloud Drive with completely empty local storage
            val hasPartnerHistory = context != null && AuraConfigStore.exportPartnerMemorySnapshot(context).recentTalkLog.isNotEmpty()
            if (memoryStore.getMemories().isEmpty() &&
                memoryStore.getConversationHistory().isEmpty() &&
                memoryStore.getNotes().isEmpty() &&
                memoryStore.getTasks().isEmpty() &&
                !hasPartnerHistory
            ) {
                val emptyMsg = "Auto-Sync armed — will push automatically as soon as your first memory is saved."
                _liveSyncStatus.value = emptyMsg
                return@withContext emptyMsg
            }
            val history = memoryStore.getConversationHistory()
            val newTurns = history.size - lastCompressedTurnCount
            var extractedCount = 0
            var prunedCount = 0

            val existingMemories = memoryStore.getMemories()
            if ((force && (history.size >= 2 || existingMemories.size >= 3)) || newTurns >= 6) {
                val recentSlice = history.takeLast(30)
                val consolidation = consolidateAndPruneWithFlashLite(settings, recentSlice, existingMemories)

                consolidation.dropIds.forEach { dropId ->
                    if (existingMemories.any { it.id == dropId }) {
                        memoryStore.deleteMemory(dropId, triggerAutoSync = false)
                        prunedCount++
                    }
                }

                val remainingLower = memoryStore.getMemories().map { it.fact.lowercase() }.toSet()
                consolidation.keepFacts.forEach { fact ->
                    if (fact.length >= 8 && remainingLower.none { it.contains(fact.lowercase().take(24)) }) {
                        memoryStore.addMemory(fact, triggerAutoSync = false)
                        extractedCount++
                    }
                }
                lastCompressedTurnCount = history.size
                if (extractedCount > 0 || prunedCount > 0) {
                    AuraRuntimeHub.notifyBrainChanged()
                }
            }

            val backupJson = memoryStore.exportBackupJson()
            val folderFiles = memoryStore.exportFolderFilesMap()
            val syncNotes = mutableListOf<String>()
            val emailSeed = context?.let { DirectDriveBrainClient.getConnectedEmail(it) }.orEmpty()
            var driveSyncedOk = false

            if (context != null && DirectDriveBrainClient.isConnected(context)) {
                val (ok, msg) = DirectDriveBrainClient.syncFilesToDriveFolder(context, folderFiles)
                driveSyncedOk = ok
                syncNotes.add(if (ok) "Encrypted Drive/${DirectDriveBrainClient.BRAIN_FOLDER_NAME}" else "Drive: $msg")
            }

            if (settings.brainCloudSyncEnabled && (settings.brainFirebaseUrl.isNotBlank() || settings.firebaseDbUrl.isNotBlank())) {
                val (ok, _) = FirebaseBrainSync.pushBrain(settings, backupJson, emailSeed)
                if (ok) syncNotes.add("Encrypted Firebase")
            }

            if (driveSyncedOk) {
                _lastSyncedAtMs.value = System.currentTimeMillis()
            }
            val stamp = if (_lastSyncedAtMs.value > 0L) " · ${formatSyncClock(_lastSyncedAtMs.value)}" else ""
            val summary = buildString {
                append("Auto-Synced")
                append(stamp)
                append(" · ")
                when {
                    extractedCount > 0 && prunedCount > 0 -> append("Learned $extractedCount, pruned $prunedCount")
                    extractedCount > 0 -> append("Learned $extractedCount new memory fact(s)")
                    prunedCount > 0 -> append("Pruned $prunedCount outdated memory")
                    else -> append("AES-256 Encrypted")
                }
                if (syncNotes.isNotEmpty()) append(" (${syncNotes.joinToString(", ")})")
            }
            _liveSyncStatus.value = summary
            AuraRuntimeHub.pushAgentActivity(summary)
            summary
        } finally {
            isSyncing.set(false)
            _isAutoSyncing.value = false
        }
    }

    suspend fun restoreFromGoogleDriveIfEmpty(
        settings: AuraSettings,
        memoryStore: AuraMemoryStore,
        context: Context? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (context == null || !DirectDriveBrainClient.isConnected(context)) {
            return@withContext false to "Connect Google Drive first to unlock and restore Neural Brain."
        }
        _isAutoSyncing.value = true
        try {
            val (ok, payload) = DirectDriveBrainClient.loadMasterBrainFromDriveFolder(context)
            if (!ok || payload.isBlank()) {
                return@withContext false to payload
            }
            val (impOk, impMsg) = memoryStore.mergeBackupJson(payload)
            if (impOk) {
                markMergedFromDrive(context)
                _lastSyncedAtMs.value = System.currentTimeMillis()
                _liveSyncStatus.value = "Restored & Auto-Sync Active · ${formatSyncClock(_lastSyncedAtMs.value)}"
                AuraRuntimeHub.notifyBrainChanged()
                AuraRuntimeHub.pushAgentActivity("Brain Sync · Restored & Merged Encrypted Brain from Drive/${DirectDriveBrainClient.BRAIN_FOLDER_NAME}")
            }
            impOk to impMsg
        } finally {
            _isAutoSyncing.value = false
        }
    }

    private fun consolidateAndPruneWithFlashLite(
        settings: AuraSettings,
        turns: List<AuraChatTurn>,
        existingMemories: List<AuraMemoryFact>
    ): ConsolidationResult {
        val key = GeminiKeyPool.activeKey(settings)
        if (key.isBlank() || (turns.isEmpty() && existingMemories.size < 3)) {
            return ConsolidationResult(emptyList(), emptyList())
        }

        val transcript = if (turns.isNotEmpty()) {
            turns.joinToString("\n") { "${it.speaker}: ${it.text}" }
        } else {
            "(No new turns — perform memory deduplication & cleanup)"
        }
        val existingBlock = existingMemories.take(60).joinToString("\n") { "[${it.id}] ${it.fact}" }
        val prompt = """
            You are AURA OS Offline Self-Training & Sleep Consolidation Brain Trainer.
            Review the recent conversation and existing stored memories.
            1. Extract at most 6 NEW enduring, high-value facts (user preferences, personal life, relationships, daily schedule, projects, goals, habits, emotional bond, exact names/dates). Ignore greetings or trivial filler.
            2. Identify any EXISTING memory IDs that are duplicates or outdated/contradicted so they are cleanly pruned.
            Return ONLY a valid JSON object:
            {"add": ["short fact 1"], "drop_ids": ["id1"]}

            EXISTING MEMORIES:
            $existingBlock

            RECENT CONVERSATION:
            $transcript
        """.trimIndent()

        val body = JsonObject().apply {
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "user")
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", prompt) })
                    })
                })
            })
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", 0.2)
                addProperty("responseMimeType", "application/json")
            })
        }

        val model = settings.fastSwarmModel.ifBlank { "gemini-3.1-flash-lite-preview" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ConsolidationResult(emptyList(), emptyList())
                val raw = resp.body?.string().orEmpty()
                val text = JsonParser.parseString(raw).asJsonObject
                    .getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")?.getAsJsonArray("parts")
                    ?.firstOrNull()?.asJsonObject?.get("text")?.asString.orEmpty()
                if (text.isBlank()) return@use ConsolidationResult(emptyList(), emptyList())
                val parsed = JsonParser.parseString(text).asJsonObject
                val adds = parsed.getAsJsonArray("add")?.mapNotNull { it.asString?.trim()?.takeIf { s -> s.isNotBlank() } }.orEmpty()
                val drops = parsed.getAsJsonArray("drop_ids")?.mapNotNull { it.asString?.trim()?.takeIf { s -> s.isNotBlank() } }.orEmpty()
                ConsolidationResult(adds, drops)
            }
        }.getOrDefault(ConsolidationResult(emptyList(), emptyList()))
    }
}
