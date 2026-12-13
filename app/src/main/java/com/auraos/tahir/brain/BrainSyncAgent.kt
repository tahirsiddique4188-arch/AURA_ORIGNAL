package com.auraos.tahir.brain

import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.GeminiKeyPool
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.swarm.GoogleWorkspaceBridge
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 17th Autonomous Agent — Background Brain Sync & Memory Compressor (v7.3).
 * Runs silently on Flash-Lite using GeminiKeyPool without slowing down Live voice:
 * 1. Distills long conversations into crisp permanent memories so AURA never forgets & stays fast.
 * 2. Auto-syncs AURA_OS_Master_Brain.json directly to the user's Google Drive Cloud (via Workspace Bridge)
 *    and/or Firebase Cloud so every backup Gemini API key & future install shares the exact same Brain.
 */
object BrainSyncAgent {

    private val isSyncing = AtomicBoolean(false)
    @Volatile
    private var lastCompressedTurnCount = 0

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    suspend fun compressAndSyncIfNeeded(
        settings: AuraSettings,
        memoryStore: AuraMemoryStore,
        force: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        if (!isSyncing.compareAndSet(false, true)) return@withContext "Brain Sync already running."
        try {
            val history = memoryStore.getConversationHistory()
            val newTurns = history.size - lastCompressedTurnCount
            var extractedCount = 0

            if ((force && history.size >= 4) || newTurns >= 8) {
                val recentSlice = history.takeLast(14)
                val facts = distillFactsWithFlashLite(settings, recentSlice)
                val existingLower = memoryStore.getMemories().map { it.fact.lowercase() }.toSet()
                facts.forEach { fact ->
                    if (fact.length >= 8 && existingLower.none { it.contains(fact.lowercase().take(24)) }) {
                        memoryStore.addMemory(fact)
                        extractedCount++
                    }
                }
                lastCompressedTurnCount = history.size
                if (extractedCount > 0) {
                    AuraRuntimeHub.notifyBrainChanged()
                }
            }

            val backupJson = memoryStore.exportBackupJson()
            val syncNotes = mutableListOf<String>()

            if (GoogleWorkspaceBridge.isConfigured(settings)) {
                val (ok, msg) = GoogleWorkspaceBridge.saveBrainToDrive(settings, backupJson)
                syncNotes.add(if (ok) "Google Drive synced" else "Drive: $msg")
            }
            if (settings.brainCloudSyncEnabled && settings.brainFirebaseUrl.isNotBlank()) {
                val (ok, _) = FirebaseBrainSync.pushBrain(settings, backupJson)
                if (ok) syncNotes.add("Firebase synced")
            }

            val summary = buildString {
                append("Brain Sync · ")
                if (extractedCount > 0) append("Learned $extractedCount new memory fact(s)")
                else append("Memory optimized")
                if (syncNotes.isNotEmpty()) append(" (${syncNotes.joinToString(", ")})")
            }
            AuraRuntimeHub.pushAgentActivity(summary)
            summary
        } finally {
            isSyncing.set(false)
        }
    }

    suspend fun restoreFromGoogleDriveIfEmpty(
        settings: AuraSettings,
        memoryStore: AuraMemoryStore
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!GoogleWorkspaceBridge.isConfigured(settings)) {
            return@withContext false to "Google Workspace Bridge not configured."
        }
        val (ok, jsonPayload) = GoogleWorkspaceBridge.loadBrainFromDrive(settings)
        if (!ok || jsonPayload.isBlank()) {
            return@withContext false to jsonPayload
        }
        val (impOk, impMsg) = memoryStore.importBackupJson(jsonPayload)
        if (impOk) {
            AuraRuntimeHub.notifyBrainChanged()
            AuraRuntimeHub.pushAgentActivity("Brain Sync · Restored Brain from Google Drive Cloud")
        }
        impOk to impMsg
    }

    private fun distillFactsWithFlashLite(
        settings: AuraSettings,
        turns: List<AuraChatTurn>
    ): List<String> {
        val key = GeminiKeyPool.activeKey(settings)
        if (key.isBlank() || turns.isEmpty()) return emptyList()

        val transcript = turns.joinToString("\n") { "${it.speaker}: ${it.text}" }
        val prompt = """
            Extract at most 3 short, enduring facts, user preferences, or ongoing projects from this conversation that AURA should remember permanently.
            Ignore small talk or greetings. Return ONLY a JSON array of short strings (or [] if nothing important).
            Conversation:
            $transcript
        """.trimIndent()

        val model = settings.fastSwarmModel.ifBlank { "gemini-3.5-flash-lite" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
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

        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val raw = resp.body?.string().orEmpty()
                val text = JsonParser.parseString(raw).asJsonObject
                    .getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")
                    ?.getAsJsonArray("parts")?.firstOrNull()?.asJsonObject
                    ?.get("text")?.asString?.trim()
                    ?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim()
                    ?: return emptyList()
                val arr = JsonParser.parseString(text).asJsonArray
                arr.mapNotNull { it.asString?.trim()?.takeIf { s -> s.isNotBlank() } }.take(3)
            }
        }.getOrDefault(emptyList())
    }
}
