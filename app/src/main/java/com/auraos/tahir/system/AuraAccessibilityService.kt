package com.auraos.tahir.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

class AuraAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AuraAccessibilityService? = null
            private set

        @Volatile
        var currentPackageName: String = ""
            private set

        @Volatile
        var lastUiEventMs: Long = 0L
            private set

        fun isRunning(): Boolean = instance != null
    }

    private val lastNodeBounds = ConcurrentHashMap<Int, Rect>()
    private val lastNodeRefs = ConcurrentHashMap<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            currentPackageName = pkg
        }
        val type = event?.eventType ?: 0
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            lastUiEventMs = System.currentTimeMillis()
        }
    }

    override fun onInterrupt() {
        // Service interrupted by system
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        lastNodeBounds.clear()
        lastNodeRefs.clear()
        super.onDestroy()
    }

    /**
     * Waits dynamically until the UI fires a window/content update and briefly settles,
     * cutting wasted fixed delays in half compared to blind sleeps.
     */
    suspend fun waitForUiSettle(actionStartMs: Long, minWaitMs: Long = 220L, maxWaitMs: Long = 850L) {
        delay(minWaitMs)
        val deadline = actionStartMs + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            val lastEv = lastUiEventMs
            if (lastEv > actionStartMs && (System.currentTimeMillis() - lastEv) >= 140L) {
                return
            }
            delay(70L)
        }
    }

    /**
     * X-Ray Compact Multi-Window UI Tree Dump (v3.2):
     * - Scans active window + visible overlays/dialogs/popups.
     * - Merges child text into clickable containers so buttons & chat rows have full context in 1 node.
     * - Extracts hintText, focus, checked state, and ultra-compact keys (60% fewer LLM tokens = 2x faster).
     */
    fun dumpUiTreeJson(maxNodes: Int = 110): String {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) {
            return JsonObject().apply { addProperty("error", "No active window available") }.toString()
        }

        lastNodeBounds.clear()
        lastNodeRefs.clear()

        val nodesArray = JsonArray()
        var nextId = 1
        var interactiveCount = 0

        fun collectChildLabel(node: AccessibilityNodeInfo, depth: Int = 0): String {
            if (depth > 3) return ""
            val parts = mutableListOf<String>()
            val t = node.text?.toString()?.trim().orEmpty()
            val d = node.contentDescription?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) parts.add(t)
            else if (d.isNotEmpty()) parts.add(d)
            for (i in 0 until node.childCount) {
                val c = node.getChild(i) ?: continue
                val sub = collectChildLabel(c, depth + 1)
                if (sub.isNotEmpty()) parts.add(sub)
                if (parts.size >= 4) break
            }
            return parts.distinct().joinToString(" | ").take(120)
        }

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || nextId > maxNodes || depth > 24) return
            val rect = Rect()
            node.getBoundsInScreen(rect)

            val visible = node.isVisibleToUser && rect.width() > 4 && rect.height() > 4
            if (!visible) return

            val rawText = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else ""
            val viewId = node.viewIdResourceName?.substringAfterLast("/")?.trim().orEmpty()

            val isClickable = node.isClickable
            val isEditable = node.isEditable
            val isScrollable = node.isScrollable
            val isCheckable = node.isCheckable

            // Merge nested text into clickable containers when container itself has no direct text
            val mergedText = if (rawText.isEmpty() && isClickable && node.childCount in 1..6) {
                collectChildLabel(node)
            } else rawText

            val interesting = mergedText.isNotEmpty() ||
                desc.isNotEmpty() ||
                hint.isNotEmpty() ||
                isClickable ||
                isEditable ||
                isScrollable ||
                isCheckable

            if (interesting) {
                val id = nextId++
                lastNodeBounds[id] = Rect(rect)
                lastNodeRefs[id] = node
                if (isClickable || isEditable) interactiveCount++

                val flags = buildString {
                    if (isClickable) append("C")
                    if (isEditable) append("E")
                    if (isScrollable) append("S")
                    if (node.isFocused) append("F")
                    if (node.isChecked) append("K")
                }

                val obj = JsonObject().apply {
                    addProperty("i", id)
                    if (mergedText.isNotEmpty()) addProperty("t", mergedText.take(110))
                    if (desc.isNotEmpty() && desc != mergedText) addProperty("d", desc.take(90))
                    if (hint.isNotEmpty() && hint != mergedText) addProperty("h", hint.take(60))
                    if (viewId.isNotEmpty()) addProperty("r", viewId.take(40))
                    addProperty("x", rect.centerX())
                    addProperty("y", rect.centerY())
                    if (flags.isNotEmpty()) addProperty("f", flags)
                }
                nodesArray.add(obj)
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    traverse(child, depth + 1)
                }
            }
        }

        roots.forEach { r -> traverse(r, 0) }

        val dm = resources.displayMetrics
        val activePkg = roots.firstOrNull()?.packageName?.toString() ?: currentPackageName
        val result = JsonObject().apply {
            addProperty("pkg", activePkg)
            addProperty("w", dm.widthPixels)
            addProperty("h", dm.heightPixels)
            addProperty("n", nodesArray.size())
            addProperty("interactive", interactiveCount)
            add("nodes", nodesArray)
        }
        return result.toString()
    }

    private fun collectVisibleWindowRoots(): List<AccessibilityNodeInfo> {
        val appRoots = mutableListOf<AccessibilityNodeInfo>()
        val fallbackRoots = mutableListOf<AccessibilityNodeInfo>()
        val ownRoots = mutableListOf<AccessibilityNodeInfo>()

        fun isNoisePackage(pkg: String): Boolean {
            val p = pkg.lowercase()
            return p == "com.android.systemui" ||
                p.contains("honeyboard") ||
                p.contains("inputmethod") ||
                p.contains("gboard") ||
                p.contains("keyboard")
        }

        rootInActiveWindow?.let { r ->
            val pkg = r.packageName?.toString().orEmpty()
            when {
                pkg == packageName -> ownRoots.add(r)
                !isNoisePackage(pkg) -> appRoots.add(r)
                else -> fallbackRoots.add(r)
            }
        }
        runCatching {
            val allWin = windows ?: return@runCatching
            // Prioritize focused TYPE_APPLICATION windows first so SystemUI & Keyboards never hijack taps
            val sorted = allWin.sortedByDescending { win ->
                var score = 0
                if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) score += 100
                if (win.isActive) score += 50
                if (win.isFocused) score += 25
                score
            }
            for (win in sorted) {
                val r = win.root ?: continue
                val pkg = r.packageName?.toString().orEmpty()
                when {
                    pkg == packageName -> if (ownRoots.none { it == r }) ownRoots.add(r)
                    win.type == AccessibilityWindowInfo.TYPE_APPLICATION && !isNoisePackage(pkg) ->
                        if (appRoots.none { it == r }) appRoots.add(r)
                    !isNoisePackage(pkg) ->
                        if (fallbackRoots.none { it == r }) fallbackRoots.add(r)
                }
            }
        }
        return when {
            appRoots.isNotEmpty() -> appRoots
            fallbackRoots.isNotEmpty() -> fallbackRoots
            else -> ownRoots
        }
    }

    /**
     * Native Android 11+ Screenshot Vision capture (zero MediaProjection popup needed!).
     * Returns compact downscaled JPEG Base64 (~25-45KB) so Gemini sees exact screen pixels.
     */
    suspend fun captureScreenJpegBase64(maxWidth: Int = 540, quality: Int = 55): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val deferred = CompletableDeferred<String?>()
        return try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val b64 = runCatching {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            screenshot.hardwareBuffer.close()
                            if (hwBitmap == null) return@runCatching null
                            val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap.recycle()
                            val scale = if (swBitmap.width > maxWidth) {
                                maxWidth.toFloat() / swBitmap.width.toFloat()
                            } else 1f
                            val finalBmp = if (scale < 1f) {
                                Bitmap.createScaledBitmap(
                                    swBitmap,
                                    (swBitmap.width * scale).toInt().coerceAtLeast(1),
                                    (swBitmap.height * scale).toInt().coerceAtLeast(1),
                                    true
                                ).also { swBitmap.recycle() }
                            } else swBitmap
                            val baos = ByteArrayOutputStream()
                            finalBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                            finalBmp.recycle()
                            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        }.getOrNull()
                        deferred.complete(b64)
                    }

                    override fun onFailure(errorCode: Int) {
                        deferred.complete(null)
                    }
                }
            )
            withTimeoutOrNull(2500L) { deferred.await() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Instant tap by node ID: tries native ACTION_CLICK first (0ms latency), falls back to exact gesture tap.
     */
    suspend fun tapNodeById(nodeId: Int): Boolean {
        val node = lastNodeRefs[nodeId]
        if (node != null) {
            val clicked = runCatching {
                if (node.isClickable) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    var p = node.parent
                    var ok = false
                    var hops = 0
                    while (p != null && hops < 3) {
                        if (p.isClickable) {
                            ok = p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            break
                        }
                        p = p.parent
                        hops++
                    }
                    ok
                }
            }.getOrDefault(false)
            if (clicked) return true
        }
        val rect = lastNodeBounds[nodeId] ?: return false
        FloatingOrbService.notifyAction("Tapping...", rect.centerX().toFloat(), rect.centerY().toFloat())
        return tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat())
    }

    /**
     * Direct 1-step tap by visible text, contentDescription, or hintText.
     */
    suspend fun tapByText(query: String): Pair<Boolean, String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return false to "Empty text query."
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false to "No active window."

        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = 0
        var bestRect = Rect()

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!node.isVisibleToUser || rect.width() <= 4 || rect.height() <= 4) return

            val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val r = node.viewIdResourceName?.substringAfterLast("/")?.trim()?.lowercase().orEmpty()
            val h = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim()?.lowercase().orEmpty()
            } else ""

            val score = when {
                t == q || d == q || r == q -> 100
                t.startsWith(q) || d.startsWith(q) || r.startsWith(q) -> 80
                t.contains(q) || d.contains(q) || h.contains(q) || (q.length >= 3 && r.contains(q)) -> 60
                else -> 0
            } + (if (node.isClickable) 10 else 0)

            if (score > bestScore) {
                bestScore = score
                bestNode = node
                bestRect = Rect(rect)
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }

        val target = bestNode ?: return false to "No visible element matched '$query'"
        val nativeClicked = runCatching {
            if (target.isClickable) target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            else {
                var p = target.parent
                var ok = false
                var hops = 0
                while (p != null && hops < 3) {
                    if (p.isClickable) {
                        ok = p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        break
                    }
                    p = p.parent
                    hops++
                }
                ok
            }
        }.getOrDefault(false)

        if (nativeClicked) return true to "Tapped '$query'"
        val gestureOk = tapCoordinates(bestRect.centerX().toFloat(), bestRect.centerY().toFloat())
        return gestureOk to if (gestureOk) "Tapped '$query' at (${bestRect.centerX()}, ${bestRect.centerY()})" else "Tap failed for '$query'"
    }

    suspend fun tapCoordinates(x: Float, y: Float, durationMs: Long = 55L): Boolean {
        val dm = resources.displayMetrics
        val cx = x.coerceIn(10f, (dm.widthPixels - 10).coerceAtLeast(20).toFloat())
        val cy = y.coerceIn(10f, (dm.heightPixels - 10).coerceAtLeast(20).toFloat())
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureSuspend(gesture)
    }

    /**
     * Auto-Play Helper (v12.3): When YouTube / YT Music / Spotify opens a search results page,
     * automatically taps the top playable video/track so media actually starts playing hands-free.
     */
    suspend fun tapFirstSearchResultIfNotPlaying(): Boolean {
        val roots = collectVisibleWindowRoots()
        val pkg = (roots.firstOrNull()?.packageName?.toString() ?: currentPackageName).lowercase()
        if (!pkg.contains("youtube") && !pkg.contains("spotify")) return false

        val dm = resources.displayMetrics
        val minY = (dm.heightPixels * 0.16f).toInt()
        val maxY = (dm.heightPixels * 0.56f).toInt()
        var bestRect: Rect? = null
        var bestNode: AccessibilityNodeInfo? = null
        var alreadyPlaying = false

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!node.isVisibleToUser || rect.width() <= 20 || rect.height() <= 20) return
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val res = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
            if (desc.contains("pause video") || desc.contains("pause") && res.contains("player")) {
                alreadyPlaying = true
            }
            if (bestRect == null &&
                node.isClickable &&
                rect.top >= minY &&
                rect.bottom <= maxY &&
                rect.width() >= dm.widthPixels * 0.45f &&
                rect.height() >= 80 &&
                !desc.contains("search") &&
                !desc.contains("filter") &&
                !desc.contains("navigate up")
            ) {
                bestRect = Rect(rect)
                bestNode = node
            }
            for (i in 0 until node.childCount) scan(node.getChild(i), depth + 1)
        }
        roots.forEach { scan(it, 0) }
        if (alreadyPlaying) return true
        val target = bestNode
        if (target != null && runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
            return true
        }
        val r = bestRect ?: return false
        return tapCoordinates(r.centerX().toFloat(), r.centerY().toFloat())
    }

    suspend fun longPressCoordinates(x: Float, y: Float): Boolean {
        return tapCoordinates(x, y, durationMs = 700L)
    }

    suspend fun swipe(direction: String): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        return when (direction.trim().uppercase()) {
            "UP", "SCROLL_DOWN" -> swipe(w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
            "DOWN", "SCROLL_UP" -> swipe(w * 0.5f, h * 0.25f, w * 0.5f, h * 0.78f)
            "LEFT" -> swipe(w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
            "RIGHT" -> swipe(w * 0.15f, h * 0.5f, w * 0.85f, h * 0.5f)
            else -> swipe(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.25f)
        }
    }

    suspend fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 260L): Boolean {
        val dm = resources.displayMetrics
        val maxW = (dm.widthPixels - 10).coerceAtLeast(20).toFloat()
        val maxH = (dm.heightPixels - 10).coerceAtLeast(20).toFloat()
        val path = Path().apply {
            moveTo(startX.coerceIn(10f, maxW), startY.coerceIn(10f, maxH))
            lineTo(endX.coerceIn(10f, maxW), endY.coerceIn(10f, maxH))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 1500L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureSuspend(gesture)
    }

    /**
     * Dedicated reliable Send button finder for WhatsApp, WhatsApp Business, Telegram, Instagram, Messenger, Messages.
     * Matches exact Android resource IDs + localized content descriptions and clicks with native + gesture fallback.
     */
    suspend fun tapMessagingSendButton(): Boolean {
        val sendResIds = setOf(
            "send", "send_button", "send_message_button_icon", "btn_send",
            "action_send", "direct_thread_send_button", "message_send_button",
            "composer_send_button", "conversation_send_button"
        )
        val sendDescs = setOf("send", "send message", "send sms", "reply", "পাঠান", "भेजें")

        for (attempt in 0 until 2) {
            val roots = collectVisibleWindowRoots()
            var candidate: AccessibilityNodeInfo? = null
            var candidateRect = Rect()
            var bestPriority = 0

            fun scan(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 24) return
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (!node.isVisibleToUser || rect.width() <= 6 || rect.height() <= 6) return

                val resId = node.viewIdResourceName?.substringAfterLast("/")?.trim()?.lowercase().orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()

                val prio = when {
                    resId in sendResIds -> 100
                    desc in sendDescs || txt in sendDescs -> 90
                    resId.contains("send") && !resId.contains("sender") && node.isClickable -> 75
                    desc.startsWith("send") && node.isClickable -> 70
                    else -> 0
                }
                if (prio > bestPriority) {
                    bestPriority = prio
                    candidate = node
                    candidateRect = Rect(rect)
                }
                for (i in 0 until node.childCount) {
                    scan(node.getChild(i), depth + 1)
                }
            }

            roots.forEach { scan(it, 0) }
            val target = candidate
            if (target != null) {
                val clicked = runCatching {
                    if (target.isClickable) target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    else {
                        var p = target.parent
                        var ok = false
                        var hops = 0
                        while (p != null && hops < 3) {
                            if (p.isClickable) {
                                ok = p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                break
                            }
                            p = p.parent
                            hops++
                        }
                        ok
                    }
                }.getOrDefault(false)
                if (clicked) return true
                if (tapCoordinates(candidateRect.centerX().toFloat(), candidateRect.centerY().toFloat())) {
                    return true
                }
            }
            if (attempt == 0) delay(280L)
        }
        return false
    }

    suspend fun typeText(text: String, nodeId: Int? = null, pressEnter: Boolean = false): Boolean {
        var directTarget: AccessibilityNodeInfo? = null
        if (nodeId != null) {
            val cached = lastNodeRefs[nodeId]
            if (cached != null && cached.isEditable) {
                directTarget = cached
            }
            tapNodeById(nodeId)
            delay(220)
        }
        val roots = collectVisibleWindowRoots()
        val target = roots.firstNotNullOfOrNull { findFocusedOrEditableNode(it) }
            ?: directTarget
            ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var typed = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        if (!typed) {
            typed = try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("aura_input", text))
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {
                false
            }
        }

        if (typed && pressEnter) {
            val activePkg = (roots.firstOrNull()?.packageName?.toString() ?: currentPackageName).lowercase()
            val isMessagingApp = activePkg.contains("whatsapp") ||
                activePkg.contains("telegram") ||
                activePkg.contains("instagram") ||
                activePkg.contains("orca") ||
                activePkg.contains("messaging") ||
                activePkg.contains("mms")

            if (isMessagingApp) {
                // WhatsApp/Telegram/Instagram morph mic -> Send button ~250-350ms after SET_TEXT;
                // Do NOT call ACTION_IME_ENTER first because WhatsApp inserts a newline instead of sending!
                delay(320)
                val sent = tapMessagingSendButton()
                if (!sent) {
                    val submitLabels = listOf("Send", "Reply", "Post", "Submit")
                    for (lbl in submitLabels) {
                        if (tapByText(lbl).first) break
                    }
                }
            } else {
                delay(180)
                val imeDone = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    }.getOrDefault(false)
                } else false
                if (!imeDone) {
                    val submitLabels = listOf("Search", "Go", "Send", "Submit", "Done", "Post", "Next")
                    for (lbl in submitLabels) {
                        if (tapByText(lbl).first) break
                    }
                }
            }
        }
        return typed
    }

    fun performSystemGlobalAction(actionName: String): Boolean {
        val action = when (actionName.uppercase().trim()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> GLOBAL_ACTION_QUICK_SETTINGS
            "POWER_DIALOG" -> GLOBAL_ACTION_POWER_DIALOG
            "LOCK_SCREEN" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            "TAKE_SCREENSHOT" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            else -> return false
        }
        return performGlobalAction(action)
    }

    private fun findFocusedOrEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let {
            if (it.isEditable) return it
        }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            if (curr.isEditable && curr.isVisibleToUser) return curr
            for (i in 0 until curr.childCount) {
                curr.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                deferred.complete(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                deferred.complete(false)
            }
        }, null)
        if (!dispatched) return false
        return withTimeoutOrNull(2500L) { deferred.await() } ?: false
    }

    /**
     * Live Screen-Vision Co-Pilot (v5.0):
     * Extracts clean readable text from the active screen for instant Gemini Live explanation.
     */
    fun readVisibleScreenSummary(maxLines: Int = 45): String {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return "No visible screen content detected."
        val lines = LinkedHashSet<String>()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || lines.size >= maxLines || depth > 22) return
            if (node.isVisibleToUser) {
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()
                if (t.isNotBlank() && t.length <= 180) lines.add(t)
                else if (d.isNotBlank() && d.length <= 140) lines.add(d)
            }
            for (i in 0 until node.childCount) {
                if (lines.size >= maxLines) break
                walk(node.getChild(i), depth + 1)
            }
        }
        roots.forEach { walk(it, 0) }
        val appPkg = currentPackageName.ifBlank { "unknown" }
        return if (lines.isEmpty()) {
            "Active app: $appPkg (no readable text nodes found)."
        } else {
            "Active app: $appPkg\nVisible screen text:\n" + lines.joinToString("\n")
        }
    }

    data class PlaybackProgressInfo(
        val progressFraction: Float?,
        val durationSec: Int?,
        val hasSkipAdButton: Boolean
    )

    /**
     * AURA OS v10.0: Inspects active video/Shorts/Reels SeekBar progress, duration text, and Skip Ad buttons.
     */
    fun inspectActivePlayback(): PlaybackProgressInfo {
        val roots = collectVisibleWindowRoots()
        var bestProgress: Float? = null
        var bestDurationSec: Int? = null
        var hasSkipAd = false
        val timePairRegex = Regex("""(\d{1,2}):(\d{2})\s*/\s*(\d{1,2}):(\d{2})""")
        val singleSecRegex = Regex("""(\d{1,2})\s*(?:sec|seconds|s)\b""", RegexOption.IGNORE_CASE)

        fun scanNode(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22) return
            if (node.isVisibleToUser) {
                val cls = node.className?.toString().orEmpty()
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val combined = "$text $desc".trim()

                if (combined.equals("Skip", ignoreCase = true) ||
                    combined.equals("Skip Ad", ignoreCase = true) ||
                    combined.equals("Skip Ads", ignoreCase = true)
                ) {
                    hasSkipAd = true
                }

                // Read SeekBar / ProgressBar RangeInfo if exposed
                val ri = node.rangeInfo
                if (ri != null && ri.max > ri.min && (cls.contains("SeekBar", true) || cls.contains("Progress", true) || desc.contains("seek", true) || desc.contains("progress", true))) {
                    val frac = ((ri.current - ri.min) / (ri.max - ri.min)).coerceIn(0f, 1f)
                    if (bestProgress == null || frac > (bestProgress ?: 0f)) {
                        bestProgress = frac
                    }
                    if (ri.max in 5f..120f) {
                        bestDurationSec = ri.max.toInt()
                    }
                }

                // Parse mm:ss / mm:ss playback counters if visible
                val m = timePairRegex.find(combined)
                if (m != null) {
                    val curSec = (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
                    val totSec = (m.groupValues[3].toIntOrNull() ?: 0) * 60 + (m.groupValues[4].toIntOrNull() ?: 0)
                    if (totSec > 0) {
                        bestDurationSec = totSec
                        bestProgress = (curSec.toFloat() / totSec.toFloat()).coerceIn(0f, 1f)
                    }
                } else if (bestDurationSec == null && desc.contains("duration", true)) {
                    val sm = singleSecRegex.find(desc)
                    if (sm != null) {
                        bestDurationSec = sm.groupValues[1].toIntOrNull()
                    }
                }
            }
            for (i in 0 until node.childCount) {
                scanNode(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scanNode(it, 0) }
        return PlaybackProgressInfo(bestProgress, bestDurationSec, hasSkipAd)
    }
}
