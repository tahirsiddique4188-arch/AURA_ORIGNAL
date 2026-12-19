package com.auraos.tahir.swarm

import android.content.Context
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.brain.BrainSyncAgent
import com.auraos.tahir.brain.DirectDriveBrainClient
import com.auraos.tahir.brain.GoogleEcosystemClient
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.GeminiKeyPool
import com.auraos.tahir.system.PermissionManager
import com.auraos.tahir.system.AuraAccessibilityService
import kotlinx.coroutines.withTimeoutOrNull
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SwarmOrchestrator(
    private val context: Context,
    private val onTaskFinished: (taskId: String, goal: String, summary: String, success: Boolean) -> Unit,
    private val onLiveNarration: ((String) -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val executor = DeviceActionExecutor(context)
    private val memoryStore = AuraMemoryStore(context)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _tasks = MutableStateFlow<List<SwarmTaskState>>(emptyList())
    val tasks: StateFlow<List<SwarmTaskState>> = _tasks.asStateFlow()

    @Synchronized
    fun dispatchTask(goal: String, extraContext: String, settings: AuraSettings): String {
        if (!settings.hasActiveApiKey()) {
            return "API_KEY_REQUIRED"
        }
        // Clean stale finished jobs so the Swarm never deadlocks
        activeJobs.entries.removeIf { !it.value.isActive }
        val activeCount = activeJobs.size
        if (activeCount >= 6) {
            val firstRunning = activeJobs.keys.firstOrNull() ?: "BUSY"
            return "ALREADY_RUNNING:$firstRunning"
        }

        val assignedAgent = SwarmAgentRegistry.resolveAgentId(goal, settings.operationMode == "pc")
        val agentProfile = SwarmAgentRegistry.ALL_AGENTS.firstOrNull { it.id == assignedAgent }
        val taskId = "SWARM-" + UUID.randomUUID().toString().take(6).uppercase()
        val initialState = SwarmTaskState(
            taskId = taskId,
            goal = goal,
            status = SwarmTaskStatus.PLANNING,
            activeSubAgent = "${agentProfile?.codename ?: "Nova"} · Universal Thinker"
        )
        upsertTask(initialState)

        val job = scope.launch {
            val useExternalGodMode = settings.swarmProvider != "gemini" && settings.externalApiKey.isNotBlank()
            if (useExternalGodMode) {
                runOpenAiCompatibleLoop(taskId, goal, extraContext, settings)
            } else {
                runAutonomousLoop(taskId, goal, extraContext, settings)
            }
        }
        activeJobs[taskId] = job
        return taskId
    }

    @Synchronized
    fun dispatchParallelMission(
        missionTitle: String,
        subtasks: List<String>,
        extraContext: String,
        settings: AuraSettings
    ): String {
        if (!settings.hasActiveApiKey()) return "API_KEY_REQUIRED"
        val cleanTasks = subtasks.map { it.trim() }.filter { it.isNotBlank() }.take(5)
        if (cleanTasks.isEmpty()) return dispatchTask(missionTitle, extraContext, settings)
        val launchedIds = mutableListOf<String>()
        cleanTasks.forEachIndexed { idx, subGoal ->
            val ctx = buildString {
                append("Parallel Mission '$missionTitle' — Subtask ${idx + 1}/${cleanTasks.size}.")
                if (extraContext.isNotBlank()) append(" Context: $extraContext")
            }
            val id = dispatchTask(subGoal, ctx, settings)
            if (!id.startsWith("ALREADY_RUNNING") && id != "API_KEY_REQUIRED") {
                launchedIds.add("$id ($subGoal)")
            }
        }
        memoryStore.recordHabit("parallel_mission", missionTitle.ifBlank { cleanTasks.first() })
        return if (launchedIds.isEmpty()) {
            "Swarm busy (6 parallel agents already active)."
        } else {
            "Launched ${launchedIds.size} parallel agents for '$missionTitle': ${launchedIds.joinToString(" | ")}"
        }
    }

    fun getTaskStatusSummary(taskId: String?): String {
        val list = _tasks.value
        if (taskId.isNullOrBlank()) {
            val active = list.filter { it.status == SwarmTaskStatus.PLANNING || it.status == SwarmTaskStatus.EXECUTING }
            if (active.size > 1) {
                return active.joinToString(" | ") { t ->
                    "${t.taskId} [${t.activeSubAgent}]: ${t.goal.take(50)} (${t.steps.size} steps)"
                }
            }
        }
        val target = if (!taskId.isNullOrBlank()) {
            list.firstOrNull { it.taskId.equals(taskId, ignoreCase = true) }
        } else {
            list.firstOrNull()
        } ?: return "No active or recent Swarm tasks."

        return buildString {
            append("Task ${target.taskId} (${target.status.name}): ${target.goal}. ")
            append("Active agent: ${target.activeSubAgent}. ")
            append("Steps executed: ${target.steps.size}. ")
            if (target.finalSummary.isNotBlank()) {
                append("Result: ${target.finalSummary}")
            } else if (target.steps.isNotEmpty()) {
                val last = target.steps.last()
                append("Latest step: ${last.action} -> ${last.detail}")
            }
        }
    }

    fun cancelTask(taskId: String?): String {
        val targetId = if (!taskId.isNullOrBlank()) taskId else activeJobs.keys.firstOrNull()
        if (targetId == null) return "No running Swarm task to cancel."
        activeJobs.remove(targetId)?.cancel()
        updateTask(targetId) {
            it.copy(status = SwarmTaskStatus.CANCELLED, finalSummary = "Cancelled by user.")
        }
        return "Cancelled Swarm task $targetId."
    }

    fun cancelAll() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
    }

    private suspend fun runOpenAiCompatibleLoop(
        taskId: String,
        goal: String,
        extraContext: String,
        settings: AuraSettings
    ) {
        try {
            val providerPreset = AuraConfigStore.SWARM_PROVIDERS.firstOrNull { it.id == settings.swarmProvider }
            val baseUrl = settings.externalBaseUrl.ifBlank { providerPreset?.defaultBaseUrl.orEmpty() }.trimEnd('/')
            val modelName = settings.externalModel.ifBlank { providerPreset?.defaultModel ?: "deepseek-chat" }

            if (baseUrl.isBlank()) {
                if (settings.apiKey.isNotBlank()) {
                    runAutonomousLoop(taskId, goal, extraContext, settings)
                } else {
                    failTask(taskId, goal, "External Swarm Base URL is missing in Control Center.")
                }
                return
            }

            val telemetry = executor.getDeviceTelemetryJson()
            val initialScreen = executor.observeScreen().second
            val messages = JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", SWARM_SYSTEM_PROMPT)
                })
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty(
                        "content",
                        buildString {
                            appendLine("AUTONOMOUS GOAL: $goal")
                            if (extraContext.isNotBlank()) appendLine("CONTEXT: $extraContext")
                            appendLine("DEVICE TELEMETRY: $telemetry")
                            appendLine("LIVE SCREEN SNAPSHOT: $initialScreen")
                            appendLine("Act fast and decisively. UI tools auto-return updated screen snapshots. LONG-TASK MULTI-STEP GOAL ENGINE & STRICT ANTI-LYING RULE: Break complex goals (e.g., video editing in CapCut/VN, exporting, uploading to YouTube/Instagram, multi-screen app workflows) into verified sub-goals. After EVERY tap/action, visually inspect the updated screen to confirm the expected UI change actually happened. SMART WAIT: If a progress bar, percentage, 'Exporting', 'Rendering', 'Uploading', or loading spinner is visible, use wait_ms instead of blind tapping. NEVER call finish_task unless the final screen PROVES the real user goal is 100% completed (e.g., video player actively playing, export saved, upload confirmed). Call finish_task immediately once verified done.")
                        }
                    )
                })
            }

            val toolsSchema = buildOpenAiToolsSchema()
            val maxSteps = Int.MAX_VALUE // Unlimited autonomous execution
            var stepCounter = 0

            updateTask(taskId) {
                it.copy(status = SwarmTaskStatus.EXECUTING, activeSubAgent = "God Mode · ${settings.swarmProvider.uppercase()}")
            }

            while (stepCounter < maxSteps) {
                val respJson = callOpenAiCompatible(baseUrl, settings.externalApiKey, modelName, messages, toolsSchema)
                if (respJson == null) {
                    if (settings.apiKey.isNotBlank() && settings.autoFallback) {
                        runAutonomousLoop(taskId, goal, extraContext, settings)
                    } else {
                        failTask(taskId, goal, "External God Mode model ($modelName) could not be reached.")
                    }
                    return
                }

                val choices = respJson.getAsJsonArray("choices")
                val msgObj = choices?.firstOrNull()?.asJsonObject?.getAsJsonObject("message")
                if (msgObj == null) {
                    val err = respJson.getAsJsonObject("error")?.get("message")?.asString ?: "Empty God Mode response."
                    failTask(taskId, goal, err)
                    return
                }

                messages.add(msgObj)
                val toolCalls = msgObj.getAsJsonArray("tool_calls")
                val contentText = if (msgObj.has("content") && !msgObj.get("content").isJsonNull) {
                    msgObj.get("content").asString.trim()
                } else ""

                if (toolCalls == null || toolCalls.size() == 0) {
                    completeTask(taskId, goal, contentText.ifEmpty { "Task completed." })
                    return
                }

                for (tcEl in toolCalls) {
                    stepCounter++
                    val tc = tcEl.asJsonObject
                    val callId = tc.get("id")?.asString.orEmpty()
                    val fnObj = tc.getAsJsonObject("function") ?: JsonObject()
                    val fnName = fnObj.get("name")?.asString.orEmpty()
                    val argsRaw = fnObj.get("arguments")?.asString.orEmpty()
                    val args = runCatching {
                        if (argsRaw.isBlank()) JsonObject() else JsonParser.parseString(argsRaw).asJsonObject
                    }.getOrDefault(JsonObject())

                    if (fnName == "finish_task") {
                        val summary = args.get("summary")?.asString?.ifBlank { "Task completed." } ?: "Task completed."
                        appendStep(taskId, SwarmStepLog(stepCounter, "finish_task", summary, true))
                        completeTask(taskId, goal, summary)
                        return
                    }

                    updateTask(taskId) {
                        it.copy(activeSubAgent = "${resolveSubAgentRole(fnName)} · God Mode")
                    }

                    val (ok, output) = executePrimitive(fnName, args, settings)
                    appendStep(taskId, SwarmStepLog(stepCounter, fnName, output.take(140), ok))

                    val respObj = JsonObject().apply {
                        addProperty("ok", ok)
                        addProperty("result", output)
                        if (!ok) {
                            addProperty(
                                "self_correction_hint",
                                "Tool '$fnName' failed ($output). Pivot immediately to an alternative tool, scroll/open the right screen, or use inspect_screen_vision—do NOT repeat the exact failing arguments."
                            )
                        }
                    }
                    if (ok && fnName in UI_MUTATING_TOOLS) {
                        val (screenOk, screenJson) = executor.observeScreen()
                        if (screenOk) respObj.addProperty("screen", screenJson)
                    }

                    messages.add(JsonObject().apply {
                        addProperty("role", "tool")
                        addProperty("tool_call_id", callId)
                        addProperty("content", respObj.toString())
                    })
                }
                pruneOpenAiMessages(messages)
            }

            completeTask(taskId, goal, "God Mode execution finished after $stepCounter steps. Check screen for final state.")
        } catch (_: CancellationException) {
            updateTask(taskId) { it.copy(status = SwarmTaskStatus.CANCELLED) }
        } catch (e: Exception) {
            failTask(taskId, goal, e.message ?: "Unexpected God Mode execution error.")
        } finally {
            activeJobs.remove(taskId)
        }
    }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: JsonArray,
        tools: JsonArray
    ): JsonObject? = withContext(Dispatchers.IO) {
        val payload = JsonObject().apply {
            addProperty("model", model)
            add("messages", messages)
            add("tools", tools)
            addProperty("temperature", 0.2)
        }
        val endpoint = "$baseUrl/chat/completions"
        val req = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        try {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                return@withContext runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun pruneOpenAiMessages(messages: JsonArray) {
        val keepFrom = (messages.size() - 4).coerceAtLeast(2)
        for (i in 2 until keepFrom) {
            val msg = messages[i]?.asJsonObject ?: continue
            if (msg.get("role")?.asString == "tool") {
                val raw = msg.get("content")?.asString ?: continue
                val parsed = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: continue
                if (parsed.has("screen")) {
                    parsed.addProperty("screen", "[pruned]")
                    msg.addProperty("content", parsed.toString())
                }
            }
        }
    }

    private suspend fun runAutonomousLoop(
        taskId: String,
        goal: String,
        extraContext: String,
        settings: AuraSettings
    ) {
        try {
            if (!settings.hasActiveApiKey()) {
                failTask(taskId, goal, "Gemini API key is missing in AURA OS Settings.")
                return
            }

            val telemetry = executor.getDeviceTelemetryJson()
            val initialScreen = executor.observeScreen().second
            val initialScreenshotB64 = executor.captureScreenVisionBase64()
            val contents = JsonArray()
            contents.add(JsonObject().apply {
                addProperty("role", "user")
                add("parts", JsonArray().apply {
                    if (!initialScreenshotB64.isNullOrBlank()) {
                        add(JsonObject().apply {
                            add("inlineData", JsonObject().apply {
                                addProperty("mimeType", "image/jpeg")
                                addProperty("data", initialScreenshotB64)
                            })
                        })
                    }
                    add(JsonObject().apply {
                        addProperty(
                            "text",
                            buildString {
                                val pastLessons = memoryStore.getRelevantLessons(goal, limit = 3)
                                appendLine("AUTONOMOUS GOAL: $goal")
                                if (extraContext.isNotBlank()) appendLine("CONTEXT: $extraContext")
                                if (pastLessons.isNotEmpty()) {
                                    appendLine("PAST EPISODIC LESSONS (APPLY WHAT WORKED BEFORE):")
                                    pastLessons.forEach { ep ->
                                        appendLine("- [${ep.outcome}] ${ep.summary.take(90)} -> Lesson: ${ep.lessonLearned}")
                                    }
                                }
                                appendLine("DEVICE TELEMETRY: $telemetry")
                                appendLine("LIVE SCREEN SNAPSHOT: $initialScreen")
                                appendLine("GOAL-TO-PLAN & SELF-CORRECTION PROTOCOL:")
                                appendLine("1. Mentally decompose the goal into minimal concrete steps and execute decisively.")
                                appendLine("2. Verify every tool output. If ANY step fails or screen does not change, NEVER repeat the identical failing call—immediately pivot strategy (e.g. scroll, inspect_screen_vision, direct app/workspace tool, or alternate target).")
                                appendLine("3. Every UI tool automatically returns the updated screen snapshot, so NEVER waste a turn calling observe_screen unless you need a fresh refresh. Call finish_task immediately once verified done.")
                            }
                        )
                    })
                })
            })

            val maxSteps = Int.MAX_VALUE // Unlimited autonomous execution
            var stepCounter = 0
            var lastStepFailed = false
            var lastScreenHash = initialScreen.hashCode()
            var lastActionSig = ""
            var consecutiveStuck = 0

            updateTask(taskId) {
                it.copy(status = SwarmTaskStatus.EXECUTING, activeSubAgent = "Smart Router")
            }

            while (stepCounter < maxSteps) {
                val useDeepLane = shouldUseDeepLane(goal, stepCounter, lastStepFailed, settings)
                val laneTag = if (useDeepLane) "Deep" else "Fast"
                val responseJson = callSwarmModel(settings, contents, useDeepLane)
                if (responseJson == null) {
                    failTask(taskId, goal, "Swarm model could not be reached. Check internet or API key.")
                    return
                }

                val candidates = responseJson.getAsJsonArray("candidates")
                val modelContent = candidates?.firstOrNull()?.asJsonObject?.getAsJsonObject("content")
                if (modelContent == null) {
                    val err = responseJson.getAsJsonObject("error")?.get("message")?.asString
                        ?: "Empty response from Swarm model."
                    failTask(taskId, goal, err)
                    return
                }

                contents.add(modelContent)

                val parts = modelContent.getAsJsonArray("parts") ?: JsonArray()
                val functionCalls = mutableListOf<JsonObject>()
                val textAccumulator = StringBuilder()

                parts.forEach { partEl ->
                    val part = partEl.asJsonObject
                    if (part.has("functionCall")) {
                        functionCalls.add(part.getAsJsonObject("functionCall"))
                    }
                    if (part.has("text")) {
                        textAccumulator.append(part.get("text").asString)
                    }
                }

                if (functionCalls.isEmpty()) {
                    val finalMsg = textAccumulator.toString().trim().ifEmpty { "Task completed." }
                    completeTask(taskId, goal, finalMsg)
                    return
                }

                val responseParts = JsonArray()
                var attachedScreenshotB64: String? = null

                for (fc in functionCalls) {
                    stepCounter++
                    val fnName = fc.get("name")?.asString.orEmpty()
                    val args = fc.getAsJsonObject("args") ?: JsonObject()

                    if (fnName == "finish_task") {
                        val summary = args.get("summary")?.asString?.ifBlank { "Task completed." } ?: "Task completed."
                        appendStep(taskId, SwarmStepLog(stepCounter, "finish_task", summary, true))
                        completeTask(taskId, goal, summary)
                        return
                    }

                    updateTask(taskId) {
                        it.copy(activeSubAgent = "${resolveSubAgentRole(fnName)} · $laneTag")
                    }

                    val stepResult = withTimeoutOrNull(25_000L) {
                        executePrimitive(fnName, args, settings)
                    } ?: (false to "Step timed out after 25s — pivot strategy or use another tool.")
                    val (ok, output) = stepResult
                    lastStepFailed = !ok
                    appendStep(taskId, SwarmStepLog(stepCounter, fnName, output.take(140), ok))

                    val actionSig = "$fnName:${args}"
                    val respObj = JsonObject().apply {
                        addProperty("ok", ok)
                        addProperty("result", output)
                    }

                    if (fnName in UI_MUTATING_TOOLS) {
                        val (screenOk, screenJson) = executor.observeScreen()
                        if (screenOk) {
                            respObj.addProperty("screen", screenJson)
                            val newHash = screenJson.hashCode()
                            if (newHash == lastScreenHash || actionSig == lastActionSig) {
                                consecutiveStuck++
                            } else {
                                consecutiveStuck = 0
                                lastScreenHash = newHash
                            }
                            lastActionSig = actionSig
                            val interactive = runCatching {
                                JsonParser.parseString(screenJson).asJsonObject.get("interactive")?.asInt ?: 10
                            }.getOrDefault(10)
                            // REAL-TIME VISION ON EVERY UI STEP: Never act blind!
                            if (attachedScreenshotB64 == null) {
                                attachedScreenshotB64 = executor.captureScreenVisionBase64()
                            }
                            if (ok && (stepCounter == 1 || stepCounter % 4 == 0)) {
                                onLiveNarration?.invoke("Step $stepCounter ($fnName): ${output.take(90)}")
                            }
                            if (consecutiveStuck >= 2) {
                                respObj.addProperty(
                                    "self_correction_hint",
                                    "Screen did not change after repeated action. Visual screenshot attached—DO NOT repeat the same tap. Switch strategy: try tap_point using visual layout, swipe/scroll, global_action BACK, or a direct system/workspace tool."
                                )
                                lastStepFailed = true
                            }
                        }
                    } else if (fnName == "inspect_screen_vision") {
                        val (screenOk, screenJson) = executor.observeScreen()
                        if (screenOk) respObj.addProperty("screen", screenJson)
                        attachedScreenshotB64 = executor.captureScreenVisionBase64()
                    }

                    responseParts.add(JsonObject().apply {
                        add("functionResponse", JsonObject().apply {
                            addProperty("name", fnName)
                            add("response", respObj)
                        })
                    })
                }

                attachedScreenshotB64?.let { b64 ->
                    responseParts.add(JsonObject().apply {
                        add("inlineData", JsonObject().apply {
                            addProperty("mimeType", "image/jpeg")
                            addProperty("data", b64)
                        })
                    })
                }

                pruneOldScreenSnapshots(contents)

                contents.add(JsonObject().apply {
                    addProperty("role", "user")
                    add("parts", responseParts)
                })
            }

            completeTask(taskId, goal, "Autonomous Swarm execution finished after $stepCounter steps. Check the phone screen for final state.")
        } catch (_: CancellationException) {
            updateTask(taskId) { it.copy(status = SwarmTaskStatus.CANCELLED) }
        } catch (e: Exception) {
            failTask(taskId, goal, e.message ?: "Unexpected Swarm execution error.")
        } finally {
            activeJobs.remove(taskId)
        }
    }

    private fun pruneOldScreenSnapshots(contents: JsonArray) {
        val keepFrom = (contents.size() - 2).coerceAtLeast(1)
        for (idx in 1 until keepFrom) {
            val turn = contents[idx]?.asJsonObject ?: continue
            val parts = turn.getAsJsonArray("parts") ?: continue
            for (pIdx in parts.size() - 1 downTo 0) {
                val part = parts[pIdx]?.asJsonObject ?: continue
                if (part.has("inlineData")) {
                    parts.remove(pIdx)
                    continue
                }
                val fr = part.getAsJsonObject("functionResponse")?.getAsJsonObject("response") ?: continue
                if (fr.has("screen")) {
                    fr.addProperty("screen", "[pruned]")
                }
            }
        }
    }

    private suspend fun executePrimitive(name: String, args: JsonObject, settings: AuraSettings): Pair<Boolean, String> {
        val startMs = System.currentTimeMillis()
        return when (name) {
            "observe_screen" -> executor.observeScreen()
            "create_local_file" -> executor.createLocalFile(
                args.get("filename")?.asString.orEmpty(),
                args.get("content")?.asString.orEmpty(),
                args.get("folder")?.asString.orEmpty().ifBlank { "AURA_OS" }
            )
            "search_app" -> executor.searchInApp(
                args.get("app_name")?.asString.orEmpty().ifBlank { "youtube" },
                args.get("query")?.asString.orEmpty(),
                args.get("auto_play")?.asBoolean ?: false
            )
            "share_latest_media" -> executor.shareLatestDownloadedMedia(
                args.get("app_name")?.asString.orEmpty().ifBlank { "whatsapp" },
                args.get("caption")?.asString.orEmpty()
            )
            "inspect_screen_vision" -> true to "Captured visual screenshot + X-Ray UI tree."
            "list_installed_apps" -> true to executor.listInstalledApps(args.get("query")?.asString.orEmpty())
            "open_app" -> {
                val res = executor.openAppDynamic(args.get("app_name")?.asString.orEmpty())
                if (res.first) executor.waitForUiSettle(startMs, minWaitMs = 240L, maxWaitMs = 700L)
                res
            }
            "open_url" -> {
                val res = executor.openUrl(args.get("url")?.asString.orEmpty())
                if (res.first) executor.waitForUiSettle(startMs, minWaitMs = 240L, maxWaitMs = 700L)
                res
            }
            "tap_text" -> {
                val query = args.get("query")?.asString.orEmpty()
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.tapText(query)
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 380L)
                    var ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 140L)
                    if (!ver.screenChanged) {
                        // Closed-loop auto-recovery: retry via Dual-Anchor grounded pixel Rect center
                        val grounded = AuraActionVerifier.findBestGroundedMatch(
                            runCatching { svc.rootInActiveWindow }.getOrNull(),
                            query
                        )
                        if (grounded != null && svc.tapCoordinates(grounded.centerX, grounded.centerY)) {
                            ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 240L)
                        }
                    }
                    res.first to "${res.second} [VERIFIED: screen_changed=${ver.screenChanged} — ${ver.reason}]"
                } else res
            }
            "tap_node" -> {
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.tapNode(args.get("node_id")?.asInt ?: -1)
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 380L)
                    val ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 140L)
                    res.first to "${res.second} [VERIFIED: screen_changed=${ver.screenChanged} — ${ver.reason}]"
                } else res
            }
            "tap_point" -> {
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.tapPoint(
                    args.get("x")?.asFloat ?: 0f,
                    args.get("y")?.asFloat ?: 0f
                )
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 380L)
                    val ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 140L)
                    res.first to "${res.second} [VERIFIED: screen_changed=${ver.screenChanged} — ${ver.reason}]"
                } else res
            }
            "type_text" -> {
                val textVal = args.get("text")?.asString.orEmpty()
                val nodeId = if (args.has("node_id") && !args.get("node_id").isJsonNull) args.get("node_id").asInt else null
                val pressEnter = args.get("press_enter")?.asBoolean ?: false
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.typeIntoScreen(textVal, nodeId, pressEnter)
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 340L)
                    val ver = if (pressEnter) {
                        AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 180L)
                    } else {
                        AuraActionVerifier.verifyTypedText(svc, textVal)
                    }
                    res.first to "${res.second} [VERIFIED: ok=${ver.verified} — ${ver.reason}]"
                } else res
            }
            "swipe" -> {
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.swipeDirection(args.get("direction")?.asString ?: "UP")
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 360L)
                    val ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 150L)
                    res.first to "${res.second} [VERIFIED: screen_changed=${ver.screenChanged} — ${ver.reason}]"
                } else res
            }
            "global_action" -> {
                val svc = AuraAccessibilityService.instance
                val preSig = AuraActionVerifier.computeSignature(runCatching { svc?.rootInActiveWindow }.getOrNull())
                val res = executor.globalAction(args.get("action")?.asString.orEmpty())
                if (res.first && svc != null) {
                    executor.waitForUiSettle(startMs, minWaitMs = 90L, maxWaitMs = 360L)
                    val ver = AuraActionVerifier.verifyScreenTransition(preSig, svc, waitMs = 150L)
                    res.first to "${res.second} [VERIFIED: screen_changed=${ver.screenChanged} — ${ver.reason}]"
                } else res
            }
            "search_contacts" -> executor.searchContacts(args.get("query")?.asString.orEmpty())
            "make_call" -> executor.makePhoneCall(args.get("phone_number")?.asString.orEmpty())
            "answer_call" -> executor.answerPhoneCall()
            "end_call" -> executor.endPhoneCall()
            "quick_send_message" -> executor.quickSendMessage(
                args.get("app")?.asString.orEmpty().ifBlank { "whatsapp" },
                args.get("contact_name")?.asString.orEmpty(),
                args.get("message")?.asString.orEmpty()
            )
            "send_sms" -> executor.sendSms(
                args.get("phone_number")?.asString.orEmpty(),
                args.get("message")?.asString.orEmpty()
            )
            "reply_notification" -> executor.replyToNotification(
                args.get("query")?.asString.orEmpty(),
                args.get("message")?.asString.orEmpty()
            )
            "trigger_sos" -> executor.triggerSosEmergency(settings.sosContactName, settings.sosContactNumber)
            "control_system" -> executor.controlSystem(
                args.get("setting")?.asString.orEmpty(),
                args.get("value")?.asString.orEmpty()
            )
            "set_alarm_or_timer" -> executor.setAlarmOrTimer(
                args.get("type")?.asString ?: "alarm",
                args.get("hour")?.asInt ?: 7,
                args.get("minute")?.asInt ?: 0,
                args.get("seconds")?.asInt ?: 60,
                args.get("label")?.asString.orEmpty()
            )
            "read_notifications" -> executor.readNotificationsJson()
            "manage_files" -> executor.manageFiles(
                args.get("action")?.asString ?: "list",
                args.get("path")?.asString.orEmpty(),
                args.get("content")?.asString.orEmpty()
            )
            "play_media" -> executor.playYouTubeAndVerify(args.get("query")?.asString.orEmpty())
            "skip_ads" -> executor.skipYouTubeAds()
            "media_control" -> executor.adjustMediaControl(args.get("action")?.asString.orEmpty())
            "open_settings" -> executor.openSystemSettingsSection(args.get("section")?.asString.orEmpty())
            "pc_command" -> FirebasePcBridge.dispatchToPc(args.get("command")?.asString.orEmpty(), settings)
            "workspace_action" -> {
                val svc = args.get("service")?.asString.orEmpty()
                val act = args.get("action")?.asString.orEmpty()
                val payload = args.getAsJsonObject("payload") ?: JsonObject()
                val t = payload.get("target")?.asString ?: payload.get("title")?.asString ?: payload.get("query")?.asString ?: ""
                val c = payload.get("content")?.asString ?: payload.get("body")?.asString ?: ""
                val s = payload.get("subject")?.asString ?: ""
                if (GoogleEcosystemClient.isApiBackedService(svc, act) && DirectDriveBrainClient.isConnected(context)) {
                    GoogleEcosystemClient.execute(context, svc, act, t, c, s)
                } else {
                    executor.openGoogleAppOrIntent(svc, act, t, c, s)
                }
            }
            "memory_brain" -> {
                val op = args.get("operation")?.asString?.lowercase()?.trim().orEmpty()
                val title = args.get("title")?.asString.orEmpty()
                val content = args.get("content")?.asString.orEmpty()
                when (op) {
                    "save_memory" -> {
                        memoryStore.addMemory(content.ifBlank { title })
                        true to "Saved to AURA Long-Term Memory."
                    }
                    "save_note" -> {
                        memoryStore.addNote(title.ifBlank { "Agent Note" }, content)
                        true to "Saved note '$title' to Neural Brain."
                    }
                    "add_task" -> {
                        memoryStore.addTask(content.ifBlank { title })
                        true to "Added task to Neural Brain."
                    }
                    else -> true to memoryStore.buildPromptContextSummary().ifBlank { "No saved memories yet." }
                }
            }
            "sync_cloud_brain" -> true to BrainSyncAgent.compressAndSyncIfNeeded(settings, memoryStore, force = true, context = context)
            "social_creator" -> {
                val niche = args.get("niche")?.asString?.ifBlank { settings.creatorNiche } ?: settings.creatorNiche
                val plat = args.get("platform")?.asString?.ifBlank { "YouTube Shorts" } ?: "YouTube Shorts"
                val (draft, msg) = SocialCreatorPipeline.generateViralPackage(niche, plat, settings) {}
                if (draft != null) true to "Generated viral package for $plat: ${draft.viralTopic} | ${draft.caption}"
                else false to msg
            }
            "inspect_aura_self" -> {
                val perms = PermissionManager.inspectAll(context)
                val granted = perms.filter { it.isGranted }.map { it.title }
                val missing = perms.filterNot { it.isGranted }.map { it.title }
                val diag = JsonObject().apply {
                    addProperty("app", "AURA OS v11.2 (Universal 17-Agent Team)")
                    addProperty("swarm_model", settings.swarmModel)
                    addProperty("fast_model", settings.fastSwarmModel)
                    addProperty("live_model", settings.liveModel)
                    addProperty("api_keys_configured", GeminiKeyPool.keyCount(settings))
                    addProperty("accessibility_active", PermissionManager.isAccessibilityEnabled(context))
                    addProperty("direct_drive_brain_ready", com.auraos.tahir.brain.DirectDriveBrainClient.isConnected(context))
                    addProperty("pc_bridge_ready", settings.firebaseDbUrl.isNotBlank())
                    addProperty("saved_memories", memoryStore.getMemories().size)
                    addProperty("saved_notes", memoryStore.getNotes().size)
                    addProperty("granted_permissions", granted.joinToString(", "))
                    addProperty("missing_permissions", missing.joinToString(", "))
                }
                true to diag.toString()
            }
            "wait_ms" -> {
                val ms = (args.get("milliseconds")?.asLong ?: 1000L).coerceIn(200L, 5000L)
                delay(ms)
                true to "Waited ${ms}ms"
            }
            "wait_seconds" -> {
                val sec = (args.get("seconds")?.asLong ?: 2L).coerceIn(1L, 10L)
                delay(sec * 1000L)
                true to "Waited ${sec}s"
            }
            else -> false to "Unknown tool: $name"
        }
    }

    private fun resolveSubAgentRole(toolName: String): String = when (toolName) {
        "observe_screen", "inspect_screen_vision", "read_notifications" -> "Vision & Sensor Agent"
        "open_app", "tap_text", "tap_node", "tap_point", "type_text", "swipe", "global_action" -> "UI Action Agent"
        "search_contacts", "make_call", "answer_call", "end_call", "send_sms", "reply_notification", "trigger_sos" -> "Comms Agent"
        "manage_files", "control_system", "set_alarm_or_timer" -> "System Control Agent"
        else -> "Execution Agent"
    }

    private fun shouldUseDeepLane(
        goal: String,
        stepCounter: Int,
        lastStepFailed: Boolean,
        settings: AuraSettings
    ): Boolean {
        if (!settings.smartModelSplit) return true
        if (lastStepFailed) return true
        val lower = goal.lowercase()
        // ALWAYS use the full-precision Vision model for UI control, messaging, WhatsApp, or multi-step app navigation!
        val uiPrecisionKeywords = listOf(
            "whatsapp", "message", "send", "chat", "tap", "click", "open", "type", "instagram",
            "facebook", "youtube", "telegram", "email", "gmail", "settings", "call", "sms",
            "compare", "research", "analyze", "report", "summarize", "code", "debug", "schedule", "plan"
        )
        if (uiPrecisionKeywords.any { lower.contains(it) }) return true
        return stepCounter == 0 || goal.length > 80
    }

    private suspend fun callSwarmModel(
        settings: AuraSettings,
        contents: JsonArray,
        useDeepLane: Boolean
    ): JsonObject? =
        withContext(Dispatchers.IO) {
            val primaryModel = if (useDeepLane) {
                settings.swarmModel
            } else {
                settings.fastSwarmModel.ifBlank { "gemini-3.5-flash-lite" }
            }
            val modelsToTry = buildList {
                add(primaryModel)
                if (settings.autoFallback) {
                    val orderedFallback = if (useDeepLane) {
                        listOf("gemini-4-hydrogen", "gemini-3.8-flash", settings.fastSwarmModel, "gemini-3.5-flash-lite", "gemini-4-neon")
                    } else {
                        listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", settings.swarmModel, "gemini-4-hydrogen")
                    }
                    orderedFallback
                        .map { it.trim() }
                        .filter { it.isNotBlank() && it != primaryModel }
                        .distinct()
                        .forEach { add(it) }
                }
            }

            val payload = JsonObject().apply {
                add("systemInstruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("text", SWARM_SYSTEM_PROMPT)
                        })
                    })
                })
                add("contents", contents)
                add("tools", buildSwarmToolsSchema())
            }

            val bodyStr = payload.toString()
            val maxKeyTries = GeminiKeyPool.keyCount(settings).coerceIn(1, 4)
            var currentKey = GeminiKeyPool.activeKey(settings)
            for (model in modelsToTry) {
                var keyAttempts = 0
                while (keyAttempts < maxKeyTries && currentKey.isNotBlank()) {
                    keyAttempts++
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$currentKey"
                    val req = Request.Builder()
                        .url(url)
                        .post(bodyStr.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                    var shouldRetryWithNextKey = false
                    try {
                        httpClient.newCall(req).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            if (resp.isSuccessful && text.isNotBlank()) {
                                return@withContext JsonParser.parseString(text).asJsonObject
                            }
                            if (resp.code == 429 || resp.code == 403) {
                                val nextKey = GeminiKeyPool.rotateOnError(settings, currentKey)
                                if (nextKey != null) {
                                    currentKey = nextKey
                                    shouldRetryWithNextKey = true
                                }
                            }
                            if (resp.code == 400 && bodyStr.contains("inlineData")) {
                                // Some Gemini endpoints reject inlineData inside a functionResponse turn; strip inlineData and retry cleanly
                                val strippedPayload = JsonParser.parseString(bodyStr).asJsonObject
                                strippedPayload.getAsJsonArray("contents")?.forEach { turnEl ->
                                    val pArr = turnEl.asJsonObject.getAsJsonArray("parts") ?: return@forEach
                                    val hasFnResp = (0 until pArr.size()).any { pArr[it].asJsonObject.has("functionResponse") }
                                    if (hasFnResp) {
                                        for (pi in pArr.size() - 1 downTo 0) {
                                            if (pArr[pi].asJsonObject.has("inlineData")) pArr.remove(pi)
                                        }
                                    }
                                }
                                val retryReq = Request.Builder()
                                    .url(url)
                                    .post(strippedPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                                    .build()
                                httpClient.newCall(retryReq).execute().use { r2 ->
                                    val t2 = r2.body?.string().orEmpty()
                                    if (r2.isSuccessful && t2.isNotBlank()) {
                                        return@withContext JsonParser.parseString(t2).asJsonObject
                                    }
                                }
                            }
                            if (!shouldRetryWithNextKey && resp.code != 404 && resp.code != 400 && resp.code != 429 && resp.code != 503 && !settings.autoFallback) {
                                return@withContext runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                            }
                        }
                    } catch (_: Exception) {
                    }
                    if (shouldRetryWithNextKey) continue
                    break
                }
            }
            null
        }

    private fun completeTask(taskId: String, goal: String, summary: String) {
        val finished = _tasks.value.firstOrNull { it.taskId == taskId }
        val hadRecovery = finished?.steps?.any { !it.succeeded } == true
        val lesson = if (hadRecovery) {
            val workingTools = finished?.steps?.filter { it.succeeded }?.map { it.action }?.distinct()?.takeLast(3)?.joinToString(" -> ").orEmpty()
            "Recovered after failure using: $workingTools"
        } else {
            summary.take(140)
        }
        memoryStore.recordEpisode("swarm_success", goal, "COMPLETED", lesson)
        memoryStore.recordHabit("goal_${goal.lowercase().take(24)}", goal.take(70))
        updateTask(taskId) {
            it.copy(
                status = SwarmTaskStatus.COMPLETED,
                activeSubAgent = "Verified",
                finalSummary = summary
            )
        }
        onTaskFinished(taskId, goal, summary, true)
    }

    private fun failTask(taskId: String, goal: String, reason: String) {
        memoryStore.recordEpisode("swarm_failed", goal, "FAILED", "Avoid failure cause: ${reason.take(120)}")
        updateTask(taskId) {
            it.copy(
                status = SwarmTaskStatus.FAILED,
                activeSubAgent = "Halted",
                finalSummary = reason
            )
        }
        onTaskFinished(taskId, goal, reason, false)
    }

    private fun upsertTask(state: SwarmTaskState) {
        _tasks.value = listOf(state) + _tasks.value.filterNot { it.taskId == state.taskId }.take(14)
    }

    private fun updateTask(taskId: String, transform: (SwarmTaskState) -> SwarmTaskState) {
        _tasks.value = _tasks.value.map { if (it.taskId == taskId) transform(it) else it }
    }

    private fun appendStep(taskId: String, step: SwarmStepLog) {
        updateTask(taskId) { it.copy(steps = it.steps + step) }
    }

    private data class ToolSpec(
        val name: String,
        val desc: String,
        val props: Map<String, Pair<String, String>> = emptyMap(),
        val required: List<String> = emptyList()
    )

    private fun getToolSpecs(): List<ToolSpec> = listOf(
        ToolSpec("observe_screen", "Refreshes the compact X-Ray UI tree (keys: i=id, t=text, d=desc, h=hint, r=resId, x/y=center, f=C/E/S/F/K flags). Only call if needed—UI actions already auto-return the new screen."),
        ToolSpec("inspect_screen_vision", "Captures BOTH a real visual screenshot image AND the X-Ray UI tree. Use when icons, WebViews, images, or visual layout are unclear from text alone."),
        ToolSpec("list_installed_apps", "Lists installed apps on the device matching an optional query.", mapOf("query" to ("STRING" to "Optional app name filter"))),
        ToolSpec("open_app", "Launches any installed app by name or package ID and auto-returns the new screen.", mapOf("app_name" to ("STRING" to "App display name or package name")), listOf("app_name")),
        ToolSpec("open_url", "Opens any web URL or deep link URI and auto-returns the new screen.", mapOf("url" to ("STRING" to "Full URL or URI")), listOf("url")),
        ToolSpec("search_app", "Instantly searches inside YouTube, Google, Maps, Play Store, or Spotify in 1 fast step without manual UI tapping.", mapOf("app_name" to ("STRING" to "youtube, google, maps, play_store, or spotify"), "query" to ("STRING" to "Exact search query"), "auto_play" to ("BOOLEAN" to "True only if user wants to play immediately")), listOf("app_name", "query")),
        ToolSpec("share_latest_media", "Shares the latest downloaded photo/video directly to WhatsApp, Instagram, or Telegram with an optional caption.", mapOf("app_name" to ("STRING" to "whatsapp, instagram, or telegram"), "caption" to ("STRING" to "Optional caption")), listOf("app_name")),
        ToolSpec("tap_text", "Fastest 1-step tap: finds and taps any visible button, chat, or icon matching text/description and auto-returns the new screen.", mapOf("query" to ("STRING" to "Exact or partial visible text/label to tap")), listOf("query")),
        ToolSpec("tap_node", "Taps a UI element by its numeric ID (i) from the latest screen snapshot and auto-returns the new screen.", mapOf("node_id" to ("INTEGER" to "Node ID i")), listOf("node_id")),
        ToolSpec("tap_point", "Taps exact screen pixel coordinates (x, y) and auto-returns the new screen.", mapOf("x" to ("NUMBER" to "X pixel"), "y" to ("NUMBER" to "Y pixel")), listOf("x", "y")),
        ToolSpec("type_text", "Types text into a focused or specified editable node (i), optionally pressing Enter/Send in 1 step, and auto-returns the new screen.", mapOf("text" to ("STRING" to "Text to input"), "node_id" to ("INTEGER" to "Optional editable node ID i"), "press_enter" to ("BOOLEAN" to "Set true to immediately submit/send/search after typing")), listOf("text")),
        ToolSpec("swipe", "Swipes or scrolls the screen.", mapOf("direction" to ("STRING" to "UP, DOWN, LEFT, or RIGHT")), listOf("direction")),
        ToolSpec("global_action", "Performs an Android OS navigation action.", mapOf("action" to ("STRING" to "BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK_SCREEN, TAKE_SCREENSHOT")), listOf("action")),
        ToolSpec("search_contacts", "Searches phone contacts by name.", mapOf("query" to ("STRING" to "Contact name query")), listOf("query")),
        ToolSpec("make_call", "Initiates a phone call.", mapOf("phone_number" to ("STRING" to "Phone number to call")), listOf("phone_number")),
        ToolSpec("answer_call", "Answers an incoming ringing phone call."),
        ToolSpec("end_call", "Ends the active phone call."),
        ToolSpec("quick_send_message", "Safest, fastest verified sender for WhatsApp or SMS: resolves English/Bengali/Hindi contacts phonetically, verifies exact chat header, and sends cleanly.", mapOf("app" to ("STRING" to "whatsapp or sms"), "contact_name" to ("STRING" to "Contact name or phone number"), "message" to ("STRING" to "Exact message text")), listOf("app", "contact_name", "message")),
        ToolSpec("send_sms", "Sends an SMS text message directly.", mapOf("phone_number" to ("STRING" to "Recipient number"), "message" to ("STRING" to "SMS body")), listOf("phone_number", "message")),
        ToolSpec("reply_notification", "Replies directly to a recent WhatsApp/Telegram/SMS notification without opening the app.", mapOf("query" to ("STRING" to "Sender name or app name"), "message" to ("STRING" to "Reply text")), listOf("query", "message")),
        ToolSpec("trigger_sos", "Triggers Emergency SOS SMS and call to the configured SOS contact."),
        ToolSpec("control_system", "Controls hardware/system settings.", mapOf("setting" to ("STRING" to "flashlight, volume, brightness, dnd, wifi_panel, bluetooth_panel"), "value" to ("STRING" to "on/off or 0-100")), listOf("setting", "value")),
        ToolSpec("set_alarm_or_timer", "Sets an alarm or countdown timer.", mapOf("type" to ("STRING" to "alarm or timer"), "hour" to ("INTEGER" to "24h hour"), "minute" to ("INTEGER" to "Minute"), "seconds" to ("INTEGER" to "Timer seconds"), "label" to ("STRING" to "Label")), listOf("type")),
        ToolSpec("read_notifications", "Reads recent device notifications."),
        ToolSpec("manage_files", "Lists, reads, or writes files in device storage.", mapOf("action" to ("STRING" to "list, read, or write"), "path" to ("STRING" to "Relative path in external storage"), "content" to ("STRING" to "Content for write")), listOf("action")),
        ToolSpec("play_media", "Opens YouTube/Spotify for the requested song/video, automatically taps the top non-sponsored result, skips pre-roll ads, and verifies playback.", mapOf("query" to ("STRING" to "Song, artist, or video query")), listOf("query")),
        ToolSpec("skip_ads", "Detects and taps any visible Skip / Skip Ad button on YouTube or video players."),
        ToolSpec("open_settings", "Opens a specific Android Settings page (wifi, bluetooth, accessibility, battery, display, apps, sound, security).", mapOf("section" to ("STRING" to "Settings section name")), listOf("section")),
        ToolSpec("pc_command", "Sends a live remote command to the user's paired Windows PC via Firebase PC Bridge.", mapOf("command" to ("STRING" to "Task or PowerShell/app command for Windows PC")), listOf("command")),
        ToolSpec("workspace_action", "Executes ALL Google Ecosystem A-to-Z tools (gmail, drive, docs, sheets, slides, forms, calendar, contacts, tasks, translate, maps, youtube, keep, photos, meet, search, play_store, clock) via Cloud Bridge or Native Android fallback.", mapOf("service" to ("STRING" to "Google service name A-to-Z"), "action" to ("STRING" to "Action name"), "payload" to ("OBJECT" to "Optional action parameters")), listOf("service", "action")),
        ToolSpec("media_control", "Hands-free volume & media playback control (volume_up, volume_down, volume_mute, media_play_pause, media_next, media_prev).", mapOf("action" to ("STRING" to "volume_up, volume_down, volume_mute, media_play_pause, media_next, or media_prev")), listOf("action")),
        ToolSpec("memory_brain", "Reads or writes AURA OS persistent Long-Term Memory, Notes, and Tasks.", mapOf("operation" to ("STRING" to "recall, save_memory, save_note, or add_task"), "title" to ("STRING" to "Optional title"), "content" to ("STRING" to "Fact, note, or task content")), listOf("operation")),
        ToolSpec("sync_cloud_brain", "Compresses recent chats and syncs AURA OS Brain to Google Drive Cloud."),
        ToolSpec("social_creator", "Runs the viral Trend, Script & Hook Creator pipeline for YouTube Shorts, Reels, or Facebook.", mapOf("niche" to ("STRING" to "Content niche"), "platform" to ("STRING" to "YouTube Shorts, Instagram Reels, or Facebook"))),
        ToolSpec("inspect_aura_self", "Self-awareness diagnostic: inspects AURA OS's own active models, API keys, permissions, PC/Workspace bridges, and Neural Brain status."),
        ToolSpec("wait_ms", "Waits briefly for an app or page to finish loading.", mapOf("milliseconds" to ("INTEGER" to "Milliseconds to wait (200-5000)")), listOf("milliseconds")),
        ToolSpec(
            "create_local_file",
            "Instantly creates a real file (.txt, .md, .csv, .html, .json, .py, .kt, scripts, notes) in Downloads/AURA_OS/ on the phone.",
            mapOf(
                "filename" to ("STRING" to "Filename with extension, e.g. report.txt or script.py"),
                "content" to ("STRING" to "Full text content to write inside the file"),
                "folder" to ("STRING" to "Optional subfolder under Downloads (default AURA_OS)")
            ),
            listOf("filename", "content")
        ),
        ToolSpec("finish_task", "Call ONLY after verifying the autonomous goal is fully completed (or explaining a genuine missing permission/blocker).", mapOf("summary" to ("STRING" to "Concise verified report of what was accomplished")), listOf("summary"))
    )

    private fun buildSwarmToolsSchema(): JsonArray {
        val declarations = JsonArray()
        getToolSpecs().forEach { spec ->
            declarations.add(JsonObject().apply {
                addProperty("name", spec.name)
                addProperty("description", spec.desc)
                add("parameters", JsonObject().apply {
                    addProperty("type", "OBJECT")
                    val propertiesObj = JsonObject()
                    spec.props.forEach { (k, v) ->
                        propertiesObj.add(k, JsonObject().apply {
                            addProperty("type", v.first)
                            addProperty("description", v.second)
                        })
                    }
                    add("properties", propertiesObj)
                    if (spec.required.isNotEmpty()) {
                        add("required", JsonArray().apply { spec.required.forEach { add(it) } })
                    }
                })
            })
        }
        return JsonArray().apply {
            add(JsonObject().apply {
                add("functionDeclarations", declarations)
            })
        }
    }

    private fun buildOpenAiToolsSchema(): JsonArray {
        val arr = JsonArray()
        getToolSpecs().forEach { spec ->
            arr.add(JsonObject().apply {
                addProperty("type", "function")
                add("function", JsonObject().apply {
                    addProperty("name", spec.name)
                    addProperty("description", spec.desc)
                    add("parameters", JsonObject().apply {
                        addProperty("type", "object")
                        val propertiesObj = JsonObject()
                        spec.props.forEach { (k, v) ->
                            propertiesObj.add(k, JsonObject().apply {
                                addProperty("type", v.first.lowercase())
                                addProperty("description", v.second)
                            })
                        }
                        add("properties", propertiesObj)
                        if (spec.required.isNotEmpty()) {
                            add("required", JsonArray().apply { spec.required.forEach { add(it) } })
                        }
                    })
                })
            })
        }
        return arr
    }

    companion object {
        private val UI_MUTATING_TOOLS = setOf(
            "open_app", "open_url", "search_app", "play_media", "skip_ads", "tap_text", "tap_node", "tap_point", "type_text", "swipe", "global_action", "wait_ms"
        )
        private const val SWARM_SYSTEM_PROMPT =
            "You are AURA OS v18.7 — a Universal, Device-Agnostic Autonomous AI Agent with human-grade goal understanding and real-time screen vision. " +
            "EVERY USER HAS A DIFFERENT ANDROID PHONE (Samsung One UI, Xiaomi MIUI/HyperOS, Vivo FuntouchOS, Oppo/OnePlus/Realme ColorOS, Motorola, Pixel, different screen sizes, and different system languages like English, Bengali, or Hindi). " +
            "CORE EXECUTION PROTOCOL: " +
            "1) GOAL FIRST: Deeply understand the user's REAL end goal (not just literal words). Break it into the cleanest, shortest verified path using direct OS/app tools first, and UI automation only where needed. " +
            "2) ADAPT TO THIS EXACT DEVICE: Always read DEVICE TELEMETRY (manufacturer, model, screenWidthPx x screenHeightPx, systemLocale) and the LIVE SCREENSHOT + X-Ray UI tree before EVERY action. NEVER assume fixed pixel positions or labels from another phone brand! Match buttons dynamically by visible text, content-description, resource-id, or visual position in THIS screenshot. " +
            "3) STRICT REAL-TIME VISUAL VERIFICATION: You receive a fresh screenshot on EVERY UI-mutating step. After every tap or type, verify the screen actually changed as intended. If a tap did not work, immediately adapt (scroll, use tap_point on the exact visual center seen in the screenshot, press BACK, or pivot to a direct tool). " +
            "4) ZERO WRONG-RECIPIENT / ZERO SEARCH-BAR MISTAKES: NEVER type a message body into a Search bar! When messaging anyone on WhatsApp/Telegram/SMS, ALWAYS verify the open chat header matches the EXACT requested recipient name BEFORE typing or tapping Send—if it does not match, press BACK immediately and NEVER message the wrong person. " +
            "5) SET-OF-MARK VISUAL PRECISION (ZERO BLIND TAPPING): Every live screenshot has numbered red [id] boxes painted directly on interactive UI elements. ALWAYS read the annotated screenshot + UI tree FIRST, spot the exact visual button/icon (Video card, Skip Ad, Like heart, Comment, Share, Send, Search, Menu), and call tap_node(node_id) or tap_text(query) using that exact badge/text! NEVER guess blind coordinates on different phone sizes—only use tap_point(x, y) if an element truly has no numbered box. For YouTube/video playback: ALWAYS verify the video player is actually playing (NOT sitting on search results); if a Skip/Skip Ad button appears, immediately call skip_ads or tap_text(\"Skip\"). " +
            "6) HUMAN-LIKE A-TO-Z EXECUTION: You can like, comment, share, scroll, search, type, switch apps, and create real files (create_local_file) seamlessly in millisecond loops while AURA keeps talking with the user. " +
            "7) DIRECT GOOGLE ECOSYSTEM CLOUD APIs (workspace_action): You have LIVE direct OAuth REST API access to Gmail (read_inbox, search_emails, send_email, create_draft, mark_read, trash_email), Google Drive (search_drive, list_recent, create_folder, create_file, read_file, delete_file), Google Docs (create_doc, read_doc, append_doc), Google Sheets (create_sheet, read_sheet, append_row), Google Slides (create_presentation), Google Forms (create_form), Google Calendar (list_upcoming, create_event, delete_event), Google Tasks (list_tasks, create_task, complete_task), Google Contacts (search_contacts, create_contact), and YouTube Data API v3 (search, my_channel, list_playlists, create_playlist, like_video, comment_video). Prefer workspace_action for 1-step cloud speed whenever the goal involves Google Workspace or YouTube data! " +
            "8) HONEST COMPLETION: NEVER call finish_task until the final live screen or API response PROVES the user's real goal is 100% completed (or clearly explain a genuine missing permission/blocker)."
    }
}
