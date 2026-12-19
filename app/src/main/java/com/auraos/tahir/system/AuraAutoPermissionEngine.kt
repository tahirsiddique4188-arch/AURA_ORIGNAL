package com.auraos.tahir.system

import android.content.Context
import android.content.Intent
import com.auraos.tahir.MainActivity
import kotlinx.coroutines.delay

/**
 * AURA OS v18.4.0 — Universal Device-Agnostic Screen-Aware Auto-Permission Engine.
 * Works reliably across Samsung One UI, Xiaomi MIUI/HyperOS, Vivo FuntouchOS,
 * Oppo/Realme/OnePlus ColorOS/OxygenOS, Motorola, and Stock Android Pixel:
 * - Dynamically inspects the live Accessibility node tree (no hardcoded app-list guesses).
 * - Uses in-Settings Search bars when present to jump straight to "AURA OS" even on 300+ app phones.
 * - Scrolls dynamically with scroll-end detection (up to 14 scrolls) if no Search bar exists.
 * - Handles OEM risk-consent checkboxes & countdown confirmations cleanly without double-toggling.
 */
object AuraAutoPermissionEngine {

    private val SPECIAL_PERMISSION_ORDER = listOf(
        "battery",
        "overlay",
        "install_packages",
        "write_settings",
        "all_files",
        "exact_alarm",
        "notifications_listener",
        "dnd",
        "usage_stats",
        "default_assistant"
    )

    suspend fun autoEnableRemainingPermissions(
        context: Context,
        requestRuntimePermissions: (Array<String>) -> Unit,
        onProgress: (stepTitle: String, grantedCount: Int, totalCount: Int) -> Unit
    ): Pair<Int, Int> {
        val acc = AuraAccessibilityService.instance
        val initialList = PermissionManager.inspectAll(context)
        val totalCount = initialList.size
        if (acc == null) {
            val grantedNow = initialList.count { it.isGranted }
            return grantedNow to totalCount
        }

        // Phase 1: Auto-grant all missing Runtime Permissions (Camera, Phone, Contacts, SMS, Location, Calendar, Bluetooth)
        val missingRuntime = PermissionManager.getAllRuntimePermissions().filter { perm ->
            !PermissionManager.hasPermission(context, perm)
        }.toTypedArray()

        if (missingRuntime.isNotEmpty()) {
            val snap = PermissionManager.inspectAll(context)
            onProgress("Granting Runtime Permissions...", snap.count { it.isGranted }, totalCount)
            requestRuntimePermissions(missingRuntime)
            delay(1150L)

            var consecutiveMisses = 0
            for (attempt in 0 until 24) {
                val tapped = acc.tapPermissionAllowButton()
                if (tapped) {
                    consecutiveMisses = 0
                    delay(620L)
                    val cur = PermissionManager.inspectAll(context)
                    onProgress("Runtime Permissions Verified", cur.count { it.isGranted }, totalCount)
                } else {
                    consecutiveMisses++
                    delay(460L)
                    if (consecutiveMisses >= 5) break
                }
            }
        }

        // Phase 2: Auto-enable all missing Special System Settings Permissions dynamically per OEM
        for (permId in SPECIAL_PERMISSION_ORDER) {
            val liveAcc = AuraAccessibilityService.instance ?: break
            val statusBefore = PermissionManager.inspectAll(context)
            val targetItem = statusBefore.firstOrNull { it.id == permId } ?: continue
            if (targetItem.isGranted) continue

            onProgress("Calibrating ${targetItem.title}...", statusBefore.count { it.isGranted }, totalCount)
            try {
                PermissionManager.openSpecialPermissionSettings(context, permId)
            } catch (_: Exception) {
                continue
            }

            delay(950L)

            when (permId) {
                "battery" -> {
                    if (!liveAcc.tapPermissionAllowButton()) {
                        liveAcc.tapByText("Allow")
                    }
                    delay(520L)
                }

                "default_assistant" -> {
                    val (openedPicker, _) = liveAcc.tapByText("Digital assistant app")
                    if (!openedPicker) {
                        val (openedAlt, _) = liveAcc.tapByText("Default digital assistant")
                        if (!openedAlt) liveAcc.tapByText("Assist app")
                    }
                    delay(700L)
                    var picked = liveAcc.tapAppRowOrInlineSwitch("AURA OS")
                    if (!picked) {
                        val (t, _) = liveAcc.tapByText("AURA OS")
                        picked = t
                    }
                    if (picked) {
                        delay(550L)
                        confirmAnyOemDialog(liveAcc)
                    }
                }

                else -> {
                    handleUniversalSpecialPermissionPage(context, liveAcc, permId)
                }
            }

            val statusAfter = PermissionManager.inspectAll(context)
            onProgress(
                if (statusAfter.firstOrNull { it.id == permId }?.isGranted == true) {
                    "${targetItem.title} Active"
                } else {
                    "Checked ${targetItem.title}"
                },
                statusAfter.count { it.isGranted },
                totalCount
            )
        }

        // Return AURA OS cleanly to the foreground after auto-enabling system settings
        runCatching {
            val backIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(backIntent)
        }
        delay(550L)

        val finalList = PermissionManager.inspectAll(context)
        return finalList.count { it.isGranted } to finalList.size
    }

    private suspend fun handleUniversalSpecialPermissionPage(
        context: Context,
        liveAcc: AuraAccessibilityService,
        permId: String
    ) {
        if (isPermissionGrantedNow(context, permId)) return

        // Step 1: Check if "AURA OS" is already visible right now (either inline switch or row)
        var foundAuraRow = liveAcc.tapAppRowOrInlineSwitch("AURA OS")
        var toggled = false

        // Step 2: If not found immediately, inspect live Accessibility structure generically
        if (!foundAuraRow) {
            val isMultiAppList = liveAcc.isMultiAppSettingsListScreen()

            if (!isMultiAppList) {
                // Direct single-app toggle screen (most Android 11-15 devices)
                toggled = liveAcc.tapFirstUncheckedSwitchOrToggle()
            } else {
                // Multi-app list screen: try in-Settings Search bar first (instant on 300+ app devices!)
                val searched = liveAcc.trySearchAppInSettings("AURA OS")
                if (searched) {
                    delay(680L)
                    foundAuraRow = liveAcc.tapAppRowOrInlineSwitch("AURA OS")
                }

                // Fallback: dynamic scroll with scroll-end detection (up to 14 swipes)
                if (!foundAuraRow) {
                    var lastScreenSig = liveAcc.readVisibleScreenSummary(20)
                    var unchangedCount = 0
                    for (scrollTry in 0 until 14) {
                        liveAcc.swipe("up")
                        delay(480L)
                        if (liveAcc.tapAppRowOrInlineSwitch("AURA OS")) {
                            foundAuraRow = true
                            break
                        }
                        val nextSig = liveAcc.readVisibleScreenSummary(20)
                        if (nextSig == lastScreenSig) {
                            unchangedCount++
                            if (unchangedCount >= 2) break // Reached bottom of list cleanly
                        } else {
                            unchangedCount = 0
                            lastScreenSig = nextSig
                        }
                    }
                }
            }
        }

        // Step 3: If we tapped the AURA OS row, confirm any dialog first, then flip detail switch ONLY if still not granted
        if (foundAuraRow) {
            delay(680L)
            confirmAnyOemDialog(liveAcc)
            if (!isPermissionGrantedNow(context, permId) && !liveAcc.isMultiAppSettingsListScreen()) {
                toggled = liveAcc.tapFirstUncheckedSwitchOrToggle()
            }
        }

        // Step 4: Confirm any post-toggle OEM dialog (Samsung / Pixel / MIUI risk consent / ColorOS / Vivo)
        if (toggled || foundAuraRow) {
            delay(520L)
            confirmAnyOemDialog(liveAcc)
        }
    }

    private suspend fun confirmAnyOemDialog(liveAcc: AuraAccessibilityService) {
        if (liveAcc.handleOemRiskConsentIfPresent()) {
            delay(450L)
        }
        if (liveAcc.tapPermissionAllowButton()) {
            delay(420L)
            return
        }
        // Handle short OEM confirmation countdowns (e.g. MIUI/HyperOS secondary dialog)
        delay(650L)
        liveAcc.tapPermissionAllowButton()
        delay(350L)
    }

    private fun isPermissionGrantedNow(context: Context, permId: String): Boolean {
        return PermissionManager.inspectAll(context).firstOrNull { it.id == permId }?.isGranted == true
    }
}
