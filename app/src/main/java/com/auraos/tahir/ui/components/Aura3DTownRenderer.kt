package com.auraos.tahir.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * AURA OS v9.0 — 100% Native Android OpenGL ES 3.0 Ultra 3D Town & 17 Articulated 3D Agents Engine.
 * Features hardware Z-Buffer, procedural HD textures, Pixar-soft Fresnel/Blinn-Phong shading,
 * 360-degree touch orbit/zoom camera, API-gated sleep/wake autonomy, and zero external dependencies.
 */
class Aura3DTownRenderer : GLSurfaceView.Renderer {

    @Volatile var isApiActive: Boolean = false
    @Volatile var activeAgentId: String = ""

    // Camera orbit controls (thread-safe volatiles updated from Compose touch gestures)
    @Volatile var targetYawDeg: Float = 0f
    @Volatile var targetPitchDeg: Float = 44f
    @Volatile var targetDist: Float = 29.5f
    @Volatile var targetFocusX: Float = 0f
    @Volatile var targetFocusZ: Float = -0.2f

    private var camYawDeg = 0f
    private var camPitchDeg = 44f
    private var camDist = 29.5f
    private var camFocusX = 0f
    private var camFocusZ = -0.2f

    private var programId = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uColorLoc = 0
    private var uShininessLoc = 0
    private var uEmissiveLoc = 0
    private var uEyePosLoc = 0
    private var uUseTexLoc = 0
    private var uTexLoc = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    private lateinit var boxMesh: GpuMesh
    private lateinit var sphereMesh: GpuMesh
    private lateinit var cylMesh: GpuMesh
    private lateinit var torusMesh: GpuMesh
    private lateinit var roofMesh: GpuMesh

    private val textures = HashMap<String, Int>()
    private var startTimeNs = System.nanoTime()

    private class GpuMesh(val vboId: Int, val vertexCount: Int)

    private data class AgentSim(
        val id: String,
        val homeX: Float,
        val homeZ: Float,
        val accentR: Float,
        val accentG: Float,
        val accentB: Float,
        val swimming: Boolean = false,
        val playingFootball: Boolean = false,
        val waypoints: List<Pair<Float, Float>>,
        val speed: Float
    )

    // All 17 Universal Agents roaming across all 7 districts once API key is active
    private val agentSims = listOf(
        AgentSim("ui_navigator", 0.0f, -7.2f, 0.16f, 0.56f, 0.98f, false, false, listOf(0f to -7.2f, 0f to -5.2f, 3.2f to -1.8f, 0f to 2.0f), 0.24f),
        AgentSim("comms_agent", -2.2f, -8.0f, 0.20f, 0.78f, 0.94f, false, false, listOf(-2.2f to -8.0f, -5.8f to -3.6f, -3.2f to -1.8f, 0f to -5.5f), 0.21f),
        AgentSim("pc_commander", 2.4f, -8.0f, 0.50f, 0.42f, 0.96f, false, false, listOf(2.4f to -8.0f, 6.0f to -3.4f, 3.4f to -1.8f, 1.2f to -6.5f), 0.22f),
        AgentSim("vision_sense", -6.4f, -3.5f, 0.64f, 0.38f, 0.96f, false, false, listOf(-6.4f to -3.5f, -3.4f to -1.8f, -5.8f to 2.4f, -4.6f to -3.2f), 0.20f),
        AgentSim("web_research", -5.0f, -3.2f, 0.24f, 0.64f, 0.98f, false, false, listOf(-5.0f to -3.2f, -1.6f to -5.2f, 4.2f to 4.9f, -2.8f to -1.8f), 0.19f),
        AgentSim("file_media", 5.8f, -3.4f, 0.12f, 0.80f, 0.74f, false, false, listOf(5.8f to -3.4f, 7.6f to -3.0f, 3.6f to -1.6f, 5.2f to 1.2f), 0.23f),
        AgentSim("scheduler", 7.4f, -3.1f, 0.20f, 0.56f, 0.98f, false, false, listOf(7.4f to -3.1f, 4.0f to -1.8f, 0.4f to 1.8f, 4.8f to -3.6f), 0.20f),
        AgentSim("system_guard", -3.2f, -1.5f, 0.16f, 0.54f, 0.98f, false, false, listOf(-3.2f to -1.5f, 0.0f to 1.4f, 3.2f to -1.5f, 0.0f to -5.0f), 0.22f),
        AgentSim("workspace_agent", 3.3f, -1.3f, 0.96f, 0.34f, 0.40f, false, false, listOf(3.3f to -1.3f, 0.2f to -6.8f, 5.5f to -3.3f, 1.8f to 2.8f), 0.25f),
        AgentSim("youtube_agent", 4.2f, 4.9f, 0.94f, 0.24f, 0.28f, false, false, listOf(4.2f to 4.9f, 6.0f to 5.4f, 1.4f to 6.4f, 3.8f to 4.4f), 0.21f),
        AgentSim("screen_recorder", 1.8f, 2.8f, 0.56f, 0.36f, 0.98f, false, false, listOf(1.8f to 2.8f, 4.6f to 5.2f, 0.0f to 6.4f, -0.6f to 2.0f), 0.20f),
        AgentSim("setup_architect", -0.4f, 1.4f, 0.98f, 0.58f, 0.18f, false, false, listOf(-0.4f to 1.4f, -2.8f to 5.2f, 0.4f to 6.5f, 2.8f to 2.2f), 0.22f),
        AgentSim("screen_vision_guide", -5.8f, 2.4f, 0.96f, 0.42f, 0.74f, false, false, listOf(-5.8f to 2.4f, -2.5f to 4.8f, -5.6f to 6.4f, -6.2f to 2.6f), 0.18f),
        AgentSim("social_publisher", -2.6f, 4.8f, 0.98f, 0.74f, 0.18f, false, false, listOf(-2.6f to 4.8f, 1.2f to 6.5f, 4.4f to 5.2f, -1.8f to 6.4f), 0.23f),
        AgentSim("memory_keeper", -5.0f, 10.9f, 0.18f, 0.66f, 0.98f, swimming = true, playingFootball = false, waypoints = listOf(-5.0f to 10.9f, -3.8f to 10.7f, -5.8f to 11.2f), 0.12f),
        AgentSim("key_guardian", 3.2f, 10.6f, 0.18f, 0.50f, 0.98f, swimming = false, playingFootball = true, waypoints = listOf(3.2f to 10.6f, 4.5f to 10.1f, 3.6f to 11.3f), 0.30f),
        AgentSim("brain_sync_agent", 6.2f, 10.8f, 0.98f, 0.54f, 0.18f, swimming = false, playingFootball = true, waypoints = listOf(6.2f to 10.8f, 5.1f to 11.2f, 6.0f to 10.0f), 0.28f)
    )

    fun setFocusZone(zone: String) {
        when (zone.lowercase()) {
            "office", "hq" -> {
                targetFocusX = 0.0f; targetFocusZ = -8.5f; targetDist = 14.5f; targetPitchDeg = 34f; targetYawDeg = 0f
            }
            "servers", "vault" -> {
                targetFocusX = 6.2f; targetFocusZ = -5.5f; targetDist = 13.5f; targetPitchDeg = 34f; targetYawDeg = -22f
            }
            "school" -> {
                targetFocusX = -6.2f; targetFocusZ = -5.5f; targetDist = 13.5f; targetPitchDeg = 34f; targetYawDeg = 22f
            }
            "houses" -> {
                targetFocusX = -5.8f; targetFocusZ = 2.6f; targetDist = 14.0f; targetPitchDeg = 36f; targetYawDeg = 18f
            }
            "studio" -> {
                targetFocusX = 6.0f; targetFocusZ = 3.0f; targetDist = 13.5f; targetPitchDeg = 34f; targetYawDeg = -20f
            }
            "pool", "playground" -> {
                targetFocusX = 0.0f; targetFocusZ = 10.4f; targetDist = 16.5f; targetPitchDeg = 38f; targetYawDeg = 0f
            }
            else -> {
                targetFocusX = 0.0f; targetFocusZ = -0.2f; targetDist = 30.5f; targetPitchDeg = 44f; targetYawDeg = 0f
            }
        }
    }

    fun onOrbitDrag(dx: Float, dy: Float) {
        targetYawDeg = (targetYawDeg + dx * 0.30f) % 360f
        targetPitchDeg = (targetPitchDeg + dy * 0.20f).coerceIn(18f, 74f)
    }

    fun onPinchZoom(scaleFactor: Float) {
        if (scaleFactor > 0.01f) {
            targetDist = (targetDist / scaleFactor).coerceIn(10.0f, 44.0f)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.76f, 0.90f, 1.0f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        programId = buildShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvpLoc = GLES30.glGetUniformLocation(programId, "uMVP")
        uModelLoc = GLES30.glGetUniformLocation(programId, "uModel")
        uColorLoc = GLES30.glGetUniformLocation(programId, "uColor")
        uShininessLoc = GLES30.glGetUniformLocation(programId, "uShininess")
        uEmissiveLoc = GLES30.glGetUniformLocation(programId, "uEmissive")
        uEyePosLoc = GLES30.glGetUniformLocation(programId, "uEyePos")
        uUseTexLoc = GLES30.glGetUniformLocation(programId, "uUseTex")
        uTexLoc = GLES30.glGetUniformLocation(programId, "uTexture")

        boxMesh = uploadMesh(buildBoxData())
        sphereMesh = uploadMesh(buildSphereData(18, 12))
        cylMesh = uploadMesh(buildCylinderData(18))
        torusMesh = uploadMesh(buildTorusData(24, 10, 1.0f, 0.14f))
        roofMesh = uploadMesh(buildGableRoofData())

        textures.clear()
        buildProceduralTextures()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 41f, aspect, 0.5f, 140f)
    }

    override fun onDrawFrame(gl: GL10?) {
        // Real-Time Auto Day / Golden Sunset / Night Sky Lighting
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        when (hour) {
            in 6..16 -> GLES30.glClearColor(0.76f, 0.90f, 1.0f, 1.0f)   // Bright Pearl Sky
            in 17..19 -> GLES30.glClearColor(0.95f, 0.72f, 0.58f, 1.0f)  // Golden Sunset
            else -> GLES30.glClearColor(0.08f, 0.13f, 0.25f, 1.0f)       // Sapphire Night
        }
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        if (programId == 0) return

        val elapsed = (System.nanoTime() - startTimeNs) / 1_000_000_000f

        // Smooth exponential camera damping
        camYawDeg += (targetYawDeg - camYawDeg) * 0.12f
        camPitchDeg += (targetPitchDeg - camPitchDeg) * 0.12f
        camDist += (targetDist - camDist) * 0.12f
        camFocusX += (targetFocusX - camFocusX) * 0.12f
        camFocusZ += (targetFocusZ - camFocusZ) * 0.12f

        val yawRad = Math.toRadians(camYawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(camPitchDeg.toDouble()).toFloat()
        val horiz = camDist * cos(pitchRad)
        val eyeX = camFocusX + horiz * sin(yawRad)
        val eyeY = camDist * sin(pitchRad)
        val eyeZ = camFocusZ + horiz * cos(yawRad)

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, camFocusX, 0.6f, camFocusZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glUseProgram(programId)
        GLES30.glUniform3f(uEyePosLoc, eyeX, eyeY, eyeZ)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(uTexLoc, 0)

        renderTownWorld(elapsed)
        renderAll17Agents(elapsed)
    }

    private fun renderTownWorld(t: Float) {
        // 1. Soft-Green Ground & Sidewalks
        drawBox(0f, -0.25f, 0f, 30f, 0.50f, 38f, 0.76f, 0.92f, 0.70f, 8f)
        drawBox(0f, 0.02f, -2.5f, 3.4f, 0.04f, 18.2f, 0.91f, 0.94f, 0.98f, 14f)
        drawBox(0f, 0.02f, -1.8f, 20.5f, 0.04f, 3.2f, 0.91f, 0.94f, 0.98f, 14f)
        drawBox(0f, 0.02f, 6.5f, 20.5f, 0.04f, 2.9f, 0.91f, 0.94f, 0.98f, 14f)

        // Asphalt Roads
        drawBox(0f, 0.05f, -2.5f, 2.6f, 0.04f, 17.8f, 0.62f, 0.68f, 0.76f, 12f)
        drawBox(0f, 0.05f, -1.8f, 20.2f, 0.04f, 2.4f, 0.62f, 0.68f, 0.76f, 12f)
        drawBox(0f, 0.05f, 6.5f, 20.2f, 0.04f, 2.1f, 0.62f, 0.68f, 0.76f, 12f)

        // Crosswalk stripes
        for (i in -2..2) {
            val s = i * 0.41f
            drawBox(s, 0.08f, -5.6f, 0.20f, 0.02f, 0.88f, 0.98f, 0.99f, 1f, 14f)
            drawBox(s, 0.08f, 2.3f, 0.20f, 0.02f, 0.88f, 0.98f, 0.99f, 1f, 14f)
            drawBox(s, 0.08f, 5.0f, 0.20f, 0.02f, 0.78f, 0.98f, 0.99f, 1f, 14f)
            drawBox(-3.8f, 0.08f, -1.8f + s * 0.9f, 0.86f, 0.02f, 0.20f, 0.98f, 0.99f, 1f, 14f)
            drawBox(3.8f, 0.08f, -1.8f + s * 0.9f, 0.86f, 0.02f, 0.20f, 0.98f, 0.99f, 1f, 14f)
        }

        // 2. DISTRICT 1: AURA HQ (Top Center)
        val hqZ = -10.8f
        drawBox(0f, 1.85f, hqZ, 5.6f, 3.7f, 3.3f, 0.97f, 0.99f, 1f, 48f)
        drawBox(-3.5f, 1.40f, hqZ + 0.35f, 2.2f, 2.8f, 2.6f, 0.95f, 0.98f, 1f, 46f)
        drawBox(3.5f, 1.40f, hqZ + 0.35f, 2.2f, 2.8f, 2.6f, 0.95f, 0.98f, 1f, 46f)
        drawBox(-3.5f, 1.42f, hqZ + 1.67f, 1.65f, 2.2f, 0.08f, 1f, 1f, 1f, 95f, texName = "glass_wall")
        drawBox(3.5f, 1.42f, hqZ + 1.67f, 1.65f, 2.2f, 0.08f, 1f, 1f, 1f, 95f, texName = "glass_wall")
        drawCyl(0f, 0.78f, hqZ + 1.65f, 1.45f, 1.45f, 1.45f, 0.52f, 0.86f, 0.99f, 100f)
        drawCyl(0f, 1.56f, hqZ + 1.65f, 1.68f, 0.22f, 1.68f, 0.98f, 0.99f, 1f, 50f)
        drawBox(0f, 0.14f, hqZ + 2.35f, 2.8f, 0.22f, 1.1f, 0.92f, 0.95f, 0.99f, 24f)
        drawBox(0f, 2.72f, hqZ + 1.72f, 2.35f, 1.55f, 0.14f, 1f, 1f, 1f, 90f, emissive = 0.55f, texName = "hq_logo")
        drawBox(0f, 3.78f, hqZ, 5.2f, 0.20f, 2.8f, 0.44f, 0.84f, 0.36f, 16f)
        drawBox(-1.0f, 4.10f, hqZ - 0.2f, 1.45f, 0.12f, 1.0f, 1f, 1f, 1f, 90f, rotX = 20f, texName = "solar")
        drawBox(1.0f, 4.10f, hqZ - 0.2f, 1.45f, 0.12f, 1.0f, 1f, 1f, 1f, 90f, rotX = 20f, texName = "solar")

        // 3. DISTRICT 2: GURUKUL AI SCHOOL (Top Left)
        val sx = -6.8f; val sz = -6.4f
        drawBox(sx, 1.30f, sz, 4.3f, 2.6f, 3.5f, 0.99f, 0.96f, 0.90f, 26f)
        drawRoof(sx, 2.60f, sz, 4.75f, 1.65f, 3.9f, 0.66f, 0.44f, 0.94f)
        drawBox(sx + 0.15f, 1.25f, sz + 1.85f, 2.75f, 1.48f, 0.10f, 1f, 1f, 1f, 95f, emissive = 0.65f, texName = "holo_board")

        // 4. DISTRICT 3: SERVER FARM (Top Right)
        val dx = 6.8f; val dz = -6.2f
        drawBox(dx, 1.72f, dz, 4.4f, 3.45f, 3.5f, 0.95f, 0.98f, 1f, 52f)
        drawBox(dx, 1.38f, dz + 1.78f, 3.85f, 2.45f, 0.10f, 1f, 1f, 1f, 95f, emissive = 0.45f, texName = "server_racks")
        drawBox(dx, 3.12f, dz + 1.82f, 1.65f, 0.88f, 0.12f, 1f, 1f, 1f, 85f, emissive = 0.45f, texName = "cloud_sign")
        drawBox(dx - 1.1f, 3.72f, dz - 0.5f, 1.1f, 0.55f, 0.9f, 0.86f, 0.90f, 0.95f, 35f)
        drawCyl(dx + 0.85f, 3.82f, dz - 0.25f, 0.16f, 0.78f, 0.16f, 0.76f, 0.82f, 0.88f, 50f)
        val dishRot = if (isApiActive) sin(t * 0.9f) * 28f else 0f
        drawSphere(dx + 0.85f, 4.35f, dz - 0.15f, 1.05f, 0.26f, 1.05f, 0.95f, 0.98f, 1f, 80f, rotX = 30f, rotY = dishRot)

        // 5. DISTRICT 4: CENTRAL NEURAL CORE FOUNTAIN
        drawCyl(0f, 0.24f, -1.8f, 2.85f, 0.48f, 2.85f, 0.96f, 0.98f, 1f, 75f)
        drawCyl(0f, 0.46f, -1.8f, 2.40f, 0.16f, 2.40f, 0.30f, 0.88f, 1f, 110f, emissive = 0.42f)
        drawCyl(0f, 0.82f, -1.8f, 0.95f, 0.80f, 0.95f, 0.20f, 0.58f, 0.96f, 85f)
        val orbBob = if (isApiActive) sin(t * 2.2f) * 0.14f else 0f
        val orbGlow = if (isApiActive) 0.75f else 0.25f
        drawSphere(0f, 1.98f + orbBob, -1.8f, 0.98f, 0.98f, 0.98f, 0.20f, 0.84f, 1f, 120f, emissive = orbGlow)
        val ringSpin = if (isApiActive) t * 42f else 0f
        drawTorus(0f, 1.52f, -1.8f, 1.56f, 0.58f, 1.56f, 0.64f, 0.96f, 1f, 90f, emissive = orbGlow, rotY = ringSpin)
        drawTorus(0f, 2.15f + orbBob, -1.8f, 1.32f, 0.36f, 1.32f, 0.76f, 0.98f, 1f, 90f, emissive = orbGlow, rotX = 22f, rotY = -ringSpin * 1.4f)
        for (aDeg in 0 until 360 step 45) {
            val a = Math.toRadians(aDeg.toDouble()).toFloat()
            drawFlowerBush(cos(a) * 2.95f, -1.8f + sin(a) * 2.95f, 0.65f, aDeg % 90 == 0)
        }

        // 6. DISTRICT 5: 4 COLORFUL AGENT HOUSES + PICKET FENCES
        val houses = listOf(
            floatArrayOf(-7.6f, 0.5f, 0.96f, 0.38f, 0.44f),
            floatArrayOf(-4.3f, 1.2f, 0.26f, 0.62f, 0.98f),
            floatArrayOf(-7.6f, 3.8f, 0.96f, 0.44f, 0.76f),
            floatArrayOf(-4.3f, 4.4f, 0.98f, 0.78f, 0.22f)
        )
        for (h in houses) {
            drawBox(h[0], 0.88f, h[1], 2.25f, 1.76f, 2.05f, 0.99f, 0.97f, 0.92f, 24f)
            drawRoof(h[0], 1.76f, h[1], 2.65f, 1.12f, 2.38f, h[2], h[3], h[4])
            drawBox(h[0] - 0.52f, 0.96f, h[1] + 1.05f, 0.60f, 0.60f, 0.06f, 1f, 1f, 1f, 40f, emissive = 0.52f, texName = "window")
            drawBox(h[0] + 0.45f, 0.60f, h[1] + 1.05f, 0.54f, 1.10f, 0.06f, 0.66f, 0.44f, 0.28f, 24f)
        }
        drawFence(-9.0f, 5.5f, -2.8f, 5.5f, 10)

        // 7. DISTRICT 6: ON AIR MEDIA STUDIO
        val mx = 6.4f; val mz = 2.8f
        drawBox(mx, 1.42f, mz, 4.4f, 2.85f, 3.3f, 0.97f, 0.99f, 1f, 44f)
        drawBox(mx, 0.98f, mz + 1.68f, 3.55f, 1.65f, 0.10f, 1f, 1f, 1f, 95f, texName = "glass_wall")
        drawBox(mx, 2.36f, mz + 1.72f, 3.55f, 0.88f, 0.14f, 1f, 1f, 1f, 75f, emissive = 0.42f, texName = "on_air")
        drawCyl(mx + 1.15f, 4.15f, mz - 0.25f, 0.28f, 2.65f, 0.28f, 0.92f, 0.22f, 0.24f, 50f)
        val beaconPulse = if (isApiActive) 0.65f + 0.35f * sin(t * 5f) else 0.2f
        drawSphere(mx + 1.15f, 5.55f, mz - 0.25f, 0.22f, 0.22f, 0.22f, 0.34f, 0.96f, 1f, 90f, emissive = beaconPulse)

        // 8. DISTRICT 7A: SWIMMING POOL
        val px = -4.8f; val pz = 10.6f
        drawBox(px, 0.08f, pz, 6.6f, 0.16f, 4.6f, 0.95f, 0.97f, 0.99f, 30f)
        drawBox(px, 0.16f, pz + 0.35f, 5.4f, 0.06f, 3.2f, 1f, 1f, 1f, 105f, emissive = 0.28f, texName = "pool_water")
        drawFence(px - 3.2f, pz - 2.2f, px + 3.2f, pz - 2.2f, 10)
        drawCyl(px - 2.2f, 0.98f, pz - 1.4f, 0.06f, 1.85f, 0.06f, 0.86f, 0.90f, 0.95f, 30f)
        drawCyl(px - 2.2f, 1.92f, pz - 1.4f, 1.25f, 0.52f, 1.25f, 1f, 1f, 1f, 36f, texName = "umbrella")
        for (lx in listOf(-0.8f, 0.45f, 1.7f)) {
            drawBox(px + lx, 0.28f, pz - 1.55f, 0.68f, 0.15f, 1.18f, 0.99f, 0.99f, 1f, 35f, rotX = -10f)
        }

        // 9. DISTRICT 7B: FOOTBALL PITCH
        val fx = 4.8f; val fz = 10.6f
        drawBox(fx, 0.10f, fz, 6.8f, 0.18f, 4.6f, 1f, 1f, 1f, 12f, texName = "pitch_turf")
        for (gx in listOf(fx - 2.95f, fx + 2.95f)) {
            drawBox(gx, 0.68f, fz - 0.85f, 0.10f, 1.18f, 0.10f, 0.99f, 1f, 1f, 20f)
            drawBox(gx, 0.68f, fz + 0.85f, 0.10f, 1.18f, 0.10f, 0.99f, 1f, 1f, 20f)
            drawBox(gx, 1.26f, fz, 0.10f, 0.10f, 1.80f, 0.99f, 1f, 1f, 20f)
        }
        val ballOffset = if (isApiActive) sin(t * 2.5f) * 0.9f else 0f
        drawSphere(fx + ballOffset, 0.38f, fz + 0.2f, 0.25f, 0.25f, 0.25f, 0.99f, 0.99f, 1f, 60f)

        // 10. Fluffy Trees & Street Lamps
        val trees = listOf(
            floatArrayOf(-9.4f, -10.4f, 1.20f), floatArrayOf(9.4f, -10.4f, 1.20f),
            floatArrayOf(-9.6f, -3.4f, 1.05f), floatArrayOf(9.6f, -2.8f, 1.05f),
            floatArrayOf(-9.6f, 6.2f, 1.00f), floatArrayOf(9.6f, 6.2f, 1.00f),
            floatArrayOf(-2.1f, -7.8f, 0.76f), floatArrayOf(2.1f, -7.8f, 0.76f),
            floatArrayOf(-9.0f, 11.4f, 0.95f), floatArrayOf(9.2f, 11.4f, 0.95f)
        )
        for (tr in trees) drawFluffyTree(tr[0], tr[1], tr[2])
        for (lp in listOf(-2.1f to 1.5f, 2.1f to 1.5f, -2.1f to 7.6f, 2.1f to 7.6f, -5.8f to -0.3f, 5.8f to -0.3f)) {
            drawCyl(lp.first, 0.78f, lp.second, 0.055f, 1.56f, 0.055f, 0.28f, 0.36f, 0.48f, 60f)
            drawSphere(lp.first, 1.62f, lp.second, 0.15f, 0.15f, 0.15f, 1.0f, 0.96f, 0.82f, 95f, emissive = 0.92f)
        }

        // 11. NEW LANDMARK: AURA SKY-TOWER & ROTATING HOLOGRAM CROWN (Far Top Left)
        val tx = -8.6f; val tz = -11.4f
        drawBox(tx, 2.60f, tz, 2.1f, 5.2f, 2.1f, 0.90f, 0.95f, 1.0f, 70f)
        drawBox(tx, 2.60f, tz + 1.08f, 1.55f, 4.4f, 0.08f, 1f, 1f, 1f, 95f, texName = "glass_wall")
        drawBox(tx, 5.45f, tz, 1.35f, 0.60f, 1.35f, 0.48f, 0.56f, 0.98f, 80f, emissive = 0.45f)
        drawCyl(tx, 6.40f, tz, 0.08f, 1.50f, 0.08f, 0.78f, 0.88f, 1.0f, 90f, emissive = 0.50f)
        drawSphere(tx, 7.20f, tz, 0.22f, 0.22f, 0.22f, 0.35f, 0.92f, 1.0f, 100f, emissive = 0.95f)
        drawTorus(tx, 6.20f, tz, 0.82f, 0.82f, 0.82f, 0.38f, 0.88f, 1.0f, 90f, emissive = 0.72f, rotX = 72f, rotY = t * 55f)

        // 12. NEW LANDMARK: HELIPAD & LIVE AUTONOMOUS PATROL DRONE (Far Top Right)
        val hx = 8.4f; val hz = -11.2f
        drawCyl(hx, 0.12f, hz, 1.65f, 0.14f, 1.65f, 0.34f, 0.40f, 0.50f, 35f)
        drawTorus(hx, 0.21f, hz, 1.28f, 1.28f, 1.28f, 0.22f, 0.88f, 0.96f, 90f, emissive = 0.75f, rotX = 90f)
        // Hovering autonomous patrol drone orbiting above the town
        val dAng = t * 0.55f
        val drX = if (isApiActive) cos(dAng) * 6.4f else hx
        val drZ = if (isApiActive) -3.5f + sin(dAng) * 5.2f else hz
        val drY = if (isApiActive) 5.6f + sin(t * 3.0f) * 0.25f else 0.65f
        drawBox(drX, drY, drZ, 0.68f, 0.18f, 0.42f, 0.94f, 0.97f, 1.0f, 80f)
        drawSphere(drX, drY - 0.10f, drZ + 0.18f, 0.10f, 0.10f, 0.10f, 0.18f, 0.92f, 1.0f, 100f, emissive = 0.95f)
        for (rx in listOf(-0.42f, 0.42f)) {
            for (rz in listOf(-0.28f, 0.28f)) {
                drawCyl(drX + rx, drY + 0.08f, drZ + rz, 0.22f, 0.03f, 0.22f, 0.35f, 0.88f, 1.0f, 80f, emissive = 0.55f)
            }
        }

        // 13. NEW LIVING VEHICLE: AUTONOMOUS ELECTRIC SHUTTLE CAR ON MAIN BOULEVARD
        val carX = if (isApiActive) sin(t * 0.42f) * 7.8f else -3.2f
        val carZ = -1.8f
        val facingRight = cos(t * 0.42f) >= 0f
        drawBox(carX, 0.34f, carZ, 1.38f, 0.34f, 0.76f, 0.24f, 0.62f, 0.98f, 85f)
        drawBox(carX, 0.60f, carZ, 0.78f, 0.28f, 0.66f, 0.86f, 0.96f, 1.0f, 95f)
        // Headlights & Taillights
        val frontX = carX + (if (facingRight) 0.70f else -0.70f)
        val rearX = carX + (if (facingRight) -0.70f else 0.70f)
        for (wz in listOf(-0.22f, 0.22f)) {
            drawSphere(frontX, 0.34f, carZ + wz, 0.07f, 0.07f, 0.07f, 1.0f, 0.98f, 0.80f, 100f, emissive = 0.95f)
            drawSphere(rearX, 0.34f, carZ + wz, 0.07f, 0.07f, 0.07f, 1.0f, 0.24f, 0.32f, 100f, emissive = 0.90f)
        }
        // 4 Wheels
        for (wx in listOf(-0.42f, 0.42f)) {
            for (wz in listOf(-0.38f, 0.38f)) {
                drawSphere(carX + wx, 0.16f, carZ + wz, 0.14f, 0.14f, 0.09f, 0.18f, 0.20f, 0.26f, 30f)
            }
        }

        // 14. PARK BENCHES & DRIFTING SKY CLOUDS
        for (bx in listOf(-3.2f, 3.2f)) {
            drawBox(bx, 0.28f, 1.9f, 0.85f, 0.08f, 0.32f, 0.72f, 0.48f, 0.28f, 20f)
            drawBox(bx, 0.44f, 1.76f, 0.85f, 0.24f, 0.06f, 0.72f, 0.48f, 0.28f, 20f)
        }
        val cDrift = sin(t * 0.14f) * 3.5f
        for (cl in listOf(Triple(-5.5f + cDrift, 9.2f, -9.0f), Triple(4.8f - cDrift * 0.8f, 9.8f, -6.5f), Triple(0.5f + cDrift * 0.6f, 10.2f, -12.5f))) {
            drawSphere(cl.first, cl.second, cl.third, 1.15f, 0.48f, 0.78f, 0.98f, 0.99f, 1.0f, 12f, emissive = 0.22f)
            drawSphere(cl.first + 0.85f, cl.second - 0.08f, cl.third + 0.12f, 0.82f, 0.38f, 0.62f, 0.98f, 0.99f, 1.0f, 12f, emissive = 0.22f)
            drawSphere(cl.first - 0.80f, cl.second - 0.10f, cl.third - 0.08f, 0.76f, 0.35f, 0.58f, 0.98f, 0.99f, 1.0f, 12f, emissive = 0.22f)
        }
    }

    private fun renderAll17Agents(t: Float) {
        val awake = isApiActive
        for ((idx, ag) in agentSims.withIndex()) {
            var ax = ag.homeX
            var az = ag.homeZ
            var yawDeg = 0f
            var walkPhase = 0f
            val isWorking = awake && (activeAgentId == ag.id || idx % 4 == 1)

            if (awake && ag.waypoints.size >= 2) {
                val segCount = ag.waypoints.size
                val prog = (t * ag.speed + idx * 0.73f) % segCount
                val segIdx = prog.toInt() % segCount
                val nextIdx = (segIdx + 1) % segCount
                val frac = prog - prog.toInt()
                val p0 = ag.waypoints[segIdx]
                val p1 = ag.waypoints[nextIdx]
                ax = p0.first + (p1.first - p0.first) * frac
                az = p0.second + (p1.second - p0.second) * frac
                val ddx = p1.first - p0.first
                val ddz = p1.second - p0.second
                if (hypot(ddx.toDouble(), ddz.toDouble()) > 0.05) {
                    yawDeg = Math.toDegrees(atan2(ddx.toDouble(), ddz.toDouble())).toFloat()
                }
                walkPhase = t * 6.8f + idx * 1.1f
            } else {
                // Sleeping / Standby calm pose before API key is configured
                yawDeg = (idx * 23f) % 40f - 20f
                walkPhase = 0f
            }

            val baseY = when {
                ag.swimming -> 0.14f + sin(t * 2.5f + idx) * 0.04f
                ag.playingFootball -> 0.19f
                else -> 0.09f
            }
            val scale = if (awake && activeAgentId == ag.id) 1.16f else 0.96f
            renderArticulatedAgent(
                ax, baseY, az, yawDeg, scale,
                ag.accentR, ag.accentG, ag.accentB,
                walkPhase, isWorking, ag.swimming, awake, t
            )
        }
    }

    private fun renderArticulatedAgent(
        px: Float, py: Float, pz: Float, yawDeg: Float, s: Float,
        ar: Float, ag: Float, ab: Float,
        walkPhase: Float, holdingTablet: Boolean, swimming: Boolean, awake: Boolean, t: Float
    ) {
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val cy = cos(yawRad)
        val sy = sin(yawRad)

        fun worldX(lx: Float, lz: Float) = px + (lx * cy + lz * sy) * s
        fun worldZ(lx: Float, lz: Float) = pz + (-lx * sy + lz * cy) * s
        fun worldY(ly: Float) = py + ly * s

        // Contact shadow or pink swim ring
        if (!swimming) {
            drawCyl(px, py + 0.015f * s, pz, 0.44f * s, 0.02f * s, 0.44f * s, 0.46f, 0.54f, 0.62f, 6f)
        } else {
            drawTorus(px, py + 0.24f * s, pz, 0.44f * s, 0.30f * s, 0.44f * s, 0.98f, 0.42f, 0.72f, 90f)
        }

        // Articulated 3D Legs (hip-pivoted stride!)
        if (!swimming) {
            val lSwing = if (awake) sin(walkPhase) * 28f else 0f
            val rSwing = -lSwing
            for ((side, swDeg) in listOf(-1f to lSwing, 1f to rSwing)) {
                val swRad = Math.toRadians(swDeg.toDouble()).toFloat()
                val dyLeg = -0.17f * cos(swRad)
                val dzLeg = 0.17f * sin(swRad)
                drawCyl(worldX(side * 0.14f, dzLeg), worldY(0.44f + dyLeg), worldZ(side * 0.14f, dzLeg),
                    0.09f * s, 0.32f * s, 0.09f * s, 0.98f, 0.99f, 1f, 85f, rotX = swDeg, rotY = yawDeg)
                val dyF = -0.33f * cos(swRad)
                val dzF = 0.33f * sin(swRad) + 0.055f
                drawSphere(worldX(side * 0.14f, dzF), worldY(0.44f + dyF), worldZ(side * 0.14f, dzF),
                    0.115f * s, 0.082f * s, 0.155f * s, ar, ag, ab, 90f, rotY = yawDeg)
            }
        }

        // Torso + Blue Chest Harness + 3D Backpack
        val breathe = if (!awake) sin(t * 1.8f) * 0.025f else 0f
        val torsoY = (if (swimming) 0.30f else 0.72f) + breathe
        drawSphere(worldX(0f, 0f), worldY(torsoY), worldZ(0f, 0f), 0.30f * s, 0.33f * s, 0.26f * s, 0.98f, 0.99f, 1f, 95f, rotY = yawDeg)
        drawSphere(worldX(0f, 0.21f), worldY(torsoY + 0.03f), worldZ(0f, 0.21f), 0.18f * s, 0.15f * s, 0.075f * s, ar, ag, ab, 100f, rotY = yawDeg)
        drawBox(worldX(0f, -0.26f), worldY(torsoY + 0.04f), worldZ(0f, -0.26f), 0.34f * s, 0.36f * s, 0.18f * s, ar, ag, ab, 85f, rotY = yawDeg)

        // Articulated 3D Arms (shoulder-pivoted swing or holding glowing 3D tablet!)
        val lArmDeg = when {
            holdingTablet -> -52f
            swimming -> -40f
            awake -> -sin(walkPhase) * 32f
            else -> 0f
        }
        val rArmDeg = when {
            holdingTablet -> -52f
            swimming -> -70f
            awake -> sin(walkPhase) * 32f
            else -> 0f
        }
        for ((side, aDeg) in listOf(-1f to lArmDeg, 1f to rArmDeg)) {
            val aRad = Math.toRadians(aDeg.toDouble()).toFloat()
            val dyA = -0.16f * cos(aRad)
            val dzA = 0.16f * sin(aRad)
            drawCyl(worldX(side * 0.36f, dzA), worldY(torsoY + 0.15f + dyA), worldZ(side * 0.36f, dzA),
                0.08f * s, 0.29f * s, 0.08f * s, 0.98f, 0.99f, 1f, 88f, rotX = aDeg, rotY = yawDeg)
            val dyH = -0.31f * cos(aRad)
            val dzH = 0.31f * sin(aRad)
            drawSphere(worldX(side * 0.37f, dzH), worldY(torsoY + 0.15f + dyH), worldZ(side * 0.37f, dzH),
                0.095f * s, 0.095f * s, 0.095f * s, ar, ag, ab, 92f, rotY = yawDeg)
        }

        if (holdingTablet && awake) {
            drawBox(worldX(0f, 0.44f), worldY(torsoY + 0.04f), worldZ(0f, 0.44f),
                0.35f * s, 0.24f * s, 0.035f * s, 0.30f, 0.94f, 1.0f, 95f, emissive = 0.85f, rotX = -26f, rotY = yawDeg)
        }

        // Oversized Cute Glossy Helmet + Curved Black Visor + Expressive Glowing Cyan Eyes + Catchlights!
        val headY = torsoY + 0.58f
        drawSphere(worldX(0f, 0f), worldY(headY), worldZ(0f, 0f), 0.42f * s, 0.36f * s, 0.37f * s, 0.98f, 0.99f, 1f, 115f, rotY = yawDeg)
        drawSphere(worldX(0f, 0.19f), worldY(headY - 0.01f), worldZ(0f, 0.19f), 0.33f * s, 0.23f * s, 0.23f * s, 0.06f, 0.09f, 0.16f, 130f, rotY = yawDeg)

        val eyeR = if (awake) 0.20f else 0.42f
        val eyeG = if (awake) 0.94f else 0.48f
        val eyeB = if (awake) 1.00f else 0.56f
        val eyeGlow = if (awake) 0.94f else 0.22f
        val eyeRy = if (awake) 0.088f else 0.025f // Closed sleepy slits before API key!

        for (ex in listOf(-0.115f, 0.115f)) {
            drawSphere(worldX(ex, 0.41f), worldY(headY), worldZ(ex, 0.41f),
                0.064f * s, eyeRy * s, 0.032f * s, eyeR, eyeG, eyeB, 90f, emissive = eyeGlow, rotY = yawDeg)
            if (awake) {
                drawSphere(worldX(ex + 0.022f, 0.438f), worldY(headY + 0.032f), worldZ(ex + 0.022f, 0.438f),
                    0.020f * s, 0.024f * s, 0.012f * s, 1f, 1f, 1f, 90f, emissive = 1.0f, rotY = yawDeg)
            }
        }
        // Colored Ear-Pods
        for (sx in listOf(-0.42f, 0.42f)) {
            drawSphere(worldX(sx, 0f), worldY(headY), worldZ(sx, 0f), 0.082f * s, 0.135f * s, 0.135f * s, ar, ag, ab, 100f, rotY = yawDeg)
        }
    }

    private fun drawFluffyTree(x: Float, z: Float, s: Float) {
        drawCyl(x, 0.36f * s, z, 0.13f * s, 0.72f * s, 0.13f * s, 0.56f, 0.36f, 0.22f, 12f)
        drawSphere(x, 0.90f * s, z, 0.56f * s, 0.46f * s, 0.56f * s, 0.32f, 0.76f, 0.30f, 18f)
        drawSphere(x - 0.22f * s, 1.08f * s, z + 0.16f * s, 0.36f * s, 0.32f * s, 0.36f * s, 0.46f, 0.86f, 0.34f, 20f)
        drawSphere(x + 0.22f * s, 1.16f * s, z - 0.12f * s, 0.38f * s, 0.34f * s, 0.38f * s, 0.56f, 0.90f, 0.36f, 22f)
    }

    private fun drawFlowerBush(x: Float, z: Float, s: Float, pink: Boolean) {
        drawSphere(x, 0.24f * s, z, 0.38f * s, 0.28f * s, 0.38f * s, 0.36f, 0.80f, 0.32f, 16f)
        val fr = 1.0f; val fg = if (pink) 0.48f else 0.84f; val fb = if (pink) 0.76f else 0.24f
        drawSphere(x + 0.14f * s, 0.38f * s, z + 0.14f * s, 0.08f * s, 0.08f * s, 0.08f * s, fr, fg, fb, 20f, emissive = 0.28f)
        drawSphere(x - 0.14f * s, 0.38f * s, z + 0.12f * s, 0.08f * s, 0.08f * s, 0.08f * s, fr, fg, fb, 20f, emissive = 0.28f)
    }

    private fun drawFence(x0: Float, z0: Float, x1: Float, z1: Float, posts: Int) {
        val mx = (x0 + x1) * 0.5f
        val mz = (z0 + z1) * 0.5f
        val len = hypot((x1 - x0).toDouble(), (z1 - z0).toDouble()).toFloat()
        drawBox(mx, 0.22f, mz, len, 0.06f, 0.05f, 0.98f, 0.99f, 1f, 26f)
        drawBox(mx, 0.42f, mz, len, 0.06f, 0.05f, 0.98f, 0.99f, 1f, 26f)
        for (i in 0..posts) {
            val f = i.toFloat() / posts.toFloat()
            drawBox(x0 + (x1 - x0) * f, 0.30f, z0 + (z1 - z0) * f, 0.09f, 0.56f, 0.07f, 0.98f, 0.99f, 1f, 26f)
        }
    }

    private fun drawBox(
        x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, shininess: Float, emissive: Float = 0f,
        rotX: Float = 0f, rotY: Float = 0f, texName: String? = null
    ) = drawMesh(boxMesh, x, y, z, sx, sy, sz, r, g, b, shininess, emissive, rotX, rotY, texName)

    private fun drawSphere(
        x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float,
        r: Float, g: Float, b: Float, shininess: Float, emissive: Float = 0f,
        rotX: Float = 0f, rotY: Float = 0f
    ) = drawMesh(sphereMesh, x, y, z, rx, ry, rz, r, g, b, shininess, emissive, rotX, rotY, null)

    private fun drawCyl(
        x: Float, y: Float, z: Float, rx: Float, sy: Float, rz: Float,
        r: Float, g: Float, b: Float, shininess: Float, emissive: Float = 0f,
        rotX: Float = 0f, rotY: Float = 0f, texName: String? = null
    ) = drawMesh(cylMesh, x, y, z, rx, sy, rz, r, g, b, shininess, emissive, rotX, rotY, texName)

    private fun drawTorus(
        x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, shininess: Float, emissive: Float = 0f,
        rotX: Float = 0f, rotY: Float = 0f
    ) = drawMesh(torusMesh, x, y, z, sx, sy, sz, r, g, b, shininess, emissive, rotX, rotY, null)

    private fun drawRoof(
        x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float
    ) = drawMesh(roofMesh, x, y, z, sx, sy, sz, r, g, b, 26f, 0f, 0f, 0f, null)

    private fun drawMesh(
        mesh: GpuMesh, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, shininess: Float, emissive: Float,
        rotX: Float, rotY: Float, texName: String?
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(uColorLoc, r, g, b)
        GLES30.glUniform1f(uShininessLoc, shininess)
        GLES30.glUniform1f(uEmissiveLoc, emissive)

        val texId = if (texName != null) textures[texName] else null
        if (texId != null) {
            GLES30.glUniform1i(uUseTexLoc, 1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        } else {
            GLES30.glUniform1i(uUseTexLoc, 0)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vboId)
        val stride = 8 * 4 // pos(3) + norm(3) + uv(2)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.vertexCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun uploadMesh(data: FloatArray): GpuMesh {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        val buf: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
        buf.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return GpuMesh(ids[0], data.size / 8)
    }

    private fun buildProceduralTextures() {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. AURA HQ Glowing 'A' Logo
        uploadBitmap("hq_logo", Bitmap.createBitmap(256, 180, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            p.shader = LinearGradient(0f, 0f, 0f, 180f, Color.rgb(24, 108, 246), Color.rgb(62, 148, 236), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 256f, 180f, p)
            p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = Color.rgb(125, 228, 255)
            c.drawRoundRect(RectF(8f, 8f, 248f, 172f), 22f, 22f, p)
            p.style = Paint.Style.FILL; p.color = Color.rgb(210, 248, 255)
            val path = Path().apply {
                moveTo(128f, 26f); lineTo(64f, 150f); lineTo(96f, 150f)
                lineTo(128f, 82f); lineTo(160f, 150f); lineTo(192f, 150f); close()
            }
            c.drawPath(path, p)
            p.color = Color.WHITE
            c.drawRoundRect(RectF(102f, 118f, 154f, 136f), 6f, 6f, p)
        })

        // 2. Blue Glass Mullion Wall
        uploadBitmap("glass_wall", Bitmap.createBitmap(192, 256, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            p.shader = LinearGradient(0f, 0f, 0f, 256f, Color.rgb(80, 196, 250), Color.rgb(38, 142, 235), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 192f, 256f, p)
            p.shader = null; p.color = Color.rgb(236, 246, 255)
            for (x in listOf(0f, 64f, 128f, 186f)) c.drawRect(x, 0f, x + 6f, 256f, p)
            for (y in listOf(0f, 64f, 128f, 192f, 250f)) c.drawRect(0f, y, 192f, y + 6f, p)
        })

        // 3. Server Farm Glowing Racks
        uploadBitmap("server_racks", Bitmap.createBitmap(256, 192, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(18, 56, 86))
            for (r in 0..2) {
                val x0 = 14f + r * 80f
                p.color = Color.rgb(14, 34, 56)
                c.drawRoundRect(RectF(x0, 12f, x0 + 68f, 180f), 6f, 6f, p)
                for (row in 0..5) {
                    val yy = 24f + row * 25f
                    p.color = Color.rgb(42, 242, 232)
                    c.drawRect(x0 + 10f, yy + 4f, x0 + 40f, yy + 10f, p)
                    p.color = if ((row + r) % 2 == 0) Color.rgb(80, 255, 165) else Color.rgb(72, 205, 255)
                    c.drawCircle(x0 + 52f, yy + 7f, 4.5f, p)
                }
            }
        })

        // 4. Server Cloud Sign
        uploadBitmap("cloud_sign", Bitmap.createBitmap(192, 110, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(32, 154, 248))
            p.color = Color.rgb(236, 252, 255)
            c.drawCircle(76f, 62f, 22f, p)
            c.drawCircle(102f, 50f, 26f, p)
            c.drawCircle(124f, 62f, 20f, p)
            c.drawRect(72f, 60f, 126f, 84f, p)
        })

        // 5. Gurukul Holographic Brain Board
        uploadBitmap("holo_board", Bitmap.createBitmap(256, 144, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(24, 128, 238))
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.rgb(118, 238, 255)
            c.drawRoundRect(RectF(6f, 6f, 250f, 138f), 14f, 14f, p)
            val pts = listOf(110f to 48f, 146f to 44f, 174f to 68f, 156f to 102f, 118f to 104f, 92f to 78f, 134f to 74f)
            p.strokeWidth = 3f
            for (i in pts.indices) for (j in i + 1 until pts.size) {
                if ((i + j) % 2 == 0) c.drawLine(pts[i].first, pts[i].second, pts[j].first, pts[j].second, p)
            }
            p.style = Paint.Style.FILL; p.color = Color.rgb(215, 252, 255)
            pts.forEach { c.drawCircle(it.first, it.second, 7f, p) }
            for (row in 0..3) c.drawRoundRect(RectF(20f, 28f + row * 24f, 72f, 38f + row * 24f), 4f, 4f, p)
        })

        // 6. ON AIR Red Banner
        uploadBitmap("on_air", Bitmap.createBitmap(320, 100, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(234, 38, 48))
            p.style = Paint.Style.FILL; p.color = Color.WHITE
            c.drawRoundRect(RectF(22f, 22f, 90f, 78f), 14f, 14f, p)
            p.color = Color.rgb(234, 38, 48)
            val tri = Path().apply { moveTo(46f, 34f); lineTo(46f, 66f); lineTo(74f, 50f); close() }
            c.drawPath(tri, p)
            p.color = Color.WHITE; p.textSize = 46f; p.typeface = Typeface.DEFAULT_BOLD
            c.drawText("ON AIR", 108f, 67f, p)
        })

        // 7. Swimming Pool Water Caustics
        uploadBitmap("pool_water", Bitmap.createBitmap(256, 192, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            p.shader = LinearGradient(0f, 0f, 0f, 192f, Color.rgb(72, 226, 250), Color.rgb(42, 198, 248), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 256f, 192f, p)
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.rgb(170, 246, 255)
            c.drawOval(RectF(24f, 30f, 92f, 56f), p)
            c.drawOval(RectF(126f, 28f, 210f, 56f), p)
            c.drawOval(RectF(68f, 84f, 168f, 118f), p)
            c.drawOval(RectF(158f, 122f, 232f, 148f), p)
        })

        // 8. Football Pitch Striped Turf
        uploadBitmap("pitch_turf", Bitmap.createBitmap(320, 220, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            p.style = Paint.Style.FILL
            for (i in 0..7) {
                p.color = if (i % 2 == 0) Color.rgb(94, 208, 86) else Color.rgb(76, 190, 74)
                c.drawRect(i * 40f, 0f, (i + 1) * 40f, 220f, p)
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.rgb(248, 252, 248)
            c.drawRect(14f, 14f, 306f, 206f, p)
            c.drawLine(160f, 14f, 160f, 206f, p)
            c.drawCircle(160f, 110f, 34f, p)
            c.drawRect(14f, 62f, 54f, 158f, p)
            c.drawRect(266f, 62f, 306f, 158f, p)
        })

        // 9. Striped Beach Umbrella
        uploadBitmap("umbrella", Bitmap.createBitmap(256, 64, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            p.style = Paint.Style.FILL
            for (i in 0..7) {
                p.color = if (i % 2 == 0) Color.rgb(34, 132, 244) else Color.rgb(248, 252, 255)
                c.drawRect(i * 32f, 0f, (i + 1) * 32f, 64f, p)
            }
        })

        // 10. Solar Panel Grid
        uploadBitmap("solar", Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(32, 88, 192))
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(135, 190, 250)
            for (x in 24..104 step 24) c.drawLine(x.toFloat(), 0f, x.toFloat(), 96f, p)
            for (y in 24..72 step 24) c.drawLine(0f, y.toFloat(), 128f, y.toFloat(), p)
        })

        // 11. Warm Cottage Window
        uploadBitmap("window", Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(255, 224, 124))
            p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = Color.WHITE
            c.drawRect(4f, 4f, 92f, 92f, p)
            c.drawLine(48f, 0f, 48f, 96f, p)
            c.drawLine(0f, 48f, 96f, 48f, p)
        })
    }

    private fun uploadBitmap(name: String, bmp: Bitmap) {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bmp.recycle()
        textures[name] = ids[0]
    }

    // ---- PROCEDURAL 3D MESH GENERATORS (Pos 3 + Norm 3 + UV 2) ----

    private fun buildBoxData(): FloatArray {
        val list = ArrayList<Float>(36 * 8)
        fun addFace(
            p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
            nx: Float, ny: Float, nz: Float
        ) {
            fun v(p: FloatArray, u: Float, vv: Float) {
                list.add(p[0]); list.add(p[1]); list.add(p[2])
                list.add(nx); list.add(ny); list.add(nz)
                list.add(u); list.add(vv)
            }
            v(p0, 0f, 1f); v(p1, 1f, 1f); v(p2, 1f, 0f)
            v(p0, 0f, 1f); v(p2, 1f, 0f); v(p3, 0f, 0f)
        }
        val c = arrayOf(
            floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, -0.5f),
            floatArrayOf(0.5f, 0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f),
            floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, 0.5f),
            floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f)
        )
        addFace(c[4], c[5], c[6], c[7], 0f, 0f, 1f)
        addFace(c[1], c[0], c[3], c[2], 0f, 0f, -1f)
        addFace(c[5], c[1], c[2], c[6], 1f, 0f, 0f)
        addFace(c[0], c[4], c[7], c[3], -1f, 0f, 0f)
        addFace(c[7], c[6], c[2], c[3], 0f, 1f, 0f)
        addFace(c[0], c[1], c[5], c[4], 0f, -1f, 0f)
        return list.toFloatArray()
    }

    private fun buildSphereData(segs: Int, rings: Int): FloatArray {
        val list = ArrayList<Float>(segs * rings * 6 * 8)
        fun vert(j: Int, i: Int) {
            val v = j.toFloat() / rings
            val u = i.toFloat() / segs
            val phi = v * PI.toFloat()
            val theta = u * 2f * PI.toFloat()
            val x = sin(phi) * cos(theta)
            val y = cos(phi)
            val z = sin(phi) * sin(theta)
            list.add(x); list.add(y); list.add(z)
            list.add(x); list.add(y); list.add(z)
            list.add(u); list.add(v)
        }
        for (j in 0 until rings) {
            for (i in 0 until segs) {
                vert(j, i); vert(j + 1, i); vert(j, i + 1)
                vert(j, i + 1); vert(j + 1, i); vert(j + 1, i + 1)
            }
        }
        return list.toFloatArray()
    }

    private fun buildCylinderData(segs: Int): FloatArray {
        val list = ArrayList<Float>()
        fun addV(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
            list.add(x); list.add(y); list.add(z); list.add(nx); list.add(ny); list.add(nz); list.add(u); list.add(v)
        }
        for (i in 0 until segs) {
            val u0 = i.toFloat() / segs
            val u1 = (i + 1).toFloat() / segs
            val a0 = u0 * 2f * PI.toFloat()
            val a1 = u1 * 2f * PI.toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            // Side
            addV(c0, -0.5f, s0, c0, 0f, s0, u0, 1f)
            addV(c1, -0.5f, s1, c1, 0f, s1, u1, 1f)
            addV(c0, 0.5f, s0, c0, 0f, s0, u0, 0f)
            addV(c0, 0.5f, s0, c0, 0f, s0, u0, 0f)
            addV(c1, -0.5f, s1, c1, 0f, s1, u1, 1f)
            addV(c1, 0.5f, s1, c1, 0f, s1, u1, 0f)
            // Top cap
            addV(0f, 0.5f, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
            addV(c1, 0.5f, s1, 0f, 1f, 0f, 0.5f + 0.5f * c1, 0.5f + 0.5f * s1)
            addV(c0, 0.5f, s0, 0f, 1f, 0f, 0.5f + 0.5f * c0, 0.5f + 0.5f * s0)
        }
        return list.toFloatArray()
    }

    private fun buildTorusData(segsU: Int, segsV: Int, R: Float, r: Float): FloatArray {
        val list = ArrayList<Float>()
        fun addV(iu: Int, iv: Int) {
            val u = (iu.toFloat() / segsU) * 2f * PI.toFloat()
            val v = (iv.toFloat() / segsV) * 2f * PI.toFloat()
            val cu = cos(u); val su = sin(u)
            val cv = cos(v); val sv = sin(v)
            val rr = R + r * cv
            list.add(rr * cu); list.add(r * sv); list.add(rr * su)
            list.add(cv * cu); list.add(sv); list.add(cv * su)
            list.add(iu.toFloat() / segsU); list.add(iv.toFloat() / segsV)
        }
        for (i in 0 until segsU) {
            for (j in 0 until segsV) {
                addV(i, j); addV(i + 1, j); addV(i, j + 1)
                addV(i, j + 1); addV(i + 1, j); addV(i + 1, j + 1)
            }
        }
        return list.toFloatArray()
    }

    private fun buildGableRoofData(): FloatArray {
        val list = ArrayList<Float>()
        fun tri(a: FloatArray, b: FloatArray, c: FloatArray) {
            val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
            val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val ln = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= ln; ny /= ln; nz /= ln
            for (p in arrayOf(a, b, c)) {
                list.add(p[0]); list.add(p[1]); list.add(p[2])
                list.add(nx); list.add(ny); list.add(nz)
                list.add(0.5f); list.add(0.5f)
            }
        }
        val fl = floatArrayOf(-0.5f, 0f, 0.5f); val fr = floatArrayOf(0.5f, 0f, 0.5f)
        val bl = floatArrayOf(-0.5f, 0f, -0.5f); val br = floatArrayOf(0.5f, 0f, -0.5f)
        val rf = floatArrayOf(0f, 1f, 0.5f); val rb = floatArrayOf(0f, 1f, -0.5f)
        tri(fl, rf, rb); tri(fl, rb, bl)
        tri(fr, br, rb); tri(fr, rb, rf)
        tri(fl, fr, rf); tri(br, bl, rb)
        return list.toFloatArray()
    }

    private fun buildShaderProgram(vsCode: String, fsCode: String): Int {
        val vs = GLES30.glCreateShader(GLES30.GL_VERTEX_SHADER).also {
            GLES30.glShaderSource(it, vsCode); GLES30.glCompileShader(it)
        }
        val fs = GLES30.glCreateShader(GLES30.GL_FRAGMENT_SHADER).also {
            GLES30.glShaderSource(it, fsCode); GLES30.glCompileShader(it)
        }
        return GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, vs)
            GLES30.glAttachShader(it, fs)
            GLES30.glLinkProgram(it)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;
            uniform mat4 uMVP;
            uniform mat4 uModel;
            out vec3 vWorldPos;
            out vec3 vNormal;
            out vec2 vUv;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                vUv = aUv;
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision mediump float;
            in vec3 vWorldPos;
            in vec3 vNormal;
            in vec2 vUv;
            uniform vec3 uColor;
            uniform float uShininess;
            uniform float uEmissive;
            uniform vec3 uEyePos;
            uniform int uUseTex;
            uniform sampler2D uTexture;
            out vec4 fragColor;
            void main() {
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uEyePos - vWorldPos);
                if (dot(N, V) < 0.0) N = -N;
                vec3 baseCol = (uUseTex == 1) ? texture(uTexture, vUv).rgb : uColor;
                vec3 L = normalize(vec3(0.46, 0.84, 0.34));
                vec3 R = normalize(vec3(-0.60, 0.50, -0.62));
                float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 amb = mix(vec3(0.34, 0.36, 0.42), vec3(0.50, 0.57, 0.66), hemi);
                float wrapDiff = clamp((dot(N, L) + 0.25) / 1.25, 0.0, 1.0);
                vec3 diff = wrapDiff * vec3(0.68, 0.66, 0.60);
                vec3 rim = max(dot(N, R), 0.0) * vec3(0.15, 0.20, 0.28);
                vec3 H = normalize(L + V);
                float specStr = (uShininess >= 60.0) ? 0.50 : ((uShininess >= 35.0) ? 0.26 : 0.08);
                float spec = pow(max(dot(N, H), 0.0), max(uShininess, 2.0)) * specStr;
                float ndv = clamp(dot(N, V), 0.0, 1.0);
                vec3 fresnel = pow(1.0 - ndv, 3.2) * ((uShininess >= 60.0) ? 0.22 : 0.04) * vec3(0.78, 0.92, 1.0);
                vec3 col = (uEmissive > 0.0)
                    ? (baseCol * (1.0 - uEmissive) * (amb + diff) + baseCol * uEmissive + spec * 0.35)
                    : (baseCol * (amb + diff + rim) + spec + fresnel);
                fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
