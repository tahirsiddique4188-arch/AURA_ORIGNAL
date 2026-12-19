package com.auraos.tahir.system

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * AURA OS v12.9 — Owner-Only Zero-Fee Merchant UPI Auto-Verifier.
 * Runs silently on the app owner's phone inside AuraNotificationListener (OFF by default).
 * When a real UPI credit notification arrives (PhonePe / GPay / Paytm / BHIM / Bank SMS),
 * extracts the exact paise-tagged amount (e.g. 499.23) and optional 12-digit UTR,
 * matches any PENDING order in Firebase RTDB (`aura_orders.json`), and auto-issues
 * a live `AURA-LIFE-XXXX-XXXX` Lifetime License Key in under 5 seconds with ₹0 gateway fee!
 */
object MerchantUpiAutoVerifier {

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val paymentPackages = setOf(
        "com.fampay.in",
        "com.phonepe.app",
        "com.phonepe.app.business",
        "com.google.android.apps.nbu.paisa.user",
        "com.google.android.apps.nbu.paisa.merchant",
        "net.one97.paytm",
        "com.paytm.business",
        "in.org.npci.upiapp",
        "com.bharatpe.app",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms"
    )

    private val creditKeywords = listOf(
        "received", "credited", "paid you", "sent you", "deposited", "payment of"
    )

    private val amountRegex = Regex("""(?:₹|rs\.?|inr)\s*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val plainDecimalRegex = Regex("""\b(\d{2,6}\.\d{2})\b""")
    private val utrRegex = Regex("""\b(\d{12})\b""")

    fun onNotificationCaptured(context: Context, packageName: String, title: String, text: String) {
        val st = AuraLicenseManager.loadState(context)
        if (!st.merchantAutoVerifyEnabled) return
        val base = st.storeFirebaseUrl
        if (!base.startsWith("https://")) return

        val lowerPkg = packageName.lowercase(Locale.US)
        val combined = "$title $text"
        val lowerText = combined.lowercase(Locale.US)

        val isKnownPaymentApp = paymentPackages.any { lowerPkg.contains(it) } ||
            lowerPkg.contains("bank") || lowerPkg.contains("upi") || lowerPkg.contains("sms")
        if (!isKnownPaymentApp) return
        if (creditKeywords.none { lowerText.contains(it) }) return

        val amtStr = amountRegex.find(combined)?.groupValues?.getOrNull(1)?.replace(",", "")
            ?: plainDecimalRegex.find(combined)?.groupValues?.getOrNull(1)
            ?: return
        val paidAmount = amtStr.toDoubleOrNull() ?: return
        if (paidAmount < 1.0) return

        val detectedUtr = utrRegex.find(combined)?.groupValues?.getOrNull(1).orEmpty()

        Thread {
            matchAndApprovePendingOrder(context, base, paidAmount, detectedUtr)
        }.start()
    }

    private fun generateLifetimeKey(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun seg() = (1..4).map { chars.random() }.joinToString("")
        return "AURA-LIFE-${seg()}-${seg()}"
    }

    private fun matchAndApprovePendingOrder(
        context: Context,
        fbBase: String,
        paidAmount: Double,
        detectedUtr: String
    ) {
        runCatching {
            val req = Request.Builder().url("$fbBase/aura_orders.json").get().build()
            val raw = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                resp.body?.string().orEmpty()
            }
            if (raw.isBlank() || raw == "null") return
            val rootObj = JsonParser.parseString(raw).asJsonObject

            var matchedId: String? = null
            var matchedOrder: JsonObject? = null
            for (entry in rootObj.entrySet()) {
                val ord = runCatching { entry.value.asJsonObject }.getOrNull() ?: continue
                val status = ord.get("status")?.asString.orEmpty()
                if (!status.equals("PENDING", ignoreCase = true)) continue
                val exactAmt = ord.get("exactAmount")?.asDouble ?: continue
                val ordUtr = ord.get("utr")?.asString.orEmpty().trim()
                val amountMatches = abs(exactAmt - paidAmount) < 0.005
                val utrMatches = detectedUtr.isNotBlank() && ordUtr.isNotBlank() && ordUtr == detectedUtr
                if (amountMatches || utrMatches) {
                    matchedId = entry.key
                    matchedOrder = ord
                    break
                }
            }

            if (matchedId == null || matchedOrder == null) return

            val licenseKey = matchedOrder.get("licenseKey")?.asString?.takeIf { it.isNotBlank() }
                ?: generateLifetimeKey()
            matchedOrder.addProperty("status", "APPROVED")
            matchedOrder.addProperty("verifiedBy", "AUTO_UPI_PHONE")
            matchedOrder.addProperty("licenseKey", licenseKey)
            if (detectedUtr.isNotBlank() && matchedOrder.get("utr")?.asString.isNullOrBlank()) {
                matchedOrder.addProperty("utr", detectedUtr)
            }
            matchedOrder.addProperty("verifiedAtMs", System.currentTimeMillis())

            // 1. Update order status to APPROVED
            val putOrder = Request.Builder()
                .url("$fbBase/aura_orders/$matchedId.json")
                .put(matchedOrder.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(putOrder).execute().close()

            // 2. Write active Lifetime License Key to aura_licenses/{key}.json
            val licObj = JsonObject().apply {
                addProperty("licenseKey", licenseKey)
                addProperty("email", matchedOrder.get("buyerEmail")?.asString.orEmpty())
                addProperty("buyerName", matchedOrder.get("buyerName")?.asString.orEmpty())
                addProperty("planId", "lifetime")
                addProperty("active", true)
                addProperty("deviceId", "")
                addProperty("activatedAt", System.currentTimeMillis())
            }
            val putLic = Request.Builder()
                .url("$fbBase/aura_licenses/$licenseKey.json")
                .put(licObj.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(putLic).execute().close()

            AuraLicenseManager.recordMerchantLog(
                context,
                "Auto-approved $matchedId (₹${"%.2f".format(paidAmount)}) -> $licenseKey"
            )
        }
    }
}
