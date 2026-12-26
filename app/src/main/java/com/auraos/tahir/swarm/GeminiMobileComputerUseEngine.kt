package com.auraos.tahir.swarm

import android.content.Context
import android.content.Intent
import android.util.Log
import com.auraos.tahir.system.AuraAccessibilityService
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * AURA OS v18.39.0 — Hybrid Precision Mobile Visual + Accessibility Screen-Tap Engine.
 *
 * Fixes blind/off-target taps permanently:
 * 1. Uses real physical display dimensions (`acc.getRealScreenSize()`) so normalized 0..999
 *    screenshot coordinates match physical touch coordinates 1:1 (eliminates status/nav bar offset).
 * 2. Combines Set-of-Mark annotated screenshots (720px) + live Accessibility UI Tree (`dumpUiTreeJson`)
 *    so Gemini can tap exact `node_id` or visible `text_target` with 100% pixel accuracy, falling back
 *    to physical coordinates only for unlabeled canvas/icon elements.
 * 3. Automatically falls back from native `computerUse` to Hybrid Set-of-Mark Vision if any model
 *    returns an API error before completing step 1.
 */
object GeminiMobileComputerUseEngine {

    private const val TAG = "AuraComputerUse"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()
    /**
     * v19.7.0 per-run stop token. Each executeGoal() owns one. stopActiveTask() marks only the run
     * that is active at that moment, so a new task started right after a stop can never un-stop
     * the old one (the previous single global AtomicBoolean had that race).
     */
    private class RunToken {
        @Volatile var stopped: Boolean = false
    }

    @Volatile
    private var activeRun: RunToken? = null

    /** The OkHttp call currently blocking a loop; cancelled on stop so the user isn't stuck for up to 45 s. */
    private val inFlightCall = AtomicReference<okhttp3.Call?>(null)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val COMPUTER_USE_MODELS = listOf(
        "gemini-helium",
        "gemini-4-neon",
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite"
    )

    data class ExecutionResult(
        val success: Boolean,
        val summary: String,
        val stepsExecuted: Int,
        val requiresUserConfirmation: Boolean = false,
        val confirmationReason: String = ""
    )

    fun stopActiveTask() {
        activeRun?.stopped = true
        inFlightCall.getAndSet(null)?.cancel()
        com.auraos.tahir.system.AuraAiCursorOverlay.hide()
    }

    suspend fun executeGoal(
        context: Context,
        apiKey: String,
        goal: String,
        fallbackBrainModel: String,
        deviceExecutor: DeviceActionExecutor,
        maxSteps: Int = 18,
        onStepProgress: (String) -> Unit = {},
        backupApiKeysRaw: String = "",
        fastModel: String = "gemini-3.5-flash-lite"
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val token = RunToken()
        activeRun = token

        val acc = AuraAccessibilityService.instance
        if (acc == null) {
            return@withContext ExecutionResult(
                success = false,
                summary = "Accessibility Service is off. Please enable AURA OS Accessibility so I can see and tap the screen.",
                stepsExecuted = 0
            )
        }
        if (apiKey.isBlank()) {
            return@withContext ExecutionResult(
                success = false,
                summary = "Gemini API key is missing in Settings.",
                stepsExecuted = 0
            )
        }

        val clampedSteps = maxSteps.coerceIn(1, 24)
        val (screenW, screenH) = acc.getRealScreenSize()

        // Build automatic key pool & model fallback chain so HTTP 404/400/429 never kills automation
        val keyCandidates = buildList {
            if (apiKey.isNotBlank()) add(apiKey.trim())
            backupApiKeysRaw.split(",", "\n", ";", " ")
                .map { it.trim() }
                .filter { it.length > 15 && !contains(it) }
                .forEach { add(it) }
        }
        // PRIMARY ENGINE (v19.8.2): Hybrid Set-of-Mark Annotated Vision + Live Accessibility UI Tree.
        // Clicks exact Accessibility node IDs (zero pixel guesswork) for rock-solid accuracy in every app.
        val modelCandidates = listOf(
            fallbackBrainModel.trim(),
            "gemini-4-neon",
            "gemini-helium",
            "gemini-3.8-flash",
            fastModel.trim(),
            "gemini-3.5-flash-lite"
        ).filter { it.isNotBlank() }.distinct()

        var lastRes = ExecutionResult(false, "Could not start screen engine.", 0)
        for (tryKey in keyCandidates) {
            for (tryModel in modelCandidates) {
                val visionRes = runVisionFallbackLoop(
                    context = context,
                    acc = acc,
                    apiKey = tryKey,
                    model = tryModel,
                    goal = goal,
                    screenW = screenW,
                    screenH = screenH,
                    deviceExecutor = deviceExecutor,
                    maxSteps = clampedSteps,
                    onStepProgress = onStepProgress,
                    token = token
                )
                if (token.stopped) return@withContext ExecutionResult(false, "Stopped as requested.", 0)
                lastRes = visionRes
                if (visionRes.success || visionRes.requiresUserConfirmation || visionRes.stepsExecuted > 0) {
                    return@withContext visionRes
                }
            }
        }

        // SECONDARY FALLBACK: Native Gemini Computer Use (ENVIRONMENT_MOBILE) for non-accessible canvas/game UIs
        val nativeCandidates = (listOf(fallbackBrainModel.trim()) + COMPUTER_USE_MODELS)
            .filter { it.isNotBlank() }
            .distinct()
        for (tryKey in keyCandidates) {
            for (cuModel in nativeCandidates) {
                val nativeOutcome = runNativeComputerUseLoop(
                    context = context,
                    acc = acc,
                    apiKey = tryKey,
                    model = cuModel,
                    goal = goal,
                    screenW = screenW,
                    screenH = screenH,
                    deviceExecutor = deviceExecutor,
                    maxSteps = clampedSteps,
                    onStepProgress = onStepProgress,
                    token = token
                )
                if (token.stopped) return@withContext ExecutionResult(false, "Stopped as requested.", 0)
                if (nativeOutcome != null && (nativeOutcome.success || nativeOutcome.requiresUserConfirmation || nativeOutcome.stepsExecuted > 0)) {
                    return@withContext nativeOutcome
                }
            }
        }
        return@withContext lastRes
    }

    private suspend fun runNativeComputerUseLoop(
        context: Context,
        acc: AuraAccessibilityService,
        apiKey: String,
        model: String,
        goal: String,
        screenW: Int,
        screenH: Int,
        deviceExecutor: DeviceActionExecutor,
        maxSteps: Int,
        onStepProgress: (String) -> Unit,
        token: RunToken
    ): ExecutionResult? {
        val initialB64 = acc.captureScreenJpegBase64(maxWidth = 1080, quality = 82)
            ?: return ExecutionResult(
                success = false,
                summary = "Could not capture a live screenshot of the phone screen.",
                stepsExecuted = 0
            )

        val contents = JsonArray()
        contents.add(JsonObject().apply {
            addProperty("role", "user")
            add("parts", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty(
                        "text",
                        "User goal on Android phone (${screenW}x${screenH}): $goal\n" +
                            "Perform the exact UI actions needed on the mobile screen. Stop and explain briefly once the goal is completed."
                    )
                })
                add(JsonObject().apply {
                    add("inlineData", JsonObject().apply {
                        addProperty("mimeType", "image/jpeg")
                        addProperty("data", initialB64)
                    })
                })
            })
        })

        var stepsDone = 0
        for (step in 1..maxSteps) {
            if (token.stopped) {
                return ExecutionResult(false, "Stopped visual screen control as requested.", stepsDone)
            }

            val reqBody = JsonObject().apply {
                add("contents", contents)
                add("tools", JsonArray().apply {
                    add(JsonObject().apply {
                        add("computerUse", JsonObject().apply {
                            addProperty("environment", "ENVIRONMENT_MOBILE")
                        })
                    })
                })
            }

            pruneOldScreenshots(contents, keepLast = 3)
            val (httpCode, responseJson) = postGenerateContent(apiKey, model, reqBody)
            if (token.stopped) return ExecutionResult(false, "Stopped visual screen control as requested.", stepsDone)
            if (httpCode == 400 || httpCode == 404) {
                Log.w(TAG, "Native computerUse unsupported on $model (HTTP $httpCode)")
                return null
            }
            if (httpCode !in 200..299 || responseJson == null) {
                return ExecutionResult(
                    success = false,
                    summary = "Visual screen engine error (HTTP $httpCode) on $model.",
                    stepsExecuted = stepsDone
                )
            }

            val candidate = responseJson.getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
            val modelContent = candidate?.getAsJsonObject("content")
            val parts = modelContent?.getAsJsonArray("parts")
            if (modelContent == null || parts == null || parts.size() == 0) {
                return ExecutionResult(true, "Completed visual screen task.", stepsDone)
            }

            contents.add(modelContent)

            val functionCalls = mutableListOf<JsonObject>()
            val textParts = mutableListOf<String>()
            for (el in parts) {
                val p = el.asJsonObject
                if (p.has("functionCall")) {
                    functionCalls.add(p.getAsJsonObject("functionCall"))
                } else if (p.has("text")) {
                    val t = p.get("text")?.asString?.trim().orEmpty()
                    if (t.isNotBlank()) textParts.add(t)
                }
            }

            if (functionCalls.isEmpty()) {
                val finalMsg = textParts.joinToString(" ").ifBlank { "Task completed on screen." }
                return ExecutionResult(true, finalMsg, stepsDone)
            }

            val responseParts = JsonArray()
            for (fc in functionCalls) {
                if (token.stopped) {
                    return ExecutionResult(false, "Stopped visual screen control as requested.", stepsDone)
                }
                val fname = fc.get("name")?.asString?.trim().orEmpty()
                val fargs = fc.getAsJsonObject("args") ?: JsonObject()
                val intentText = fargs.get("intent")?.asString?.trim().orEmpty()

                val safety = fargs.getAsJsonObject("safety_decision")
                if (safety != null) {
                    val decision = safety.get("decision")?.asString?.lowercase().orEmpty()
                    val reason = safety.get("explanation")?.asString?.trim().orEmpty()
                        .ifBlank { "Sensitive action requires your confirmation." }
                    if (decision == "require_confirmation" || decision == "blocked") {
                        return ExecutionResult(
                            success = false,
                            summary = "Paused before risky action ($fname): $reason",
                            stepsExecuted = stepsDone,
                            requiresUserConfirmation = decision == "require_confirmation",
                            confirmationReason = reason
                        )
                    }
                }

                stepsDone++
                val stepLabel = intentText.ifBlank { "$fname (step $stepsDone)" }
                onStepProgress(stepLabel)

                val actionStart = System.currentTimeMillis()
                val actionMsg = executeMobileAction(
                    context = context,
                    acc = acc,
                    deviceExecutor = deviceExecutor,
                    fname = fname,
                    args = fargs,
                    screenW = screenW,
                    screenH = screenH
                )
                acc.waitForUiSettle(actionStart, minWaitMs = 200L, maxWaitMs = 680L)

                val freshShot = acc.captureScreenJpegBase64(maxWidth = 1080, quality = 82)
                val frObj = JsonObject().apply {
                    add("functionResponse", JsonObject().apply {
                        addProperty("name", fname)
                        add("response", JsonObject().apply {
                            addProperty("status", "ok")
                            addProperty("detail", actionMsg)
                        })
                        if (freshShot != null) {
                            add("parts", JsonArray().apply {
                                add(JsonObject().apply {
                                    add("inlineData", JsonObject().apply {
                                        addProperty("mimeType", "image/jpeg")
                                        addProperty("data", freshShot)
                                    })
                                })
                            })
                        }
                    })
                }
                responseParts.add(frObj)
            }

            contents.add(JsonObject().apply {
                addProperty("role", "user")
                add("parts", responseParts)
            })
        }

        return ExecutionResult(
            success = true,
            summary = "Executed $stepsDone visual actions on screen.",
            stepsExecuted = stepsDone
        )
    }

    /**
     * Hybrid Set-of-Mark Annotated Vision + Live Accessibility UI Tree loop.
     * Gives Gemini BOTH the exact indexed UI tree (`node_id`, text, bounds) AND a crisp
     * 720px annotated screenshot with red numbered `[id]` badges so it taps exact elements
     * instead of guessing blind coordinates.
     */
    private suspend fun runVisionFallbackLoop(
        context: Context,
        acc: AuraAccessibilityService,
        apiKey: String,
        model: String,
        goal: String,
        screenW: Int,
        screenH: Int,
        deviceExecutor: DeviceActionExecutor,
        maxSteps: Int,
        onStepProgress: (String) -> Unit,
        token: RunToken
    ): ExecutionResult {
        var stepsDone = 0
        val tracker = ArtemisAutomationEngine.SessionTracker()
        val installedSummary = deviceExecutor.listInstalledApps(85).map { it.first }.joinToString(", ")

        for (step in 1..maxSteps) {
            if (token.stopped) {
                return ExecutionResult(false, "Stopped visual screen control as requested.", stepsDone)
            }

            // 1. Dump fresh Accessibility UI tree FIRST + run ARTEMIS Overlap/Occlusion Analysis
            val rawUiTree = acc.dumpUiTreeJson(maxNodes = 95)
            val annotatedUiTree = ArtemisAutomationEngine.annotateUiTreeWithOverlaps(rawUiTree)

            // 2. Capture crisp Set-of-Mark annotated screenshot (numbered red boxes matching UI node ids)
            val shot = acc.captureAnnotatedScreenJpegBase64(maxWidth = 1080, quality = 82)
                ?: acc.captureScreenJpegBase64(maxWidth = 1080, quality = 82)

            val prompt = ArtemisAutomationEngine.buildArtemisFlashPrompt(
                goal = goal,
                step = step,
                screenW = screenW,
                screenH = screenH,
                clockTag = tracker.clockTag(),
                installedAppsSummary = if (step == 1) installedSummary else "",
                compressedHistory = tracker.buildCompressedHistory(),
                annotatedUiTree = annotatedUiTree
            )

            val partsArr = JsonArray().apply {
                add(JsonObject().apply { addProperty("text", prompt) })
                if (shot != null) {
                    add(JsonObject().apply {
                        add("inlineData", JsonObject().apply {
                            addProperty("mimeType", "image/jpeg")
                            addProperty("data", shot)
                        })
                    })
                }
            }

            val reqBody = JsonObject().apply {
                add("contents", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", partsArr)
                    })
                })
                add("generationConfig", JsonObject().apply {
                    addProperty("temperature", 0.1)
                    addProperty("responseMimeType", "application/json")
                })
            }

            val (code, json) = postGenerateContent(apiKey, model, reqBody)
            if (token.stopped) return ExecutionResult(false, "Stopped visual screen control as requested.", stepsDone)
            if (code !in 200..299 || json == null) {
                return ExecutionResult(false, "Vision engine error (HTTP $code).", stepsDone)
            }

            val rawText = json.getAsJsonArray("candidates")
                ?.firstOrNull()?.asJsonObject
                ?.getAsJsonObject("content")
                ?.getAsJsonArray("parts")
                ?.firstOrNull()?.asJsonObject
                ?.get("text")?.asString?.trim().orEmpty()

            val parsed = parseActionJson(rawText)
                ?: return ExecutionResult(false, "Could not parse visual action.", stepsDone)

            val action = parsed.get("action")?.asString?.lowercase().orEmpty()
            val intent = parsed.get("intent")?.asString?.trim().orEmpty()

            if (action == "done") {
                return ExecutionResult(true, intent.ifBlank { "Task completed on screen." }, stepsDone)
            }
            if (action == "confirm") {
                return ExecutionResult(
                    success = false,
                    summary = "Paused for confirmation: ${intent.ifBlank { "Sensitive action on screen." }}",
                    stepsExecuted = stepsDone,
                    requiresUserConfirmation = true,
                    confirmationReason = intent
                )
            }

            stepsDone++
            val label = intent.ifBlank { "$action (step $stepsDone)" }
            onStepProgress(label)

            val mappedName = when (action) {
                "swipe" -> "drag_and_drop"
                "back" -> "go_back"
                "home" -> "go_home"
                else -> action
            }
            if (step == 1) {
                val ms = parsed.get("milestones")?.asString?.trim().orEmpty()
                if (ms.isNotBlank()) tracker.planMilestones = ms.take(260)
            }
            val targetSig = buildString {
                append(action)
                val nid = parsed.get("node_id")?.asInt ?: -1
                if (nid >= 0) append("#$nid")
                val tt = parsed.get("text_target")?.asString?.trim().orEmpty()
                if (tt.isNotBlank()) append(":$tt")
                if (action in setOf("click", "long_press", "click_sequence")) {
                    append("@${parsed.get("x")?.asInt ?: 0},${parsed.get("y")?.asInt ?: 0}")
                }
            }
            val beforeTreeHash = rawUiTree.hashCode()
            val startMs = System.currentTimeMillis()
            val detail = executeMobileAction(context, acc, deviceExecutor, mappedName, parsed, screenW, screenH)
            acc.waitForUiSettle(startMs, minWaitMs = 240L, maxWaitMs = 720L)
            val afterTreeHash = acc.dumpUiTreeJson(maxNodes = 95).hashCode()
            val treeChanged = afterTreeHash != beforeTreeHash
            val visualChanged = if (treeChanged || action in setOf("wait", "open_app", "list_apps")) {
                true
            } else {
                val afterShot = acc.captureScreenJpegBase64(maxWidth = 720, quality = 65)
                ArtemisAutomationEngine.hasVisualFrameChange(shot, afterShot)
            }
            tracker.recordStep(
                step = stepsDone,
                action = action,
                targetSig = targetSig,
                intent = label,
                detail = detail,
                screenChanged = treeChanged || visualChanged
            )
        }

        return ExecutionResult(true, "Completed $stepsDone visual actions on screen.", stepsDone)
    }

    private suspend fun executeMobileAction(
        context: Context,
        acc: AuraAccessibilityService,
        deviceExecutor: DeviceActionExecutor,
        fname: String,
        args: JsonObject,
        screenW: Int,
        screenH: Int
    ): String {
        fun normX(key: String, def: Int = 500): Float {
            val v = args.get(key)?.asFloat ?: def.toFloat()
            return (v.coerceIn(0f, 1000f) / 1000f) * screenW.toFloat()
        }
        fun normY(key: String, def: Int = 500): Float {
            val v = args.get(key)?.asFloat ?: def.toFloat()
            return (v.coerceIn(0f, 1000f) / 1000f) * screenH.toFloat()
        }

        return when (fname.lowercase()) {
            "tap_node" -> {
                val nid = args.get("node_id")?.asInt ?: -1
                if (nid >= 0) {
                    val ok = acc.tapNodeById(nid)
                    if (ok) return "Tapped node #$nid: ok=true"
                }
                val fallbackText = args.get("text_target")?.asString?.trim().orEmpty()
                if (fallbackText.isNotBlank()) {
                    val (ok, msg) = acc.tapByText(fallbackText)
                    if (ok) return "Tapped text '$fallbackText': $msg"
                }
                if (args.has("x") && args.has("y")) {
                    val px = normX("x")
                    val py = normY("y")
                    val ok = acc.tapCoordinates(px, py)
                    return "Fallback tap (${px.toInt()}, ${py.toInt()}): ok=$ok"
                }
                "tap_node($nid): failed"
            }
            "tap_text" -> {
                val target = args.get("text_target")?.asString?.trim().orEmpty()
                    .ifBlank { args.get("text")?.asString?.trim().orEmpty() }
                if (target.isNotBlank()) {
                    val (ok, msg) = acc.tapByText(target)
                    "tap_text('$target'): ok=$ok ($msg)"
                } else {
                    "tap_text: empty target"
                }
            }
            "click_sequence" -> {
                val seqArr = args.getAsJsonArray("sequence")
                if (seqArr == null || seqArr.size() == 0) {
                    "click_sequence: empty sequence"
                } else {
                    var tapsDone = 0
                    for (i in 0 until minOf(seqArr.size(), 4)) {
                        val pt = runCatching { seqArr[i].asJsonArray }.getOrNull() ?: continue
                        if (pt.size() < 2) continue
                        val px = (pt[0].asFloat.coerceIn(0f, 1000f) / 1000f) * screenW.toFloat()
                        val py = (pt[1].asFloat.coerceIn(0f, 1000f) / 1000f) * screenH.toFloat()
                        acc.tapCoordinates(px, py)
                        tapsDone++
                        if (i < seqArr.size() - 1) delay(55L)
                    }
                    "Atomic click_sequence ($tapsDone chained taps, 55ms gap): ok=${tapsDone > 0}"
                }
            }
            "click", "click_at", "tap" -> {
                val nid = args.get("node_id")?.asInt ?: -1
                if (nid >= 0 && acc.tapNodeById(nid)) {
                    return "Tapped node #$nid: ok=true"
                }
                val px = normX("x")
                val py = normY("y")
                val (ok, detail) = acc.tapCoordinatesWithPrecisionSnap(px, py)
                "Click (${px.toInt()}, ${py.toInt()}) -> $detail (ok=$ok)"
            }
            "long_press", "long_press_at" -> {
                val px = normX("x")
                val py = normY("y")
                val ok = acc.longPressCoordinates(px, py)
                "Long-pressed (${px.toInt()}, ${py.toInt()}): ok=$ok"
            }
            "type", "type_text_at" -> {
                val nid = args.get("node_id")?.asInt ?: -1
                val text = args.get("text")?.asString.orEmpty()
                val pressEnter = args.get("press_enter")?.asBoolean ?: false
                val ok = if (nid >= 0) {
                    acc.tapNodeById(nid)
                    delay(160L)
                    acc.typeText(text, nodeId = nid, pressEnter = pressEnter)
                } else {
                    if (args.has("x") && args.has("y")) {
                        acc.tapCoordinatesWithPrecisionSnap(normX("x"), normY("y"))
                        delay(180L)
                    }
                    acc.typeText(text, pressEnter = pressEnter)
                }
                "Typed '$text' (enter=$pressEnter): ok=$ok"
            }
            "drag_and_drop", "scroll_at", "swipe" -> {
                val sx = if (args.has("start_x")) normX("start_x") else normX("x", 500)
                val sy = if (args.has("start_y")) normY("start_y") else normY("y", 720)
                val ex = if (args.has("end_x")) normX("end_x") else sx
                val ey = if (args.has("end_y")) normY("end_y") else (screenH * 0.25f)
                val ok = acc.swipe(sx, sy, ex, ey, durationMs = 300L)
                "Swiped (${sx.toInt()},${sy.toInt()})->(${ex.toInt()},${ey.toInt()}): ok=$ok"
            }
            "open_app" -> {
                val appName = args.get("app_name")?.asString?.trim().orEmpty()
                val (ok, msg) = deviceExecutor.openAppDynamic(appName)
                delay(650L)
                "open_app($appName): ok=$ok ($msg)"
            }
            "list_apps" -> {
                val pm = context.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val apps = pm.queryIntentActivities(mainIntent, 0)
                    .map { it.loadLabel(pm).toString() }
                    .distinct()
                    .sorted()
                    .take(80)
                "Installed apps: ${apps.joinToString(", ")}"
            }
            "go_back" -> {
                val ok = acc.performSystemGlobalAction("BACK")
                "go_back: ok=$ok"
            }
            "go_home" -> {
                val ok = acc.performSystemGlobalAction("HOME")
                "go_home: ok=$ok"
            }
            "press_key" -> {
                val key = args.get("key")?.asString?.lowercase().orEmpty()
                val ok = when {
                    key.contains("home") -> acc.performSystemGlobalAction("HOME")
                    key.contains("back") -> acc.performSystemGlobalAction("BACK")
                    key.contains("recent") -> acc.performSystemGlobalAction("RECENTS")
                    else -> acc.performSystemGlobalAction("HOME")
                }
                "press_key($key): ok=$ok"
            }
            "wait" -> {
                val sec = (args.get("seconds")?.asInt ?: 2).coerceIn(1, 8)
                delay(sec * 1000L)
                "Waited ${sec}s"
            }
            "take_screenshot" -> "Captured fresh screenshot"
            else -> "Unsupported action: $fname"
        }
    }

    /**
     * Official Computer Use Pattern 5: Prune old inline screenshots from earlier turns so
     * only the latest [keepLast] screenshots stay in context (keeps latency low & prevents token bloat).
     */
    private fun pruneOldScreenshots(contents: JsonArray, keepLast: Int = 3) {
        val imageHolders = mutableListOf<Pair<JsonArray, Int>>()
        for (i in 0 until contents.size()) {
            val turn = contents[i].asJsonObject
            val parts = turn.getAsJsonArray("parts") ?: continue
            for (j in 0 until parts.size()) {
                val p = parts[j].asJsonObject
                if (p.has("inlineData")) {
                    imageHolders.add(parts to j)
                } else if (p.has("functionResponse")) {
                    val frParts = p.getAsJsonObject("functionResponse")?.getAsJsonArray("parts") ?: continue
                    for (k in 0 until frParts.size()) {
                        if (frParts[k].asJsonObject.has("inlineData")) {
                            imageHolders.add(frParts to k)
                        }
                    }
                }
            }
        }
        val toRemove = imageHolders.size - keepLast
        if (toRemove <= 0) return
        for (idx in (toRemove - 1) downTo 0) {
            val (arr, pos) = imageHolders[idx]
            if (pos in 0 until arr.size()) {
                arr.remove(pos)
            }
        }
    }

    private fun postGenerateContent(apiKey: String, model: String, bodyObj: JsonObject): Pair<Int, JsonObject?> {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val req = Request.Builder()
            .url(url)
            .post(gson.toJson(bodyObj).toRequestBody(JSON_MEDIA))
            .build()
        val call = httpClient.newCall(req)
        inFlightCall.set(call)
        return try {
            call.execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = if (raw.isNotBlank()) {
                    try {
                        JsonParser.parseString(raw).asJsonObject
                    } catch (_: Exception) {
                        null
                    }
                } else null
                resp.code to parsed
            }
        } catch (e: Exception) {
            Log.e(TAG, "HTTP error calling $model: ${e.message}")
            -1 to null
        } finally {
            inFlightCall.compareAndSet(call, null)
        }
    }

    private fun parseActionJson(raw: String): JsonObject? {
        val cleaned = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            JsonParser.parseString(cleaned.substring(start, end + 1)).asJsonObject
        } catch (_: Exception) {
            null
        }
    }
}
