package com.auraos.tahir.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateOf
import com.live2d.sdk.cubism.core.ICubismLogger
import com.live2d.sdk.cubism.framework.CubismFramework
import com.live2d.sdk.cubism.framework.CubismFrameworkConfig
import com.live2d.sdk.cubism.framework.CubismModelSettingJson
import com.live2d.sdk.cubism.framework.ICubismLoadFileFunction
import com.live2d.sdk.cubism.framework.id.CubismId
import com.live2d.sdk.cubism.framework.math.CubismMatrix44
import com.live2d.sdk.cubism.framework.model.CubismUserModel
import com.live2d.sdk.cubism.framework.rendering.android.CubismRendererAndroid
import com.live2d.sdk.cubism.framework.rendering.android.CubismShaderAndroid
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 100% Native OpenGL ES 2.0 Live2D Controller for AURA OS v17.1.0.
 * Supports multi-model switching (MAYA -> march7th, LYRA -> mao) with ZERO HTML/JS/WebView.
 */
internal object NativeLive2DController {
    val isModelLoaded = mutableStateOf(false)
    val loadError = mutableStateOf<String?>(null)

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile var onTap: (() -> Unit)? = null
    @Volatile var onGesture: ((String) -> Unit)? = null

    @Volatile var requestedModelKey: String = "march7th"
    @Volatile private var pauseFlag: Boolean = false
    @Volatile var aiActive: Boolean = false
    @Volatile var isSpeaking: Boolean = false
    @Volatile var targetEnergy: Float = 0f
    @Volatile var mood: String = "neutral"
    @Volatile var motionScale: Float = 1.0f
    @Volatile var tiltX: Float = 0f
    @Volatile var tiltY: Float = 0f
    @Volatile var fingerTargetX: Float = 0f
    @Volatile var fingerTargetY: Float = 0f
    @Volatile var fingerActive: Boolean = false

    @Volatile var activeGesture: String = ""
    @Volatile var gestureStartMs: Long = 0L
    @Volatile var gestureEndMs: Long = 0L

    private val assetByteCache = ConcurrentHashMap<String, ByteArray>()

    fun getCachedAssetBytes(ctx: Context, path: String): ByteArray {
        return assetByteCache.getOrPut(path) {
            runCatching { ctx.assets.open(path).use { it.readBytes() } }.getOrElse { ByteArray(0) }
        }
    }

    fun prewarmModelAsync(ctx: Context, modelKey: String) {
        val appCtx = ctx.applicationContext
        val (dir, file) = when (modelKey) {
            "mao" -> "live2d/mao/" to "Mao.model3.json"
            "asuka" -> "live2d/asuka/" to "Asuka.model3.json"
            "mayra" -> "live2d/mayra/" to "mayra.model3.json"
            else -> "live2d/march7th/" to "march7th.model3.json"
        }
        Thread {
            runCatching {
                val settingBytes = getCachedAssetBytes(appCtx, dir + file)
                if (settingBytes.isNotEmpty()) {
                    val setting = CubismModelSettingJson(settingBytes)
                    val moc = setting.modelFileName
                    if (!moc.isNullOrBlank()) getCachedAssetBytes(appCtx, dir + moc)
                    val phys = setting.physicsFileName
                    if (!phys.isNullOrBlank()) getCachedAssetBytes(appCtx, dir + phys)
                }
            }
        }.start()
    }

    private var activeGlView: GLSurfaceView? = null

    fun attachGlView(glView: GLSurfaceView) {
        activeGlView = glView
        syncRenderMode()
    }

    fun detachGlView(glView: GLSurfaceView) {
        if (activeGlView === glView) {
            activeGlView = null
        }
    }

    fun updateHandlers(onTap: () -> Unit, onGesture: (String) -> Unit) {
        this.onTap = onTap
        this.onGesture = onGesture
    }

    fun setModelKey(modelKey: String) {
        val clean = when (modelKey) { "mao" -> "mao"; "asuka" -> "asuka"; "mayra" -> "mayra"; else -> "march7th" }
        if (requestedModelKey != clean) {
            requestedModelKey = clean
            mainHandler.post { runCatching { activeGlView?.requestRender() } }
        }
    }

    fun setState(aiActive: Boolean, isSpeaking: Boolean, energy: Float, mood: String, motionScale: Float) {
        this.aiActive = aiActive
        this.isSpeaking = isSpeaking
        this.targetEnergy = energy.coerceIn(0f, 1f)
        if (mood.isNotBlank()) this.mood = mood
        this.motionScale = motionScale.coerceIn(0.35f, 1.25f)
        syncRenderMode()
    }

    fun pushTilt(tx: Float, ty: Float) {
        this.tiltX = tx.coerceIn(-1f, 1f)
        this.tiltY = ty.coerceIn(-1f, 1f)
    }

    fun triggerGesture(gestureId: String) {
        val now = SystemClock.uptimeMillis()
        this.activeGesture = gestureId.trim().lowercase(Locale.ROOT)
        this.gestureStartMs = now
        this.gestureEndMs = now + 2800L
        syncRenderMode()
    }

    fun setAppBackgrounded(backgrounded: Boolean) {
        this.pauseFlag = backgrounded
        mainHandler.post {
            runCatching {
                if (backgrounded) activeGlView?.onPause() else activeGlView?.onResume()
            }
            syncRenderMode()
        }
    }

    fun setPaused(paused: Boolean) {
        this.pauseFlag = paused
        syncRenderMode()
    }

    fun hasActiveGesture(now: Long = SystemClock.uptimeMillis()): Boolean {
        return activeGesture.isNotBlank() && now < gestureEndMs
    }

    fun syncRenderMode() {
        val gl = activeGlView ?: return
        val shouldAnimate = !pauseFlag && (aiActive || hasActiveGesture() || fingerActive)
        val targetMode = if (shouldAnimate) {
            GLSurfaceView.RENDERMODE_CONTINUOUSLY
        } else {
            GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
        mainHandler.post {
            runCatching {
                if (gl.renderMode != targetMode) {
                    gl.renderMode = targetMode
                }
                gl.requestRender()
            }
        }
    }

    fun dispatchTap() {
        mainHandler.post { onTap?.invoke() }
    }

    fun dispatchGesture(gestureId: String) {
        triggerGesture(gestureId)
        mainHandler.post { onGesture?.invoke(gestureId) }
    }
}

private class AuraNativeModel(
    private val appContext: Context,
    val modelKey: String
) : CubismUserModel() {
    private val isMao = modelKey == "mao"
    private val isAsuka = modelKey == "asuka"
    private val isMayra = modelKey == "mayra"
    private val modelDir = when (modelKey) {
        "mao" -> "live2d/mao/"
        "asuka" -> "live2d/asuka/"
        "mayra" -> "live2d/mayra/"
        else -> "live2d/march7th/"
    }
    private val modelFile = when (modelKey) {
        "mao" -> "Mao.model3.json"
        "asuka" -> "Asuka.model3.json"
        "mayra" -> "mayra.model3.json"
        else -> "march7th.model3.json"
    }
    private var modelSetting: CubismModelSettingJson? = null
    private val textureIds = mutableListOf<Int>()
    private val paramCache = HashMap<String, CubismId>()

    // Smooth animation state
    private var smoothMouth = 0f
    private var angleX = 0f
    private var angleY = 0f
    private var angleZ = 0f
    private var eyeBallX = 0f
    private var eyeBallY = 0f
    private var eyeSmile = 0.16f
    private var browY = 0f
    private var browAngle = 0f
    private var browForm = 0f
    private var cheek = 0.08f
    private var mouthForm = 0.22f

    private var leftArmRot = 0f
    private var rightArmRot = 0f
    private var handY = 0f

    // Expression channels (smoothly blended 0..1)
    private var expDoubleHandShy = 0f
    private var expPeaceHand = 0f
    private var expDoubleHandAction = 0f
    private var expBlush = 0f
    private var expAngryShadow = 0f
    private var expCry = 0f
    private var expSweat = 0f
    private var expStarry = 0f
    private var expSmirk = 0f
    private var expSassyBrow = 0f
    private var expGlare = 0f

    private var nextBlinkAt = SystemClock.uptimeMillis() + 2600L
    private var blinking = false
    private var blinkPhase = 0f

    private fun pid(name: String): CubismId {
        return paramCache.getOrPut(name) {
            CubismFramework.getIdManager().getId(name)
        }
    }

    private fun setParam(name: String, value: Float) {
        val m = model ?: return
        val idx = m.getParameterIndex(pid(name))
        if (idx >= 0) {
            m.setParameterValue(idx, value)
        }
    }

    private fun lerp(cur: Float, tgt: Float, k: Float): Float = cur + (tgt - cur) * k

    fun loadFromAssets(surfaceWidth: Int, surfaceHeight: Int) {
        val settingBytes = loadAssetBytes(modelDir + modelFile)
        val setting = CubismModelSettingJson(settingBytes)
        modelSetting = setting

        val mocFile = setting.modelFileName
        if (mocFile.isNotBlank()) {
            loadModel(loadAssetBytes(modelDir + mocFile))
        }

        val poseFile = setting.poseFileName
        if (!poseFile.isNullOrBlank()) {
            runCatching { loadPose(loadAssetBytes(modelDir + poseFile)) }
        }

        val physFile = setting.physicsFileName
        if (!physFile.isNullOrBlank()) {
            runCatching { loadPhysics(loadAssetBytes(modelDir + physFile)) }
        }

        setupRendererAndTextures(surfaceWidth.coerceAtLeast(360), surfaceHeight.coerceAtLeast(480))
    }

    fun reloadRendererAndTextures(surfaceWidth: Int, surfaceHeight: Int) {
        if (model == null) return
        deleteRenderer()
        setupRendererAndTextures(surfaceWidth.coerceAtLeast(360), surfaceHeight.coerceAtLeast(480))
    }

    fun disposeResources() {
        runCatching {
            if (textureIds.isNotEmpty()) {
                GLES20.glDeleteTextures(textureIds.size, textureIds.toIntArray(), 0)
                textureIds.clear()
            }
            deleteRenderer()
            delete()
        }
    }

    private fun setupRendererAndTextures(w: Int, h: Int) {
        val renderer = CubismRendererAndroid.create(w, h) as CubismRendererAndroid
        renderer.isPremultipliedAlpha(true)
        setupRenderer(renderer)

        val setting = modelSetting ?: return
        textureIds.clear()
        val texCount = setting.textureCount
        for (i in 0 until texCount) {
            val texRel = setting.getTextureFileName(i)
            if (texRel.isBlank()) continue
            val glId = uploadTexture(modelDir + texRel)
            if (glId != 0) {
                renderer.bindTexture(i, glId)
                textureIds.add(glId)
            }
        }
    }

    private fun uploadTexture(assetPath: String): Int {
        var stream: InputStream? = null
        return try {
            // Fast bounds probe so oversized textures never stall or OOM mobile GPUs
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 2048) {
                sample *= 2
            }
            stream = appContext.assets.open(assetPath)
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = true
                inScaled = false
                inSampleSize = sample
            }
            val decoded = BitmapFactory.decodeStream(stream, null, opts) ?: return 0
            val bmp = if (decoded.config == Bitmap.Config.ARGB_8888) decoded else {
                decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
            }
            val ids = IntArray(1)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glGenTextures(1, ids, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            bmp.recycle()
            ids[0]
        } catch (t: Throwable) {
            Log.e("AuraNativeLive2D", "Texture load failed: $assetPath", t)
            0
        } finally {
            runCatching { stream?.close() }
        }
    }

    fun updateAndDraw(dtSeconds: Float, width: Int, height: Int) {
        val m = model ?: return
        val now = SystemClock.uptimeMillis()
        val t = now * 0.001f
        val gestureOn = NativeLive2DController.hasActiveGesture(now)
        if (NativeLive2DController.activeGesture.isNotBlank() && !gestureOn) {
            NativeLive2DController.activeGesture = ""
            NativeLive2DController.syncRenderMode()
        }

        val mScale = NativeLive2DController.motionScale
        val active = NativeLive2DController.aiActive || gestureOn
        val speaking = NativeLive2DController.isSpeaking
        val energy = NativeLive2DController.targetEnergy

        val effectiveMood = if (gestureOn) {
            when (NativeLive2DController.activeGesture) {
                "head_pat", "blush_heart", "peekaboo" -> "shy"
                "dizzy" -> "nervous"
                "back_tap", "charging" -> "starry"
                "poke_tickle" -> "happy"
                "spicy_jhal" -> "spicy"
                "angry_flame", "jealous_glare" -> "angry"
                "obhiman_pout", "teary_sad" -> "sad"
                else -> NativeLive2DController.mood
            }
        } else {
            NativeLive2DController.mood
        }.lowercase(Locale.ROOT)

        var tgtAngleX = if (NativeLive2DController.fingerActive) NativeLive2DController.fingerTargetX * 14f else 0f
        var tgtAngleY = if (NativeLive2DController.fingerActive) -NativeLive2DController.fingerTargetY * 10f else 0f
        var tgtAngleZ = 0f
        var tgtEyeX = if (NativeLive2DController.fingerActive) NativeLive2DController.fingerTargetX * 0.65f else 0f
        var tgtEyeY = if (NativeLive2DController.fingerActive) -NativeLive2DController.fingerTargetY * 0.5f else 0f
        var tgtEyeSmile = 0.16f
        var tgtBrowY = 0f
        var tgtBrowAngle = 0f
        var tgtBrowForm = 0f
        var tgtCheek = 0.08f
        var tgtMouthForm = 0.22f

        var tShyHands = 0f
        var tPeaceHand = 0f
        var tDoubleAction = 0f
        var tBlush = 0f
        var tAngryShadow = 0f
        var tCry = 0f
        var tSweat = 0f
        var tStarry = 0f
        var tSmirk = 0f
        var tSassyBrow = 0f
        var tGlare = 0f

        when {
            effectiveMood.contains("angry") || effectiveMood.contains("jealous") || effectiveMood.contains("tactical") -> {
                tAngryShadow = 0.95f; tGlare = 0.9f; tSassyBrow = 0.7f
                tgtBrowY = -0.75f; tgtBrowAngle = -0.85f; tgtBrowForm = -0.7f
                tgtAngleY -= 3.5f; tgtAngleZ = 4.2f; tgtMouthForm = -0.65f; tgtEyeSmile = 0f
            }
            effectiveMood.contains("spicy") || effectiveMood.contains("sass") || effectiveMood.contains("jhal") -> {
                tSmirk = 0.9f; tSassyBrow = 0.85f
                tgtBrowY = -0.25f; tgtBrowAngle = -0.45f
                tgtAngleX += 7.5f; tgtAngleZ = -6.5f; tgtMouthForm = 0.4f; tgtEyeSmile = 0.3f
            }
            effectiveMood.contains("sad") || effectiveMood.contains("cry") || effectiveMood.contains("obhiman") -> {
                tCry = 0.95f
                tgtAngleX -= 10f; tgtAngleY -= 6.5f; tgtAngleZ = -4.5f
                tgtEyeX -= 0.35f; tgtEyeY -= 0.42f; tgtBrowY = -0.6f; tgtBrowAngle = 0.7f
                tgtMouthForm = -0.6f; tgtEyeSmile = 0f
            }
            effectiveMood.contains("romant") || effectiveMood.contains("love") || effectiveMood.contains("caring") || effectiveMood.contains("partner") || effectiveMood.contains("blush") -> {
                tBlush = 0.95f; tgtEyeSmile = 0.75f; tgtCheek = 0.9f
                tgtAngleZ = -4.0f; tgtAngleY += 2.0f; tgtMouthForm = 0.65f
            }
            effectiveMood.contains("shy") -> {
                tShyHands = 1.0f; tBlush = 0.95f
                tgtAngleY -= 3.0f; tgtEyeX -= 0.3f; tgtCheek = 0.85f; tgtEyeSmile = 0.55f; tgtMouthForm = 0.4f
            }
            effectiveMood.contains("star") || effectiveMood.contains("excit") -> {
                tStarry = 1.0f; tDoubleAction = 0.85f
                tgtAngleY += 4.0f; tgtBrowY = 0.55f; tgtEyeSmile = 0.65f; tgtMouthForm = 0.75f
            }
            effectiveMood.contains("happy") || effectiveMood.contains("playful") || effectiveMood.contains("friend") || effectiveMood.contains("cheer") -> {
                tPeaceHand = 0.85f; tgtEyeSmile = 0.7f; tgtCheek = 0.45f
                tgtAngleZ = 3.2f; tgtMouthForm = 0.7f
            }
            effectiveMood.contains("think") || effectiveMood.contains("nerv") -> {
                tSweat = 0.75f; tgtEyeX += 0.42f; tgtEyeY += 0.25f
                tgtAngleX += 6f; tgtAngleZ = 4f; tgtBrowY = 0.2f; tgtMouthForm = -0.05f
            }
        }

        val breath = if (active) 0.5f + 0.5f * sin(t * 1.65f) else 0.5f
        val speakBoost = if (speaking) (1.0f + energy * 1.45f) else 0.75f
        val microX = if (active) sin(t * 0.55f) * 4.8f * mScale * speakBoost else 0f
        val microY = if (active) sin(t * 0.42f) * 2.8f * mScale * speakBoost else 0f
        val microZ = if (active) sin(t * 0.48f) * 3.4f * mScale * speakBoost else 0f
        val speakNod = if (speaking) sin(t * 3.4f) * 2.4f * (energy + 0.25f).coerceAtMost(1f) else 0f

        var tgtLeftArm = if (active) sin(t * 1.15f) * 0.45f * mScale else 0f
        var tgtRightArm = if (active) sin(t * 1.15f + 1.8f) * 0.45f * mScale else 0f
        var tgtHandY = if (active) sin(t * 1.35f) * 0.35f * mScale else 0f
        if (speaking) {
            val e = (energy + 0.25f).coerceAtMost(1f)
            tgtLeftArm = sin(t * 3.2f) * 0.95f * e
            tgtRightArm = cos(t * 2.85f) * 0.95f * e
            tgtHandY = sin(t * 3.0f) * 0.75f * e
        }

        val tiltAngleX = NativeLive2DController.tiltX * 9.0f
        val tiltAngleY = NativeLive2DController.tiltY * 5.5f
        val tiltAngleZ = -NativeLive2DController.tiltX * 6.5f
        val tiltEyeX = NativeLive2DController.tiltX * 0.5f
        val tiltEyeY = NativeLive2DController.tiltY * 0.32f

        var gAngleX = 0f
        var gAngleY = 0f
        var gAngleZ = 0f
        var gEyeOpenOverride: Float? = null
        var gEyeSmileBoost = 0f
        var gCheekBoost = 0f
        var gMouthBoost = 0f

        if (gestureOn) {
            val gp = ((now - NativeLive2DController.gestureStartMs) / 2800f).coerceIn(0f, 1f)
            val env = sin(gp * PI).toFloat()
            when (NativeLive2DController.activeGesture) {
                "head_pat", "blush_heart" -> {
                    gAngleZ = sin(gp * PI * 5f).toFloat() * 12f * env
                    gAngleY = -4f * env
                    gEyeOpenOverride = (1f - env * 0.95f).coerceAtLeast(0.05f)
                    gEyeSmileBoost = 0.95f * env
                    gCheekBoost = 0.95f * env
                    gMouthBoost = 0.45f * env
                    tgtLeftArm = 0.9f * env
                    tgtRightArm = -0.9f * env
                }
                "dizzy" -> {
                    gAngleX = sin(gp * PI * 10f).toFloat() * 20f * env
                    gAngleZ = cos(gp * PI * 10f).toFloat() * 16f * env
                    tgtLeftArm = sin(gp * PI * 8f).toFloat() * env
                    tgtRightArm = -sin(gp * PI * 8f).toFloat() * env
                }
                "back_tap", "charging" -> {
                    val pop = sin((gp * 2.2f).coerceAtMost(1f) * PI).toFloat()
                    gAngleY = 8.5f * pop
                    tgtLeftArm = env
                    tgtRightArm = env
                    tgtHandY = 0.95f * env
                }
                "poke_tickle" -> {
                    gAngleZ = sin(gp * PI * 6f).toFloat() * 10f * env
                    tgtLeftArm = sin(gp * PI * 6f).toFloat() * env
                    tgtRightArm = -sin(gp * PI * 6f).toFloat() * env
                    gEyeSmileBoost = 0.9f * env
                    gMouthBoost = 0.6f * env
                }
                "angry_flame", "jealous_glare" -> {
                    gAngleY = -5.5f * env
                    gAngleX = (if (NativeLive2DController.activeGesture == "jealous_glare") -16f else sin(gp * PI * 6f).toFloat() * 8.5f) * env
                    gAngleZ = 8f * env
                    tgtLeftArm = -env
                    tgtRightArm = env
                    tgtHandY = 0.85f * env
                }
                "spicy_jhal" -> {
                    gAngleZ = -11.5f * env
                    gAngleX = 10f * env
                    tgtLeftArm = 0.85f * env
                    tgtRightArm = -0.5f * env
                }
                "obhiman_pout", "teary_sad" -> {
                    gAngleX = -19f * env
                    gAngleY = -7.5f * env
                    gAngleZ = -8f * env
                    tgtLeftArm = -0.6f * env
                    tgtRightArm = -0.6f * env
                }
            }
        }

        val k = 0.18f
        angleX = lerp(angleX, tgtAngleX + microX + tiltAngleX + gAngleX, k)
        angleY = lerp(angleY, tgtAngleY + microY + speakNod + tiltAngleY + gAngleY, k)
        angleZ = lerp(angleZ, tgtAngleZ + microZ + tiltAngleZ + gAngleZ, k)
        eyeBallX = lerp(eyeBallX, tgtEyeX + tiltEyeX, k)
        eyeBallY = lerp(eyeBallY, tgtEyeY + tiltEyeY, k)
        eyeSmile = lerp(eyeSmile, (tgtEyeSmile + gEyeSmileBoost).coerceAtMost(1f), k)
        browY = lerp(browY, tgtBrowY, k)
        browAngle = lerp(browAngle, tgtBrowAngle, k)
        browForm = lerp(browForm, tgtBrowForm, k)
        cheek = lerp(cheek, (tgtCheek + gCheekBoost).coerceAtMost(1f), k)
        mouthForm = lerp(mouthForm, (tgtMouthForm + gMouthBoost).coerceAtMost(1f), k)

        leftArmRot = lerp(leftArmRot, tgtLeftArm, k)
        rightArmRot = lerp(rightArmRot, tgtRightArm, k)
        handY = lerp(handY, tgtHandY, k)

        expDoubleHandShy = lerp(expDoubleHandShy, tShyHands, 0.16f)
        expPeaceHand = lerp(expPeaceHand, tPeaceHand, 0.16f)
        expDoubleHandAction = lerp(expDoubleHandAction, tDoubleAction, 0.16f)
        expBlush = lerp(expBlush, tBlush, 0.16f)
        expAngryShadow = lerp(expAngryShadow, tAngryShadow, 0.16f)
        expCry = lerp(expCry, tCry, 0.16f)
        expSweat = lerp(expSweat, tSweat, 0.16f)
        expStarry = lerp(expStarry, tStarry, 0.16f)
        expSmirk = lerp(expSmirk, tSmirk, 0.16f)
        expSassyBrow = lerp(expSassyBrow, tSassyBrow, 0.16f)
        expGlare = lerp(expGlare, tGlare, 0.16f)

        var eyeOpen = 1.0f
        if (gEyeOpenOverride != null) {
            eyeOpen = gEyeOpenOverride
        } else if (active) {
            if (!blinking && now >= nextBlinkAt) {
                blinking = true
                blinkPhase = 0f
            }
            if (blinking) {
                blinkPhase += dtSeconds / 0.165f
                if (blinkPhase >= 1f) {
                    blinking = false
                    nextBlinkAt = now + 2600L + (now % 2200L)
                    eyeOpen = 1f
                } else {
                    eyeOpen = abs(cos(blinkPhase * PI)).toFloat()
                }
            }
        }

        val desiredMouth = if (speaking) {
            val eBoost = energy.coerceAtLeast(0.18f)
            val syllable = 0.45f + 0.55f * sin(t * 12f + sin(t * 4.5f))
            (eBoost * 0.96f * syllable).coerceAtMost(0.84f)
        } else 0f
        smoothMouth = lerp(smoothMouth, desiredMouth, 0.28f)

        // Common Cubism Core parameters (Shared across BOTH March 7th & Mao)
        setParam("ParamBreath", breath)
        setParam("ParamAngleX", angleX)
        setParam("ParamAngleY", angleY)
        setParam("ParamAngleZ", angleZ)
        setParam("ParamBodyAngleX", angleX * 0.36f)
        setParam("ParamBodyAngleY", angleY * 0.24f)
        setParam("ParamBodyAngleZ", angleZ * 0.32f)

        setParam("ParamEyeLOpen", eyeOpen)
        setParam("ParamEyeROpen", eyeOpen)
        setParam("ParamEyeBallX", eyeBallX)
        setParam("ParamEyeBallY", eyeBallY)
        setParam("ParamEyeLSmile", eyeSmile)
        setParam("ParamEyeRSmile", eyeSmile)
        setParam("ParamBrowLY", browY)
        setParam("ParamBrowRY", browY)
        setParam("ParamBrowLAngle", browAngle)
        setParam("ParamBrowRAngle", browAngle)
        setParam("ParamBrowLForm", browForm)
        setParam("ParamBrowRForm", browForm)
        setParam("ParamCheek", (cheek + expBlush * 0.8f).coerceAtMost(1f))

        if (isMayra) {
            // MAYRA (Villhaze model) — Fiery Angry Mode + Loving GF Mode LipSync & Arms
            setParam("ParamMouthForm", mouthForm)
            setParam("ParamMouthOpenY", smoothMouth)
            setParam("ParamArmL", leftArmRot * 10f)
            setParam("ParamArmR", rightArmRot * 10f)
        } else if (isMao) {
            // LYRA (Mao model) — LipSync (ParamA), Facial Expressions, Aura & BOTH Arms
            setParam("ParamA", smoothMouth)
            setParam("ParamMouthUp", mouthForm.coerceAtLeast(0f))
            setParam("ParamMouthDown", (-mouthForm).coerceAtLeast(0f))
            setParam("ParamMouthAngry", expAngryShadow)
            setParam("ParamMouthAngryLine", expAngryShadow)
            setParam("ParamEyeEffect", expStarry)
            setParam("ParamLeftShoulderUp", leftArmRot * 0.5f)
            setParam("ParamRightShoulderUp", rightArmRot * 0.5f)
            setParam("ParamArmLA01", leftArmRot * 14f)
            setParam("ParamArmLA02", leftArmRot * 12f)
            setParam("ParamArmLA03", leftArmRot * 10f)
            setParam("ParamHandLA", handY)
            setParam("ParamArmRA01", rightArmRot * 14f)
            setParam("ParamArmRA02", rightArmRot * 12f)
            setParam("ParamArmRA03", rightArmRot * 10f)
            setParam("ParamHandRA", handY)
        } else {
            // MAYA (March 7th model) — LipSync, Direct Expressions & BOTH Arms
            setParam("ParamMouthForm", mouthForm)
            setParam("ParamMouthOpenY", smoothMouth)
            setParam("Param26", expDoubleHandShy)
            setParam("Param27", expPeaceHand)
            setParam("Param28", expDoubleHandAction)
            setParam("Param30", expBlush)
            setParam("Param31", expAngryShadow)
            setParam("Param32", expCry)
            setParam("Param33", expSweat)
            setParam("Param37", expStarry)
            setParam("Param8", expSmirk)
            setParam("Param9", expSassyBrow)
            setParam("Param10", expGlare)

            // Left Arm/Hand chain
            setParam("Param_Angle_Rotation88", leftArmRot * 14f)
            setParam("Param_Angle_Rotation89", leftArmRot * 11f)
            setParam("Param_Angle_Rotation90", leftArmRot * 8f)
            setParam("Param_Angle_Rotation91", leftArmRot * 6f)
            setParam("Param_Angle_Rotation106", leftArmRot * 16f)
            setParam("Param_Angle_Rotation107", leftArmRot * 12f)
            // Right Arm/Hand chain
            setParam("Param_Angle_Rotation93", rightArmRot * 14f)
            setParam("Param_Angle_Rotation94", rightArmRot * 11f)
            setParam("Param_Angle_Rotation95", rightArmRot * 8f)
            setParam("Param_Angle_Rotation98", rightArmRot * 10f)
            setParam("Param_Angle_Rotation108", rightArmRot * 16f)
            setParam("Param_Angle_Rotation109", rightArmRot * 12f)
            setParam("Param25", handY)
        }

        pose?.updateParameters(m, dtSeconds)
        physics?.evaluate(m, dtSeconds)
        m.update()

        val projection = CubismMatrix44.create()
        val aspect = if (height > 0) width.toFloat() / height.toFloat() else 1f
        if (width > height) {
            projection.scale(1.0f / aspect, 1.0f)
        } else {
            projection.scale(1.0f, aspect)
        }
        when {
            isMayra -> {
                projection.scaleRelative(1.42f, 1.42f)
                projection.translateRelative(0f, -0.26f)
            }
            isMao -> {
                projection.scaleRelative(1.38f, 1.38f)
                projection.translateRelative(0f, -0.22f)
            }
            else -> {
                projection.scaleRelative(1.48f, 1.48f)
                projection.translateRelative(0f, -0.34f)
            }
        }
        CubismMatrix44.multiply(modelMatrix.array, projection.array, projection.array)

        val renderer = getRenderer<CubismRendererAndroid>()
        renderer.setMvpMatrix(projection)
        renderer.drawModel()
    }

    private fun loadAssetBytes(path: String): ByteArray {
        val cached = NativeLive2DController.getCachedAssetBytes(appContext, path)
        if (cached.isNotEmpty()) return cached
        Log.e("AuraNativeLive2D", "Missing asset: $path")
        return ByteArray(0)
    }
}

internal class NativeLive2DGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val appCtx = context.applicationContext
    private var nativeModel: AuraNativeModel? = null
    private var surfaceW = 360
    private var surfaceH = 480
    private var lastFrameNs = System.nanoTime()

    private var isDown = false
    private var rubDist = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var didRub = false
    private var lastTapMs = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingTap: Runnable? = null

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true

        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

                initCubismFrameworkIfNeeded(appCtx)
                CubismShaderAndroid.getInstance().releaseInvalidShaderProgram()
                CubismShaderAndroid.deleteInstance()

                lastFrameNs = System.nanoTime()
                // Do NOT decode & upload textures twice! Defer single load to onSurfaceChanged when real size is known.
                nativeModel?.disposeResources()
                nativeModel = null
            }

            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                val newW = width.coerceAtLeast(1)
                val newH = height.coerceAtLeast(1)
                val sizeChanged = (newW != surfaceW || newH != surfaceH)
                surfaceW = newW
                surfaceH = newH
                GLES20.glViewport(0, 0, surfaceW, surfaceH)
                if (nativeModel == null || nativeModel?.modelKey != NativeLive2DController.requestedModelKey) {
                    loadOrSwapModel(NativeLive2DController.requestedModelKey, forceReloadRenderer = false)
                } else if (sizeChanged) {
                    nativeModel?.reloadRendererAndTextures(surfaceW, surfaceH)
                }
            }

            override fun onDrawFrame(gl: GL10?) {
                val targetKey = NativeLive2DController.requestedModelKey
                if (nativeModel?.modelKey != targetKey) {
                    loadOrSwapModel(targetKey, forceReloadRenderer = false)
                }

                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
                lastFrameNs = nowNs

                GLES20.glClearColor(0.975f, 0.98f, 0.992f, 1.0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                GLES20.glClearDepthf(1.0f)

                nativeModel?.updateAndDraw(dt, surfaceW, surfaceH)
            }
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    private fun loadOrSwapModel(targetKey: String, forceReloadRenderer: Boolean) {
        runCatching {
            val cur = nativeModel
            if (cur == null || cur.modelKey != targetKey) {
                cur?.disposeResources()
                val created = AuraNativeModel(appCtx, targetKey)
                created.loadFromAssets(surfaceW, surfaceH)
                nativeModel = created
            } else if (forceReloadRenderer) {
                cur.reloadRendererAndTextures(surfaceW, surfaceH)
            }
            NativeLive2DController.isModelLoaded.value = true
            NativeLive2DController.loadError.value = null
        }.onFailure { err ->
            Log.e("AuraNativeLive2D", "Native Live2D load/swap failed for $targetKey", err)
            NativeLive2DController.loadError.value = err.message ?: "Live2D init error"
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isDown = true
                rubDist = 0f
                didRub = false
                lastX = event.x
                lastY = event.y
                NativeLive2DController.fingerActive = true
                NativeLive2DController.fingerTargetX = ((event.x / w) - 0.5f) * 2f
                NativeLive2DController.fingerTargetY = ((event.y / h) - 0.5f) * 2f
                NativeLive2DController.syncRenderMode()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                NativeLive2DController.fingerTargetX = (((event.x / w) - 0.5f) * 2f).coerceIn(-1f, 1f)
                NativeLive2DController.fingerTargetY = (((event.y / h) - 0.5f) * 2f).coerceIn(-1f, 1f)
                if (isDown) {
                    rubDist += hypot(event.x - lastX, event.y - lastY)
                    lastX = event.x
                    lastY = event.y
                    if (!didRub && rubDist > 95f) {
                        didRub = true
                        pendingTap?.let { mainHandler.removeCallbacks(it) }
                        pendingTap = null
                        NativeLive2DController.dispatchGesture("head_pat")
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDown = false
                NativeLive2DController.fingerActive = false
                NativeLive2DController.syncRenderMode()
                if (didRub) {
                    didRub = false
                    return true
                }
                val now = SystemClock.uptimeMillis()
                if (now - lastTapMs < 310L) {
                    lastTapMs = 0L
                    pendingTap?.let { mainHandler.removeCallbacks(it) }
                    pendingTap = null
                    NativeLive2DController.dispatchGesture("poke_tickle")
                } else {
                    lastTapMs = now
                    val r = Runnable {
                        pendingTap = null
                        NativeLive2DController.dispatchTap()
                    }
                    pendingTap = r
                    mainHandler.postDelayed(r, 315L)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        @Volatile
        private var frameworkStarted = false

        @Synchronized
        fun initCubismFrameworkIfNeeded(appContext: Context) {
            if (!frameworkStarted) {
                val option = CubismFramework.Option().apply {
                    loggingLevel = CubismFrameworkConfig.LogLevel.OFF
                    logFunction = ICubismLogger { msg -> Log.d("AuraCubism", msg ?: "") }
                    loadFileFunction = ICubismLoadFileFunction { path ->
                        runCatching {
                            appContext.assets.open(path).use { it.readBytes() }
                        }.getOrElse { ByteArray(0) }
                    }
                }
                CubismFramework.cleanUp()
                CubismFramework.startUp(option)
                frameworkStarted = true
            }
            if (!CubismFramework.isInitialized()) {
                CubismFramework.initialize()
            }
        }
    }
}
