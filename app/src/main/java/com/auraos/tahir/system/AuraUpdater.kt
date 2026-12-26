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
 * AURA OS v19.0.0 — Clean Zero-Loop, Zero-Repo-Exposure OTA Updater.
 *
 * Fixes the triple/looping update bug permanently:
 * - Checks `update.json` FIRST (contains exact `versionCode` + `versionName`) and compares
 *   STRICTLY against `BuildConfig.VERSION_CODE` / `BuildConfig.VERSION_NAME`.
 * - NEVER triggers repeat/phantom updates after installing the same version.
 * - NEVER exposes internal GitHub repository URLs in any user-facing message or release notes.
 */
object AuraUpdater {

    private const val OTA_PREFS = "aura_ota_state"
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

    private fun saveInstalledVersionCode(context: Context, versionCode: Int) {
        context.getSharedPreferences(OTA_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_INSTALLED_VC, versionCode)
            .apply()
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
        val repo = normalizeRepo(rawRepo.ifBlank { BuildConfig.UPDATE_REPO })
        val bust = System.currentTimeMillis()

        // 1. Primary: Check update.json FIRST (exact versionCode + versionName, zero false loops!)
        if (repo.isNotBlank() && repo.contains("/")) {
            val updateJsonUrl = "https://github.com/$repo/releases/download/latest/update.json?t=$bust"
            val jsonResult = runCatching {
                fetchUpdateJson(context, updateJsonUrl, ignoreDismissed, cleanToken)
            }.getOrNull()
            if (jsonResult != null) {
                // update.json is authoritative — if it says we're up to date, STOP immediately (zero repeat popups!)
                return@withContext jsonResult
            }

            // 1B. Fallback only if update.json is missing: check GitHub latest release tag semver ONLY
            val apiUrl = "https://api.github.com/repos/$repo/releases/latest?t=$bust"
            val apiResult = runCatching {
                fetchGitHubReleaseSemverOnly(context, apiUrl, ignoreDismissed, cleanToken)
            }.getOrNull()
            if (apiResult != null && apiResult.available) {
                return@withContext apiResult
            }
        }

        // 2. Secondary: Check Firebase Remote OTA Config strictly by versionCode / semver
        val remoteCfg = runCatching { AuraSubscriptionManager.fetchRemoteConfig() }.getOrNull()
        if (remoteCfg != null && remoteCfg.otaApkUrl.isNotBlank()) {
            val remoteVc = remoteCfg.otaVersionCode
            val remoteVn = remoteCfg.otaVersionName.trim()
            val isNewerByCode = remoteVc > 0 && remoteVc > BuildConfig.VERSION_CODE
            val isNewerBySemver = remoteVc <= 0 && isSemverNewer(remoteVn, BuildConfig.VERSION_NAME)
            val stamp = "aura_v_${remoteVc}_${remoteVn}"
            val dismissed = !ignoreDismissed && isStampDismissed(context, stamp)
            if ((isNewerByCode || isNewerBySemver) && !dismissed) {
                val external = !isDirectApkUrl(remoteCfg.otaApkUrl)
                val displayVer = remoteVn.ifBlank { "v$remoteVc" }.let { if (it.startsWith("v", true)) it else "v$it" }
                return@withContext ReleaseUpdateInfo(
                    available = true,
                    versionCode = remoteVc.coerceAtLeast(BuildConfig.VERSION_CODE + 1),
                    versionName = displayVer,
                    buildStamp = stamp,
                    apkUrl = remoteCfg.otaApkUrl.trim(),
                    notes = remoteCfg.otaNotes.ifBlank { "New AURA OS $displayVer update is ready to install." },
                    message = "Update available: $displayVer",
                    isExternalLink = external
                )
            }
        }

        ReleaseUpdateInfo(
            available = false,
            versionCode = BuildConfig.VERSION_CODE,
            versionName = "v${BuildConfig.VERSION_NAME}",
            message = "You are on the latest version (v${BuildConfig.VERSION_NAME})."
        )
    }

    private fun fetchUpdateJson(
        context: Context,
        url: String,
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
            val vnRaw = obj.get("versionName")?.asString?.trim().orEmpty()
            val apkUrl = obj.get("apkUrl")?.asString?.trim().orEmpty()
            val notes = obj.get("notes")?.asString?.trim().orEmpty()

            if (apkUrl.isBlank()) return null

            val displayVer = vnRaw.ifBlank { if (vc > 0) "v$vc" else "v${BuildConfig.VERSION_NAME}" }
                .let { if (it.startsWith("v", ignoreCase = true)) it else "v$it" }
            val stamp = "aura_ota_${vc}_${vnRaw}"
            val dismissed = !ignoreDismissed && isStampDismissed(context, stamp)

            // STRICT version check: ONLY offer update if remote versionCode > installed OR semver is strictly newer
            val isStrictlyNewer = when {
                vc > 0 -> vc > BuildConfig.VERSION_CODE
                vnRaw.isNotBlank() -> isSemverNewer(vnRaw, BuildConfig.VERSION_NAME)
                else -> false
            }
            val shouldShow = isStrictlyNewer && !dismissed

            return ReleaseUpdateInfo(
                available = shouldShow,
                versionCode = vc,
                versionName = displayVer,
                buildStamp = stamp,
                apkUrl = apkUrl,
                notes = notes.ifBlank { "AURA OS $displayVer is ready to install." },
                message = if (shouldShow) "Update available: $displayVer" else "You are on the latest version (v${BuildConfig.VERSION_NAME}).",
                isExternalLink = !isDirectApkUrl(apkUrl)
            )
        }
    }

    private fun fetchGitHubReleaseSemverOnly(
        context: Context,
        url: String,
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
            val obj = JsonParser.parseString(body).asJsonObject
            val tag = obj.get("tag_name")?.asString?.trim().orEmpty()
            val assets = obj.getAsJsonArray("assets") ?: return null

            var apkUrl = ""
            var apiAssetUrl = ""
            assets.forEach { el ->
                val a = el.asJsonObject
                val name = a.get("name")?.asString.orEmpty()
                if (name.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank()) {
                    apkUrl = a.get("browser_download_url")?.asString.orEmpty()
                    apiAssetUrl = a.get("url")?.asString.orEmpty()
                }
            }
            if (apkUrl.isBlank()) return null

            // Only trigger if tag carries a genuinely newer semantic version (never loop on generic 'latest' tag!)
            val isNewer = isSemverNewer(tag, BuildConfig.VERSION_NAME)
            val stamp = "aura_tag_$tag"
            val dismissed = !ignoreDismissed && isStampDismissed(context, stamp)
            val shouldShow = isNewer && !dismissed
            val displayVer = if (tag.startsWith("v", true)) tag else "v$tag"

            return ReleaseUpdateInfo(
                available = shouldShow,
                versionCode = BuildConfig.VERSION_CODE + 1,
                versionName = displayVer,
                buildStamp = stamp,
                apkUrl = apkUrl,
                apiAssetUrl = apiAssetUrl,
                notes = "AURA OS $displayVer update is ready.",
                message = if (shouldShow) "Update available: $displayVer" else "You are on the latest version (v${BuildConfig.VERSION_NAME}).",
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

                saveInstalledVersionCode(context, update.versionCode.coerceAtLeast(BuildConfig.VERSION_CODE))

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
                true to "Installer ready for ${update.versionName}."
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
        val parts = cleaned.split("/")
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else cleaned
    }
}
