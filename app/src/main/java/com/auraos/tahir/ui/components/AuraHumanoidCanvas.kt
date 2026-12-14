package com.auraos.tahir.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.LiveConnectionState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private data class HoloVertex3D(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val group: Int // 0=face, 1=neck/shoulder, 2=hair/aura, 3=jaw/lip, 4=eye
)

/**
 * AURA OS v12.2 — 100% Pure-Code Real-Time 3D Point-Cloud & Wireframe Humanoid Engine.
 * ZERO static images (no PNG/WebP). Every vertex is computed mathematically in 3D (x, y, z)
 * with live perspective camera projection, real 3D head rotation/breathing, blinking glowing eyes,
 * audio-reactive 3D moving lips/jaw, pulsing neural neck veins, and 3D particle hair physics.
 */
@Composable
fun AuraHumanoidCanvas(
    persona: AuraSquadPersona,
    connectionState: LiveConnectionState,
    inputEnergy: Float,
    outputEnergy: Float,
    isMuted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFemale = persona.gender.equals("Female", ignoreCase = true)
    val isUltron = persona.id == "ultron"
    val isSpeaking = connectionState == LiveConnectionState.LIVE_SPEAKING
    val isListening = connectionState == LiveConnectionState.LIVE_LISTENING && !isMuted
    val isThinking = connectionState == LiveConnectionState.LIVE_THINKING

    val rawEnergy = when {
        isSpeaking -> (0.28f + outputEnergy * 1.20f).coerceIn(0f, 1.35f)
        isListening -> (0.14f + inputEnergy * 0.90f).coerceIn(0f, 1.0f)
        isThinking -> 0.42f
        else -> 0.08f
    }
    val energy by animateFloatAsState(
        targetValue = rawEnergy,
        animationSpec = tween(75),
        label = "holo3DEnergy"
    )

    val inf = rememberInfiniteTransition(label = "holo3DClock")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "holo3DPhase"
    )
    val yawOsc by inf.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(5600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "holo3DYaw"
    )
    val breath by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "holo3DBreath"
    )
    val blinkCycle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3700, easing = LinearEasing), RepeatMode.Restart),
        label = "holo3DBlink"
    )

    // Natural sharp eyelid blink curve (open most of the time, crisp blink near 0.92..0.97)
    val eyeOpen = when {
        blinkCycle in 0.91f..0.94f -> 1f - ((blinkCycle - 0.91f) / 0.03f)
        blinkCycle in 0.94f..0.97f -> (blinkCycle - 0.94f) / 0.03f
        else -> 1f
    }.coerceIn(0.06f, 1f)

    val (rimColor, coreColor, veinColor) = when (persona.id) {
        "aura_prime" -> Triple(Color(0xFF60A5FA), Color(0xFF93C5FD), Color(0xFF818CF8))
        "nova" -> Triple(Color(0xFF2DD4BF), Color(0xFF5EEAD4), Color(0xFF38BDF8))
        "lyra" -> Triple(Color(0xFFFB7185), Color(0xFFFDA4AF), Color(0xFFF472B6))
        "apex" -> Triple(Color(0xFF38BDF8), Color(0xFF7DD3FC), Color(0xFFF59E0B))
        "vex" -> Triple(Color(0xFFC084FC), Color(0xFFE9D5FF), Color(0xFF9333EA))
        "shadow" -> Triple(Color(0xFF10B981), Color(0xFF6EE7B7), Color(0xFF047857))
        else -> Triple(Color(0xFFEF4444), Color(0xFFFCA5A5), Color(0xFFCBD5E1)) // ULTRON
    }

    // Procedurally generate anatomical 3D point cloud (~720 real 3D vertices)
    val meshPoints = remember(persona.id) {
        val pts = ArrayList<HoloVertex3D>(760)
        val rng = Random(persona.id.hashCode() + 90210)

        // 1. 3D Sculpted Anatomical Head & Face Surface (latitude/longitude grid)
        val latSteps = 22
        val lonSteps = 26
        for (i in 0..latSteps) {
            val v = i.toFloat() / latSteps // 0 = top of skull, 1 = bottom of chin
            val theta = v * PI.toFloat()
            val sinT = sin(theta)
            val cosT = cos(theta)
            for (j in 0 until lonSteps) {
                val u = j.toFloat() / lonSteps
                val phi = (u - 0.5f) * PI.toFloat() * 1.15f // front hemisphere + cheeks/ears
                val sinP = sin(phi)
                val cosP = cos(phi)
                if (cosP < -0.15f) continue

                // Cranium + tapered jawline/chin sculpting
                val jawTaper = if (v > 0.58f) {
                    val t = (v - 0.58f) / 0.42f
                    if (isFemale) 1f - t * 0.44f else 1f - t * 0.30f
                } else 1f
                val headWidth = (if (isFemale) 0.44f else 0.49f) * jawTaper
                val headHeight = 0.62f
                val headDepth = 0.46f

                var x = sinT * sinP * headWidth
                var y = -0.34f - cosT * headHeight * 0.55f
                var z = sinT * cosP * headDepth

                // Sculpted Nose Bridge & Tip
                val noseGauss = exp(-((x * x) / 0.0045f + ((y + 0.32f) * (y + 0.32f)) / 0.014f))
                z += noseGauss * 0.095f

                // Sculpted Brow Ridge & Eye Sockets
                val browGauss = exp(-(((y + 0.43f) * (y + 0.43f)) / 0.0035f)) * exp(-(x * x) / 0.06f)
                z += browGauss * (if (isFemale) 0.028f else 0.052f)
                val eyeSocketL = exp(-(((x + 0.14f) * (x + 0.14f)) / 0.006f + ((y + 0.38f) * (y + 0.38f)) / 0.004f))
                val eyeSocketR = exp(-(((x - 0.14f) * (x - 0.14f)) / 0.006f + ((y + 0.38f) * (y + 0.38f)) / 0.004f))
                z -= (eyeSocketL + eyeSocketR) * 0.048f

                // Cheekbone Contour
                val cheekL = exp(-(((x + 0.21f) * (x + 0.21f)) / 0.012f + ((y + 0.27f) * (y + 0.27f)) / 0.010f))
                val cheekR = exp(-(((x - 0.21f) * (x - 0.21f)) / 0.012f + ((y + 0.27f) * (y + 0.27f)) / 0.010f))
                z += (cheekL + cheekR) * 0.036f

                val isJawZone = y > -0.20f && abs(x) < 0.20f && z > 0.15f
                pts.add(
                    HoloVertex3D(
                        x = x,
                        y = y,
                        z = z,
                        radius = if (isJawZone) 2.2f else 1.75f + (z * 1.4f).coerceAtLeast(0f),
                        group = if (isJawZone) 3 else 0
                    )
                )
            }
        }

        // 2. Sculpted 3D Neck & Broad/Graceful Shoulders
        val neckRows = 7
        for (r in 0 until neckRows) {
            val t = r.toFloat() / (neckRows - 1)
            val ny = 0.02f + t * 0.28f
            val nRad = (if (isFemale) 0.16f else 0.21f) * (1f + t * 0.24f)
            for (k in 0 until 14) {
                val a = ((k.toFloat() / 13f) - 0.5f) * PI.toFloat() * 1.05f
                pts.add(
                    HoloVertex3D(
                        x = sin(a) * nRad,
                        y = ny,
                        z = cos(a) * nRad * 0.85f,
                        radius = 1.85f,
                        group = 1
                    )
                )
            }
        }

        val shoulderCols = 24
        val shoulderRows = 7
        for (sr in 0 until shoulderRows) {
            val tr = sr.toFloat() / (shoulderRows - 1)
            for (sc in 0 until shoulderCols) {
                val tc = (sc.toFloat() / (shoulderCols - 1)) * 2f - 1f // -1..1
                val span = if (isFemale) 0.72f else 0.90f
                val sx = tc * span * (0.86f + tr * 0.18f)
                val curveDrop = abs(tc) * abs(tc) * 0.20f
                val sy = 0.29f + tr * 0.42f + curveDrop
                val sz = (1f - abs(tc) * 0.72f) * 0.28f - tr * 0.05f
                pts.add(HoloVertex3D(sx, sy, sz, 1.95f, 1))
            }
        }

        // 3. Flowing 3D Particle Hair (Female) or Cybernetic Halo Aura (Male)
        val auraCount = if (isFemale) 140 else 70
        for (h in 0 until auraCount) {
            if (isFemale) {
                val side = if (h % 2 == 0) 1f else -1f
                val strandT = rng.nextFloat()
                val baseX = side * (0.34f + strandT * 0.34f + rng.nextFloat() * 0.12f)
                val baseY = -0.68f + strandT * 1.15f
                val baseZ = -0.10f + (rng.nextFloat() - 0.5f) * 0.36f
                pts.add(HoloVertex3D(baseX, baseY, baseZ, 1.5f + rng.nextFloat() * 1.4f, 2))
            } else {
                val ang = rng.nextFloat() * 2f * PI.toFloat()
                val rad = 0.62f + rng.nextFloat() * 0.42f
                val py = -0.75f + rng.nextFloat() * 1.55f
                pts.add(HoloVertex3D(cos(ang) * rad, py, sin(ang) * rad * 0.55f, 1.4f + rng.nextFloat() * 1.4f, 2))
            }
        }
        pts
    }

    val frameShape = RoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .shadow(
                elevation = if (isSpeaking) 22.dp else 14.dp,
                shape = frameShape,
                ambientColor = rimColor.copy(alpha = 0.40f),
                spotColor = rimColor.copy(alpha = 0.55f)
            )
            .clip(frameShape)
            .background(Color(0xFF050A18))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.49f
            val scale = minOf(w, h) * 0.50f

            // 1. Deep Obsidian Studio Space + Pulsing Core Halo
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        rimColor.copy(alpha = 0.22f + energy * 0.20f),
                        Color(0xFF0A142C),
                        Color(0xFF030712)
                    ),
                    center = Offset(cx, cy - h * 0.05f),
                    radius = w * 0.68f
                )
            )

            // 3D Camera Angles (live head turning, breathing nod, listening lean)
            val rotY = yawOsc * (0.24f + if (isSpeaking) energy * 0.10f else 0f)
            val rotX = (breath - 0.5f) * 0.11f + if (isListening) -0.05f else 0f
            val cosY = cos(rotY); val sinY = sin(rotY)
            val cosX = cos(rotX); val sinX = sin(rotX)
            val breathOffsetY = (breath - 0.5f) * -0.045f

            fun project(vx: Float, vy: Float, vz: Float): Triple<Float, Float, Float> {
                val y0 = vy + breathOffsetY
                val x1 = vx * cosY + vz * sinY
                val z1 = -vx * sinY + vz * cosY
                val y2 = y0 * cosX - z1 * sinX
                val z2 = y0 * sinX + z1 * cosX
                val fov = 2.65f / (2.65f - z2)
                return Triple(cx + x1 * scale * fov, cy + y2 * scale * fov, z2)
            }

            // 2. Holographic Orbiting Base Ring
            val ringY = h * 0.84f
            drawOval(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, rimColor.copy(alpha = 0.45f + energy * 0.35f), Color.Transparent)
                ),
                topLeft = Offset(cx - w * 0.36f, ringY - 10f),
                size = androidx.compose.ui.geometry.Size(w * 0.72f, 20f),
                style = Stroke(width = 2.2f)
            )

            // 3. Real-Time 3D Projected Point-Cloud Surface
            val jawDrop = if (isSpeaking) (0.015f + energy * 0.055f) * ((sin(phase * 6.5f) + 1f) * 0.5f) else 0f
            meshPoints.forEachIndexed { idx, p ->
                var px = p.x
                var py = p.y
                var pz = p.z

                when (p.group) {
                    2 -> {
                        // Flowing 3D hair & stardust physics
                        px += sin(phase * 1.4f + idx * 0.31f) * (0.025f + energy * 0.03f)
                        py += cos(phase * 1.1f + idx * 0.27f) * 0.022f
                    }
                    3 -> {
                        // Audio-reactive 3D moving jaw/mouth region
                        py += jawDrop
                        pz += jawDrop * 0.45f
                    }
                }

                val (sx, sy, depth) = project(px, py, pz)
                val depthAlpha = ((depth + 0.65f) / 1.25f).coerceIn(0.14f, 1.0f)
                val col = when (p.group) {
                    1 -> veinColor.copy(alpha = depthAlpha * (0.48f + energy * 0.32f))
                    2 -> coreColor.copy(alpha = depthAlpha * (0.38f + energy * 0.38f))
                    3 -> coreColor.copy(alpha = depthAlpha * (0.72f + energy * 0.28f))
                    else -> rimColor.copy(alpha = depthAlpha * (0.58f + energy * 0.34f))
                }
                drawCircle(
                    color = col,
                    radius = p.radius * (0.78f + depthAlpha * 0.42f),
                    center = Offset(sx, sy)
                )
            }

            // 4. Pulsing 3D Neural Energy Veins along Neck & Collarbone
            for (side in listOf(-1f, 1f)) {
                val veinPath = Path()
                val ptsVein = listOf(
                    project(side * 0.08f, 0.04f, 0.17f),
                    project(side * 0.14f, 0.22f, 0.20f),
                    project(side * 0.34f, 0.36f, 0.21f),
                    project(side * 0.62f, 0.48f, 0.12f)
                )
                veinPath.moveTo(ptsVein[0].first, ptsVein[0].second)
                for (k in 1 until ptsVein.size) {
                    veinPath.lineTo(ptsVein[k].first, ptsVein[k].second)
                }
                val pulse = 0.45f + 0.55f * ((sin(phase * 2.8f + side) + 1f) * 0.5f)
                drawPath(
                    path = veinPath,
                    color = veinColor.copy(alpha = (0.35f + energy * 0.50f) * pulse),
                    style = Stroke(width = 2.6f + energy * 1.4f, cap = StrokeCap.Round)
                )
            }

            // 5. Real-Time 3D Glowing Blinking Eyes (with iris tracking & Ultron crimson optics)
            val gazeX = sin(phase * 0.7f) * 0.018f
            for (side in listOf(-1f, 1f)) {
                val (ex, ey, _) = project(side * 0.145f, -0.37f, 0.42f)
                val eyeW = if (isFemale) 14.5f else 15.5f
                val eyeH = (if (isFemale) 8.5f else 6.8f) * eyeOpen
                val eyeGlow = if (isUltron) Color(0xFFFF2E4D) else coreColor

                // Outer holographic ocular bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(eyeGlow.copy(alpha = 0.70f * eyeOpen), Color.Transparent),
                        center = Offset(ex, ey),
                        radius = eyeW * 1.45f
                    ),
                    radius = eyeW * 1.45f,
                    center = Offset(ex, ey)
                )
                // Sculpted eye almond contour
                val eyePath = Path().apply {
                    moveTo(ex - eyeW, ey)
                    quadraticBezierTo(ex, ey - eyeH * 1.35f, ex + eyeW, ey)
                    quadraticBezierTo(ex, ey + eyeH * 1.15f, ex - eyeW, ey)
                    close()
                }
                drawPath(eyePath, color = eyeGlow.copy(alpha = 0.88f))
                if (eyeOpen > 0.25f) {
                    // Glowing Iris & Pupil Core
                    drawCircle(
                        color = Color.White.copy(alpha = 0.95f),
                        radius = (3.4f * eyeOpen).coerceAtLeast(1.2f),
                        center = Offset(ex + gazeX * scale, ey)
                    )
                }
            }

            // 6. Real-Time 3D Audio-Reactive Holographic Lips & Voice-Wave Core
            val (mx, my, _) = project(0f, -0.17f + jawDrop * 0.55f, 0.44f)
            val mouthHalfW = 16f + energy * 7f
            val mouthOpenH = if (isSpeaking) (3.5f + energy * 11f * ((sin(phase * 7.2f) + 1f) * 0.5f)) else 1.8f
            val upperLip = Path().apply {
                moveTo(mx - mouthHalfW, my)
                quadraticBezierTo(mx, my - mouthOpenH * 0.75f - 2f, mx + mouthHalfW, my)
            }
            val lowerLip = Path().apply {
                moveTo(mx - mouthHalfW, my)
                quadraticBezierTo(mx, my + mouthOpenH * 1.15f + 2f, mx + mouthHalfW, my)
            }
            if (isSpeaking && mouthOpenH > 3f) {
                drawOval(
                    color = coreColor.copy(alpha = 0.42f + energy * 0.40f),
                    topLeft = Offset(mx - mouthHalfW * 0.75f, my - mouthOpenH * 0.5f),
                    size = androidx.compose.ui.geometry.Size(mouthHalfW * 1.5f, mouthOpenH * 1.2f)
                )
            }
            drawPath(upperLip, color = Color.White.copy(alpha = 0.90f), style = Stroke(2.4f, cap = StrokeCap.Round))
            drawPath(lowerLip, color = rimColor.copy(alpha = 0.90f), style = Stroke(2.2f, cap = StrokeCap.Round))

            // 7. Audio-Reactive Chest Core Equalizer Wave
            val (coreX, coreY, _) = project(0f, 0.50f, 0.26f)
            val bars = 13
            val barSpan = 74f
            for (b in 0 until bars) {
                val n = (b - (bars - 1) / 2f) / ((bars - 1) / 2f)
                val env = (1f - n * n).coerceAtLeast(0.2f)
                val wv = 0.35f + 0.65f * ((sin(phase * 4.2f + b * 0.65f) + 1f) * 0.5f)
                val bh = (3f + energy * 18f * env * wv).coerceAtMost(22f)
                val bx = coreX - barSpan * 0.5f + b * (barSpan / (bars - 1))
                drawLine(
                    color = if (isSpeaking) Color.White.copy(alpha = 0.90f) else rimColor.copy(alpha = 0.62f),
                    start = Offset(bx, coreY - bh * 0.5f),
                    end = Offset(bx, coreY + bh * 0.5f),
                    strokeWidth = 2.8f,
                    cap = StrokeCap.Round
                )
            }

            // 8. Outer Holographic Frame Border
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(
                        rimColor.copy(alpha = 0.55f + energy * 0.35f),
                        veinColor.copy(alpha = 0.40f + energy * 0.40f),
                        rimColor.copy(alpha = 0.55f + energy * 0.35f)
                    )
                ),
                cornerRadius = CornerRadius(34.dp.toPx(), 34.dp.toPx()),
                style = Stroke(width = if (isSpeaking) 4.0f else 2.5f)
            )
        }

        val stateTag = when {
            isSpeaking -> "SPEAKING"
            isThinking -> "THINKING"
            isListening -> "LIVE 3D"
            else -> "3D MESH"
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xCC060C1E),
            border = BorderStroke(1.dp, rimColor.copy(alpha = 0.55f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        ) {
            Text(
                text = "${persona.name} · $stateTag",
                color = Color(0xFFF1F5F9),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
            )
        }
    }
}
