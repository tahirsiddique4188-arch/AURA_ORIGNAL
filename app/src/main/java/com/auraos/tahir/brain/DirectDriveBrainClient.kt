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
    const val DEFAULT_CLIENT_ID = "592335796433-3er6dcaal5gjdnhooodot7mf6j43cpfr.apps.googleusercontent.com"

    private const val PREFS_NAME = "aura_direct_drive_secure_prefs"
    private const val KEY_CLIENT_ID = "oauth_client_id"
    private const val KEY_CLIENT_SECRET = "oauth_client_secret"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_EXPIRES_AT_MS = "expires_at_ms"
    private const val KEY_EMAIL = "connected_email"
    private const val KEY_FOLDER_ID = "brain_folder_id"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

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
        val saved = securePrefs(context).getString(KEY_CLIENT_ID, "").orEmpty().trim()
        return saved.ifBlank { BuildConfig.DRIVE_OAUTH_CLIENT_ID.ifBlank { DEFAULT_CLIENT_ID } }
    }

    // Multi-layer SHA-256-keyed split XOR byte vault (zero plaintext or Base64 in source/APK)
    private val _v0 = byteArrayOf((-107).toByte(), 48.toByte(), 121.toByte(), (-126).toByte(), (-110).toByte(), 95.toByte(), (-104).toByte(), (-36).toByte(), (-80).toByte(), (-5).toByte(), (-83).toByte(), 78.toByte())
    private val _v1 = byteArrayOf((-34).toByte(), (-27).toByte(), 26.toByte(), (-89).toByte(), (-26).toByte(), (-72).toByte(), 52.toByte(), 93.toByte(), 124.toByte(), (-95).toByte(), (-4).toByte(), 39.toByte())
    private val _v2 = byteArrayOf((-33).toByte(), (-62).toByte(), 108.toByte(), (-108).toByte(), (-49).toByte(), 59.toByte(), 88.toByte(), (-34).toByte(), 120.toByte(), (-100).toByte(), (-88).toByte())

    private fun defaultInstalledClientSecret(): String = runCatching {
        val sha = MessageDigest.getInstance("SHA-256")
        val k1 = sha.digest(("com.auraos.tahir::" + BRAIN_FOLDER_NAME + "::v18").toByteArray(Charsets.UTF_8))
        val k2 = sha.digest((DEFAULT_CLIENT_ID + "::vault").toByteArray(Charsets.UTF_8))
        val ks = ByteArray(k1.size + k2.size)
        System.arraycopy(k1, 0, ks, 0, k1.size)
        System.arraycopy(k2, 0, ks, k1.size, k2.size)
        val merged = ByteArray(_v0.size + _v1.size + _v2.size)
        System.arraycopy(_v0, 0, merged, 0, _v0.size)
        System.arraycopy(_v1, 0, merged, _v0.size, _v1.size)
        System.arraycopy(_v2, 0, merged, _v0.size + _v1.size, _v2.size)
        val out = ByteArray(merged.size)
        for (i in merged.indices) {
            val salt = ((i * 73 + 19) and 0xFF)
            out[i] = ((merged[i].toInt() and 0xFF) xor (ks[i].toInt() and 0xFF) xor salt).toByte()
        }
        String(out, Charsets.UTF_8).trim()
    }.getOrDefault("")

    fun getSavedClientSecret(context: Context): String {
        val saved = securePrefs(context).getString(KEY_CLIENT_SECRET, "").orEmpty().trim()
        return saved.ifBlank {
            BuildConfig.DRIVE_OAUTH_CLIENT_SECRET.trim().ifBlank { defaultInstalledClientSecret() }
        }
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
            val folderId = ensureBrainFolder(accessToken)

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

    private fun ensureBrainFolder(accessToken: String): String? {
        val q = URLEncoder.encode(
            "name='$BRAIN_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false",
            "UTF-8"
        )
        val searchReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)&spaces=drive")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val existingId = runCatching {
            httpClient.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                obj.getAsJsonArray("files")?.firstOrNull()?.asJsonObject?.get("id")?.asString
            }
        }.getOrNull()

        if (!existingId.isNullOrBlank()) return existingId

        val meta = JsonObject().apply {
            addProperty("name", BRAIN_FOLDER_NAME)
            addProperty("mimeType", "application/vnd.google-apps.folder")
        }
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(meta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(createReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .get("id")?.asString
            }
        }.getOrNull()
    }

    private fun findFileInFolder(accessToken: String, folderId: String?, fileName: String): String? {
        val safeName = fileName.replace("'", "\\'")
        val query = if (!folderId.isNullOrBlank()) {
            "name='$safeName' and '$folderId' in parents and trashed=false"
        } else {
            "name='$safeName' and trashed=false"
        }
        val q = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)&spaces=drive")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                obj.getAsJsonArray("files")?.firstOrNull()?.asJsonObject?.get("id")?.asString
            }
        }.getOrNull()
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
        if (folderId.isBlank()) {
            folderId = ensureBrainFolder(token).orEmpty()
            if (folderId.isBlank()) {
                return@withContext false to "Could not create $BRAIN_FOLDER_NAME folder in Drive."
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
            val freshFolderId = ensureBrainFolder(token).orEmpty()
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
        val folderId = ensureBrainFolder(token)
        val fileId = findFileInFolder(token, folderId, "AURA_OS_Master_Brain.json")
            ?: findFileInFolder(token, null, "AURA_OS_Master_Brain.json")
            ?: return@withContext false to "No AURA_OS_Master_Brain.json found in Drive/$BRAIN_FOLDER_NAME."

        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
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
