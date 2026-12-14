package com.auraos.tahir.system

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.auraos.tahir.MainActivity
import com.auraos.tahir.config.AuraConfigStore
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FloatingOrbService : Service() {

    companion object {
        @Volatile
        private var instance: FloatingOrbService? = null

        fun notifyAction(label: String, targetX: Float? = null, targetY: Float? = null) {
            instance?.onExternalAction(label, targetX, targetY)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var orbView: RoboticOrbView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var moveAnimator: ValueAnimator? = null
    private var resetRunnable: Runnable? = null

    private var restX = 0
    private var restY = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        if (orbView == null) {
            attachRoboticOrb()
        } else {
            orbView?.refreshVisualConfig()
        }
        return START_STICKY
    }

    private fun attachRoboticOrb() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        val widthPx = (96 * density).toInt()
        val heightPx = (96 * density).toInt()

        restX = resources.displayMetrics.widthPixels - widthPx - (12 * density).toInt()
        restY = (170 * density).toInt()

        val view = RoboticOrbView(this)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = restX
            y = restY
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    moveAnimator?.cancel()
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    restX = params.x
                    restY = params.y
                    wm.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val openIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(openIntent)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(view, params)
        orbView = view
        layoutParams = params
    }

    private fun onExternalAction(label: String, targetX: Float?, targetY: Float?) {
        mainHandler.post {
            val view = orbView ?: return@post
            val params = layoutParams ?: return@post
            val wm = windowManager ?: return@post

            view.refreshVisualConfig()
            view.triggerAction(label)

            if (targetX != null && targetY != null) {
                val destX = (targetX - view.width / 2f).toInt().coerceIn(0, (resources.displayMetrics.widthPixels - view.width).coerceAtLeast(0))
                val destY = (targetY - view.height / 2f).toInt().coerceIn(0, (resources.displayMetrics.heightPixels - view.height).coerceAtLeast(0))
                animateOrbTo(params.x, params.y, destX, destY, wm, view, params)
            }

            resetRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                view.triggerAction("")
                if (targetX != null && targetY != null) {
                    animateOrbTo(params.x, params.y, restX, restY, wm, view, params)
                }
            }
            resetRunnable = r
            mainHandler.postDelayed(r, 1500L)
        }
    }

    private fun animateOrbTo(
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
        wm: WindowManager,
        view: RoboticOrbView,
        params: WindowManager.LayoutParams
    ) {
        moveAnimator?.cancel()
        moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                params.x = (fromX + (toX - fromX) * f).toInt()
                params.y = (fromY + (toY - fromY) * f).toInt()
                runCatching { wm.updateViewLayout(view, params) }
            }
            start()
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        moveAnimator?.cancel()
        resetRunnable?.let { mainHandler.removeCallbacks(it) }
        orbView?.stopAnim()
        orbView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        orbView = null
        super.onDestroy()
    }
}

private class RoboticOrbView(context: Context) : View(context) {

    private val configStore = AuraConfigStore(context.applicationContext)
    private val density = resources.displayMetrics.density
    private var phase = 0f
    private var rippleProgress = 1f
    private var actionLabel = ""
    private var lastConfigSyncMs = 0L

    private var visualMode = "orb"
    private var soulId = "soft_aura"
    private var primaryHex = "#5B5CE6"
    private var accentHex = "#38BDF8"
    private var isFemalePersona = true

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 15, 23, 42)
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
    }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 15, 23, 42)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 9.0f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val wavePath = Path()
    private val clipCirclePath = Path()

    private val loopAnimator = ValueAnimator.ofFloat(0f, (2f * Math.PI).toFloat()).apply {
        duration = 2800L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            val now = SystemClock.uptimeMillis()
            if (now - lastConfigSyncMs > 1200L) {
                refreshVisualConfig()
            }
            invalidate()
        }
    }

    private var rippleAnimator: ValueAnimator? = null

    init {
        refreshVisualConfig()
        loopAnimator.start()
    }

    fun refreshVisualConfig() {
        lastConfigSyncMs = SystemClock.uptimeMillis()
        runCatching {
            val s = configStore.load()
            visualMode = s.visualMode
            soulId = s.soulId
            when (soulId) {
                "smart_friend" -> { // NOVA
                    primaryHex = "#0EA5E9"; accentHex = "#38BDF8"; isFemalePersona = true
                }
                "life_partner" -> { // LYRA
                    primaryHex = "#E11D48"; accentHex = "#FDA4AF"; isFemalePersona = true
                }
                "loyal_butler" -> { // APEX
                    primaryHex = "#D97706"; accentHex = "#FDE68A"; isFemalePersona = false
                }
                "bold_symbiote" -> { // VEX
                    primaryHex = "#9333EA"; accentHex = "#D8B4FE"; isFemalePersona = false
                }
                "stealth_shadow" -> { // SHADOW
                    primaryHex = "#059669"; accentHex = "#6EE7B7"; isFemalePersona = false
                }
                "tactical_ultron" -> { // ULTRON
                    primaryHex = "#DC2626"; accentHex = "#FCA5A5"; isFemalePersona = false
                }
                else -> { // AURA PRIME
                    primaryHex = "#5B5CE6"; accentHex = "#38BDF8"; isFemalePersona = true
                }
            }
        }
    }

    fun triggerAction(label: String) {
        actionLabel = label.take(14)
        rippleAnimator?.cancel()
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                rippleProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnim() {
        loopAnimator.cancel()
        rippleAnimator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val bobY = sin(phase) * (2.8f * density)
        val cy = (38f * density) + bobY
        val radius = 26f * density
        val pColor = Color.parseColor(primaryHex)
        val aColor = Color.parseColor(accentHex)

        // Tap Ripple Ring
        if (rippleProgress < 1f) {
            val rRadius = radius + (16f * density * rippleProgress)
            ripplePaint.color = Color.argb(
                ((1f - rippleProgress) * 200).toInt(),
                Color.red(aColor), Color.green(aColor), Color.blue(aColor)
            )
            canvas.drawCircle(cx, cy, rRadius, ripplePaint)
        }

        // Soft Ambient Floating Shadow
        canvas.drawOval(
            RectF(cx - 17f * density, 67f * density, cx + 17f * density, 72f * density),
            shadowPaint
        )

        when (visualMode) {
            "humanoid" -> drawFloatingHumanoid(canvas, cx, cy, radius, pColor, aColor)
            "avatar" -> drawFloatingAvatar(canvas, cx, cy, radius, pColor, aColor)
            else -> drawFloatingOrb(canvas, cx, cy, radius, pColor, aColor)
        }

        // Optional Action Pill ONLY when actively executing an action
        if (actionLabel.isNotBlank()) {
            val pillTop = 74f * density
            val pillWidth = (textPaint.measureText(actionLabel) + 14f * density).coerceAtLeast(50f * density)
            val pillRect = RectF(cx - pillWidth / 2f, pillTop, cx + pillWidth / 2f, pillTop + 16f * density)
            canvas.drawRoundRect(pillRect, 8f * density, 8f * density, pillPaint)
            canvas.drawText(actionLabel, cx, pillTop + 11.5f * density, textPaint)
        }
    }

    private fun drawFloatingOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, pColor: Int, aColor: Int) {
        // Outer Glassy 3D Halo Rings
        strokePaint.strokeWidth = 1.4f * density
        strokePaint.color = Color.argb(105, Color.red(aColor), Color.green(aColor), Color.blue(aColor))
        canvas.save()
        canvas.rotate(phase * 28f, cx, cy)
        canvas.drawOval(RectF(cx - radius * 1.18f, cy - radius * 0.72f, cx + radius * 1.18f, cy + radius * 0.72f), strokePaint)
        canvas.restore()

        // 3D Iridescent Sphere Body
        bodyPaint.shader = RadialGradient(
            cx - radius * 0.32f,
            cy - radius * 0.34f,
            radius * 1.42f,
            intArrayOf(Color.WHITE, aColor, pColor),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, bodyPaint)

        // Internal Animated Audio Wave
        wavePath.reset()
        val waveW = radius * 1.25f
        for (i in 0..24) {
            val t = i / 24f
            val x = cx - waveW / 2f + t * waveW
            val env = sin(t * Math.PI).toFloat()
            val y = cy + sin(t * 9f + phase * 2f) * (5.2f * density) * env
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        strokePaint.strokeWidth = 2.0f * density
        strokePaint.color = Color.argb(235, 255, 255, 255)
        canvas.drawPath(wavePath, strokePaint)

        // Rim Highlight
        haloPaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, aColor, pColor, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, haloPaint)
    }

    private fun drawFloatingHumanoid(canvas: Canvas, cx: Float, cy: Float, radius: Float, pColor: Int, aColor: Int) {
        // Obsidian Holographic Medallion Background
        bodyPaint.shader = RadialGradient(
            cx, cy - radius * 0.1f, radius * 1.1f,
            intArrayOf(Color.argb(120, Color.red(pColor), Color.green(pColor), Color.blue(pColor)), Color.parseColor("#0B132B"), Color.parseColor("#050A18")),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, bodyPaint)

        canvas.save()
        clipCirclePath.reset()
        clipCirclePath.addCircle(cx, cy, radius - 1.5f * density, Path.Direction.CW)
        canvas.clipPath(clipCirclePath)

        // Holographic Shoulders & Torso
        accentPaint.shader = LinearGradient(cx, cy + 4f * density, cx, cy + radius, aColor, pColor, Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(cx - 17f * density, cy + 7f * density, cx + 17f * density, cy + radius + 12f * density), accentPaint)

        // Holographic Head Silhouette
        accentPaint.shader = RadialGradient(
            cx, cy - 6f * density, 12f * density,
            intArrayOf(Color.WHITE, aColor, pColor),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(RectF(cx - 9.2f * density, cy - 16.5f * density, cx + 9.2f * density, cy + 4.5f * density), accentPaint)

        // Glowing Cyber Eyes
        val blink = sin(phase * 2f) > 0.94f
        val eyeR = if (blink) 0.8f * density else 2.1f * density
        val lookX = cos(phase) * (1.2f * density)
        eyePaint.color = Color.WHITE
        canvas.drawCircle(cx - 3.6f * density + lookX, cy - 6.5f * density, eyeR, eyePaint)
        canvas.drawCircle(cx + 3.6f * density + lookX, cy - 6.5f * density, eyeR, eyePaint)

        // Holographic Scanning Ring
        strokePaint.strokeWidth = 1.2f * density
        strokePaint.color = Color.argb(150, Color.red(aColor), Color.green(aColor), Color.blue(aColor))
        val scanY = cy - radius * 0.5f + ((sin(phase) + 1f) * 0.5f) * radius
        canvas.drawLine(cx - radius, scanY, cx + radius, scanY, strokePaint)
        canvas.restore()

        // Glowing Persona Rim
        haloPaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, aColor, pColor, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, haloPaint)
    }

    private fun drawFloatingAvatar(canvas: Canvas, cx: Float, cy: Float, radius: Float, pColor: Int, aColor: Int) {
        // Soft Pearl Studio Circle
        bodyPaint.shader = RadialGradient(
            cx, cy - radius * 0.2f, radius * 1.15f,
            intArrayOf(Color.WHITE, Color.parseColor("#F5F3FF"), Color.parseColor("#E0E7FF")),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, bodyPaint)

        canvas.save()
        clipCirclePath.reset()
        clipCirclePath.addCircle(cx, cy, radius - 1.5f * density, Path.Direction.CW)
        canvas.clipPath(clipCirclePath)

        // Back Hair (Female) or Collar
        accentPaint.shader = null
        accentPaint.color = Color.parseColor("#2A2438")
        if (isFemalePersona) {
            canvas.drawOval(RectF(cx - 14.5f * density, cy - 17f * density, cx + 14.5f * density, cy + 16f * density), accentPaint)
        }

        // Shoulders / Outfit
        accentPaint.color = pColor
        canvas.drawOval(RectF(cx - 16.5f * density, cy + 9.5f * density, cx + 16.5f * density, cy + radius + 12f * density), accentPaint)

        // Face Skin
        accentPaint.color = Color.parseColor("#FDEEE5")
        canvas.drawOval(RectF(cx - 9.8f * density, cy - 13.5f * density, cx + 9.8f * density, cy + 7.5f * density), accentPaint)

        // Front Hair Bangs
        accentPaint.color = Color.parseColor("#2A2438")
        canvas.drawArc(RectF(cx - 10.6f * density, cy - 16.5f * density, cx + 10.6f * density, cy + 1.5f * density), 190f, 160f, true, accentPaint)

        // Expressive Blinking Eyes
        val blink = sin(phase * 2f) > 0.94f
        val lookX = sin(phase) * (1.2f * density)
        eyePaint.color = pColor
        if (blink) {
            strokePaint.strokeWidth = 1.4f * density
            strokePaint.color = Color.parseColor("#2A2438")
            canvas.drawLine(cx - 5.5f * density, cy - 3.0f * density, cx - 2.0f * density, cy - 3.0f * density, strokePaint)
            canvas.drawLine(cx + 2.0f * density, cy - 3.0f * density, cx + 5.5f * density, cy - 3.0f * density, strokePaint)
        } else {
            canvas.drawCircle(cx - 3.8f * density + lookX, cy - 3.0f * density, 2.2f * density, eyePaint)
            canvas.drawCircle(cx + 3.8f * density + lookX, cy - 3.0f * density, 2.2f * density, eyePaint)
            eyePaint.color = Color.WHITE
            canvas.drawCircle(cx - 4.4f * density + lookX, cy - 3.7f * density, 0.8f * density, eyePaint)
            canvas.drawCircle(cx + 3.2f * density + lookX, cy - 3.7f * density, 0.8f * density, eyePaint)
        }

        // Subtle Warm Smile
        strokePaint.strokeWidth = 1.3f * density
        strokePaint.color = Color.parseColor("#D97777")
        canvas.drawArc(RectF(cx - 3.0f * density, cy + 0.5f * density, cx + 3.0f * density, cy + 4.2f * density), 15f, 150f, false, strokePaint)
        canvas.restore()

        // Glowing Persona Rim
        haloPaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, aColor, pColor, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, haloPaint)
    }
}
