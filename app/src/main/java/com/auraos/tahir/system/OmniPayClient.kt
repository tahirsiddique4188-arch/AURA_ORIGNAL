package com.auraos.tahir.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * AURA OS v20.0.1 — OmniPay Cloud SaaS Hosted UPI Checkout & Subscription Verifier.
 * API Key is loaded dynamically from Firebase (/aura_config.json) set via AURA OS Admin Panel
 * so keys can be rotated anytime with zero hardcoded secrets in the APK.
 */
object OmniPayClient {

    const val DEFAULT_BASE_URL = "https://omnipay-gateway-pro.onrender.com"

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun normalizeBaseUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }
        return if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "https://$clean"
    }

    /**
     * Creates an OmniPay hosted UPI order and launches the checkout URL in the browser.
     * Returns (ok, checkoutUrlOrErrorMessage).
     */
    fun createOrderAndOpenCheckout(
        context: Context,
        baseUrl: String,
        apiKey: String,
        userEmail: String,
        amount: Double,
        planDays: Int = 30
    ): Pair<Boolean, String> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return false to "OmniPay API Key is not configured in Admin Panel."
        }
        val cleanEmail = userEmail.trim().lowercase(Locale.US)
        if (!cleanEmail.contains("@")) {
            return false to "Sign in with Google first before starting payment."
        }
        val base = normalizeBaseUrl(baseUrl)
        return runCatching {
            val payload = JsonObject().apply {
                addProperty("amount", amount.coerceAtLeast(1.0))
                addProperty("userId", cleanEmail)
                addProperty("planId", "pro")
                addProperty("planDays", planDays.coerceAtLeast(0))
            }
            val req = Request.Builder()
                .url("$base/api/v1/orders/create")
                .header("X-API-Key", cleanKey)
                .post(payload.toString().toRequestBody(jsonType))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                if (!resp.isSuccessful || json == null || !(json.get("ok")?.asBoolean ?: false)) {
                    val err = json?.get("error")?.asString ?: "OmniPay order failed (HTTP ${resp.code})"
                    return@use false to err
                }
                val checkoutUrl = json.getAsJsonObject("order")?.get("checkoutUrl")?.asString.orEmpty().trim()
                if (checkoutUrl.isBlank()) {
                    return@use false to "OmniPay did not return a checkout URL."
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(checkoutUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true to "OmniPay checkout opened. Return here after payment for instant auto-unlock."
            }
        }.getOrElse { ex ->
            false to "OmniPay connection error: ${ex.message ?: "check internet"}"
        }
    }

    /**
     * Verifies whether [userEmail] has an active unlocked subscription on OmniPay.
     * Returns true/false when server responds cleanly, or null on network/cold-start error.
     */
    fun verifySubscription(
        baseUrl: String,
        apiKey: String,
        userEmail: String
    ): Boolean? {
        val cleanKey = apiKey.trim()
        val cleanEmail = userEmail.trim().lowercase(Locale.US)
        if (cleanKey.isBlank() || !cleanEmail.contains("@")) return null
        val base = normalizeBaseUrl(baseUrl)
        return runCatching {
            val payload = JsonObject().apply {
                addProperty("userId", cleanEmail)
            }
            val req = Request.Builder()
                .url("$base/api/v1/subscriptions/verify")
                .header("X-API-Key", cleanKey)
                .post(payload.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val json = JsonParser.parseString(raw).asJsonObject
                json.get("unlocked")?.asBoolean ?: false
            }
        }.getOrNull()
    }
}
