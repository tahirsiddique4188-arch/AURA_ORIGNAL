package com.auraos.tahir.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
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

    // Bitmap copy / scale / JPEG encode must never run on the UI thread.
    private val screenshotExecutor: java.util.concurrent.Executor =
        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "AuraScreenshot").apply { isDaemon = true }
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    @Volatile
    private var lastAutoAdSkipMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            currentPackageName = pkg
        }
        val type = event?.eventType ?: 0
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            val now = System.currentTimeMillis()
            lastUiEventMs = now
            // Auto-skip skippable YouTube ads in real time on ANY Android device
            if (currentPackageName == "com.google.android.youtube" && (now - lastAutoAdSkipMs) > 900L) {
                if (tryClickYouTubeSkipAdImmediate()) {
                    lastAutoAdSkipMs = now
                }
            }
        }
    }

    private fun tryClickYouTubeSkipAdImmediate(): Boolean {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false
        var clicked = false
        fun scanSkip(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || clicked || depth > 22) return
            if (!node.isVisibleToUser) return
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val res = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
            val isSkipId = res == "skip_ad_button" ||
                res == "skip_ad_button_text" ||
                res == "modern_skip_ad_text" ||
                res == "ad_skip_button" ||
                res.contains("skip_ad")
            val isSkipLabel = text == "skip" ||
                text == "skip ad" ||
                text == "skip ads" ||
                desc == "skip ad" ||
                desc == "skip ads" ||
                desc == "skip"
            if (isSkipId || isSkipLabel) {
                var target: AccessibilityNodeInfo? = node
                var hops = 0
                while (target != null && !target.isClickable && hops < 4) {
                    target = target.parent
                    hops++
                }
                if (target != null && target.isClickable && target.isEnabled) {
                    clicked = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                    if (clicked) return
                }
            }
            for (i in 0 until node.childCount) {
                if (clicked) return
                scanSkip(node.getChild(i), depth + 1)
            }
        }
        roots.forEach { scanSkip(it, 0) }
        return clicked
    }

    suspend fun skipYouTubeAdsIfPresent(): Boolean {
        if (tryClickYouTubeSkipAdImmediate()) return true
        val roots = collectVisibleWindowRoots()
        var targetRect: Rect? = null
        fun findSkipRect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || targetRect != null || depth > 22) return
            if (!node.isVisibleToUser) return
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val res = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
            if (res.contains("skip_ad") || text == "skip" || text == "skip ad" || text == "skip ads" || desc == "skip ad" || desc == "skip ads") {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (r.width() > 16 && r.height() > 16) targetRect = r
                return
            }
            for (i in 0 until node.childCount) findSkipRect(node.getChild(i), depth + 1)
        }
        roots.forEach { findSkipRect(it, 0) }
        val r = targetRect ?: return false
        return tapCoordinates(r.centerX().toFloat(), r.centerY().toFloat())
    }

    fun isYouTubePlayerActive(): Boolean {
        val roots = collectVisibleWindowRoots()
        var foundPlayer = false
        fun scanPlayer(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || foundPlayer || depth > 20) return
            if (!node.isVisibleToUser) return
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val res = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
            if (res.contains("watch_player") ||
                res.contains("player_view") ||
                res.contains("player_control_play_pause") ||
                res.contains("time_bar") ||
                res.contains("skip_ad") ||
                desc.contains("pause video") ||
                desc.contains("play video") ||
                desc.contains("minimize") ||
                desc.contains("enter fullscreen") ||
                desc.contains("next video")
            ) {
                foundPlayer = true
                return
            }
            for (i in 0 until node.childCount) {
                if (foundPlayer) return
                scanPlayer(node.getChild(i), depth + 1)
            }
        }
        roots.forEach { scanPlayer(it, 0) }
        return foundPlayer
    }

    override fun onInterrupt() {
        // Service interrupted by system
    }

    override fun onDestroy() {
        AuraAiCursorOverlay.hide()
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
    suspend fun waitForUiSettle(actionStartMs: Long, minWaitMs: Long = 75L, maxWaitMs: Long = 380L) {
        delay(minWaitMs)
        val deadline = actionStartMs + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            val lastEv = lastUiEventMs
            if (lastEv > actionStartMs && (System.currentTimeMillis() - lastEv) >= 75L) {
                return
            }
            delay(35L)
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

        // v19.7.0: report the same full-display frame that gestures and screenshots use.
        // displayMetrics can differ from the real window (bars / multi-window / cutouts),
        // which made model-predicted pixel coordinates land off-target.
        val (realW, realH) = getRealScreenSize()
        val activePkg = roots.firstOrNull()?.packageName?.toString() ?: currentPackageName
        val result = JsonObject().apply {
            addProperty("pkg", activePkg)
            addProperty("w", realW)
            addProperty("h", realH)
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
    @Volatile private var lastScreenshotAttemptMs: Long = 0L
    @Volatile private var lastRawScreenshotB64: String? = null
    @Volatile private var lastAnnotatedScreenshotB64: String? = null

    suspend fun captureScreenJpegBase64(maxWidth: Int = 540, quality: Int = 55): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val now = System.currentTimeMillis()
        if ((now - lastScreenshotAttemptMs) < 1080L && lastRawScreenshotB64 != null) {
            return lastRawScreenshotB64
        }
        lastScreenshotAttemptMs = now
        val deferred = CompletableDeferred<String?>()
        return try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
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
                        if (b64 != null) lastRawScreenshotB64 = b64
                        deferred.complete(b64 ?: lastRawScreenshotB64)
                    }

                    override fun onFailure(errorCode: Int) {
                        deferred.complete(lastRawScreenshotB64)
                    }
                }
            )
            withTimeoutOrNull(2500L) { deferred.await() }
        } catch (_: Exception) {
            null
        }
    }


    /**
     * AURA OS v18.6.0 — Set-of-Mark (SoM) Visual Grounding Screenshot:
     * Captures the live screen AND paints crisp numbered [id] badges onto every interactive
     * UI element from lastNodeBounds so the AI sees exact icons (Like, Comment, Share, Search,
     * Send, File) with zero blind tapping!
     */
    /**
     * Returns the exact physical screen dimensions (including status & navigation bars)
     * so screenshot coordinates, Set-of-Mark boxes, and Accessibility gestures match 1:1.
     */
    fun getRealScreenSize(): Pair<Int, Int> {
        return try {
            val wm = getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val b = wm.maximumWindowMetrics.bounds
                    b.width().coerceAtLeast(320) to b.height().coerceAtLeast(480)
                } else {
                    val dm = android.util.DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay.getRealMetrics(dm)
                    dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(480)
                }
            } else {
                val dm = resources.displayMetrics
                dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(480)
            }
        } catch (_: Exception) {
            val dm = resources.displayMetrics
            dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(480)
        }
    }

    suspend fun captureAnnotatedScreenJpegBase64(maxWidth: Int = 640, quality: Int = 62): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val elapsed = System.currentTimeMillis() - lastScreenshotAttemptMs
        if (elapsed in 0L..1060L) {
            delay(1080L - elapsed)
        }
        lastScreenshotAttemptMs = System.currentTimeMillis()
        val (realW, realH) = getRealScreenSize()
        val screenW = realW.coerceAtLeast(1)
        val screenH = realH.coerceAtLeast(1)
        val snapshotBounds = HashMap<Int, Rect>(lastNodeBounds)
        val deferred = CompletableDeferred<String?>()
        return try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val b64 = runCatching {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            screenshot.hardwareBuffer.close()
                            if (hwBitmap == null) return@runCatching null
                            val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, true)
                            hwBitmap.recycle()
                            val physW = swBitmap.width.coerceAtLeast(1)
                            val physH = swBitmap.height.coerceAtLeast(1)
                            val scale = if (physW > maxWidth) {
                                maxWidth.toFloat() / physW.toFloat()
                            } else 1f
                            val finalBmp = if (scale < 1f) {
                                Bitmap.createScaledBitmap(
                                    swBitmap,
                                    (physW * scale).toInt().coerceAtLeast(1),
                                    (physH * scale).toInt().coerceAtLeast(1),
                                    true
                                ).also { swBitmap.recycle() }
                            } else swBitmap

                            val canvas = Canvas(finalBmp)
                            val sx = finalBmp.width.toFloat() / physW.toFloat()
                            val sy = finalBmp.height.toFloat() / physH.toFloat()

                            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                strokeWidth = 2f
                                color = Color.argb(210, 239, 68, 68)
                            }
                            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.FILL
                                color = Color.argb(225, 15, 23, 42)
                            }
                            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.WHITE
                                textSize = 15f
                                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                            }

                            for ((id, r) in snapshotBounds) {
                                if (r.width() < 12 || r.height() < 12) continue
                                if (r.width() > (screenW * 0.96f) && r.height() > (screenH * 0.85f)) continue
                                val l = (r.left * sx).coerceIn(1f, finalBmp.width - 2f)
                                val t = (r.top * sy).coerceIn(1f, finalBmp.height - 2f)
                                val ri = (r.right * sx).coerceIn(l + 2f, finalBmp.width - 1f)
                                val b = (r.bottom * sy).coerceIn(t + 2f, finalBmp.height - 1f)
                                canvas.drawRect(l, t, ri, b, boxPaint)

                                val label = id.toString()
                                val tw = textPaint.measureText(label)
                                val pillW = tw + 8f
                                val pillH = 18f
                                val pl = l.coerceAtMost(finalBmp.width - pillW - 1f)
                                val pt = t.coerceAtMost(finalBmp.height - pillH - 1f)
                                canvas.drawRoundRect(pl, pt, pl + pillW, pt + pillH, 4f, 4f, pillPaint)
                                canvas.drawText(label, pl + 4f, pt + 13.5f, textPaint)
                            }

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
            withTimeoutOrNull(1800L) { deferred.await() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Instant tap by node ID: tries native ACTION_CLICK first (0ms latency), falls back to exact gesture tap.
     */
    suspend fun tapNodeById(nodeId: Int): Boolean {
        val node = lastNodeRefs[nodeId]
        val visualRect = lastNodeBounds[nodeId] ?: node?.let { n ->
            val r = Rect()
            runCatching { n.getBoundsInScreen(r) }
            if (r.width() > 4 && r.height() > 4) r else null
        }
        if (visualRect != null && visualRect.width() > 4 && visualRect.height() > 4) {
            AuraAiCursorOverlay.glideAndClick(this, visualRect.centerX().toFloat(), visualRect.centerY().toFloat())
        }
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


    /**
     * Taps the positive Allow button on Android runtime permission popups & system confirmation dialogs.
     */

    /**
     * Taps a real search result row matching query, STRICTLY skipping EditText / Search boxes
     * so we NEVER accidentally tap the search bar itself instead of the contact chat row.
     */
    private fun normalizePhonetic(s: String): String {
        return s.trim().lowercase()
            .replace("sh", "s").replace("ph", "f").replace("bh", "b")
            .replace("kh", "k").replace("gh", "g").replace("th", "t").replace("dh", "d")
            .replace("ee", "i").replace("oo", "u")
    }

    suspend fun tapSearchResultRow(query: String): Pair<Boolean, String> {
        val q = query.trim().lowercase()
        val qPhon = normalizePhonetic(query)
        if (q.isEmpty()) return false to "Empty contact query."
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false to "No active window."

        val (_, realH0) = getRealScreenSize()
        val dm = resources.displayMetrics
        val minTopY = (realH0 * 0.13f).toInt() // Skip top search bar & status bar
        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = 0
        var bestRect = Rect()

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val cls = node.className?.toString()?.lowercase().orEmpty()
            val rid = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
            val isInputBox = cls.contains("edittext") || node.isEditable ||
                rid.contains("search_src_text") || rid.contains("search_input") || rid.contains("search_bar")

            if (!isInputBox && node.isVisibleToUser && rect.top >= minTopY && rect.width() > 20 && rect.height() > 16) {
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val tPhon = normalizePhonetic(t)
                val dPhon = normalizePhonetic(d)
                val score = when {
                    t == q || d == q -> 120
                    tPhon == qPhon || dPhon == qPhon -> 112
                    t.startsWith(q) || d.startsWith(q) || tPhon.startsWith(qPhon) -> 95
                    t.contains(q) || d.contains(q) || (qPhon.length >= 3 && (tPhon.contains(qPhon) || dPhon.contains(qPhon))) -> 75
                    else -> 0
                } + (if (rid.contains("contact") || rid.contains("title") || rid.contains("row")) 20 else 0)

                if (score > bestScore) {
                    bestScore = score
                    bestNode = node
                    bestRect = Rect(rect)
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }
        val target = bestNode ?: return false to "No chat result row matched '$query' below search bar."
        val ok = clickNodeOrGesture(target, bestRect)
        return ok to if (ok) "Opened chat row for '$query'" else "Failed to tap chat row '$query'"
    }

    /**
     * Verifies a real chat screen is open (message input box visible, NOT a search box) and
     * verifies the chat header matches expectedName (with phonetic tolerance) before typing & sending.
     */
    suspend fun verifyChatAndSendMessage(expectedName: String, message: String): Pair<Boolean, String> {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false to "No active window."

        val (_, realH1) = getRealScreenSize()
        val msgBoxMinY = (realH1 * 0.45f).toInt() // Message composer is always in lower half!
        var msgInput: AccessibilityNodeInfo? = null
        var msgRect = Rect()
        val headerTexts = mutableListOf<String>()

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && rect.width() > 10 && rect.height() > 10) {
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()
                val rid = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
                val cls = node.className?.toString()?.lowercase().orEmpty()

                if (rect.top < (realH1 * 0.22f).toInt() && t.isNotBlank()) {
                    headerTexts.add(t.lowercase())
                }

                val isSearchField = rid.contains("search") || t.lowercase().contains("search") || d.lowercase().contains("search")
                val isComposer = !isSearchField &&
                    (node.isEditable || cls.contains("edittext")) &&
                    (rid == "entry" || rid.contains("message") || rid.contains("composer") || rect.top >= msgBoxMinY)

                if (isComposer && msgInput == null) {
                    msgInput = node
                    msgRect = Rect(rect)
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }
        val composer = msgInput ?: return false to "Message input box not visible — aborted to prevent typing into Search."

        val expTokens = normalizePhonetic(expectedName).split(" ").filter { it.length >= 2 }
        val headerJoined = normalizePhonetic(headerTexts.joinToString(" "))
        if (expTokens.isNotEmpty() && headerJoined.isNotBlank() && expTokens.none { headerJoined.contains(it) }) {
            return false to "Safety stop: Opened chat header ('${headerTexts.joinToString(" ")}') does not match '$expectedName'. Aborted sending."
        }

        clickNodeOrGesture(composer, msgRect)
        kotlinx.coroutines.delay(220L)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
        }
        var setOk = runCatching {
            composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }.getOrDefault(false)
        if (!setOk) {
            setOk = runCatching {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("aura_msg", message))
                composer.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                composer.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            }.getOrDefault(false)
        }
        if (!setOk) {
            return false to "Could not enter message text into chat composer."
        }
        kotlinx.coroutines.delay(340L)
        val sent = tapMessagingSendButton()
        return if (sent) true to "Verified chat '$expectedName' and sent message."
        else false to "Typed message into '$expectedName' chat but Send button was not found."
    }


    /**
     * Finds and taps the first visible, enabled, unchecked Switch / CheckBox / Toggle on the screen.
     */
    suspend fun tapFirstUncheckedSwitchOrToggle(): Boolean {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false

        var found: AccessibilityNodeInfo? = null
        var foundRect = Rect()

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || found != null) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && node.isEnabled && rect.width() > 8 && rect.height() > 8) {
                val cls = node.className?.toString()?.lowercase().orEmpty()
                val isSwitchLike = node.isCheckable ||
                    cls.contains("switch") ||
                    cls.contains("checkbox") ||
                    cls.contains("toggle")
                if (isSwitchLike && !node.isChecked) {
                    found = node
                    foundRect = Rect(rect)
                    return
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }
        val target = found ?: return false
        return clickNodeOrGesture(target, foundRect)
    }

    /**
     * Finds the app row matching appName (e.g. "AURA OS") in Android Settings lists.
     * On Samsung One UI where an inline Switch sits inside the same row, taps that unchecked Switch directly;
     * otherwise taps the app row to open its detail toggle page.
     */
    suspend fun tapAppRowOrInlineSwitch(appName: String): Boolean {
        val q = appName.trim().lowercase()
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false

        var labelNode: AccessibilityNodeInfo? = null
        var labelRect = Rect()

        fun findLabel(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || labelNode != null) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && rect.width() > 8 && rect.height() > 8) {
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                if (t == q || t.contains(q) || d.contains(q)) {
                    labelNode = node
                    labelRect = Rect(rect)
                    return
                }
            }
            for (i in 0 until node.childCount) {
                findLabel(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { findLabel(it, 0) }
        val matched = labelNode ?: return false

        // Walk up to the list-item container and look for an inline unchecked Switch (Samsung One UI pattern)
        var rowContainer: AccessibilityNodeInfo? = matched.parent
        var hops = 0
        while (rowContainer != null && hops < 4) {
            if (rowContainer.isClickable || rowContainer.childCount >= 2) break
            rowContainer = rowContainer.parent
            hops++
        }

        if (rowContainer != null) {
            var inlineSwitch: AccessibilityNodeInfo? = null
            var alreadyChecked = false
            var swRect = Rect()
            fun findSwitch(n: AccessibilityNodeInfo?, d: Int) {
                if (n == null || d > 6 || inlineSwitch != null) return
                val cls = n.className?.toString()?.lowercase().orEmpty()
                if ((n.isCheckable || cls.contains("switch") || cls.contains("checkbox")) && n.isVisibleToUser && n.isEnabled) {
                    if (n.isChecked) {
                        alreadyChecked = true
                        return
                    }
                    inlineSwitch = n
                    n.getBoundsInScreen(swRect)
                    return
                }
                for (i in 0 until n.childCount) findSwitch(n.getChild(i), d + 1)
            }
            findSwitch(rowContainer, 0)
            if (alreadyChecked) return true
            if (inlineSwitch != null) {
                val sw = inlineSwitch ?: return false
                return clickNodeOrGesture(sw, swRect)
            }
        }

        return clickNodeOrGesture(rowContainer ?: matched, labelRect)
    }

    /**
     * Device-agnostic detection of whether the current Settings screen is a multi-app list
     * (e.g. Display over other apps / Usage access / Notification access app list) rather than
     * a single-app permission toggle detail screen. Works across Samsung One UI, Xiaomi MIUI/HyperOS,
     * Vivo FuntouchOS, Oppo/OnePlus ColorOS, Motorola, and Stock Android without hardcoded app names.
     */
    fun isMultiAppSettingsListScreen(): Boolean {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false

        var visibleSwitches = 0
        var scrollableListItems = 0
        var hasSingleAppHeader = false

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && rect.width() > 8 && rect.height() > 8) {
                val cls = node.className?.toString()?.lowercase().orEmpty()
                val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
                if (cls.contains("switch") || (node.isCheckable && !cls.contains("radiobutton"))) {
                    visibleSwitches++
                }
                if (cls.contains("recyclerview") || cls.contains("listview")) {
                    scrollableListItems = maxOf(scrollableListItems, node.childCount)
                }
                if (text.contains("allow display over") ||
                    text.contains("allow from this source") ||
                    text.contains("allow modifying system") ||
                    text.contains("allow access to manage all files") ||
                    text.contains("allow setting alarms") ||
                    text.contains("allow notification access") ||
                    text.contains("permit usage access")
                ) {
                    hasSingleAppHeader = true
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }
        if (hasSingleAppHeader && visibleSwitches <= 2) return false
        return visibleSwitches >= 3 || scrollableListItems >= 5
    }

    /**
     * Checks if the current Settings screen has a Search button or Search bar (Samsung One UI,
     * Stock Pixel, HyperOS, ColorOS, FuntouchOS), taps it, and types appName ("AURA OS")
     * so calibration jumps straight to AURA OS even on phones with 300+ installed apps.
     */
    suspend fun trySearchAppInSettings(appName: String): Boolean {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return false

        var searchNode: AccessibilityNodeInfo? = null
        var searchRect = Rect()
        var isAlreadyEditText = false

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || searchNode != null) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && node.isEnabled && rect.width() > 10 && rect.height() > 10 && rect.top < 420) {
                val cls = node.className?.toString()?.lowercase().orEmpty()
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val rid = node.viewIdResourceName?.substringAfterLast("/")?.trim()?.lowercase().orEmpty()
                val looksLikeSearch = rid.contains("search") ||
                    d == "search" || d.contains("search apps") || d.contains("search settings") ||
                    t == "search" || t.contains("search apps")
                if (looksLikeSearch) {
                    searchNode = node
                    searchRect = Rect(rect)
                    isAlreadyEditText = cls.contains("edittext") || node.isEditable
                    return
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { scan(it, 0) }
        val target = searchNode ?: return false
        if (!isAlreadyEditText) {
            clickNodeOrGesture(target, searchRect)
            kotlinx.coroutines.delay(450L)
        }
        return typeText(appName, nodeId = null, pressEnter = true)
    }


    private suspend fun clickNodeOrGesture(target: AccessibilityNodeInfo, fallbackRect: Rect): Boolean {
        val preRect = Rect()
        runCatching { target.getBoundsInScreen(preRect) }
        val visualRect = if (preRect.width() > 4 && preRect.height() > 4) preRect else fallbackRect
        if (visualRect.width() > 4 && visualRect.height() > 4) {
            AuraAiCursorOverlay.glideAndClick(this, visualRect.centerX().toFloat(), visualRect.centerY().toFloat())
        }
        val nativeOk = runCatching {
            if (target.isClickable) {
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                var p = target.parent
                var ok = false
                var hops = 0
                while (p != null && hops < 4) {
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
        if (nativeOk) return true
        val rect = Rect()
        target.getBoundsInScreen(rect)
        val useRect = if (rect.width() > 4 && rect.height() > 4) rect else fallbackRect
        return tapCoordinates(useRect.centerX().toFloat(), useRect.centerY().toFloat())
    }

    /**
     * Jiwa-grade Precision Magnetic Tap:
     * Re-reads live Accessibility bounds right before tapping (never trusts stale coordinates),
     * snaps model-predicted (x, y) to the exact geometric center of the smallest clickable/editable
     * Android UI node containing (x, y) or within [snapRadiusPx], then clicks dead-center.
     */
    suspend fun tapCoordinatesWithPrecisionSnap(
        x: Float,
        y: Float,
        snapRadiusPx: Float = 64f
    ): Pair<Boolean, String> {
        val (sw, sh) = getRealScreenSize()
        val maxContainerArea = (sw.toLong() * sh.toLong()) * 0.42
        val tx = x.toInt().coerceIn(0, sw - 1)
        val ty = y.toInt().coerceIn(0, sh - 1)

        // Fresh UI tree read so coordinates are never stale. If the refresh fails we must not
        // snap against leftover node bounds from an earlier screen, so fall back to a raw tap.
        val treeFresh = runCatching { dumpUiTreeJson(maxNodes = 110) }.isSuccess
        if (!treeFresh) {
            val ok = tapCoordinates(x, y)
            return ok to "Direct tap (no fresh UI tree): ok=$ok"
        }

        var bestContainsId = -1
        var bestContainsArea = Long.MAX_VALUE
        var bestNearId = -1
        var bestNearDist = Float.MAX_VALUE

        for ((id, rect) in lastNodeBounds) {
            val node = lastNodeRefs[id] ?: continue
            val interactive = node.isClickable || node.isEditable || node.isCheckable || node.isFocusable
            if (!interactive) continue
            val w = rect.width().toLong()
            val h = rect.height().toLong()
            if (w <= 4L || h <= 4L) continue
            val area = w * h
            if (area > maxContainerArea) continue

            if (rect.contains(tx, ty)) {
                if (area < bestContainsArea) {
                    bestContainsArea = area
                    bestContainsId = id
                }
            } else {
                val dx = (rect.centerX() - tx).toFloat()
                val dy = (rect.centerY() - ty).toFloat()
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist <= snapRadiusPx && dist < bestNearDist) {
                    bestNearDist = dist
                    bestNearId = id
                }
            }
        }

        val matchedId = if (bestContainsId >= 0) bestContainsId else bestNearId
        if (matchedId >= 0) {
            val rect = lastNodeBounds[matchedId]
            val node = lastNodeRefs[matchedId]
            if (rect != null && node != null) {
                val ok = clickNodeOrGesture(node, rect)
                if (ok) {
                    return true to "Snapped dead-center to node #$matchedId (${rect.centerX()},${rect.centerY()})"
                }
            }
        }

        val ok = tapCoordinates(x, y)
        return ok to "Direct tap (${tx},${ty}): ok=$ok"
    }

    suspend fun tapCoordinates(x: Float, y: Float, durationMs: Long = 55L): Boolean {
        val (realW, realH) = getRealScreenSize()
        val cx = x.coerceIn(10f, (realW - 10).coerceAtLeast(20).toFloat())
        val cy = y.coerceIn(10f, (realH - 10).coerceAtLeast(20).toFloat())
        AuraAiCursorOverlay.glideAndClick(this, cx, cy, isLongPress = durationMs >= 350L)
        delay(130L)
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureSuspend(gesture)
    }

    /**
     * Auto-Play Helper (v17.3): When YouTube / YT Music / Spotify opens a search results page,
     * retries up to 5 times while the page finishes loading, skips Ads/Filters/Shorts/Nav bars,
     * and taps the top playable video/track so media reliably starts playing hands-free.
     */
    suspend fun tapFirstSearchResultIfNotPlaying(queryHint: String = ""): Boolean {
        val (_, realH2) = getRealScreenSize()
        val dm = resources.displayMetrics
        val minY = (realH2 * 0.14f).toInt()
        val maxY = (realH2 * 0.85f).toInt()
        val queryWords = queryHint.lowercase()
            .split(Regex("\\s+"))
            .filter { it.length >= 3 }
            .take(5)
        val blockedExact = setOf(
            "search", "filter", "navigate up", "back", "cast", "voice", "mic",
            "subscribe", "subscribed", "account", "more options", "menu", "sponsored",
            "visit advertiser", "install", "download", "open app", "shorts",
            "all", "unwatched", "watched", "recently uploaded", "live", "home", "library", "you"
        )

        fun collectSubtreeText(node: AccessibilityNodeInfo?, depth: Int = 0): String {
            if (node == null || depth > 4) return ""
            val sb = StringBuilder()
            val t = node.text?.toString()?.trim().orEmpty()
            val d = node.contentDescription?.toString()?.trim().orEmpty()
            val r = node.viewIdResourceName?.substringAfterLast("/")?.trim().orEmpty()
            if (t.isNotEmpty()) sb.append(t).append(' ')
            if (d.isNotEmpty()) sb.append(d).append(' ')
            if (r.isNotEmpty()) sb.append(r).append(' ')
            for (i in 0 until node.childCount) {
                if (sb.length > 260) break
                sb.append(collectSubtreeText(node.getChild(i), depth + 1))
            }
            return sb.toString().lowercase()
        }

        for (attempt in 0 until 6) {
            val roots = collectVisibleWindowRoots()
            val pkg = (roots.firstOrNull()?.packageName?.toString() ?: currentPackageName).lowercase()
            if (!pkg.contains("youtube") && !pkg.contains("spotify")) {
                if (attempt < 5) {
                    delay(650L)
                    continue
                }
                return false
            }

            if (isYouTubePlayerActive()) {
                skipYouTubeAdsIfPresent()
                return true
            }

            var bestRect: Rect? = null
            var bestNode: AccessibilityNodeInfo? = null
            var bestScore = -1

            fun scan(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 24) return
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (!node.isVisibleToUser || rect.width() <= 24 || rect.height() <= 24) return
                val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                val text = node.text?.toString()?.lowercase().orEmpty()
                val res = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()

                if (node.isClickable &&
                    rect.top >= minY &&
                    rect.bottom <= maxY &&
                    rect.width() >= (dm.widthPixels * 0.45f) &&
                    rect.height() >= (dm.density * 56f).toInt()
                ) {
                    val sub = collectSubtreeText(node)
                    val isSponsored = sub.contains("sponsored") ||
                        sub.contains("ad_badge") ||
                        sub.contains("promoted") ||
                        sub.contains("visit advertiser") ||
                        sub.contains(" · ad ") ||
                        desc.startsWith("ad ")
                    val isChannelOrFilter = desc.startsWith("go to channel") ||
                        (sub.contains("subscribers") && !sub.contains("views")) ||
                        blockedExact.contains(desc.trim()) ||
                        blockedExact.contains(text.trim()) ||
                        res.contains("chip") ||
                        res.contains("search_edit") ||
                        res.contains("pivot_bar") ||
                        (sub.contains("shorts") && rect.width() < (dm.widthPixels * 0.55f))

                    if (!isSponsored && !isChannelOrFilter) {
                        var score = 15
                        if (res.contains("thumbnail") || res.contains("video") || res.contains("track") || res.contains("result")) score += 45
                        if (sub.contains("views") || sub.contains("ago") || sub.contains("minutes") || sub.contains("seconds") || sub.contains("play video")) score += 40
                        if (rect.height() >= (dm.density * 140f).toInt()) score += 25
                        if (sub.length >= 20) score += 15
                        queryWords.forEach { w -> if (sub.contains(w)) score += 18 }
                        score -= ((rect.top - minY) / 160)
                        if (score > bestScore) {
                            bestScore = score
                            bestRect = Rect(rect)
                            bestNode = node
                        }
                    }
                }
                for (i in 0 until node.childCount) scan(node.getChild(i), depth + 1)
            }

            roots.forEach { scan(it, 0) }

            val target = bestNode
            if (target != null && bestScore >= 30) {
                val tapped = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false) ||
                    (bestRect?.let { tapCoordinates(it.centerX().toFloat(), it.centerY().toFloat()) } == true)
                if (tapped) {
                    delay(1400L)
                    skipYouTubeAdsIfPresent()
                    if (isYouTubePlayerActive()) {
                        for (adCheck in 0 until 3) {
                            delay(1200L)
                            if (skipYouTubeAdsIfPresent()) break
                        }
                        return true
                    }
                }
            }
            delay(650L)
        }
        return false
    }

    suspend fun longPressCoordinates(x: Float, y: Float): Boolean {
        return tapCoordinates(x, y, durationMs = 700L)
    }

    suspend fun swipe(direction: String): Boolean {
        val (realW, realH) = getRealScreenSize()
        val w = realW.toFloat()
        val h = realH.toFloat()
        return when (direction.trim().uppercase()) {
            "UP", "SCROLL_DOWN" -> swipe(w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
            "DOWN", "SCROLL_UP" -> swipe(w * 0.5f, h * 0.25f, w * 0.5f, h * 0.78f)
            "LEFT" -> swipe(w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
            "RIGHT" -> swipe(w * 0.15f, h * 0.5f, w * 0.85f, h * 0.5f)
            else -> swipe(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.25f)
        }
    }

    suspend fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 260L): Boolean {
        val (realW, realH) = getRealScreenSize()
        val maxW = (realW - 10).coerceAtLeast(20).toFloat()
        val maxH = (realH - 10).coerceAtLeast(20).toFloat()
        val sx = startX.coerceIn(10f, maxW)
        val sy = startY.coerceIn(10f, maxH)
        val ex = endX.coerceIn(10f, maxW)
        val ey = endY.coerceIn(10f, maxH)
        val clampedDur = durationMs.coerceIn(80L, 1500L)
        AuraAiCursorOverlay.glideAndSwipe(this, sx, sy, ex, ey, clampedDur)
        delay(95L)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDur)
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
    fun readVisibleScreenSummary(maxLines: Int = 55): String {
        val roots = collectVisibleWindowRoots()
        if (roots.isEmpty()) return "No visible screen content detected."
        val lines = LinkedHashSet<String>()
        val clickables = LinkedHashSet<String>()
        val editables = LinkedHashSet<String>()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            if (lines.size >= maxLines && clickables.size >= 25) return
            runCatching {
                if (node.isVisibleToUser) {
                    val t = node.text?.toString()?.trim().orEmpty()
                    val d = node.contentDescription?.toString()?.trim().orEmpty()
                    val h = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        node.hintText?.toString()?.trim().orEmpty()
                    } else ""
                    val label = when {
                        t.isNotBlank() -> t
                        d.isNotBlank() -> d
                        h.isNotBlank() -> h
                        else -> ""
                    }
                    if (label.isNotBlank() && label.length <= 180 && lines.size < maxLines) {
                        lines.add(label)
                    }
                    if (node.isEditable && editables.size < 8) {
                        editables.add(label.ifBlank { "Text Input" })
                    } else if (node.isClickable && label.isNotBlank() && clickables.size < 25) {
                        clickables.add(label.take(60))
                    }
                }
                for (i in 0 until node.childCount) {
                    walk(node.getChild(i), depth + 1)
                }
            }
        }
        roots.forEach { walk(it, 0) }
        val appPkg = roots.firstOrNull()?.packageName?.toString()?.ifBlank { currentPackageName } ?: currentPackageName.ifBlank { "unknown" }
        return buildString {
            appendLine("Active app: $appPkg")
            if (lines.isNotEmpty()) {
                appendLine("Visible text:")
                appendLine(lines.joinToString(" | "))
            } else {
                appendLine("No readable text nodes found on screen.")
            }
            if (clickables.isNotEmpty()) {
                appendLine("Clickable buttons: " + clickables.joinToString(", "))
            }
            if (editables.isNotEmpty()) {
                appendLine("Input fields: " + editables.joinToString(", "))
            }
        }.trim()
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
