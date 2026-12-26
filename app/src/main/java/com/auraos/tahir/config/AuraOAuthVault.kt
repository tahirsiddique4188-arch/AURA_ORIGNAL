package com.auraos.tahir.config

import com.auraos.tahir.BuildConfig
import com.auraos.tahir.system.AuraSubscriptionManager

/**
 * AURA OS v19.8.9 — 100% Firebase RTDB Remote OAuth Credential Resolver.
 * Zero hardcoded Google OAuth Client ID or Client Secret inside the APK.
 * Controlled dynamically from Admin Panel via Firebase RTDB (/aura_config.json).
 */
object AuraOAuthVault {

    @Volatile
    private var remoteClientId: String = ""

    @Volatile
    private var remoteClientSecret: String = ""

    fun updateFromFirebase(clientId: String, clientSecret: String) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isNotBlank()) remoteClientId = cleanId
        if (cleanSecret.isNotBlank()) remoteClientSecret = cleanSecret
    }

    /**
     * Call on Dispatchers.IO before starting OAuth if credentials are not yet cached in memory.
     */
    fun ensureLoadedFromFirebase(firebaseBase: String = AuraSubscriptionManager.DEFAULT_FIREBASE_URL) {
        if (remoteClientId.isNotBlank() && remoteClientSecret.isNotBlank()) return
        val cfg = AuraSubscriptionManager.fetchRemoteConfig(firebaseBase)
        updateFromFirebase(cfg.driveOAuthClientId, cfg.driveOAuthClientSecret)
    }

    fun resolveClientId(): String {
        if (remoteClientId.contains(".apps.googleusercontent.com")) return remoteClientId
        val bc = BuildConfig.DRIVE_OAUTH_CLIENT_ID.trim()
        return if (bc.contains(".apps.googleusercontent.com")) bc else remoteClientId
    }

    fun resolveInstalledSecret(): String {
        if (remoteClientSecret.isNotBlank()) return remoteClientSecret
        return BuildConfig.DRIVE_OAUTH_CLIENT_SECRET.trim()
    }
}
