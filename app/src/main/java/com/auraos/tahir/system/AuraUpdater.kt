package com.auraos.tahir.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.auraos.tahir.BuildConfig
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val available: Boolean,
    val versionCode: Int = 0,
    val versionName: String = "",
    val buildStamp: String = "",
    val apkUrl: String = "",
    val apiAssetUrl: String = "",
    val notes: String = "",
    val message: String = "",
    val isExternalLink: Boolean = false
)

/**
 * AURA OS v18.6.0 — Universal Any-Repo & Any-Release-Key OTA Updater.
 * - Works with ANY GitHub repo (public or private with optional Release Key / Token).
 * - Detects ANY new release OR updated APK asset regardless of tag naming (v18.7, latest, build-xyz, etc.).
 * - Compares asset timestamp against installed APK lastUpdateTime + saved stamp to prevent false repeat popups.
 */
object AuraUpdater {

    private const val OTA_PREFS = "aura_ota_state"
    private const val KEY_INSTALLED_STAMP = "installed_build_stamp"
    private const val KEY_INSTALLED_VC = "installed_version_code"
    private const val KEY_DISMISSED_STAMP = "dismissed_update_stamp"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    internal fun isSemverNewer(remoteRaw: String, currentRaw: String): Boolean {
        val remoteParts = parseSemverParts(remoteRaw)
        val currentParts = parseSemverParts(currentRaw)
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun parseSemverParts(raw: String): List<Int> {
        val match = Regex("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").find(raw.trim()) ?: return emptyList()
        return listOfNotNull(
            match.groupValues.getOrNull(1)?.toIntOrNull(),
            match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0,
            match.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
        )
    }

    private fun parseIsoUtcMillis(iso: String): Long {
        if (iso.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pat in patterns) {
            val ms = runCatching {
                SimpleDateFormat(pat, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso.trim())?.time ?: 0L
            }.getOrDefault(0L)
            if (ms > 0L) return ms
        }
        return 0L
    }

    private fun getInstalledApkUpdateTimeMs(context: Context): Long {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.lastUpdateTime
        }.getOrDefault(0L)
    }

    fun dismissUpdateStamp(context: Context, stamp: String) {
        if (stamp.isBlank()) return
        context.getSharedPreferences(OTA_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_STAMP, stamp.trim())
            .apply()
    }

    fun isStampDismissed(context: Context, stamp: String): Boolean {
        if (stamp.isBlank()) return false
        val dismissed = context.getSharedPreferences(OTA_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_STAMP, "").orEmpty()
        return dismissed == stamp.trim()
    }

    private fun getSavedStamp(context: Context): String {
        val prefs = context.getSharedPreferences(OTA_PREFS, Context.MODE_PRIVATE)
        val savedVc = prefs.getInt(KEY_INSTALLED_VC, 0)
        if (BuildConfig.VERSION_CODE > savedVc && BuildConfig.BUILD_STAMP.isNotBlank()) {
            saveInstalledStamp(context, BuildConfig.BUILD_STAMP, BuildConfig.VERSION_CODE)
            return BuildConfig.BUILD_STAMP
        }
        return prefs.getString(KEY_INSTALLED_STAMP, "").orEmpty()
    }

    private fun saveInstalledStamp(context: Context, stamp: String, versionCode: Int) {
        context.getSharedPreferences(OTA_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_INSTALLED_STAMP, stamp)
            .putInt(KEY_INSTALLED_VC, versionCode)
            .commit()
    }

    private fun isDirectApkUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.endsWith(".apk") ||
            lower.contains(".apk?") ||
            lower.contains("releases/download/") ||
            lower.contains("/releases/assets/")
    }

    suspend fun checkForUpdate(
        context: Context,
        rawRepo: String,
        ignoreDismissed: Boolean = false,
        releaseToken: String = ""
    ): ReleaseUpdateInfo = withContext(Dispatchers.IO) {
        val cleanToken = releaseToken.trim()
        val repo = normalizeRepo(rawRepo)

        // 1. Primary: Check configured GitHub Repo FIRST (supports ANY repo + ANY release tag + ANY Release Key)
        if (repo.isNotBlank() && repo.contains("/")) {
            val bakedStamp = BuildConfig.BUILD_STAMP.trim()
            val savedStamp = getSavedStamp(context).trim()
            val installedApkMs = getInstalledApkUpdateTimeMs(context)
            val bust = System.currentTimeMillis()

            // 1A. Check GitHub /releases?per_page=1 (catches latest release including prereleases & custom tags!)
            val listUrl = "https://api.github.com/repos/$repo/releases?per_page=1&t=$bust"
            val listResult = runCatching {
                fetchGitHubReleaseApi(
                    context = context,
                    url = listUrl,
                    repo = repo,
                    bakedStamp = bakedStamp,
                    savedStamp = savedStamp,
                    installedApkMs = installedApkMs,
                    isArray = true,
                    ignoreDismissed = ignoreDismissed,
                    releaseToken = cleanToken
                )
            }.getOrNull()
            if (listResult != null && listResult.available) return@withContext listResult

            // 1B. Check GitHub /releases/latest
            val apiUrl = "https://api.github.com/repos/$repo/releases/latest?t=$bust"
            val apiResult = runCatching {
                fetchGitHubReleaseApi(
                    context = context,
                    url = apiUrl,
                    repo = repo,
                    bakedStamp = bakedStamp,
                    savedStamp = savedStamp,
                    installedApkMs = installedApkMs,
                    isArray = false,
                    ignoreDismissed = ignoreDismissed,
                    releaseToken = cleanToken
                )
            }.getOrNull()
            if (apiResult != null && apiResult.available) return@withContext apiResult

            // 1C. Check optional update.json on releases/download/latest/update.json
            val updateJsonUrl = "https://github.com/$repo/releases/download/latest/update.json?t=$bust"
            val jsonResult = runCatching {
                fetchUpdateJson(context, updateJsonUrl, bakedStamp, savedStamp, ignoreDismissed, cleanToken)
            }.getOrNull()
            if (jsonResult != null && jsonResult.available) return@withContext jsonResult

            // Fall through to Firebase Remote OTA Config before returning unavailable
        }

        // 2. Secondary: Check Firebase Remote OTA Config
        val remoteCfg = runCatching { AuraSubscriptionManager.fetchRemoteConfig() }.getOrNull()
        if (remoteCfg != null && remoteCfg.otaApkUrl.isNotBlank()) {
            val remoteVc = remoteCfg.otaVersionCode
            val remoteVn = remoteCfg.otaVersionName.trim()
            val isNewerByCode = remoteVc > 0 && remoteVc > BuildConfig.VERSION_CODE
            val isNewerBySemver = remoteVc <= 0 && isSemverNewer(remoteVn, BuildConfig.VERSION_NAME)
            val stamp = "fb_${remoteVc}_${remoteVn}_${remoteCfg.otaApkUrl.hashCode()}"
            val dismissed = !ignoreDismissed && isStampDismissed(context, stamp)
            if ((isNewerByCode || isNewerBySemver) && !dismissed) {
                val external = !isDirectApkUrl(remoteCfg.otaApkUrl)
                return@withContext ReleaseUpdateInfo(
                    available = true,
                    versionCode = remoteVc.coerceAtLeast(BuildConfig.VERSION_CODE + 1),
                    versionName = remoteVn.ifBlank { "v$remoteVc" },
                    buildStamp = stamp,
                    apkUrl = remoteCfg.otaApkUrl.trim(),
                    notes = remoteCfg.otaNotes.ifBlank {
                        if (external) "New AURA OS release available via Mirror."
                        else "New AURA OS update ready to install."
                    },
                    message = "Update available: ${remoteVn.ifBlank { "New Release" }}",
                    isExternalLink = external
                )
            }
        }

        ReleaseUpdateInfo(
            available = false,
            message = "You are on the latest release (v${BuildConfig.VERSION_NAME})."
        )
    }

    private fun fetchUpdateJson(
        context: Context,
        url: String,
        bakedStamp: String,
        savedStamp: String,
        ignoreDismissed: Boolean,
        releaseToken: String
    ): ReleaseUpdateInfo? {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
            .get()
        if (releaseToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $releaseToken")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            val obj = JsonParser.parseString(body).asJsonObject
            val vc = obj.get("versionCode")?.asInt ?: 0
            val vn = obj.get("versionName")?.asString.orEmpty()
            val remoteStamp = obj.get("buildStamp")?.asString?.trim().orEmpty()
            val apkUrl = obj.get("apkUrl")?.asString.orEmpty()
            val notes = obj.get("notes")?.asString.orEmpty()

            if (apkUrl.isBlank()) return null

            val effectiveStamp = remoteStamp.ifBlank { "gh_json_${vc}_${vn}" }
            val alreadyMatchesStamp = remoteStamp.isNotBlank() &&
                (remoteStamp == bakedStamp || remoteStamp == savedStamp)
            val dismissed = !ignoreDismissed && isStampDismissed(context, effectiveStamp)

            val isNewer = when {
                alreadyMatchesStamp || dismissed -> false
                vc > BuildConfig.VERSION_CODE -> true
                remoteStamp.isNotBlank() && remoteStamp != savedStamp && remoteStamp != bakedStamp -> true
                else -> isSemverNewer(vn, BuildConfig.VERSION_NAME)
            }

            return ReleaseUpdateInfo(
                available = isNewer,
                versionCode = vc.coerceAtLeast(BuildConfig.VERSION_CODE + 1),
                versionName = vn.ifBlank { "latest" },
                buildStamp = effectiveStamp,
                apkUrl = apkUrl,
                notes = notes.ifBlank { "New signed release ready." },
                message = if (isNewer) "Update available: $vn" else "You are up to date (v${BuildConfig.VERSION_NAME}).",
                isExternalLink = !isDirectApkUrl(apkUrl)
            )
        }
    }

    private fun fetchGitHubReleaseApi(
        context: Context,
        url: String,
        repo: String,
        bakedStamp: String,
        savedStamp: String,
        installedApkMs: Long,
        isArray: Boolean,
        ignoreDismissed: Boolean,
        releaseToken: String
    ): ReleaseUpdateInfo? {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("User-Agent", "AURA-OS-Updater")
            .get()
        if (releaseToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $releaseToken")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            val obj = if (isArray) {
                val arr = JsonParser.parseString(body).asJsonArray
                if (arr.size() == 0) return null
                arr[0].asJsonObject
            } else {
                JsonParser.parseString(body).asJsonObject
            }
            val releaseId = obj.get("id")?.asLong ?: 0L
            val tag = obj.get("tag_name")?.asString.orEmpty()
            val published = obj.get("published_at")?.asString.orEmpty()
            val notes = obj.get("body")?.asString.orEmpty().take(220)
            val assets = obj.getAsJsonArray("assets") ?: return null

            var apkUrl = ""
            var apiAssetUrl = ""
            var assetId = 0L
            var assetUpdatedAt = ""
            assets.forEach { el ->
                val a = el.asJsonObject
                val name = a.get("name")?.asString.orEmpty()
                if (name.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank()) {
                    apkUrl = a.get("browser_download_url")?.asString.orEmpty()
                    apiAssetUrl = a.get("url")?.asString.orEmpty()
                    assetId = a.get("id")?.asLong ?: 0L
                    assetUpdatedAt = a.get("updated_at")?.asString.orEmpty()
                }
            }
            if (apkUrl.isBlank()) return null

            // Universal fingerprint: uniquely identifies ANY release tag OR re-uploaded APK on ANY repo!
            val stamp = "$repo|$releaseId|$assetId|$assetUpdatedAt|$tag"
            val dismissed = !ignoreDismissed && isStampDismissed(context, stamp)
            val alreadyInstalled = stamp == savedStamp || (bakedStamp.isNotBlank() && stamp == bakedStamp)

            val remoteTimeMs = parseIsoUtcMillis(assetUpdatedAt.ifBlank { published })
            val isNewerByTimestamp = remoteTimeMs > 0L && installedApkMs > 0L && (remoteTimeMs > installedApkMs + 90_000L)
            val isNewerBySemver = isSemverNewer(tag, BuildConfig.VERSION_NAME)
            val isCustomRepoSwitch = repo.lowercase() != BuildConfig.UPDATE_REPO.lowercase() && !alreadyInstalled

            val isNewer = !dismissed && !alreadyInstalled && (isNewerBySemver || isNewerByTimestamp || isCustomRepoSwitch)

            return ReleaseUpdateInfo(
                available = isNewer,
                versionCode = BuildConfig.VERSION_CODE + 1,
                versionName = tag.ifBlank { "latest" },
                buildStamp = stamp,
                apkUrl = apkUrl,
                apiAssetUrl = apiAssetUrl,
                notes = notes.ifBlank { "New APK release from $repo" },
                message = if (isNewer) "Release ready from $repo: $tag" else "Already on latest release (v${BuildConfig.VERSION_NAME}).",
                isExternalLink = false
            )
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        update: ReleaseUpdateInfo,
        onProgress: (Float) -> Unit,
        releaseToken: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (update.apkUrl.isBlank()) return@withContext false to "Invalid update URL."

        if (update.isExternalLink || !isDirectApkUrl(update.apkUrl)) {
            return@withContext runCatching {
                val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(openIntent)
                true to "Opened update link (${update.versionName})."
            }.getOrElse {
                false to "Could not open update link."
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return@withContext false to "Allow 'Install unknown apps' for AURA OS, then tap Update again."
        }

        try {
            val cleanToken = releaseToken.trim()
            val usePrivateApiAsset = cleanToken.isNotBlank() && update.apiAssetUrl.isNotBlank()
            val targetUrl = if (usePrivateApiAsset) {
                update.apiAssetUrl
            } else {
                val sep = if (update.apkUrl.contains("?")) "&" else "?"
                "${update.apkUrl}${sep}t=${System.currentTimeMillis()}"
            }

            val reqBuilder = Request.Builder()
                .url(targetUrl)
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "AURA-OS-Updater")
                .get()
            if (usePrivateApiAsset) {
                reqBuilder.header("Authorization", "Bearer $cleanToken")
                reqBuilder.header("Accept", "application/octet-stream")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext false to "Download failed (HTTP ${resp.code})."
                }
                val body = resp.body ?: return@withContext false to "Empty APK response."
                val total = body.contentLength()
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
                val outFile = File(dir, "aura_os_update.apk")
                if (outFile.exists()) outFile.delete()

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16384)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }

                if (outFile.length() < 100_000L) {
                    return@withContext false to "Downloaded file is too small to be a valid APK."
                }

                if (update.buildStamp.isNotBlank()) {
                    saveInstalledStamp(context, update.buildStamp, update.versionCode.coerceAtLeast(BuildConfig.VERSION_CODE))
                }

                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(installIntent)
                true to "Installer launched. Tap Update to finish."
            }
        } catch (e: Exception) {
            false to "Update error: ${e.message ?: "Download failed"}"
        }
    }

    private fun normalizeRepo(input: String): String {
        val cleaned = input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        // If user pasted a full releases URL like owner/repo/releases/tag/v1, extract owner/repo
        val parts = cleaned.split("/")
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else cleaned
    }
}
