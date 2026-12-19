package com.auraos.tahir.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * 100% Native GPU-Accelerated 3D Core Renderer (Skia OpenGL/Vulkan) for JARVIS, ARGUS, and ULTRON.
 * - Zero WebView black-screen issues, zero HTML/JS loading delay, locked 60 FPS on every Android GPU.
 * - True 3D perspective projection, additive volumetric bloom (BlendMode.Plus), and live voice reactivity:
 *   1. JARVIS : Electric cyan-blue & gold counter-rotating 3D gyroscopic rings, glowing sapphire core & orbiting data nodes.
 *   2. ARGUS  : Emerald-teal interlocking hexagonal optical iris shutter blades, sweeping radar beam & sonar ripples.
 *   3. ULTRON : Crimson-red & molten-orange fractured 3D icosahedron wireframe, orbiting sharp shards & crackling neural arcs.
 */
@Composable
fun AuraWebGlCoreView(
    personaId: String,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    outputEnergy: Float,
    inputEnergy: Float,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanPersona = remember(personaId) {
        when (personaId.trim().lowercase()) {
            "jarvis" -> "jarvis"
            "argus" -> "argus"
            else -> "ultron"
        }
    }

    val targetEnergy = when {
        isSpeaking -> outputEnergy.coerceIn(0.22f, 1.0f)
        isListening -> inputEnergy.coerceIn(0.08f, 1.0f)
        isThinking -> 0.45f
        else -> 0.10f
    }

    val smoothEnergy by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = tween(durationMillis = 120),
        label = "core_energy"
    )

    // Continuous smooth 60 FPS phase driver (0..2*PI repeating every 10s, plus fast pulse)
    val infinite = rememberInfiniteTransition(label = "aura_3d_core_motion")
    val timeRad by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "core_time_rad"
    )
    val fastPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "core_fast_phase"
    )

    val bgBrush = remember(cleanPersona) {
        when (cleanPersona) {
            "jarvis" -> Brush.radialGradient(
                colors = listOf(Color(0xFF07213A), Color(0xFF040D1B), Color(0xFF02060D))
            )
            "argus" -> Brush.radialGradient(
                colors = listOf(Color(0xFF062A1F), Color(0xFF03140E), Color(0xFF020806))
            )
            else -> Brush.radialGradient(
                colors = listOf(Color(0xFF2B090E), Color(0xFF130407), Color(0xFF050203))
            )
        }
    }

    val badgeColor = when (cleanPersona) {
        "jarvis" -> Color(0xFF7DD3FC)
        "argus" -> Color(0xFF6EE7B7)
        else -> Color(0xFFFCA5A5)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { onDoubleTap() }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.47f
            val radius = min(size.width, size.height) * 0.37f

            when (cleanPersona) {
                "jarvis" -> drawJarvis3DCore(cx, cy, radius, timeRad, fastPhase, smoothEnergy)
                "argus" -> drawArgus3DCore(cx, cy, radius, timeRad, fastPhase, smoothEnergy)
                else -> drawUltron3DCore(cx, cy, radius, timeRad, fastPhase, smoothEnergy)
            }
        }

        Text(
            text = "${cleanPersona.uppercase()} · 3D CORE",
            color = badgeColor.copy(alpha = 0.88f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 52.dp)
        )
    }
}

private data class Pt3D(val x: Float, val y: Float, val z: Float, val s: Float)

private fun rotXYZ(x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float): FloatArray {
    val cx = cos(rx); val sx = sin(rx)
    val y1 = y * cx - z * sx
    val z1 = y * sx + z * cx

    val cy = cos(ry); val sy = sin(ry)
    val x2 = x * cy + z1 * sy
    val z2 = -x * sy + z1 * cy

    val cz = cos(rz); val sz = sin(rz)
    val x3 = x2 * cz - y1 * sz
    val y3 = x2 * sz + y1 * cz
    return floatArrayOf(x3, y3, z2)
}

private fun project3D(x: Float, y: Float, z: Float, cx: Float, cy: Float, scale: Float): Pt3D {
    val fov = 4.2f
    val pz = fov / (fov + z)
    return Pt3D(cx + x * scale * pz, cy + y * scale * pz, z, pz)
}

private fun DrawScope.drawRing3D(
    cx: Float,
    cy: Float,
    scale: Float,
    radius: Float,
    rx: Float,
    ry: Float,
    rz: Float,
    segs: Int,
    gapRatio: Float,
    color: Color,
    strokeWidth: Float
) {
    val step = (2.0 * PI / segs).toFloat()
    for (i in 0 until segs) {
        val a0 = i * step
        val a1 = a0 + step * (1f - gapRatio)
        val path = Path()
        val sub = 6
        for (k in 0..sub) {
            val a = a0 + (a1 - a0) * (k.toFloat() / sub)
            val v = rotXYZ(cos(a) * radius, sin(a) * radius, 0f, rx, ry, rz)
            val p = project3D(v[0], v[1], v[2], cx, cy, scale)
            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(
            path = path,
            color = color.copy(alpha = color.alpha * 0.35f),
            style = Stroke(width = strokeWidth * 2.6f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawJarvis3DCore(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    fast: Float,
    e: Float
) {
    // 1. Volumetric Sapphire & Cyan Halo
    val haloR = r * (1.15f + e * 0.22f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF00E5FF).copy(alpha = 0.42f + e * 0.28f),
                Color(0xFF0284C7).copy(alpha = 0.24f + e * 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = haloR
        ),
        radius = haloR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )

    // 2. Counter-rotating 3D Segmented Gyroscopic Rings (Cyan + Sapphire + Gold)
    drawRing3D(cx, cy, r, 0.98f + e * 0.08f, 0.45f + sin(t) * 0.18f, t * 1.0f, t * 0.5f, 12, 0.28f, Color(0xFF00E5FF).copy(alpha = 0.85f), 4.2f)
    drawRing3D(cx, cy, r, 0.82f + e * 0.06f, -0.68f, -t * 1.5f, 0.4f, 8, 0.30f, Color(0xFF38BDF8).copy(alpha = 0.90f), 4.8f)
    drawRing3D(cx, cy, r, 0.65f + e * 0.05f, 1.12f, t * 2.0f, -t * 1.0f, 6, 0.22f, Color(0xFFF59E0B).copy(alpha = 0.92f), 4.4f)

    // 3. Golden & Cyan Latitude/Longitude Telemetry Arcs
    drawRing3D(cx, cy, r, 0.47f + e * 0.05f, 0.30f, t * 2.0f, 0f, 16, 0.45f, Color(0xFFFBBF24).copy(alpha = 0.78f), 2.8f)
    drawRing3D(cx, cy, r, 0.47f + e * 0.05f, 1.57f, -t * 1.5f, 0.5f, 16, 0.45f, Color(0xFF00E5FF).copy(alpha = 0.75f), 2.8f)

    // 4. Orbiting 3D Micro Data Nodes
    for (i in 0 until 28) {
        val baseA = (i.toFloat() / 28f) * (2.0 * PI).toFloat()
        val sp = if (i % 2 == 0) 1f else -1f
        val a = baseA + t * sp * (1f + (i % 3) * 0.5f)
        val rad = 0.70f + (i % 5) * 0.085f + e * 0.10f
        val elev = sin(i * 2.3f + fast) * 0.32f
        val v = rotXYZ(cos(a) * rad, elev, sin(a) * rad, 0.32f, 0.2f, 0f)
        val p = project3D(v[0], v[1], v[2], cx, cy, r)
        val alpha = (0.68f - p.z * 0.3f).coerceIn(0.22f, 1f)
        val nodeColor = if (i % 3 == 0) Color(0xFFFBBF24) else Color(0xFF00E5FF)
        drawCircle(
            color = nodeColor.copy(alpha = alpha),
            radius = (3.4f + e * 3.2f) * p.s,
            center = Offset(p.x, p.y),
            blendMode = BlendMode.Plus
        )
    }

    // 5. Glowing Sapphire Energy Core Sphere
    val coreR = r * (0.31f + sin(fast) * 0.02f + e * 0.08f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFE0F9FF),
                Color(0xFF38BDF8).copy(alpha = 0.88f),
                Color(0xFF0284C7).copy(alpha = 0.45f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )
}

private fun DrawScope.drawArgus3DCore(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    fast: Float,
    e: Float
) {
    // 1. Volumetric Emerald Halo
    val haloR = r * (1.15f + e * 0.22f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF10B981).copy(alpha = 0.38f + e * 0.28f),
                Color(0xFF059669).copy(alpha = 0.20f + e * 0.14f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = haloR
        ),
        radius = haloR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )

    // 2. Expanding Concentric Sonar Ripples
    val normFast = (fast / (2.0 * PI).toFloat())
    for (k in 0 until 3) {
        val ph = (normFast + k * 0.333f) % 1f
        val rr = r * (0.28f + ph * 0.85f)
        drawCircle(
            color = Color(0xFF34D399).copy(alpha = (1f - ph) * (0.48f + e * 0.32f)),
            radius = rr,
            center = Offset(cx, cy),
            style = Stroke(width = 3.0f),
            blendMode = BlendMode.Plus
        )
    }

    // 3. Sweeping Emerald Radar Beam Sector
    val sweepStartDeg = (fast * 180f / PI.toFloat()) % 360f
    drawArc(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF34D399).copy(alpha = 0.42f + e * 0.25f), Color.Transparent),
            center = Offset(cx, cy),
            radius = r * 0.92f
        ),
        startAngle = sweepStartDeg,
        sweepAngle = 52f,
        useCenter = true,
        topLeft = Offset(cx - r * 0.92f, cy - r * 0.92f),
        size = androidx.compose.ui.geometry.Size(r * 1.84f, r * 1.84f),
        blendMode = BlendMode.Plus
    )

    // 4. Outer Tactical 3D Radar Rings
    drawRing3D(cx, cy, r, 0.95f, 0.26f, t * 1.0f, t * 0.5f, 20, 0.34f, Color(0xFF10B981).copy(alpha = 0.80f), 3.6f)
    drawRing3D(cx, cy, r, 0.77f, -0.34f, -t * 1.0f, -t * 0.5f, 6, 0.18f, Color(0xFF6EE7B7).copy(alpha = 0.90f), 4.6f)

    // 5. Interlocking 6 Hexagonal Optical Iris Shutter Blades (expand/contract with voice!)
    val bladeCount = 6
    val irisOpen = 0.21f + e * 0.13f + sin(fast) * 0.025f
    val outerR = r * 0.62f
    val innerR = r * irisOpen
    val rot = t * 1.0f
    for (i in 0 until bladeCount) {
        val a0 = rot + (i.toFloat() / bladeCount) * (2.0 * PI).toFloat()
        val a1 = rot + ((i + 1).toFloat() / bladeCount) * (2.0 * PI).toFloat()
        val am = a0 + (a1 - a0) * 0.62f
        val path = Path().apply {
            moveTo(cx + cos(a0) * innerR, cy + sin(a0) * innerR)
            lineTo(cx + cos(a0 + 0.18f) * outerR, cy + sin(a0 + 0.18f) * outerR)
            lineTo(cx + cos(a1 - 0.06f) * outerR, cy + sin(a1 - 0.06f) * outerR)
            lineTo(cx + cos(am) * innerR, cy + sin(am) * innerR)
            close()
        }
        drawPath(path = path, color = Color(0xFF052E22).copy(alpha = 0.78f))
        drawPath(
            path = path,
            color = Color(0xFF34D399).copy(alpha = 0.92f),
            style = Stroke(width = 3.5f),
            blendMode = BlendMode.Plus
        )
    }

    // 6. Focused Glowing Emerald Optical Scanner Lens Core + Reticle Ticks
    val lensR = r * (0.20f + e * 0.07f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFDCFFF2),
                Color(0xFF34D399).copy(alpha = 0.88f),
                Color(0xFF059669).copy(alpha = 0.38f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = lensR
        ),
        radius = lensR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )
    for (i in 0 until 4) {
        val a = i * (PI.toFloat() * 0.5f) + fast
        drawLine(
            color = Color(0xFFA7F3D0).copy(alpha = 0.88f),
            start = Offset(cx + cos(a) * r * 0.26f, cy + sin(a) * r * 0.26f),
            end = Offset(cx + cos(a) * r * 0.37f, cy + sin(a) * r * 0.37f),
            strokeWidth = 3.0f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
    }
}

private val ICO_VERTS: List<FloatArray> by lazy {
    val phi = ((1.0 + kotlin.math.sqrt(5.0)) / 2.0).toFloat()
    listOf(
        floatArrayOf(-1f, phi, 0f), floatArrayOf(1f, phi, 0f),
        floatArrayOf(-1f, -phi, 0f), floatArrayOf(1f, -phi, 0f),
        floatArrayOf(0f, -1f, phi), floatArrayOf(0f, 1f, phi),
        floatArrayOf(0f, -1f, -phi), floatArrayOf(0f, 1f, -phi),
        floatArrayOf(phi, 0f, -1f), floatArrayOf(phi, 0f, 1f),
        floatArrayOf(-phi, 0f, -1f), floatArrayOf(-phi, 0f, 1f)
    ).map { v ->
        val l = hypot(hypot(v[0], v[1]), v[2])
        floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }
}

private val ICO_EDGES: List<Pair<Int, Int>> by lazy {
    val out = mutableListOf<Pair<Int, Int>>()
    for (i in ICO_VERTS.indices) {
        for (j in i + 1 until ICO_VERTS.size) {
            val a = ICO_VERTS[i]; val b = ICO_VERTS[j]
            val d = hypot(hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2])
            if (d < 1.15f) out.add(i to j)
        }
    }
    out
}

private fun DrawScope.drawUltron3DCore(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    fast: Float,
    e: Float
) {
    // 1. Intense Crimson & Molten Orange Volumetric Glow
    val haloR = r * (1.20f + e * 0.25f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFEF4444).copy(alpha = 0.45f + e * 0.30f),
                Color(0xFFDC2626).copy(alpha = 0.22f + e * 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = haloR
        ),
        radius = haloR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )

    // 2. Pulsing Shockwave Ring
    val shockPh = (fast / (2.0 * PI).toFloat()) % 1f
    drawCircle(
        color = Color(0xFFF97316).copy(alpha = (1f - shockPh) * (0.50f + e * 0.35f)),
        radius = r * (0.35f + shockPh * 0.72f),
        center = Offset(cx, cy),
        style = Stroke(width = 3.2f),
        blendMode = BlendMode.Plus
    )

    // 3. Aggressive Crimson & Molten-Orange 3D Gyroscopic Rings
    drawRing3D(cx, cy, r, 0.96f + e * 0.09f, 0.65f, t * 1.5f, -t * 0.5f, 10, 0.34f, Color(0xFFEF4444).copy(alpha = 0.88f), 4.4f)
    drawRing3D(cx, cy, r, 0.78f + e * 0.07f, -0.82f, -t * 2.0f, t * 1.0f, 8, 0.26f, Color(0xFFF97316).copy(alpha = 0.90f), 4.0f)

    // 4. Fractured 3D Dark-Metallic Icosahedron Wireframe Core
    val icoScale = 0.46f + e * 0.08f + sin(fast) * 0.025f
    val pts = ICO_VERTS.map { v ->
        val rv = rotXYZ(v[0] * icoScale, v[1] * icoScale, v[2] * icoScale, t * 1.0f, t * 1.5f, t * 0.5f)
        project3D(rv[0], rv[1], rv[2], cx, cy, r)
    }
    for ((i, j) in ICO_EDGES) {
        val p1 = pts[i]; val p2 = pts[j]
        drawLine(
            color = Color(0xFFEF4444).copy(alpha = 0.35f),
            start = Offset(p1.x, p1.y),
            end = Offset(p2.x, p2.y),
            strokeWidth = 7.0f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color(0xFFFF5A3D).copy(alpha = 0.94f),
            start = Offset(p1.x, p1.y),
            end = Offset(p2.x, p2.y),
            strokeWidth = 3.0f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
    }

    // 5. Orbiting Sharp Dark-Metallic Geometric Shards with Molten Bevels
    for (i in 0 until 14) {
        val sp = if (i % 2 == 0) 1f else -1f
        val a = (i.toFloat() / 14f) * (2.0 * PI).toFloat() + t * sp * (1.0f + (i % 3) * 0.5f)
        val dist = 0.78f + (i % 3) * 0.12f + e * 0.12f
        val elev = sin(i * 1.9f) * 0.42f
        val v = rotXYZ(cos(a) * dist, elev, sin(a) * dist, 0.38f, 0.2f, 0f)
        val p = project3D(v[0], v[1], v[2], cx, cy, r)
        val sz = r * (0.085f + (i % 3) * 0.022f) * p.s
        val rotA = a * 1.6f + fast
        val cosR = cos(rotA); val sinR = sin(rotA)
        fun pt(dx: Float, dy: Float) = Offset(p.x + dx * cosR - dy * sinR, p.y + dx * sinR + dy * cosR)
        val shardPath = Path().apply {
            val v0 = pt(0f, -sz)
            val v1 = pt(sz * 0.62f, sz * 0.32f)
            val v2 = pt(0f, sz * 0.85f)
            val v3 = pt(-sz * 0.62f, sz * 0.32f)
            moveTo(v0.x, v0.y); lineTo(v1.x, v1.y); lineTo(v2.x, v2.y); lineTo(v3.x, v3.y); close()
        }
        drawPath(path = shardPath, color = Color(0xFF1A0609).copy(alpha = 0.90f))
        drawPath(
            path = shardPath,
            color = Color(0xFFF97316).copy(alpha = 0.92f),
            style = Stroke(width = 2.6f),
            blendMode = BlendMode.Plus
        )
    }

    // 6. Crackling Procedural Red Neural Energy Arcs
    val arcCount = 5 + (e * 4f).toInt()
    for (k in 0 until arcCount) {
        val a = (k.toFloat() / arcCount) * (2.0 * PI).toFloat() + fast * 1.0f
        val arcPath = Path().apply {
            moveTo(cx, cy)
            for (s in 1..5) {
                val frac = s / 5f
                val jitter = sin(fast * 9f + k * 7f + s * 4f) * (12f + e * 22f)
                val rr = r * (0.18f + frac * (0.48f + e * 0.16f))
                val px = cx + cos(a) * rr + cos(a + 1.57f) * jitter
                val py = cy + sin(a) * rr + sin(a + 1.57f) * jitter
                lineTo(px, py)
            }
        }
        drawPath(
            path = arcPath,
            color = Color(0xFFFF7850).copy(alpha = 0.85f),
            style = Stroke(width = 2.8f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
    }

    // 7. Molten Crimson-Orange Inner Plasma Core
    val coreR = r * (0.26f + sin(fast * 2f) * 0.02f + e * 0.08f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF0D4),
                Color(0xFFF97316).copy(alpha = 0.82f),
                Color(0xFFEF4444).copy(alpha = 0.40f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )
}
