package com.auraos.tahir.system

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class AuraLicenseState(
    val storeFirebaseUrl: String = "",
    val licenseKey: String = "",
    val buyerEmail: String = "",
    val isLifetimeActive: Boolean = false,
    val merchantAutoVerifyEnabled: Boolean = false,
    val lastMerchantMatchLog: String = ""
)

/**
 * AURA OS v12.9 — Lifetime License Activation (1-Device Lock) & Live User Telemetry Tracker.
 * Syncs cleanly with your Firebase Realtime Database (zero third-party gateway fees).
 */
object AuraLicenseManager {

    private const val PREFS = "aura_lifetime_license_prefs"
    private const val KEY_FB_URL = "store_firebase_url"
    private const val KEY_LICENSE = "lifetime_license_key"
    private const val KEY_EMAIL = "buyer_email"
    private const val KEY_ACTIVE = "is_lifetime_active"
    private const val KEY_MERCHANT_AUTO = "owner_merchant_auto_verify"
    private const val KEY_MERCHANT_LOG = "owner_merchant_last_log"

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    @SuppressLint("HardwareIds")
    fun getDeviceLockId(context: Context): String {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return raw.ifBlank { "${Build.BRAND}_${Build.MODEL}".replace(" ", "_") }.take(32)
    }

    fun loadState(context: Context): AuraLicenseState {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AuraLicenseState(
            storeFirebaseUrl = p.getString(KEY_FB_URL, "").orEmpty().trim(),
            licenseKey = p.getString(KEY_LICENSE, "").orEmpty().trim(),
            buyerEmail = p.getString(KEY_EMAIL, "").orEmpty().trim(),
            isLifetimeActive = p.getBoolean(KEY_ACTIVE, false),
            merchantAutoVerifyEnabled = p.getBoolean(KEY_MERCHANT_AUTO, false),
            lastMerchantMatchLog = p.getString(KEY_MERCHANT_LOG, "").orEmpty()
        )
    }

    fun saveStoreFirebaseUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FB_URL, url.trim().trimEnd('/'))
            .apply()
    }

    fun setMerchantAutoVerify(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MERCHANT_AUTO, enabled)
            .apply()
    }

    fun recordMerchantLog(context: Context, log: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MERCHANT_LOG, log.take(180))
            .apply()
    }

    /**
     * Pings Firebase RTDB (`aura_users/{deviceId}.json`) in background so your Admin Panel
     * tracks exact total installed users & active Pro devices in real time.
     */
    fun pingUserTelemetryAsync(context: Context, appVersion: String = "12.9.0") {
        val st = loadState(context)
        val base = st.storeFirebaseUrl
        if (!base.startsWith("https://")) return
        val devId = getDeviceLockId(context)
        Thread {
            runCatching {
                val payload = JsonObject().apply {
                    addProperty("deviceId", devId)
                    addProperty("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    addProperty("androidVersion", Build.VERSION.RELEASE ?: "")
                    addProperty("appVersion", appVersion)
                    addProperty("isLifetimeActive", st.isLifetimeActive)
                    addProperty("licenseKey", st.licenseKey)
                    addProperty("email", st.buyerEmail)
                    addProperty("lastSeenMs", System.currentTimeMillis())
                }
                val req = Request.Builder()
                    .url("$base/aura_users/$devId.json")
                    .put(payload.toString().toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }.start()
    }

    /**
     * Verifies a One-Time Lifetime License Key (`AURA-LIFE-XXXX-XXXX`) against Firebase RTDB
     * and binds it permanently to this phone's unique Android ID (1 License = 1 Device).
     */
    fun activateLifetimeLicense(context: Context, rawKey: String, buyerEmail: String): Pair<Boolean, String> {
        val st = loadState(context)
        val base = st.storeFirebaseUrl
        if (!base.startsWith("https://")) {
            return false to "Please set your Store Firebase RTDB URL first."
        }
        val key = rawKey.trim().uppercase()
        if (key.length < 8) {
            return false to "Invalid License Key format."
        }
        val thisDeviceId = getDeviceLockId(context)

        return try {
            val getReq = Request.Builder()
                .url("$base/aura_licenses/$key.json")
                .get()
                .build()
            val bodyStr = httpClient.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) return false to "Server error (${resp.code})."
                resp.body?.string().orEmpty()
            }
            if (bodyStr.isBlank() || bodyStr == "null") {
                return false to "License Key not found. Check your key or wait for verification."
            }
            val obj = JsonParser.parseString(bodyStr).asJsonObject
            val isActive = obj.get("active")?.asBoolean ?: false
            if (!isActive) {
                return false to "This License Key has been revoked by Admin."
            }
            val boundDevice = obj.get("deviceId")?.asString.orEmpty().trim()
            if (boundDevice.isNotBlank() && boundDevice != thisDeviceId) {
                return false to "License Key is already bound to another device (1-Device Lock)."
            }

            // Bind permanently to this device in Firebase
            obj.addProperty("deviceId", thisDeviceId)
            obj.addProperty("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            if (buyerEmail.isNotBlank()) obj.addProperty("email", buyerEmail.trim())
            obj.addProperty("boundAtMs", System.currentTimeMillis())

            val putReq = Request.Builder()
                .url("$base/aura_licenses/$key.json")
                .put(obj.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(putReq).execute().use { resp ->
                if (!resp.isSuccessful) return false to "Could not bind device (${resp.code})."
            }

            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LICENSE, key)
                .putString(KEY_EMAIL, buyerEmail.trim())
                .putBoolean(KEY_ACTIVE, true)
                .apply()

            pingUserTelemetryAsync(context)
            true to "AURA OS Lifetime License activated & locked to this device!"
        } catch (e: Exception) {
            false to "Activation failed: ${e.message ?: "network error"}"
        }
    }
}
