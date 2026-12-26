package com.auraos.tahir.system

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

/**
 * AURA OS v19.0.0 — Cute Sky-Drive Claymorphism Floating AI Screen Cursor.
 *
 * - Puffy rounded Sky-Blue clay arrow with glossy pearl-white inner highlight,
 *   soft pastel drop shadow, glowing cyan click-ripple, and cute 4-point sparkle star.
 * - Stays cleanly visible whenever AURA Live is active, glides smoothly to every tap/swipe,
 *   and hides when Live stops.
 * - Zero Main-Thread EncryptedSharedPreferences blocking (fast <0.1ms prefs).
 */
object AuraAiCursorOverlay {

    private const val FAST_PREFS_NAME = "aura_cursor_fast_prefs"
    private const val KEY_ENABLED = "ai_cursor_enabled"
    private const val KEY_SIZE_DP = "ai_cursor_size_dp"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var cursorView: CuteSkyCursorView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var moveAnimator: ValueAnimator? = null

    @Volatile
    private var isShowing = false
    @Volatile
    private var cursorEnabled = true
    @Volatile
    private var cursorSizeDp = 24f
    @Volatile
    private var prefsLoaded = false

    /**
     * v19.7.0 stop guard. Bumped synchronously on every hide(). Any show/glide that was requested
     * before a stop captured an older epoch and is discarded on the main thread, so a queued
     * glide can no longer re-show the cursor after "stop".
     */
    @Volatile
    private var hideEpoch: Long = 0L

    private var currentX = 360f
    private var currentY = 640f
    private var hotspotOffsetPx = 18

    private fun ensurePrefsLoaded(context: Context) {
        if (prefsLoaded) return
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)
            cursorEnabled = prefs.getBoolean(KEY_ENABLED, true)
            cursorSizeDp = prefs.getFloat(KEY_SIZE_DP, 24f).coerceIn(14f, 42f)
            prefsLoaded = true
        }
    }

    private fun getRealScreenBounds(wm: WindowManager, ctx: Context): Pair<Int, Int> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = wm.maximumWindowMetrics.bounds
                b.width().coerceAtLeast(320) to b.height().coerceAtLeast(480)
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(dm)
                dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(480)
            }
        } catch (_: Exception) {
            val dm = ctx.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(480)
        }
    }

    fun applySettings(context: Context, enabled: Boolean, sizeDp: Float) {
        val clampedSize = sizeDp.coerceIn(14f, 42f)
        cursorEnabled = enabled
        cursorSizeDp = clampedSize
        prefsLoaded = true
        runCatching {
            context.applicationContext
                .getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .putFloat(KEY_SIZE_DP, clampedSize)
                .apply()
        }
        mainHandler.post {
            if (!enabled) {
                hideInternal()
            } else if (isShowing) {
                val keepX = currentX
                val keepY = currentY
                hideInternal()
                showInternal(context.applicationContext, preserveX = keepX, preserveY = keepY)
            }
        }
    }

    fun show(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefsLoaded(appCtx)
        if (!cursorEnabled) return
        val epoch = hideEpoch
        mainHandler.post {
            if (epoch != hideEpoch) return@post
            showInternal(appCtx, preserveX = null, preserveY = null)
        }
    }

    private fun showInternal(appCtx: Context, preserveX: Float?, preserveY: Float?) {
        if (!cursorEnabled) {
            hideInternal()
            return
        }
        if (isShowing && cursorView != null) return
        val accService = AuraAccessibilityService.instance
        val overlayCtx: Context
        val windowType: Int
        if (accService != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            overlayCtx = accService
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(appCtx)) {
            overlayCtx = appCtx
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            return
        }

        val wm = overlayCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val (screenW, screenH) = getRealScreenBounds(wm, overlayCtx)
        val density = overlayCtx.resources.displayMetrics.density
        val scale = (cursorSizeDp.coerceIn(14f, 42f)) / 22f
        hotspotOffsetPx = (16f * density * scale).roundToInt().coerceAtLeast(12)
        val canvasSizePx = (54f * density * scale).roundToInt().coerceAtLeast(42)

        currentX = preserveX ?: (screenW * 0.72f)
        currentY = preserveY ?: (screenH * 0.36f)

        val view = CuteSkyCursorView(overlayCtx, density, hotspotOffsetPx.toFloat(), scale)
        val params = WindowManager.LayoutParams(
            canvasSizePx,
            canvasSizePx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = currentX.roundToInt() - hotspotOffsetPx
            y = currentY.roundToInt() - hotspotOffsetPx
        }

        runCatching {
            wm.addView(view, params)
            windowManager = wm
            cursorView = view
            layoutParams = params
            isShowing = true
        }
    }

    private val autoHideRunnable = Runnable { hideInternal() }

    private fun scheduleIdleAutoHide(delayMs: Long = 2800L) {
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, delayMs)
    }

    fun hide() {
        hideEpoch++
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.post {
            mainHandler.removeCallbacks(autoHideRunnable)
            hideInternal()
        }
    }

    private fun hideInternal() {
        moveAnimator?.cancel()
        moveAnimator = null
        val v = cursorView
        val wm = windowManager
        if (v != null && wm != null) {
            runCatching { wm.removeView(v) }
        }
        cursorView = null
        layoutParams = null
        windowManager = null
        isShowing = false
    }

    fun glideAndClick(context: Context, targetX: Float, targetY: Float, isLongPress: Boolean = false) {
        val appCtx = context.applicationContext
        ensurePrefsLoaded(appCtx)
        if (!cursorEnabled) {
            if (isShowing) hide()
            return
        }
        val epoch = hideEpoch
        mainHandler.post {
            if (epoch != hideEpoch) return@post   // stopped after this glide was requested
            if (!cursorEnabled) {
                hideInternal()
                return@post
            }
            if (!isShowing || cursorView == null) {
                showInternal(appCtx, preserveX = targetX, preserveY = targetY)
            }
            scheduleIdleAutoHide(2800L)
            animatePosition(targetX, targetY, durationMs = 140L) {
                cursorView?.triggerClickRipple(isLongPress = isLongPress)
            }
        }
    }

    fun glideAndSwipe(
        context: Context,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        swipeDurationMs: Long = 260L
    ) {
        val appCtx = context.applicationContext
        ensurePrefsLoaded(appCtx)
        if (!cursorEnabled) {
            if (isShowing) hide()
            return
        }
        val epoch = hideEpoch
        mainHandler.post {
            if (epoch != hideEpoch) return@post   // stopped after this swipe was requested
            scheduleIdleAutoHide(2800L)
            if (!cursorEnabled) {
                hideInternal()
                return@post
            }
            if (!isShowing || cursorView == null) {
                showInternal(appCtx, preserveX = startX, preserveY = startY)
            }
            animatePosition(startX, startY, durationMs = 100L) {
                cursorView?.triggerClickRipple(isLongPress = false)
                animatePosition(endX, endY, durationMs = swipeDurationMs.coerceIn(120L, 900L)) {}
            }
        }
    }

    private fun commitPositionNow(v: View, params: WindowManager.LayoutParams, wm: WindowManager, tx: Float, ty: Float) {
        currentX = tx
        currentY = ty
        params.x = tx.roundToInt() - hotspotOffsetPx
        params.y = ty.roundToInt() - hotspotOffsetPx
        runCatching { wm.updateViewLayout(v, params) }
    }

    private fun animatePosition(targetX: Float, targetY: Float, durationMs: Long, onEnd: () -> Unit) {
        val v = cursorView ?: run {
            currentX = targetX
            currentY = targetY
            onEnd()
            return
        }
        val params = layoutParams ?: return
        val wm = windowManager ?: return

        moveAnimator?.cancel()
        val sx = currentX
        val sy = currentY
        val dx = kotlin.math.abs(targetX - sx)
        val dy = kotlin.math.abs(targetY - sy)

        val animDisabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
        if ((dx < 3f && dy < 3f) || animDisabled) {
            commitPositionNow(v, params, wm, targetX, targetY)
            onEnd()
            return
        }

        val rawDx = targetX - sx
        val rawDy = targetY - sy
        val dist = kotlin.math.hypot(rawDx.toDouble(), rawDy.toDouble()).toFloat().coerceAtLeast(1f)
        // Jiwa Fitts's Law dynamic timing: longer moves feel naturally weighted, short taps stay snappy
        val fittsMs = (150.0 + 85.0 * (kotlin.math.ln(1.0 + dist / 24.0) / kotlin.math.ln(2.0)))
            .toLong()
            .coerceIn(120L, durationMs.coerceAtLeast(520L))

        val rng = java.util.Random()
        val bendSign = if (rng.nextBoolean()) 1f else -1f
        val bend = bendSign * kotlin.math.min(72f, dist * (0.035f + rng.nextFloat() * 0.065f))
        val phase = rng.nextFloat() * (Math.PI.toFloat() * 2f)
        val tremor = kotlin.math.min(1.2f, dist / 300f)

        // Subtle overshoot & settle on long moves (> 240px), just like a human hand
        val useOvershoot = dist > 240f
        val overDist = if (useOvershoot) kotlin.math.min(14f, dist * 0.024f) * (0.65f + rng.nextFloat() * 0.35f) else 0f
        val ux = rawDx / dist
        val uy = rawDy / dist
        val overX = targetX + ux * overDist - uy * overDist * 0.28f
        val overY = targetY + uy * overDist + ux * overDist * 0.28f

        fun minJerk(t: Float): Float = t * t * t * (10f - 15f * t + 6f * t * t)

        fun evalBezier(ax: Float, ay: Float, bx: Float, by: Float, t: Float, arcBend: Float): Pair<Float, Float> {
            val ldx = bx - ax
            val ldy = by - ay
            val len = kotlin.math.hypot(ldx.toDouble(), ldy.toDouble()).toFloat().coerceAtLeast(1f)
            val cx = (ax + bx) / 2f - (ldy / len) * arcBend
            val cy = (ay + by) / 2f + (ldx / len) * arcBend
            val u = minJerk(t.coerceIn(0f, 1f))
            val inv = 1f - u
            val wobble = kotlin.math.sin((phase + u * Math.PI * 3.0)).toFloat() * tremor *
                kotlin.math.sin((u * Math.PI)).toFloat()
            val px = inv * inv * ax + 2f * inv * u * cx + u * u * bx - (ldy / len) * wobble
            val py = inv * inv * ay + 2f * inv * u * cy + u * u * by + (ldx / len) * wobble
            return px to py
        }

        moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = fittsMs
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { anim ->
                val f = (anim.animatedValue as? Float ?: 1f).coerceIn(0f, 1f)
                val (nx, ny) = if (useOvershoot) {
                    if (f < 0.84f) {
                        evalBezier(sx, sy, overX, overY, f / 0.84f, bend)
                    } else {
                        evalBezier(overX, overY, targetX, targetY, (f - 0.84f) / 0.16f, 0f)
                    }
                } else {
                    evalBezier(sx, sy, targetX, targetY, f, bend)
                }
                commitPositionNow(v, params, wm, nx, ny)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    commitPositionNow(v, params, wm, targetX, targetY)
                    onEnd()
                }
            })
            start()
        }
    }

    /**
     * Cute Sky-Drive Puffy Claymorphism Pointer with rounded sky-blue body,
     * glossy inner shine, tiny sparkle star, and soft cyan tap ripple.
     */
    private class CuteSkyCursorView(
        context: Context,
        private val density: Float,
        private val tipOffset: Float,
        private val scale: Float
    ) : View(context) {

        private var rippleProgress = 1f
        private var rippleAnimator: ValueAnimator? = null

        private val s = density * scale

        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(65, 2, 132, 199)
        }

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                tipOffset, tipOffset,
                tipOffset + 16f * s, tipOffset + 22f * s,
                Color.rgb(125, 211, 252), // Pastel Sky-300
                Color.rgb(56, 189, 248),  // Vivid Sky-400
                Shader.TileMode.CLAMP
            )
        }

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (2.1f * s).coerceAtLeast(1.4f * density)
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }

        private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.6f * s).coerceAtLeast(1.1f * density)
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(185, 255, 255, 255)
        }

        private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(56, 189, 248)
        }

        private val tipGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(95, 56, 189, 248)
        }

        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (2.2f * s).coerceAtLeast(1.6f * density)
            color = Color.rgb(56, 189, 248)
        }

        private val pointerPath = Path()
        private val shadowPath = Path()
        private val sparklePath = Path()

        init {
            fun buildCuteArrow(path: Path, ox: Float, oy: Float) {
                path.reset()
                path.moveTo(ox, oy)
                path.lineTo(ox + 1.0f * s, oy + 17.5f * s)
                path.lineTo(ox + 5.2f * s, oy + 13.8f * s)
                path.lineTo(ox + 8.6f * s, oy + 20.2f * s)
                path.lineTo(ox + 11.4f * s, oy + 18.8f * s)
                path.lineTo(ox + 8.0f * s, oy + 12.6f * s)
                path.lineTo(ox + 14.4f * s, oy + 12.2f * s)
                path.close()
            }
            buildCuteArrow(pointerPath, tipOffset, tipOffset)
            buildCuteArrow(shadowPath, tipOffset + 1.6f * s, tipOffset + 2.2f * s)

            // Cute tiny 4-point star sparkle near cursor wing
            val sx = tipOffset + 17.5f * s
            val sy = tipOffset + 6.5f * s
            val sr = 3.2f * s
            sparklePath.apply {
                moveTo(sx, sy - sr)
                quadTo(sx, sy, sx + sr, sy)
                quadTo(sx, sy, sx, sy + sr)
                quadTo(sx, sy, sx - sr, sy)
                quadTo(sx, sy, sx, sy - sr)
                close()
            }
        }

        fun triggerClickRipple(isLongPress: Boolean) {
            rippleAnimator?.cancel()
            rippleProgress = 0f
            rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (isLongPress) 480L else 280L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    rippleProgress = it.animatedValue as? Float ?: 1f
                    invalidate()
                }
                start()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // 1. Soft cyan tip glow
            canvas.drawCircle(tipOffset, tipOffset, 4.2f * s, tipGlowPaint)
            // 2. Click ripple centered at exact tip
            if (rippleProgress < 1f) {
                val radius = (3.5f + rippleProgress * 12f) * s
                ripplePaint.alpha = ((1f - rippleProgress) * 220f).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(tipOffset, tipOffset, radius, ripplePaint)
            }
            // 3. Soft sky shadow
            canvas.drawPath(shadowPath, shadowPaint)
            // 4. Puffy Sky-Blue Clay arrow + crisp pearl-white rim
            canvas.drawPath(pointerPath, fillPaint)
            canvas.drawPath(pointerPath, strokePaint)
            // 5. Glossy clay highlight stroke along top-left edge
            canvas.drawLine(
                tipOffset + 2.4f * s, tipOffset + 3.6f * s,
                tipOffset + 3.0f * s, tipOffset + 11.2f * s,
                glossPaint
            )
            // 6. Cute tiny floating sparkle star
            canvas.drawPath(sparklePath, sparklePaint)
        }
    }
}
