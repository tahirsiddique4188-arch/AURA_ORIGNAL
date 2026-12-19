package com.auraos.tahir.swarm

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * AURA OS v18.12.0 — Zero-Quota Direct YouTube Video Player.
 *
 * Cleans English/Hindi/Bengali voice query noise, resolves the top non-ad YouTube videoId
 * directly in the background (0 API quota, ₹0 cost), and launches `vnd.youtube:<videoId>`
 * straight into the native YouTube player — avoiding slow in-app typing and blind tapping.
 */
object YouTubeDirectPlayer {

    data class DirectVideoMatch(val videoId: String, val title: String)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val videoIdRegex = Regex("\"videoRenderer\":\\s*\\{[^}]{0,400}?\"videoId\":\"([A-Za-z0-9_-]{11})\"")
    private val fallbackVideoIdRegex = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"")
    private val titleRegex = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"\\\\]{2,120})\"")

    fun cleanQuery(rawQuery: String): String {
        var clean = rawQuery.trim()
        val noisePatterns = listOf(
            Regex("\\b(on|in|from|pe|par|mein)\\s+(youtube|yt)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(youtube|yt)\\s+(pe|par|mein|video|song|songs|audio|e|te)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(youtube|yt)\\b", RegexOption.IGNORE_CASE),
            Regex("^\\s*(play|open|search|watch|listen\\s+to)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(chalao|chala\\s+do|bajao|baja\\s+do|sunao|suna\\s+do|lagao|laga\\s+do|dikhao|dikha\\s+do)\\b", RegexOption.IGNORE_CASE),
            Regex("(ইউটিউবে|ইউটিউব|চালাও|বাজাও|শোনাও|দেখাও|প্লে করো|প্লে কর)")
        )
        for (p in noisePatterns) {
            clean = p.replace(clean, " ")
        }
        clean = clean.replace(Regex("(?i)\\s+(song|songs|video|videos|gana|gane|track)$"), "")
        val normalized = clean.replace(Regex("\\s+"), " ").trim()
        return normalized.ifBlank { rawQuery.trim() }
    }

    suspend fun resolveTopVideo(query: String): DirectVideoMatch? = withContext(Dispatchers.IO) {
        val clean = cleanQuery(query)
        if (clean.isBlank()) return@withContext null

        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://www.youtube.com/results?search_query=$encoded&gl=IN&hl=en"
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en-IN,en;q=0.9,bn;q=0.8,hi;q=0.8")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) return@use null

                val match = videoIdRegex.find(html) ?: fallbackVideoIdRegex.find(html)
                val videoId = match?.groupValues?.getOrNull(1).orEmpty()
                if (videoId.length != 11) return@use null

                val startIdx = match?.range?.first ?: 0
                val snippet = html.substring(startIdx, (startIdx + 1200).coerceAtMost(html.length))
                val title = titleRegex.find(snippet)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    .ifBlank { clean }

                DirectVideoMatch(videoId = videoId, title = title)
            }
        }.getOrNull()
    }

    fun launchDirectVideo(context: Context, videoId: String): Boolean {
        val vndIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedVnd = runCatching {
            context.startActivity(vndIntent)
            true
        }.getOrDefault(false)
        if (launchedVnd) return true

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(webIntent)
            true
        }.getOrDefault(false)
    }
}
