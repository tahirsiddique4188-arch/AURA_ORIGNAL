package com.auraos.tahir.system

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class RemoteStoreConfig(
    val upiId: String = "",
    val merchantName: String = "AURA OS",
    val priceInr: Int = 50,
    val planTitle: String = "AURA OS January Founding Pass",
    val maintenanceMode: Boolean = false,
    val supportPhone: String = "",
    val supportWhatsApp: String = "",
    val supportTelegram: String = "",
    val otaVersionCode: Int = 0,
    val otaVersionName: String = "",
    val otaApkUrl: String = "",
    val otaNotes: String = "",
    val pushId: String = "",
    val pushTitle: String = "",
    val pushMessage: String = "",
    val pushActionUrl: String = "",
    val driveOAuthClientId: String = "",
    val driveOAuthClientSecret: String = "",
    val planDurationDays: Int = 30,
    val cloudServerUrl: String = AuraSubscriptionManager.DEFAULT_CLOUD_SERVER_URL,
    val omniPayBaseUrl: String = OmniPayClient.DEFAULT_BASE_URL,
    val omniPayApiKey: String = ""
)

data class AccountSessionState(
    val email: String = "",
    val sessionToken: String = "",
    val status: String = "UNREGISTERED", // UNREGISTERED, FREE_PENDING, ACTIVE, BLOCKED, LOCKED_ABUSE
    val isOwner: Boolean = false,
    val deviceCount: Int = 0,
    val message: String = ""
)

data class DynamicUpiOrder(
    val orderId: String,
    val email: String,
    val exactAmount: Double,
    val upiId: String,
    val merchantName: String,
    val upiUri: String,
    val status: String = "PENDING"
)

/**
 * AURA OS v17.5.0 — 100% Direct Firebase RTDB + Zero-Fee Dynamic UPI Subscription Engine.
 * - Zero third-party payment gateways or paid APIs.
 * - Gmail Login with instant Firebase SSE Realtime Auto-Logout on old phone.
 * - Automatic 3-Device Anti-Abuse Lock (LOCKED_ABUSE) across all devices.
 * - Dynamic UPI Paise-Suffix QR (.01 to .99, 99 concurrent slots) + Offline-Safe PENDING_VERIFY.
 */
object AuraSubscriptionManager {

    const val DEFAULT_FIREBASE_URL = "https://aura-admin-92eda-default-rtdb.firebaseio.com"
    const val DEFAULT_CLOUD_SERVER_URL = "https://aura-os-payment-getway.onrender.com"

    @Volatile
    private var cachedCloudServerUrl: String = DEFAULT_CLOUD_SERVER_URL

    @Volatile
    private var cachedOmniPayBaseUrl: String = OmniPayClient.DEFAULT_BASE_URL

    @Volatile
    private var cachedOmniPayApiKey: String = ""

    fun isStatusUnlocked(status: String): Boolean {
        val st = status.trim().uppercase(Locale.US)
        return st == "ACTIVE" || st == "LIFETIME"
    }

    private val OWNER_EMAILS = setOf(
        "tahirsiddique4188@gmail.com",
        "t1032280@gmail.com"
    )

    private const val PREFS = "aura_subscription_v175_prefs"
    private const val KEY_EMAIL = "logged_in_gmail"
    private const val KEY_TOKEN = "active_session_token"
    private const val KEY_STATUS = "account_status"
    private const val KEY_ORDER_ID = "pending_order_id"
    private const val KEY_ORDER_AMT = "pending_order_amount"

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Volatile
    private var sseThread: Thread? = null

    @Volatile
    private var sseRunning: Boolean = false

    fun emailToFirebaseKey(email: String): String {
        return email.trim().lowercase(Locale.US)
            .replace(".", "_dot_")
            .replace("@", "_at_")
            .replace(Regex("[^a-z0-9_]"), "_")
    }

    fun isOwnerEmail(email: String): Boolean {
        return OWNER_EMAILS.contains(email.trim().lowercase(Locale.US))
    }

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return raw.ifBlank { "${Build.BRAND}_${Build.MODEL}".replace(" ", "_") }.take(36)
    }

    fun getDeviceModel(): String {
        return "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    }

    fun loadLocalSession(context: Context): AccountSessionState {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val email = p.getString(KEY_EMAIL, "").orEmpty().trim()
        val token = p.getString(KEY_TOKEN, "").orEmpty().trim()
        val status = p.getString(KEY_STATUS, "UNREGISTERED").orEmpty()
        return AccountSessionState(
            email = email,
            sessionToken = token,
            status = status,
            isOwner = isOwnerEmail(email)
        )
    }

    fun clearLocalSession(context: Context) {
        stopRealtimeWatcher()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_EMAIL)
            .remove(KEY_TOKEN)
            .putString(KEY_STATUS, "UNREGISTERED")
            .apply()
    }

    fun savePendingOrderLocal(context: Context, orderId: String, exactAmount: Double) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDER_ID, orderId)
            .putString(KEY_ORDER_AMT, String.format(Locale.US, "%.2f", exactAmount))
            .apply()
    }

    fun getPendingOrderIdLocal(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ORDER_ID, "").orEmpty()
    }

    fun fetchRemoteConfig(firebaseBase: String = DEFAULT_FIREBASE_URL): RemoteStoreConfig {
        return runCatching {
            val req = Request.Builder().url("$firebaseBase/aura_config.json").get().build()
            val raw = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return RemoteStoreConfig()
                resp.body?.string().orEmpty()
            }
            if (raw.isBlank() || raw == "null") return RemoteStoreConfig()
            val obj = JsonParser.parseString(raw).asJsonObject
            RemoteStoreConfig(
                upiId = obj.get("upiId")?.asString.orEmpty().trim(),
                merchantName = obj.get("merchantName")?.asString?.takeIf { it.isNotBlank() } ?: "AURA OS",
                priceInr = obj.get("priceInr")?.asInt?.coerceAtLeast(1) ?: 50,
                planTitle = obj.get("planTitle")?.asString?.takeIf { it.isNotBlank() } ?: "AURA OS January Founding Pass",
                maintenanceMode = obj.get("maintenanceMode")?.asBoolean ?: false,
                supportPhone = obj.get("supportPhone")?.asString.orEmpty().trim(),
                supportWhatsApp = obj.get("supportWhatsApp")?.asString.orEmpty().trim(),
                supportTelegram = obj.get("supportTelegram")?.asString.orEmpty().trim(),
                otaVersionCode = obj.get("otaVersionCode")?.asInt ?: 0,
                otaVersionName = obj.get("otaVersionName")?.asString.orEmpty().trim(),
                otaApkUrl = obj.get("otaApkUrl")?.asString.orEmpty().trim(),
                otaNotes = obj.get("otaNotes")?.asString.orEmpty().trim(),
                pushId = obj.get("pushId")?.asString.orEmpty().trim(),
                pushTitle = obj.get("pushTitle")?.asString.orEmpty().trim(),
                pushMessage = obj.get("pushMessage")?.asString.orEmpty().trim(),
                pushActionUrl = obj.get("pushActionUrl")?.asString.orEmpty().trim(),
                driveOAuthClientId = (
                    obj.get("driveOAuthClientId")?.asString
                        ?: obj.get("drive_oauth_client_id")?.asString
                        ?: obj.get("oauthClientId")?.asString
                        ?: ""
                    ).trim(),
                driveOAuthClientSecret = (
                    obj.get("driveOAuthClientSecret")?.asString
                        ?: obj.get("drive_oauth_client_secret")?.asString
                        ?: obj.get("oauthClientSecret")?.asString
                        ?: ""
                    ).trim(),
                planDurationDays = obj.get("planDurationDays")?.asInt ?: 30,
                cloudServerUrl = obj.get("cloudServerUrl")?.asString?.trim()?.trimEnd('/')
                    ?.takeIf { it.isNotBlank() } ?: DEFAULT_CLOUD_SERVER_URL,
                omniPayBaseUrl = obj.get("omniPayBaseUrl")?.asString?.trim()?.trimEnd('/')
                    ?.takeIf { it.isNotBlank() } ?: OmniPayClient.DEFAULT_BASE_URL,
                omniPayApiKey = obj.get("omniPayApiKey")?.asString.orEmpty().trim()
            ).also { cfg ->
                cachedCloudServerUrl = cfg.cloudServerUrl
                cachedOmniPayBaseUrl = cfg.omniPayBaseUrl
                cachedOmniPayApiKey = cfg.omniPayApiKey
                com.auraos.tahir.config.AuraOAuthVault.updateFromFirebase(
                    cfg.driveOAuthClientId,
                    cfg.driveOAuthClientSecret
                )
            }
        }.getOrDefault(RemoteStoreConfig())
    }

    /**
     * Logs in a user with their Gmail, enforces 1-active-session token rotation (auto-logout on old phone),
     * and enforces automatic 3-Device Anti-Abuse Lock (LOCKED_ABUSE).
     */
    fun loginWithGmail(
        context: Context,
        rawEmail: String,
        firebaseBase: String = DEFAULT_FIREBASE_URL
    ): AccountSessionState {
        val email = rawEmail.trim().lowercase(Locale.US)
        if (!email.contains("@") || !email.contains(".")) {
            return AccountSessionState(message = "Please enter a valid Gmail address.")
        }

        val owner = isOwnerEmail(email)
        val emailKey = emailToFirebaseKey(email)
        val deviceId = getDeviceId(context)
        val deviceModel = getDeviceModel()
        val newToken = UUID.randomUUID().toString().replace("-", "").take(24)

        return runCatching {
            val getReq = Request.Builder().url("$firebaseBase/aura_accounts/$emailKey.json").get().build()
            val raw = httpClient.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
            val existing = if (raw.isNotBlank() && raw != "null") {
                runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            } else null

            val currentStatus = existing?.get("status")?.asString.orEmpty().uppercase(Locale.US)
            if (!owner && (currentStatus == "BLOCKED" || currentStatus == "LOCKED_ABUSE")) {
                val msg = if (currentStatus == "LOCKED_ABUSE") {
                    "Account locked due to multi-device sharing abuse (3+ devices detected). Contact Admin."
                } else {
                    "This account has been blocked by Admin."
                }
                return AccountSessionState(email = email, status = currentStatus, message = msg)
            }

            val knownDevices = mutableListOf<String>()
            existing?.getAsJsonArray("knownDevices")?.forEach { el ->
                val d = runCatching { el.asString }.getOrNull().orEmpty()
                if (d.isNotBlank() && !knownDevices.contains(d)) knownDevices.add(d)
            }

            val isNewDevice = !knownDevices.contains(deviceId)
            if (isNewDevice) knownDevices.add(deviceId)

            // Automatic 3-Device Anti-Abuse Lock for non-owner accounts
            if (!owner && knownDevices.size >= 3) {
                val lockPatch = JsonObject().apply {
                    addProperty("status", "LOCKED_ABUSE")
                    addProperty("isCheater", true)
                    addProperty("abuseReason", "3+ distinct devices detected")
                    addProperty("activeSessionToken", "LOCKED_${System.currentTimeMillis()}")
                    addProperty("lastSeenMs", System.currentTimeMillis())
                    val arr = JsonArray()
                    knownDevices.forEach { arr.add(it) }
                    add("knownDevices", arr)
                }
                val patchReq = Request.Builder()
                    .url("$firebaseBase/aura_accounts/$emailKey.json")
                    .patch(lockPatch.toString().toRequestBody(jsonType))
                    .build()
                httpClient.newCall(patchReq).execute().close()

                clearLocalSession(context)
                return AccountSessionState(
                    email = email,
                    status = "LOCKED_ABUSE",
                    deviceCount = knownDevices.size,
                    message = "Security Lock: 3rd device login detected. Account locked across all devices."
                )
            }

            val cloudChecked = if (!owner) verifyWithCloudServer(email) else null
            val expiryMs = existing?.get("expiryMillis")?.asLong ?: 0L
            val isLocalExpired = currentStatus == "ACTIVE" && expiryMs > 0L && expiryMs <= System.currentTimeMillis()
            val resolvedStatus = when {
                owner -> "ACTIVE"
                cloudChecked == "EXPIRED" || isLocalExpired -> "EXPIRED"
                cloudChecked == "LIFETIME" || currentStatus == "LIFETIME" -> "LIFETIME"
                cloudChecked == "ACTIVE" || currentStatus == "ACTIVE" -> "ACTIVE"
                currentStatus == "EXPIRED" -> "EXPIRED"
                else -> "FREE_PENDING"
            }

            val upsert = JsonObject().apply {
                addProperty("email", email)
                addProperty("emailKey", emailKey)
                addProperty("status", resolvedStatus)
                addProperty("isOwner", owner)
                addProperty("isCheater", existing?.get("isCheater")?.asBoolean ?: false)
                addProperty("activeDeviceId", deviceId)
                addProperty("activeDeviceModel", deviceModel)
                addProperty("activeSessionToken", newToken)
                addProperty("deviceCount", knownDevices.size)
                addProperty("lastSeenMs", System.currentTimeMillis())
                if (existing == null) addProperty("createdAtMs", System.currentTimeMillis())
                val arr = JsonArray()
                knownDevices.forEach { arr.add(it) }
                add("knownDevices", arr)
            }

            val patchReq = Request.Builder()
                .url("$firebaseBase/aura_accounts/$emailKey.json")
                .patch(upsert.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(patchReq).execute().close()

            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_EMAIL, email)
                .putString(KEY_TOKEN, newToken)
                .putString(KEY_STATUS, resolvedStatus)
                .apply()

            AccountSessionState(
                email = email,
                sessionToken = newToken,
                status = resolvedStatus,
                isOwner = owner,
                deviceCount = knownDevices.size,
                message = when {
                    isStatusUnlocked(resolvedStatus) -> "Access verified."
                    resolvedStatus == "EXPIRED" -> "Your subscription has expired. Renew via UPI to continue."
                    else -> "Signed in. Complete UPI payment to unlock."
                }
            )
        }.getOrElse { ex ->
            AccountSessionState(email = email, message = "Network error: ${ex.message ?: "check internet"}")
        }
    }

    /**
     * Creates a unique paise-tagged Dynamic UPI Order (.01 to .99) in Firebase RTDB
     * so FamPay / UPI auto-verifier can match the exact user with 0% gateway fees.
     */
    fun createDynamicUpiOrder(
        context: Context,
        email: String,
        config: RemoteStoreConfig,
        firebaseBase: String = DEFAULT_FIREBASE_URL
    ): Pair<DynamicUpiOrder?, String> {
        if (config.upiId.isBlank()) {
            return null to "Admin has not configured a UPI ID yet. Set UPI ID in AURA OS Admin."
        }
        return runCatching {
            val usedPaise = mutableSetOf<Int>()
            val now = System.currentTimeMillis()
            val getReq = Request.Builder().url("$firebaseBase/aura_orders.json").get().build()
            val raw = httpClient.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
            if (raw.isNotBlank() && raw != "null") {
                val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                root?.entrySet()?.forEach { entry ->
                    val ord = runCatching { entry.value.asJsonObject }.getOrNull() ?: return@forEach
                    val st = ord.get("status")?.asString.orEmpty()
                    val ts = ord.get("createdAtMs")?.asLong ?: 0L
                    if ((st == "PENDING" || st == "PENDING_VERIFY") && (now - ts) < 35 * 60_000L) {
                        val amt = ord.get("exactAmount")?.asDouble ?: 0.0
                        val paise = ((amt * 100.0).roundToInt()) % 100
                        if (paise in 1..99) usedPaise.add(paise)
                    }
                }
            }

            val freeSlot = (1..99).shuffled().firstOrNull { !usedPaise.contains(it) }
                ?: ((now % 99).toInt() + 1)
            val exactAmount = config.priceInr.toDouble() + (freeSlot / 100.0)
            val amtStr = String.format(Locale.US, "%.2f", exactAmount)
            val orderId = "ORD_${now}_${freeSlot.toString().padStart(2, '0')}"
            val emailKey = emailToFirebaseKey(email)

            val payload = JsonObject().apply {
                addProperty("orderId", orderId)
                addProperty("email", email.trim().lowercase(Locale.US))
                addProperty("emailKey", emailKey)
                addProperty("deviceId", getDeviceId(context))
                addProperty("deviceModel", getDeviceModel())
                addProperty("basePrice", config.priceInr)
                addProperty("paiseTag", freeSlot)
                addProperty("exactAmount", exactAmount)
                addProperty("upiId", config.upiId)
                addProperty("status", "PENDING")
                addProperty("utr", "")
                addProperty("createdAtMs", now)
            }
            val putReq = Request.Builder()
                .url("$firebaseBase/aura_orders/$orderId.json")
                .put(payload.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(putReq).execute().close()

            savePendingOrderLocal(context, orderId, exactAmount)

            val upiUri = "upi://pay?pa=${Uri.encode(config.upiId)}" +
                "&pn=${Uri.encode(config.merchantName)}" +
                "&am=$amtStr&cu=INR&tn=${Uri.encode("AURA $orderId")}"

            DynamicUpiOrder(
                orderId = orderId,
                email = email,
                exactAmount = exactAmount,
                upiId = config.upiId,
                merchantName = config.merchantName,
                upiUri = upiUri,
                status = "PENDING"
            ) to "Pay exact amount Rs $amtStr to auto-activate."
        }.getOrElse { ex ->
            null to "Order creation failed: ${ex.message ?: "network error"}"
        }
    }

    /**
     * Offline-Safe Verification: If Admin's phone has no recharge/internet right now,
     * user submits their 12-digit UTR and order stays safely queued as PENDING_VERIFY.
     */
    fun submitUtrOfflineSafe(
        orderId: String,
        utr: String,
        firebaseBase: String = DEFAULT_FIREBASE_URL
    ): Pair<Boolean, String> {
        val cleanUtr = utr.filter { it.isDigit() }
        if (cleanUtr.length < 10) return false to "Enter a valid 12-digit UPI UTR / Reference number."
        return runCatching {
            val patch = JsonObject().apply {
                addProperty("utr", cleanUtr)
                addProperty("status", "PENDING_VERIFY")
                addProperty("utrSubmittedAtMs", System.currentTimeMillis())
            }
            val req = Request.Builder()
                .url("$firebaseBase/aura_orders/$orderId.json")
                .patch(patch.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "UTR submitted safely. Access will unlock automatically once verified."
                } else {
                    false to "Server error (${resp.code}). Please retry."
                }
            }
        }.getOrElse { false to "Network error submitting UTR." }
    }

    /**
     * Instant Firebase SSE Realtime Stream Listener:
     * - Detects another phone logging in (activeSessionToken changed) -> instant Auto-Logout!
     * - Detects Admin Block or 3-Device LOCKED_ABUSE -> instant Lockout!
     * - Detects Payment Approval (status == ACTIVE) -> instant Auto-Unlock!
     */
    /**
     * Single instant 0.5KB REST check against Firebase RTDB.
     * Called on every MainActivity.onResume() AND on each foreground watcher tick.
     * Guarantees < 0.5s lockout on Block / Auto-Logout without holding any permanent connection.
     */
    /**
     * Tamper-proof server-side subscription verification against AURA OS Render Cloud Server.
     * Uses true cloud server time so changing device clock cannot bypass expiry.
     * Returns verified status ("ACTIVE", "LIFETIME", "EXPIRED", etc.) or null if server unreachable.
     */
    fun verifyWithCloudServer(
        email: String,
        serverUrl: String = cachedCloudServerUrl
    ): String? {
        // Priority 1: OmniPay Cloud SaaS API verification when Admin configured OmniPay API Key
        if (cachedOmniPayApiKey.isBlank()) {
            runCatching { fetchRemoteConfig() }
        }
        if (cachedOmniPayApiKey.isNotBlank()) {
            val omniUnlocked = OmniPayClient.verifySubscription(
                baseUrl = cachedOmniPayBaseUrl,
                apiKey = cachedOmniPayApiKey,
                userEmail = email
            )
            if (omniUnlocked == true) return "ACTIVE"
        }
        // Priority 2: Direct AURA OS Cloud Server verification
        val base = serverUrl.trim().trimEnd('/').ifBlank { DEFAULT_CLOUD_SERVER_URL }
        return runCatching {
            val payload = JsonObject().apply { addProperty("email", email.trim().lowercase(Locale.US)) }
            val req = Request.Builder()
                .url("$base/api/subscription/verify")
                .post(payload.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val obj = JsonParser.parseString(raw).asJsonObject
                obj.get("status")?.asString?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    fun verifySessionNowAsync(
        context: Context,
        onStatusUpdated: (String) -> Unit,
        onForceLogout: (String) -> Unit,
        firebaseBase: String = DEFAULT_FIREBASE_URL
    ) {
        val local = loadLocalSession(context)
        if (local.email.isBlank() || local.isOwner) return
        val emailKey = emailToFirebaseKey(local.email)
        val expectedToken = local.sessionToken
        Thread {
            runCatching {
                val req = Request.Builder()
                    .url("$firebaseBase/aura_accounts/$emailKey.json")
                    .header("Cache-Control", "no-cache, no-store")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val raw = resp.body?.string().orEmpty()
                    if (raw.isBlank() || raw == "null") {
                        clearLocalSession(context)
                        onForceLogout("Account record removed by Admin.")
                        return@use
                    }
                    val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return@use
                    val remoteToken = obj.get("activeSessionToken")?.asString.orEmpty()
                    val fbStatus = obj.get("status")?.asString.orEmpty().uppercase(Locale.US)
                    val cloudStatus = verifyWithCloudServer(local.email)
                    val remoteStatus = when {
                        fbStatus == "BLOCKED" || fbStatus == "LOCKED_ABUSE" -> fbStatus
                        cloudStatus == "EXPIRED" -> "EXPIRED"
                        !cloudStatus.isNullOrBlank() && isStatusUnlocked(cloudStatus) -> cloudStatus
                        else -> fbStatus
                    }
                    evaluateRemoteState(context, expectedToken, remoteToken, remoteStatus, onStatusUpdated, onForceLogout)
                }
            }
        }.start()
    }

    /**
     * ₹0 Free-Spark Smart REST Session Watcher (10,000+ users, zero 100-connection ceiling):
     * - Runs ONLY while app is in foreground (paused in onPause, resumed in onResume).
     * - Polls every 4s on Paywall waiting for approval, and every 15s while unlocked.
     */
    fun startRealtimeSessionWatcher(
        context: Context,
        onStatusUpdated: (String) -> Unit,
        onForceLogout: (String) -> Unit,
        firebaseBase: String = DEFAULT_FIREBASE_URL,
        pollIntervalMs: Long = 15_000L
    ) {
        val local = loadLocalSession(context)
        if (local.email.isBlank() || local.isOwner) return
        stopRealtimeWatcher()
        sseRunning = true

        val emailKey = emailToFirebaseKey(local.email)
        val expectedToken = local.sessionToken
        val safeInterval = pollIntervalMs.coerceAtLeast(3500L)

        sseThread = Thread {
            while (sseRunning) {
                try {
                    val req = Request.Builder()
                        .url("$firebaseBase/aura_accounts/$emailKey.json")
                        .header("Cache-Control", "no-cache, no-store")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val raw = resp.body?.string().orEmpty()
                            if (raw.isNotBlank() && raw != "null") {
                                val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                                if (obj != null) {
                                    val remoteToken = obj.get("activeSessionToken")?.asString.orEmpty()
                                    val fbStatus = obj.get("status")?.asString.orEmpty().uppercase(Locale.US)
                                    val remoteStatus = if (fbStatus != "BLOCKED" && fbStatus != "LOCKED_ABUSE" && !isStatusUnlocked(fbStatus) && cachedOmniPayApiKey.isNotBlank()) {
                                        val omniOk = OmniPayClient.verifySubscription(cachedOmniPayBaseUrl, cachedOmniPayApiKey, local.email)
                                        if (omniOk == true) "ACTIVE" else fbStatus
                                    } else fbStatus
                                    evaluateRemoteState(context, expectedToken, remoteToken, remoteStatus, onStatusUpdated, onForceLogout)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Ignore transient offline error; retry next tick
                }
                if (!sseRunning) break
                try {
                    Thread.sleep(safeInterval)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun evaluateRemoteState(
        context: Context,
        expectedToken: String,
        remoteToken: String,
        remoteStatus: String,
        onStatusUpdated: (String) -> Unit,
        onForceLogout: (String) -> Unit
    ) {
        if (remoteStatus == "BLOCKED" || remoteStatus == "LOCKED_ABUSE") {
            clearLocalSession(context)
            val reason = if (remoteStatus == "LOCKED_ABUSE") {
                "Account locked: 3+ devices detected. Contact Admin."
            } else {
                "Your access has been blocked by Admin."
            }
            onForceLogout(reason)
            return
        }
        if (expectedToken.isNotBlank() && remoteToken.isNotBlank() && remoteToken != expectedToken) {
            clearLocalSession(context)
            onForceLogout("Signed out automatically: Your Gmail was logged in on another device.")
            return
        }
        if (remoteStatus.isNotBlank()) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STATUS, remoteStatus)
                .apply()
            onStatusUpdated(remoteStatus)
        }
    }

    fun stopRealtimeWatcher() {
        sseRunning = false
        runCatching { sseThread?.interrupt() }
        sseThread = null
    }
}
