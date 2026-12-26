package com.auraos.tahir.config

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ModelDiscoveryResult(
    val ok: Boolean,
    val liveModels: List<String> = emptyList(),
    val swarmModels: List<String> = emptyList(),
    val message: String
)

object ModelDiscoveryClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun discoverModels(apiKey: String): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ModelDiscoveryResult(false, message = "Enter your Gemini API key first.")
        }
        try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=${apiKey.trim()}"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ModelDiscoveryResult(
                        ok = false,
                        message = "API check failed (HTTP ${resp.code}): ${body.take(180)}"
                    )
                }
                val root = JsonParser.parseString(body).asJsonObject
                val modelsArr = root.getAsJsonArray("models")
                val liveList = mutableListOf<String>()
                val swarmList = mutableListOf<String>()

                modelsArr?.forEach { elem ->
                    val obj = elem.asJsonObject
                    val rawName = obj.get("name")?.asString?.removePrefix("models/") ?: return@forEach
                    val methods = obj.getAsJsonArray("supportedGenerationMethods")
                        ?.mapNotNull { it.asString }
                        ?: emptyList()

                    val lower = rawName.lowercase()
                    val isLegacy = lower.startsWith("gemini-2.5") || lower.startsWith("gemini-2.0") || lower.startsWith("gemini-1.")
                    val isSpecialAudioOnly = lower.contains("translate") || lower.contains("transcribe") || lower.contains("lyria")
                    if (!isLegacy && !isSpecialAudioOnly &&
                        (methods.contains("bidiGenerateContent") || lower.contains("live"))
                    ) {
                        liveList.add(rawName)
                    }
                    if (!isLegacy && methods.contains("generateContent") && lower.startsWith("gemini-") &&
                        !lower.contains("embedding") && !lower.contains("tts") && !lower.contains("live")
                    ) {
                        swarmList.add(rawName)
                    }
                }

                val livePriority = listOf(
                    "gemini-live-1",
                    "gemini-4-live",
                    "gemini-3.8-live",
                    "gemini-3.1-flash-live-preview",
                    "gemini-3.8-live-extended-thinking"
                )
                val sortedLive = liveList.distinct().sortedWith(
                    compareBy<String> { name ->
                        val idx = livePriority.indexOf(name)
                        if (idx >= 0) idx else 100
                    }.thenBy { it }
                )

                val swarmPriority = listOf(
                    "gemini-helium",
                    "gemini-4-hydrogen",
                    "gemini-3.8-flash",
                    "gemini-4-neon",
                    "gemini-4-carbon",
                    "gemini-3.5-flash-lite"
                )
                val sortedSwarm = swarmList.distinct().sortedWith(
                    compareBy<String> { name ->
                        val idx = swarmPriority.indexOf(name)
                        if (idx >= 0) idx else 100
                    }.thenBy { it }
                )

                ModelDiscoveryResult(
                    ok = true,
                    liveModels = sortedLive,
                    swarmModels = sortedSwarm,
                    message = "API verified. Found ${sortedLive.size} modern Live models and ${sortedSwarm.size} Swarm models."
                )
            }
        } catch (e: Exception) {
            ModelDiscoveryResult(false, message = "Network error: ${e.message ?: "Unable to reach Gemini API"}")
        }
    }
}
