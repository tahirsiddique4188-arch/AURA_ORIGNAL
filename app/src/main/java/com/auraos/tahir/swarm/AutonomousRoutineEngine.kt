package com.auraos.tahir.swarm

import android.content.Context
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.system.AuraAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch

/**
 * AURA OS v10.0 FINAL — Continuous Autonomous Routine & Smart Auto-Scroll Engine.
 * Enables 100% hands-free repeating tasks & endless watching loops until the user says "Stop":
 *  - YouTube Shorts auto-watch & auto-scroll when each Short finishes
 *  - Instagram Reels / Facebook Reels auto-watch & auto-scroll
 *  - Generic Feed / Page auto-scroll
 *  - Any repeating gesture (tap_text, swipe_up/down/left/right, back)
 *  - Repeating Swarm AI goals on an interval
 */
class AutonomousRoutineEngine(
    private val context: Context,
    private val deviceExecutor: DeviceActionExecutor,
    private val onStatusSpeech: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var activeJob: Job? = null
    @Volatile
    var activeLabel: String = ""
        private set
    @Volatile
    var completedCycles: Int = 0
        private set

    fun isRunning(): Boolean = activeJob?.isActive == true

    /**
     * v19.7.0: Stops the running routine immediately. Loops now test the coroutine's OWN context
     * (not the engine-wide scope, which never cancels), so cancelling activeJob ends every loop
     * at its next suspension point. The overlay is hidden on the main thread via its epoch guard.
     */
    fun stopRoutine(silent: Boolean = false): String {
        val wasRunning = isRunning()
        val prevLabel = activeLabel
        val cycles = completedCycles
        activeJob?.cancel()
        activeJob = null
        activeLabel = ""
        completedCycles = 0
        com.auraos.tahir.system.AuraAiCursorOverlay.hide()
        AuraRuntimeHub.pushAgentActivity("Nova · Stopped continuous routine")
        return if (wasRunning) {
            val msg = "Stopped '$prevLabel' after $cycles cycle(s)."
            if (!silent) onStatusSpeech("[SWARM_REPORT_ONLY] $msg")
            msg
        } else {
            "No continuous routine was running."
        }
    }

    fun startRoutine(
        mode: String,
        appName: String = "",
        targetText: String = "",
        intervalSec: Int = 0,
        maxCycles: Int = 0,
        goal: String = "",
        settings: AuraSettings? = null,
        swarmOrchestrator: SwarmOrchestrator? = null
    ): Pair<Boolean, String> {
        val acc = AuraAccessibilityService.instance
        if (acc == null) {
            return false to "AURA Accessibility Service is not enabled. Enable it once in Control Center -> Permissions for hands-free automation."
        }

        // Cancel any previous routine cleanly
        activeJob?.cancel()
        completedCycles = 0

        val normMode = mode.trim().lowercase()
        val label = when (normMode) {
            "youtube_shorts", "shorts" -> "YouTube Shorts Auto-Scroll"
            "instagram_reels", "reels" -> "Instagram Reels Auto-Scroll"
            "facebook_reels" -> "Facebook Reels Auto-Scroll"
            "feed_scroll", "auto_scroll" -> "Auto-Scroll ${appName.ifBlank { "Screen" }}"
            "repeat_gesture" -> "Repeat ${targetText.ifBlank { "swipe_up" }}"
            "repeat_goal" -> "Repeat Goal: ${goal.take(40)}"
            else -> "Continuous Routine ($normMode)"
        }
        activeLabel = label
        AuraRuntimeHub.pushAgentActivity("Nova · Started $label")

        activeJob = scope.launch {
            try {
                when (normMode) {
                    "youtube_shorts", "shorts" -> runShortsReelsLoop(
                        appQuery = "YouTube",
                        tabLabels = listOf("Shorts"),
                        directFallbackUrl = "https://www.youtube.com/shorts",
                        defaultDwellSec = if (intervalSec > 0) intervalSec else 22,
                        maxCycles = maxCycles
                    )
                    "instagram_reels", "reels" -> runShortsReelsLoop(
                        appQuery = "Instagram",
                        tabLabels = listOf("Reels", "Reels tab"),
                        directFallbackUrl = "",
                        defaultDwellSec = if (intervalSec > 0) intervalSec else 20,
                        maxCycles = maxCycles
                    )
                    "facebook_reels" -> runShortsReelsLoop(
                        appQuery = "Facebook",
                        tabLabels = listOf("Reels", "Video"),
                        directFallbackUrl = "",
                        defaultDwellSec = if (intervalSec > 0) intervalSec else 20,
                        maxCycles = maxCycles
                    )
                    "feed_scroll", "auto_scroll" -> runFeedScrollLoop(
                        appQuery = appName,
                        direction = if (targetText.lowercase().contains("down")) "down" else "up",
                        intervalSec = if (intervalSec > 0) intervalSec else 7,
                        maxCycles = maxCycles
                    )
                    "repeat_gesture" -> runRepeatGestureLoop(
                        appQuery = appName,
                        gesture = targetText.ifBlank { "swipe_up" },
                        intervalSec = if (intervalSec > 0) intervalSec else 5,
                        maxCycles = maxCycles
                    )
                    "repeat_goal" -> runRepeatGoalLoop(
                        goal = goal.ifBlank { targetText },
                        intervalSec = if (intervalSec > 0) intervalSec else 30,
                        maxCycles = maxCycles,
                        settings = settings,
                        swarmOrchestrator = swarmOrchestrator
                    )
                    else -> runFeedScrollLoop(
                        appQuery = appName,
                        direction = "up",
                        intervalSec = if (intervalSec > 0) intervalSec else 10,
                        maxCycles = maxCycles
                    )
                }
            } catch (_: CancellationException) {
                // Clean user stop
            } catch (e: Exception) {
                AuraRuntimeHub.pushAgentActivity("Nova · Routine error: ${e.message?.take(60)}")
                onStatusSpeech("[SWARM_REPORT_ONLY] Continuous routine paused: ${e.message ?: "error"}")
            } finally {
                if (activeLabel == label) {
                    activeLabel = ""
                }
            }
        }

        val limitDesc = if (maxCycles > 0) "for $maxCycles cycles" else "continuously until you say Stop"
        return true to "Started $label ($limitDesc). Just say 'Stop' anytime to end it."
    }

    /**
     * Opens YouTube/Instagram/Facebook, enters Shorts/Reels, watches each video until it finishes
     * (using live Accessibility progress/duration detection + smart adaptive dwell fallback),
     * auto-skips ads, and smoothly swipes up to the next video.
     */
    private suspend fun runShortsReelsLoop(
        appQuery: String,
        tabLabels: List<String>,
        directFallbackUrl: String,
        defaultDwellSec: Int,
        maxCycles: Int
    ) {
        val acc = AuraAccessibilityService.instance ?: return

        // Step 1: Open target app
        val (opened, _) = deviceExecutor.openAppDynamic(appQuery)
        if (!opened && directFallbackUrl.isNotBlank()) {
            deviceExecutor.openUrl(directFallbackUrl)
        }
        delay(2600L)

        // Step 2: Tap Shorts / Reels tab if visible
        var enteredFeed = false
        for (attempt in 1..3) {
            for (tab in tabLabels) {
                if (acc.tapByText(tab).first) {
                    enteredFeed = true
                    break
                }
            }
            if (enteredFeed) break
            delay(1000L)
        }
        if (!enteredFeed && directFallbackUrl.isNotBlank()) {
            deviceExecutor.openUrl(directFallbackUrl)
            delay(2200L)
        } else {
            delay(1800L)
        }

        AuraRuntimeHub.pushAgentActivity("Nova · Watching $appQuery & auto-scrolling on finish")

        // Step 3: Continuous Watch-Until-End & Swipe Loop
        while (currentCoroutineContext().isActive) {
            if (maxCycles > 0 && completedCycles >= maxCycles) {
                onStatusSpeech("[SWARM_REPORT_ONLY] Finished watching $completedCycles $appQuery videos.")
                break
            }

            val startMs = System.currentTimeMillis()
            var maxSeenProgress = 0f
            var detectedDurationMs = (defaultDwellSec.coerceIn(6, 90)) * 1000L
            val initialInfo = acc.inspectActivePlayback()
            if (initialInfo.durationSec != null && initialInfo.durationSec in 5..95) {
                detectedDurationMs = (initialInfo.durationSec * 1000L) + 400L
            }

            // Poll every 1.1s while video plays
            while (currentCoroutineContext().isActive) {
                delay(1100L)
                val elapsed = System.currentTimeMillis() - startMs

                // Auto-skip ads if "Skip" / "Skip Ad" appears
                val liveInfo = acc.inspectActivePlayback()
                if (liveInfo.hasSkipAdButton) {
                    acc.tapByText("Skip")
                    delay(800L)
                    continue
                }

                // Update duration if newly exposed
                if (liveInfo.durationSec != null && liveInfo.durationSec in 5..95) {
                    detectedDurationMs = (liveInfo.durationSec * 1000L) + 400L
                }

                val prog = liveInfo.progressFraction
                if (prog != null) {
                    // Case A: Progress reached end (>= 93%)
                    if (prog >= 0.93f && elapsed >= 3500L) {
                        break
                    }
                    // Case B: Short looped back to start after playing past 70%
                    if (maxSeenProgress >= 0.70f && prog <= 0.16f && elapsed >= 4500L) {
                        break
                    }
                    if (prog > maxSeenProgress) maxSeenProgress = prog
                }

                // Fallback adaptive completion timer (when app hides SeekBar accessibility node)
                if (elapsed >= detectedDurationMs) {
                    break
                }
            }

            if (!currentCoroutineContext().isActive) break

            // Perform clean upward swipe to next Short / Reel
            val swiped = acc.swipe("up")
            completedCycles++
            AuraRuntimeHub.pushAgentActivity("Nova · Auto-scrolled #$completedCycles ($appQuery)")
            if (!swiped) {
                delay(700L)
                acc.swipe("up")
            }
            delay(900L)
        }
    }

    private suspend fun runFeedScrollLoop(
        appQuery: String,
        direction: String,
        intervalSec: Int,
        maxCycles: Int
    ) {
        val acc = AuraAccessibilityService.instance ?: return
        if (appQuery.isNotBlank()) {
            deviceExecutor.openAppDynamic(appQuery)
            delay(2200L)
        }
        val waitMs = (intervalSec.coerceIn(2, 120)) * 1000L
        while (currentCoroutineContext().isActive) {
            if (maxCycles > 0 && completedCycles >= maxCycles) {
                onStatusSpeech("[SWARM_REPORT_ONLY] Completed $completedCycles auto-scroll cycles.")
                break
            }
            delay(waitMs)
            if (!currentCoroutineContext().isActive) break
            acc.swipe(direction)
            completedCycles++
            AuraRuntimeHub.pushAgentActivity("Nova · Scrolled $direction (#$completedCycles)")
        }
    }

    private suspend fun runRepeatGestureLoop(
        appQuery: String,
        gesture: String,
        intervalSec: Int,
        maxCycles: Int
    ) {
        val acc = AuraAccessibilityService.instance ?: return
        if (appQuery.isNotBlank()) {
            deviceExecutor.openAppDynamic(appQuery)
            delay(2000L)
        }
        val waitMs = (intervalSec.coerceIn(2, 300)) * 1000L
        val g = gesture.trim()
        val gLow = g.lowercase()
        while (currentCoroutineContext().isActive) {
            if (maxCycles > 0 && completedCycles >= maxCycles) {
                onStatusSpeech("[SWARM_REPORT_ONLY] Completed $completedCycles repeats of $g.")
                break
            }
            when {
                gLow == "swipe_up" || gLow == "scroll_down" -> acc.swipe("up")
                gLow == "swipe_down" || gLow == "scroll_up" -> acc.swipe("down")
                gLow == "swipe_left" -> acc.swipe("left")
                gLow == "swipe_right" -> acc.swipe("right")
                gLow == "back" -> acc.performSystemGlobalAction("BACK")
                else -> acc.tapByText(g)
            }
            completedCycles++
            AuraRuntimeHub.pushAgentActivity("Nova · Repeat '$g' (#$completedCycles)")
            delay(waitMs)
        }
    }

    private suspend fun runRepeatGoalLoop(
        goal: String,
        intervalSec: Int,
        maxCycles: Int,
        settings: AuraSettings?,
        swarmOrchestrator: SwarmOrchestrator?
    ) {
        if (goal.isBlank() || settings == null || swarmOrchestrator == null) return
        val waitMs = (intervalSec.coerceIn(10, 600)) * 1000L
        while (currentCoroutineContext().isActive) {
            if (maxCycles > 0 && completedCycles >= maxCycles) {
                onStatusSpeech("[SWARM_REPORT_ONLY] Completed $completedCycles repeating goal runs.")
                break
            }
            completedCycles++
            swarmOrchestrator.dispatchTask("[Loop #$completedCycles] $goal", "", settings)
            AuraRuntimeHub.pushAgentActivity("Nova · Dispatched repeating goal #$completedCycles")
            delay(waitMs)
        }
    }
}
