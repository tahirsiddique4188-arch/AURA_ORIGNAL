package com.auraos.tahir.brain

import com.auraos.tahir.config.AuraSettings
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object FirebaseBrainSync {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private fun buildBrainUrl(settings: AuraSettings): String? {
        val raw = settings.brainFirebaseUrl.ifBlank { settings.firebaseDbUrl }.trim().trimEnd('/')
        if (!raw.startsWith("http")) return null
        val auth = settings.brainFirebaseToken.ifBlank { settings.firebaseAuthToken }.trim()
        val authQuery = if (auth.isNotBlank()) "?auth=$auth" else ""
        return "$raw/aura_brain/state.json$authQuery"
    }

    suspend fun testConnection(settings: AuraSettings): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val url = buildBrainUrl(settings)
            ?: return@withContext false to "Enter a valid Firebase Realtime DB URL first."
        return@withContext try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "Encrypted Neural Brain Cloud Connected (HTTP ${resp.code})"
                } else {
                    false to "Firebase Brain returned HTTP ${resp.code}"
                }
            }
        } catch (e: Exception) {
            false to "Connection error: ${e.message ?: "Failed"}"
        }
    }

    suspend fun pushBrain(
        settings: AuraSettings,
        jsonBackup: String,
        seedEmail: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val url = buildBrainUrl(settings)
            ?: return@withContext false to "Set Firebase Brain URL first."
        return@withContext try {
            val cipherText = AuraCryptoEngine.encrypt(jsonBackup, seedEmail)
            val envelope = JsonObject().apply {
                addProperty("encVersion", 1)
                addProperty("updatedAtMs", System.currentTimeMillis())
                addProperty("payload", cipherText)
            }
            val req = Request.Builder()
                .url(url)
                .put(envelope.toString().toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "Synced AES-256 Encrypted Brain to Firebase Cloud."
                } else {
                    false to "Cloud sync failed (HTTP ${resp.code})."
                }
            }
        } catch (e: Exception) {
            false to "Sync error: ${e.message ?: "Failed"}"
        }
    }

    suspend fun pullBrain(
        settings: AuraSettings,
        seedEmail: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val url = buildBrainUrl(settings)
            ?: return@withContext false to "Set Firebase Brain URL first."
        return@withContext try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext false to "Cloud pull failed (HTTP ${resp.code})."
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank() || body == "null") {
                    return@withContext false to "No cloud brain backup found yet."
                }
                val parsed = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                val encPayload = parsed?.get("payload")?.asString
                val plain = if (!encPayload.isNullOrBlank() && AuraCryptoEngine.isEncrypted(encPayload)) {
                    AuraCryptoEngine.decrypt(encPayload, seedEmail)
                } else {
                    body
                }
                if (plain.isBlank()) {
                    false to "Could not decrypt cloud brain backup."
                } else {
                    true to plain
                }
            }
        } catch (e: Exception) {
            false to "Pull error: ${e.message ?: "Failed"}"
        }
    }
}
