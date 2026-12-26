package com.auraos.tahir.swarm

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * AURA OS v20.0.0 — Google ARTEMIS SOTA Mobile Automation Engine (Native Kotlin Port).
 *
 * Ports the 5 core techniques from Google ARTEMIS (99%+ AndroidWorld SOTA) cleanly for Android:
 * 1. Overlap & Occlusion Analyzer (flags clickable elements covered by popups/overlays).
 * 2. Dual Screen-Diff Verifier (Accessibility Tree hash + fast JPEG perceptual byte diff).
 * 3. Stagnation & Incident Tracker (breaks blind retry loops after 2 no-change steps).
 * 4. Compact Step Capsule Memory (keeps recent 5 steps verbatim, compresses older eras).
 * 5. ARTEMIS Flash Cognitive Protocol (Turn-1 Milestones, T+mm:ss clock, atomic click_sequence).
 */
object ArtemisAutomationEngine {

    private data class Box(val id: Int, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Long get() = max(0, right - left).toLong() * max(0, bottom - top).toLong()
    }

    /**
     * Parses the Accessibility UI tree JSON array and annotates any element whose bounding box
     * is >= 38% covered by a later (higher z-order) sibling/overlay element.
     */
    fun annotateUiTreeWithOverlaps(uiTreeJson: String): String {
        val arr = runCatching { JsonParser.parseString(uiTreeJson).asJsonArray }.getOrNull()
            ?: return uiTreeJson
        if (arr.size() <= 1) return uiTreeJson

        val boxes = mutableListOf<Pair<JsonObject, Box?>>()
        for (i in 0 until arr.size()) {
            val obj = runCatching { arr[i].asJsonObject }.getOrNull() ?: continue
            val id = obj.get("id")?.asInt ?: i
            val box = extractBox(obj, id)
            boxes.add(obj to box)
        }

        val outArr = JsonArray()
        for (i in boxes.indices) {
            val (obj, b1) = boxes[i]
            val copy = obj.deepCopy()
            if (b1 != null && b1.area > 0L) {
                var coveredBy = -1
                for (j in (i + 1) until boxes.size) {
                    val (_, b2) = boxes[j]
                    if (b2 == null || b2.area <= 0L) continue
                    val interW = min(b1.right, b2.right) - max(b1.left, b2.left)
                    val interH = min(b1.bottom, b2.bottom) - max(b1.top, b2.top)
                    if (interW > 0 && interH > 0) {
                        val interArea = interW.toLong() * interH.toLong()
                        val ratio = interArea.toDouble() / b1.area.toDouble()
                        if (ratio >= 0.38 && b2.area < b1.area * 6L) {
                            coveredBy = b2.id
                            break
                        }
                    }
                }
                if (coveredBy >= 0) {
                    copy.addProperty("overlap_warning", "partially covered by #$coveredBy")
                }
            }
            outArr.add(copy)
        }
        return outArr.toString()
    }

    private fun extractBox(obj: JsonObject, id: Int): Box? {
        val boundsEl = obj.get("bounds") ?: return null
        if (boundsEl.isJsonArray) {
            val a = boundsEl.asJsonArray
            if (a.size() >= 4) {
                return runCatching {
                    Box(id, a[0].asInt, a[1].asInt, a[2].asInt, a[3].asInt)
                }.getOrNull()
            }
        } else if (boundsEl.isJsonPrimitive) {
            val s = boundsEl.asString
            val nums = Regex("-?\\d+").findAll(s).map { it.value.toInt() }.toList()
            if (nums.size >= 4) {
                return Box(id, nums[0], nums[1], nums[2], nums[3])
            }
        } else if (boundsEl.isJsonObject) {
            val o = boundsEl.asJsonObject
            val l = o.get("left")?.asInt ?: o.get("x")?.asInt ?: return null
            val t = o.get("top")?.asInt ?: o.get("y")?.asInt ?: return null
            val r = o.get("right")?.asInt ?: (l + (o.get("width")?.asInt ?: 0))
            val b = o.get("bottom")?.asInt ?: (t + (o.get("height")?.asInt ?: 0))
            return Box(id, l, t, r, b)
        }
        return null
    }

    /**
     * Lightweight visual diff between two base64 JPEG frames (sampled across 96 evenly spaced offsets).
     * Detects visual changes inside WebViews, Games, and Video Players even when Accessibility Tree is static.
     */
    fun hasVisualFrameChange(beforeB64: String?, afterB64: String?): Boolean {
        if (beforeB64.isNullOrBlank() || afterB64.isNullOrBlank()) return true
        val lenDiff = abs(beforeB64.length - afterB64.length).toDouble() / max(1, beforeB64.length).toDouble()
        if (lenDiff >= 0.015) return true
        val minLen = min(beforeB64.length, afterB64.length)
        if (minLen < 200) return beforeB64 != afterB64
        val start = minLen / 8
        val end = minLen - (minLen / 8)
        val stride = max(1, (end - start) / 96)
        var diffs = 0
        var samples = 0
        var i = start
        while (i < end) {
            if (beforeB64[i] != afterB64[i]) diffs++
            samples++
            i += stride
        }
        return samples > 0 && (diffs.toDouble() / samples.toDouble()) >= 0.08
    }

    data class StepRecord(
        val step: Int,
        val clockTag: String,
        val action: String,
        val targetSig: String,
        val intent: String,
        val outcome: String,
        val screenChanged: Boolean
    )

    class SessionTracker(private val startedAtMs: Long = System.currentTimeMillis()) {
        private val records = mutableListOf<StepRecord>()
        var consecutiveNoChange: Int = 0
            private set
        var lastActionSignature: String = ""
            private set
        var openIncident: String = ""
            private set
        var planMilestones: String = ""

        fun clockTag(): String {
            val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
            val mm = elapsedSec / 60L
            val ss = elapsedSec % 60L
            return String.format(java.util.Locale.US, "T+%02d:%02d", mm, ss)
        }

        fun recordStep(
            step: Int,
            action: String,
            targetSig: String,
            intent: String,
            detail: String,
            screenChanged: Boolean
        ): String {
            val tag = clockTag()
            val passiveAction = action in setOf("wait", "open_app", "list_apps")
            val effectiveChanged = screenChanged || passiveAction

            val outcomeNote = if (effectiveChanged) {
                consecutiveNoChange = 0
                openIncident = ""
                "$detail | Screen updated"
            } else {
                consecutiveNoChange++
                val repeatedSame = (targetSig.isNotBlank() && targetSig == lastActionSignature)
                openIncident = when {
                    consecutiveNoChange >= 2 || repeatedSame ->
                        "STAGNATION_ALERT ($tag): Action '$action' ($targetSig) produced NO visible screen change ($consecutiveNoChange consecutive times). Do NOT tap the same target again. Check for popups/overlays, scroll to reveal the real control, use click_sequence for auto-hiding controls, or try an alternative path."
                    else ->
                        "NO_CHANGE_NOTICE ($tag): Previous '$action' did not visibly change the screen. Verify whether a popup blocked it, loading is still in progress (use wait), or a different element is needed."
                }
                "$detail | NO_UI_CHANGE"
            }

            lastActionSignature = targetSig
            records.add(
                StepRecord(
                    step = step,
                    clockTag = tag,
                    action = action,
                    targetSig = targetSig,
                    intent = intent,
                    outcome = outcomeNote,
                    screenChanged = effectiveChanged
                )
            )
            return outcomeNote
        }

        /**
         * ARTEMIS Compact Step Capsule:
         * - Compresses steps older than the last 5 into a dense factual Era Capsule.
         * - Keeps the latest 5 steps verbatim with T+mm:ss timestamps.
         */
        fun buildCompressedHistory(): String {
            if (records.isEmpty()) return ""
            return buildString {
                if (planMilestones.isNotBlank()) {
                    appendLine("MILESTONES: $planMilestones")
                }
                val keepRecent = 5
                if (records.size > keepRecent) {
                    val oldPart = records.subList(0, records.size - keepRecent)
                    val first = oldPart.first()
                    val last = oldPart.last()
                    val condensed = oldPart.joinToString("; ") { r ->
                        val mark = if (r.screenChanged) "ok" else "no-change"
                        "#${r.step} ${r.action}(${r.intent.take(36)})[$mark]"
                    }
                    appendLine("[Era Capsule | Steps ${first.step}-${last.step} | ${first.clockTag}->${last.clockTag}]: $condensed")
                }
                val recent = records.takeLast(keepRecent)
                appendLine("RECENT STEPS:")
                recent.forEach { r ->
                    appendLine("- [${r.clockTag}] Step ${r.step}: ${r.intent} -> ${r.outcome}")
                }
                if (openIncident.isNotBlank()) {
                    appendLine("ACTIVE INCIDENT: $openIncident")
                }
            }.trim()
        }
    }

    fun buildArtemisFlashPrompt(
        goal: String,
        step: Int,
        screenW: Int,
        screenH: Int,
        clockTag: String,
        installedAppsSummary: String,
        compressedHistory: String,
        annotatedUiTree: String
    ): String {
        return buildString {
            appendLine("# CURRENT OBSERVATION [$clockTag] (ARTEMIS Flash Mobile Agent · Screen ${screenW}x${screenH})")
            appendLine("OBJECTIVE: $goal")
            if (step == 1 && installedAppsSummary.isNotBlank()) {
                appendLine("INSTALLED APPS (live): $installedAppsSummary")
            }
            if (compressedHistory.isNotBlank()) {
                appendLine(compressedHistory)
            }
            appendLine("--- VISIBLE UI ELEMENTS (with numeric id & overlap warnings) ---")
            appendLine(annotatedUiTree.take(7800))
            appendLine()
            appendLine("# ARTEMIS EXECUTION RULES:")
            appendLine("1. PREFER ELEMENT INDEX: Use action='tap_node' with exact 'node_id' (integer matching UI list & red [id] badge) whenever available. Heed 'overlap_warning' — dismiss covering overlays/popups first!")
            appendLine("2. TEXT & COORDINATE FALLBACK: Use action='tap_text' for clear visible labels, or action='click' with 0..1000 normalized (x,y) + clear 'target_description' ONLY for unlisted canvas/video/game controls.")
            appendLine("3. TIME-SENSITIVE TRANSIENT UI (ATOMIC CHAIN): For auto-hiding video controls, fading toolbars, or dropdown menus that disappear during thinking latency, use action='click_sequence' with 'sequence':[[x1,y1],[x2,y2]] (0..1000 scale) to tap trigger + target 55ms apart atomically!")
            appendLine("4. STATE DRIFT & WAITING: If a page, ad countdown, or spinner is still loading, use action='wait' (1-8s). Adapt smoothly if an ad auto-skipped or page redirected.")
            appendLine("5. STAGNATION PREVENTION: If ACTIVE INCIDENT warns of NO_UI_CHANGE, NEVER blindly repeat the same tap — scroll, press back, dismiss popups, or pick a different element.")
            appendLine("6. SAFETY & COMPLETION: Use action='confirm' ONLY before paying money, deleting important data, or granting risky permissions. Use action='done' immediately once the objective is visibly satisfied.")
            if (step == 1) {
                appendLine("7. TURN 1 MILESTONES: Include a brief 'milestones' string decomposing the goal into 2-4 visual milestones.")
            }
            appendLine("Return ONLY a single raw JSON object (no markdown):")
            appendLine("""{"action":"tap_node|tap_text|click|click_sequence|type|long_press|swipe|open_app|back|home|wait|done|confirm","node_id":-1,"text_target":"","target_description":"","x":500,"y":500,"end_x":500,"end_y":250,"sequence":[[500,500],[500,500]],"text":"","press_enter":false,"app_name":"","seconds":2,"milestones":"","intent":"short human reason"}""")
        }
    }
}
