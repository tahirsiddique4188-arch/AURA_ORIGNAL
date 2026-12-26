package com.auraos.tahir.brain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.auraos.tahir.BuildConfig
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Direct Native Google Drive Brain Client (OAuth 2.0 PKCE + Drive REST API v3).
 * Creates and manages the dedicated `AURA_OS_Brain` folder directly in the user's Google Drive
 * so all memories survive phone loss and auto-restore when connecting the same Gmail on a new phone.
 */
object DirectDriveBrainClient {

    const val BRAIN_FOLDER_NAME = "AURA_OS_Brain"
    const val DEFAULT_CLIENT_ID = ""

    private const val PREFS_NAME = "aura_direct_drive_secure_prefs"
    private const val KEY_CLIENT_ID = "oauth_client_id"
    private const val KEY_CLIENT_SECRET = "oauth_client_secret"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_EXPIRES_AT_MS = "expires_at_ms"
    private const val KEY_EMAIL = "connected_email"
    private const val KEY_FOLDER_ID = "brain_folder_id"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

    private val folderLock = Any()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()

    private fun securePrefs(context: Context) = runCatching {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isConnected(context: Context): Boolean {
        val prefs = securePrefs(context)
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        val access = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        return refresh.isNotBlank() || access.isNotBlank()
    }

    fun getConnectedEmail(context: Context): String {
        return securePrefs(context).getString(KEY_EMAIL, "").orEmpty()
    }

    fun getLastSyncMs(context: Context): Long {
        return securePrefs(context).getLong(KEY_LAST_SYNC_MS, 0L)
    }

    fun getSavedClientId(context: Context): String {
        val remote = com.auraos.tahir.config.AuraOAuthVault.resolveClientId()
        if (remote.isNotBlank()) return remote
        return securePrefs(context).getString(KEY_CLIENT_ID, "").orEmpty().trim()
    }

    fun getSavedClientSecret(context: Context): String {
        val remote = com.auraos.tahir.config.AuraOAuthVault.resolveInstalledSecret()
        if (remote.isNotBlank()) return remote
        return securePrefs(context).getString(KEY_CLIENT_SECRET, "").orEmpty().trim()
    }

    fun disconnect(context: Context) {
        securePrefs(context).edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT_MS)
            .remove(KEY_EMAIL)
            .remove(KEY_FOLDER_ID)
            .remove(KEY_LAST_SYNC_MS)
            .apply()
    }

    /**
     * Launches Google OAuth 2.0 PKCE flow in the system browser using a localhost loopback callback,
     * exchanges the authorization code for access + refresh tokens (supporting Desktop client_secret),
     * fetches the Gmail address, and ensures the `AURA_OS_Brain` folder exists in Google Drive.
     */
    suspend fun connectWithOAuthPkce(
        context: Context,
        rawClientId: String,
        rawClientSecret: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (rawClientId.isBlank() || rawClientSecret.isBlank()) {
            com.auraos.tahir.config.AuraOAuthVault.ensureLoadedFromFirebase()
        }
        val clientId = rawClientId.trim().ifBlank { getSavedClientId(context) }
        val clientSecret = rawClientSecret.trim().ifBlank { getSavedClientSecret(context) }
        if (clientId.isBlank() || !clientId.contains(".apps.googleusercontent.com")) {
            return@withContext false to "Enter a valid Google OAuth Client ID (ending in .apps.googleusercontent.com)."
        }

        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        var serverSocket: ServerSocket? = null
        try {
            serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply {
                soTimeout = 180_000
            }
            val port = serverSocket.localPort
            val redirectUri = "http://127.0.0.1:$port/oauth2callback"
            val scope = GoogleEcosystemClient.ALL_ECOSYSTEM_SCOPES.joinToString(" ")

            val authUrl = buildString {
                append("https://accounts.google.com/o/oauth2/v2/auth")
                append("?client_id=").append(URLEncoder.encode(clientId, "UTF-8"))
                append("&redirect_uri=").append(URLEncoder.encode(redirectUri, "UTF-8"))
                append("&response_type=code")
                append("&scope=").append(URLEncoder.encode(scope, "UTF-8"))
                append("&code_challenge=").append(URLEncoder.encode(codeChallenge, "UTF-8"))
                append("&code_challenge_method=S256")
                append("&access_type=offline")
                append("&include_granted_scopes=true")
                append("&prompt=consent")
            }

            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }

            var authCode: String? = null
            var authError: String? = null
            // Loop briefly to ignore browser /favicon.ico requests before the real /oauth2callback arrives
            for (attempt in 0 until 6) {
                serverSocket.accept().use { client ->
                    client.soTimeout = 5_000
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    val requestLine = reader.readLine().orEmpty()
                    if (requestLine.contains("favicon.ico")) {
                        val notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        client.getOutputStream().write(notFound.toByteArray(Charsets.UTF_8))
                        client.getOutputStream().flush()
                        return@use
                    }

                    val queryPart = requestLine.substringAfter("?", "").substringBefore(" ")
                    val params = queryPart.split("&").mapNotNull { kv ->
                        val idx = kv.indexOf('=')
                        if (idx > 0) {
                            URLDecoder.decode(kv.substring(0, idx), "UTF-8") to
                                URLDecoder.decode(kv.substring(idx + 1), "UTF-8")
                        } else null
                    }.toMap()

                    authCode = params["code"]
                    authError = params["error"]

                    val html = if (!authCode.isNullOrBlank()) {
                        "<html><body style='font-family:sans-serif;text-align:center;padding:40px;background:#0f172a;color:#f8fafc;'>" +
                            "<h2>AURA OS Connected</h2><p>Google Ecosystem (Drive, Gmail, Docs, Sheets, Slides, Forms, Calendar, Tasks, Contacts & YouTube) is authorized. Return to AURA OS.</p></body></html>"
                    } else {
                        "<html><body style='font-family:sans-serif;text-align:center;padding:40px;background:#0f172a;color:#fca5a5;'>" +
                            "<h2>Connection Cancelled</h2><p>${authError ?: "No authorization code received."}</p></body></html>"
                    }
                    val htmlBytes = html.toByteArray(Charsets.UTF_8)
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${htmlBytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                    client.getOutputStream().write(htmlBytes)
                    client.getOutputStream().flush()
                }
                if (!authCode.isNullOrBlank() || !authError.isNullOrBlank()) break
            }

            val code = authCode
            if (code.isNullOrBlank()) {
                return@withContext false to "Google Drive sign-in cancelled: ${authError ?: "no code returned"}"
            }

            val tokenBuilder = FormBody.Builder()
                .add("client_id", clientId)
                .add("code", code)
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", redirectUri)
                .add("grant_type", "authorization_code")
            if (clientSecret.isNotBlank()) {
                tokenBuilder.add("client_secret", clientSecret)
            }

            val tokenReq = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(tokenBuilder.build())
                .build()

            val tokenJson = httpClient.newCall(tokenReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext false to "OAuth token error (${resp.code}): ${raw.take(180)}"
                }
                JsonParser.parseString(raw).asJsonObject
            }

            val accessToken = tokenJson.get("access_token")?.asString.orEmpty()
            val refreshToken = tokenJson.get("refresh_token")?.asString.orEmpty()
            val expiresIn = tokenJson.get("expires_in")?.asLong ?: 3600L
            if (accessToken.isBlank()) {
                return@withContext false to "Google OAuth did not return an access token."
            }

            val email = fetchUserEmail(accessToken)
            val folderId = findCanonicalBrainFolder(accessToken)

            securePrefs(context).edit()
                .putString(KEY_CLIENT_ID, clientId)
                .apply {
                    if (clientSecret.isNotBlank()) putString(KEY_CLIENT_SECRET, clientSecret)
                    if (refreshToken.isNotBlank()) putString(KEY_REFRESH_TOKEN, refreshToken)
                }
                .putString(KEY_ACCESS_TOKEN, accessToken)
                .putLong(KEY_EXPIRES_AT_MS, System.currentTimeMillis() + (expiresIn * 1000L))
                .putString(KEY_EMAIL, email)
                .putString(KEY_FOLDER_ID, folderId.orEmpty())
                .apply()

            val label = if (email.isNotBlank()) email else "Google Drive"
            true to "Connected $label (Folder: $BRAIN_FOLDER_NAME)"
        } catch (ex: Exception) {
            false to "Drive OAuth failed: ${ex.message ?: "timeout or network error"}"
        } finally {
            runCatching { serverSocket?.close() }
        }
    }

    private fun fetchUserEmail(accessToken: String): String {
        val req = Request.Builder()
            .url("https://www.googleapis.com/oauth2/v2/userinfo")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                obj.get("email")?.asString.orEmpty()
            }
        }.getOrDefault("")
    }

    fun getValidAccessToken(context: Context): String? {
        val prefs = securePrefs(context)
        val currentToken = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT_MS, 0L)
        if (currentToken.isNotBlank() && System.currentTimeMillis() < (expiresAt - 60_000L)) {
            return currentToken
        }

        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        val clientId = getSavedClientId(context)
        val clientSecret = getSavedClientSecret(context)
        if (refreshToken.isBlank() || clientId.isBlank()) return currentToken.takeIf { it.isNotBlank() }

        val formBuilder = FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", refreshToken)
            .add("grant_type", "refresh_token")
        if (clientSecret.isNotBlank()) {
            formBuilder.add("client_secret", clientSecret)
        }
        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(formBuilder.build())
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val fresh = obj.get("access_token")?.asString.orEmpty()
                val expiresIn = obj.get("expires_in")?.asLong ?: 3600L
                if (fresh.isNotBlank()) {
                    prefs.edit()
                        .putString(KEY_ACCESS_TOKEN, fresh)
                        .putLong(KEY_EXPIRES_AT_MS, System.currentTimeMillis() + (expiresIn * 1000L))
                        .apply()
                    fresh
                } else null
            }
        }.getOrNull()
    }

    private fun isFolderAlive(accessToken: String, folderId: String): Boolean {
        if (folderId.isBlank()) return false
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$folderId?fields=id,trashed")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val trashed = obj.get("trashed")?.asBoolean ?: false
                !trashed && !obj.get("id")?.asString.isNullOrBlank()
            }
        }.getOrDefault(false)
    }

    private data class DriveFileMeta(
        val id: String,
        val parentId: String,
        val modifiedTime: String,
        val sizeBytes: Long
    )

    /**
     * Queries ALL non-trashed copies of [fileName] across Google Drive (sorted newest first),
     * preferring the most recently modified non-empty backup file so old data is ALWAYS restored
     * even if duplicate AURA_OS_Brain folders were created in the past.
     */
    private fun findBestFileAcrossDrive(
        accessToken: String,
        folderId: String?,
        fileName: String
    ): DriveFileMeta? {
        val safeName = fileName.replace("'", "\\'")
        val query = if (!folderId.isNullOrBlank()) {
            "name='$safeName' and '$folderId' in parents and trashed=false"
        } else {
            "name='$safeName' and trashed=false"
        }
        val q = URLEncoder.encode(query, "UTF-8")
        val order = URLEncoder.encode("modifiedTime desc", "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&orderBy=$order&pageSize=25&fields=files(id,name,parents,modifiedTime,size)&spaces=drive")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .getAsJsonArray("files") ?: return@use null
                val items = arr.mapNotNull { el ->
                    val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
                    val id = o.get("id")?.asString.orEmpty()
                    if (id.isBlank()) return@mapNotNull null
                    val parent = o.getAsJsonArray("parents")?.firstOrNull()?.asString.orEmpty()
                    val mod = o.get("modifiedTime")?.asString.orEmpty()
                    val sz = o.get("size")?.asLong ?: 0L
                    DriveFileMeta(id, parent, mod, sz)
                }
                if (items.isEmpty()) return@use null
                // Prefer non-empty files (already ordered by modifiedTime desc)
                items.firstOrNull { it.sizeBytes > 20L } ?: items.first()
            }
        }.getOrNull()
    }

    /**
     * Finds the single canonical `AURA_OS_Brain` folder without creating duplicates.
     * Priority:
     *  1. Parent folder of the newest non-empty `AURA_OS_Master_Brain.json` anywhere in Drive.
     *  2. Oldest existing `AURA_OS_Brain` folder (ordered by `createdTime asc`).
     */
    private fun findCanonicalBrainFolder(accessToken: String): String? = synchronized(folderLock) {
        val newestBackup = findBestFileAcrossDrive(accessToken, null, "AURA_OS_Master_Brain.json")
        if (newestBackup != null && newestBackup.parentId.isNotBlank() && isFolderAlive(accessToken, newestBackup.parentId)) {
            return@synchronized newestBackup.parentId
        }

        val q = URLEncoder.encode(
            "name='$BRAIN_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false",
            "UTF-8"
        )
        val order = URLEncoder.encode("createdTime asc", "UTF-8")
        val searchReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&orderBy=$order&pageSize=25&fields=files(id,name,createdTime)&spaces=drive")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        runCatching {
            httpClient.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .getAsJsonArray("files") ?: return@use null
                arr.firstOrNull()?.asJsonObject?.get("id")?.asString
            }
        }.getOrNull()
    }

    /**
     * Thread-safe folder resolver: reuses the canonical folder if found, and creates a new
     * `AURA_OS_Brain` folder ONLY when none exists anywhere in Google Drive.
     */
    private fun ensureBrainFolder(accessToken: String): String? = synchronized(folderLock) {
        val existing = findCanonicalBrainFolder(accessToken)
        if (!existing.isNullOrBlank()) return@synchronized existing

        val meta = JsonObject().apply {
            addProperty("name", BRAIN_FOLDER_NAME)
            addProperty("mimeType", "application/vnd.google-apps.folder")
        }
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(meta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            httpClient.newCall(createReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .get("id")?.asString
            }
        }.getOrNull()
    }

    private fun findFileInFolder(accessToken: String, folderId: String?, fileName: String): String? {
        return findBestFileAcrossDrive(accessToken, folderId, fileName)?.id
    }

    private fun upsertJsonFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        jsonContent: String
    ): Boolean {
        val existingId = findFileInFolder(accessToken, folderId, fileName)
        if (!existingId.isNullOrBlank()) {
            val updateReq = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=media")
                .header("Authorization", "Bearer $accessToken")
                .patch(jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            return runCatching {
                httpClient.newCall(updateReq).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }

        val boundary = "aura_drive_boundary_${System.currentTimeMillis()}"
        val meta = JsonObject().apply {
            addProperty("name", fileName)
            addProperty("mimeType", "application/json")
            add("parents", JsonArray().apply { add(folderId) })
        }
        val multipartBody = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(meta.toString())
            append("\r\n--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(jsonContent)
            append("\r\n--$boundary--")
        }

        val createReq = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(createReq).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun syncFilesToDriveFolder(
        context: Context,
        filesMap: Map<String, String>
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken(context)
            ?: return@withContext false to "Google Drive OAuth not connected."
        val prefs = securePrefs(context)
        var folderId = prefs.getString(KEY_FOLDER_ID, "").orEmpty()
        if (folderId.isBlank() || !isFolderAlive(token, folderId)) {
            folderId = ensureBrainFolder(token).orEmpty()
            if (folderId.isBlank()) {
                return@withContext false to "Could not access $BRAIN_FOLDER_NAME folder in Drive."
            }
            prefs.edit().putString(KEY_FOLDER_ID, folderId).apply()
        }

        val seedEmail = getConnectedEmail(context)
        val encryptedMap = filesMap.mapValues { (_, content) ->
            AuraCryptoEngine.encrypt(content, seedEmail)
        }
        var okCount = 0
        encryptedMap.forEach { (name, content) ->
            if (upsertJsonFile(token, folderId, name, content)) {
                okCount++
            }
        }
        if (okCount == 0) {
            val freshFolderId = findCanonicalBrainFolder(token).orEmpty()
            if (freshFolderId.isNotBlank() && freshFolderId != folderId) {
                folderId = freshFolderId
                prefs.edit().putString(KEY_FOLDER_ID, folderId).apply()
                encryptedMap.forEach { (name, content) ->
                    if (upsertJsonFile(token, folderId, name, content)) {
                        okCount++
                    }
                }
            }
        }
        if (okCount == 0) {
            return@withContext false to "Failed to upload files to Drive folder $BRAIN_FOLDER_NAME."
        }
        prefs.edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply()
        true to "Synced $okCount file(s) to Drive/$BRAIN_FOLDER_NAME"
    }

    suspend fun loadMasterBrainFromDriveFolder(context: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken(context)
            ?: return@withContext false to "Google Drive OAuth not connected."
        val prefs = securePrefs(context)
        val cachedFolderId = prefs.getString(KEY_FOLDER_ID, "").orEmpty()

        // First search globally for the newest non-empty backup across ALL folders (never creates a folder!)
        val bestMeta = findBestFileAcrossDrive(token, null, "AURA_OS_Master_Brain.json")
            ?: (if (cachedFolderId.isNotBlank()) findBestFileAcrossDrive(token, cachedFolderId, "AURA_OS_Master_Brain.json") else null)
            ?: return@withContext false to "No AURA_OS_Master_Brain.json found in Drive/$BRAIN_FOLDER_NAME."

        // Lock the canonical folder ID to whichever folder holds the real newest backup
        if (bestMeta.parentId.isNotBlank() && bestMeta.parentId != cachedFolderId) {
            prefs.edit().putString(KEY_FOLDER_ID, bestMeta.parentId).apply()
        }

        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${bestMeta.id}?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful && raw.isNotBlank()) {
                    val decrypted = AuraCryptoEngine.decrypt(raw, getConnectedEmail(context))
                    if (decrypted.isNotBlank()) true to decrypted else false to "Drive Brain decryption failed."
                } else {
                    false to "Drive download error (${resp.code})."
                }
            }
        }.getOrElse { ex ->
            false to "Drive download failed: ${ex.message ?: "network error"}"
        }
    }
}
