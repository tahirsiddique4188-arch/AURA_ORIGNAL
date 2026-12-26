package com.auraos.tahir.ui.components

import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AURA OS v19.8.7 — Flagship 60 FPS GPU Core Renderer (Zero Flat Balls / Zero Cartoon Lightning).
 *
 * 1. JARVIS : True 3D Holographic Particle Sphere (720 depth-sorted Fibonacci sphere particles
 *             in luminous electric cyan & warm arc-gold + delicate tilted 3D dotted orbital rings
 *             + voice-reactive 3D harmonic wave dispersion).
 * 2. ULTRON : Liquid Aurora Plasma Glass Orb (real Android 13+ AGSL RuntimeShader domain-warped
 *             fluid waves in crimson, electric violet & molten amber + Fresnel glass rim + smooth
 *             layered BlendMode.Screen fallback on Android 11-12).
 * 3. ARGUS  : Liquid Aurora Plasma Glass Orb in sapphire, electric cyan & luminous violet
 *             with subtle orbiting micro-star particles and ethereal sound-wave filaments.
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
        isSpeaking -> outputEnergy.coerceIn(0.28f, 1.0f)
        isListening -> inputEnergy.coerceIn(0.14f, 1.0f)
        isThinking -> 0.52f
        else -> 0.12f
    }

    val smoothEnergy by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = tween(durationMillis = 95),
        label = "flagship_core_energy"
    )

    val infinite = rememberInfiniteTransition(label = "aura_flagship_gpu_motion")
    val timeSec by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 62.83185f, // 20 * PI for seamless looping
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 48000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "core_time_sec"
    )
    val breath by infinite.animateFloat(
        initialValue = 0.975f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_breath"
    )

    // Precomputed 720-point Fibonacci 3D sphere for JARVIS (zero per-frame heap allocation)
    val jarvisDots = remember { buildFibonacciSpherePoints(720) }
    val ring1Dots = remember { buildOrbitalRingPoints(110, radius = 1.24f, tiltX = 0.52f, tiltZ = -0.34f) }
    val ring2Dots = remember { buildOrbitalRingPoints(96, radius = 1.38f, tiltX = -0.68f, tiltZ = 0.44f) }
    val sortedIndices = remember { IntArray(720) { it } }
    val projX = remember { FloatArray(720) }
    val projY = remember { FloatArray(720) }
    val projZ = remember { FloatArray(720) }
    val projScale = remember { FloatArray(720) }

    // Android 13+ (API 33+) AGSL RuntimeShader for Liquid Aurora Plasma Glass Orb
    val plasmaShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_AURORA_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val bgBrush = remember(cleanPersona) {
        when (cleanPersona) {
            "jarvis" -> Brush.verticalGradient(listOf(Color(0xFF040914), Color(0xFF061526), Color(0xFF030710)))
            "argus" -> Brush.verticalGradient(listOf(Color(0xFF050812), Color(0xFF081426), Color(0xFF04070E)))
            else -> Brush.verticalGradient(listOf(Color(0xFF06070B), Color(0xFF12060D), Color(0xFF05060A)))
        }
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
            val cy = size.height * 0.48f
            val baseR = min(size.width, size.height) * 0.34f

            when (cleanPersona) {
                "jarvis" -> drawJarvisHolographicParticleSphere(
                    cx = cx,
                    cy = cy,
                    radius = baseR * breath * (1f + smoothEnergy * 0.08f),
                    time = timeSec,
                    energy = smoothEnergy,
                    isSpeaking = isSpeaking,
                    isThinking = isThinking,
                    dots = jarvisDots,
                    ring1 = ring1Dots,
                    ring2 = ring2Dots,
                    sortedIndices = sortedIndices,
                    projX = projX,
                    projY = projY,
                    projZ = projZ,
                    projScale = projScale
                )

                "argus" -> drawLiquidAuroraPlasmaOrb(
                    cx = cx,
                    cy = cy,
                    radius = baseR * breath * (1f + smoothEnergy * 0.07f),
                    time = timeSec,
                    energy = smoothEnergy,
                    isSpeaking = isSpeaking,
                    shader = plasmaShader,
                    colA = floatArrayOf(0.08f, 0.88f, 0.98f), // Electric Cyan
                    colB = floatArrayOf(0.24f, 0.44f, 0.98f), // Deep Sapphire
                    colC = floatArrayOf(0.62f, 0.34f, 0.98f), // Luminous Violet
                    accentColor = Color(0xFF22D3EE),
                    secondaryColor = Color(0xFF8B5CF6)
                )

                else -> drawLiquidAuroraPlasmaOrb(
                    cx = cx,
                    cy = cy,
                    radius = baseR * breath * (1f + smoothEnergy * 0.09f),
                    time = timeSec,
                    energy = smoothEnergy,
                    isSpeaking = isSpeaking,
                    shader = plasmaShader,
                    colA = floatArrayOf(1.00f, 0.16f, 0.36f), // Molten Crimson
                    colB = floatArrayOf(0.58f, 0.18f, 0.96f), // Electric Violet
                    colC = floatArrayOf(1.00f, 0.54f, 0.18f), // Arc Amber
                    accentColor = Color(0xFFFF2A5F),
                    secondaryColor = Color(0xFFA855F7)
                )
            }
        }
    }
}

private data class Vec3Dot(
    val x: Float,
    val y: Float,
    val z: Float,
    val isGold: Boolean,
    val phase: Float
)

private fun buildFibonacciSpherePoints(count: Int): Array<Vec3Dot> {
    val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
    return Array(count) { i ->
        val t = (i + 0.5f) / count.toFloat()
        val y = 1f - 2f * t
        val r = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = goldenAngle * i
        val x = cos(theta) * r
        val z = sin(theta) * r
        val isGold = (i % 5 == 0) || (i % 13 == 0)
        Vec3Dot(x, y, z, isGold, (i * 0.17f) % 6.283f)
    }
}

private fun buildOrbitalRingPoints(count: Int, radius: Float, tiltX: Float, tiltZ: Float): Array<Vec3Dot> {
    val cx = cos(tiltX)
    val sx = sin(tiltX)
    val cz = cos(tiltZ)
    val sz = sin(tiltZ)
    return Array(count) { i ->
        val a = (i.toFloat() / count.toFloat()) * (2f * PI.toFloat())
        val rx = cos(a) * radius
        val rz = sin(a) * radius
        val ry = 0f
        // Rotate X then Z
        val y1 = ry * cx - rz * sx
        val z1 = ry * sx + rz * cx
        val x2 = rx * cz - y1 * sz
        val y2 = rx * sz + y1 * cz
        Vec3Dot(x2, y2, z1, i % 3 == 0, a)
    }
}

private fun DrawScope.drawJarvisHolographicParticleSphere(
    cx: Float,
    cy: Float,
    radius: Float,
    time: Float,
    energy: Float,
    isSpeaking: Boolean,
    isThinking: Boolean,
    dots: Array<Vec3Dot>,
    ring1: Array<Vec3Dot>,
    ring2: Array<Vec3Dot>,
    sortedIndices: IntArray,
    projX: FloatArray,
    projY: FloatArray,
    projZ: FloatArray,
    projScale: FloatArray
) {
    val cyan = Color(0xFF22D3EE)
    val skyGlow = Color(0xFF38BDF8)
    val gold = Color(0xFFFBBF24)

    // Subtle deep ambient aura behind particles (no solid ball!)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cyan.copy(alpha = 0.16f + energy * 0.12f),
                Color(0xFF0EA5E9).copy(alpha = 0.06f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = radius * 1.75f
        ),
        radius = radius * 1.75f,
        center = Offset(cx, cy)
    )

    // Ultra-thin outer telemetry halo circle
    drawCircle(
        color = cyan.copy(alpha = 0.14f + energy * 0.08f),
        radius = radius * 1.24f,
        center = Offset(cx, cy),
        style = Stroke(width = 1.1f)
    )

    val yaw = time * (if (isThinking) 0.55f else 0.28f)
    val pitch = 0.34f + sin(time * 0.22f) * 0.14f
    val cosY = cos(yaw)
    val sinY = sin(yaw)
    val cosP = cos(pitch)
    val sinP = sin(pitch)
    val focal = 3.2f

    // Draw subtle 3D dotted orbital rings first
    fun drawRing(ring: Array<Vec3Dot>, speedMul: Float, ringColor: Color) {
        val rYaw = time * speedMul
        val rc = cos(rYaw)
        val rs = sin(rYaw)
        for (p in ring) {
            val rx = p.x * rc - p.z * rs
            val rz = p.x * rs + p.z * rc
            val ry = p.y
            val depth = (focal / (focal - rz)).coerceIn(0.4f, 1.8f)
            val sx = cx + rx * radius * depth * 0.85f
            val sy = cy + ry * radius * depth * 0.85f
            val alpha = ((rz + 1.4f) / 2.8f).coerceIn(0.08f, 0.52f)
            drawCircle(
                color = ringColor.copy(alpha = alpha),
                radius = (1.15f + depth * 0.55f),
                center = Offset(sx, sy)
            )
        }
    }
    drawRing(ring1, -0.22f, gold)
    drawRing(ring2, 0.16f, skyGlow)

    // Project all 720 Fibonacci sphere particles
    val waveFreq = if (isSpeaking) 5.5f else 3.2f
    val waveAmp = if (isSpeaking) 0.05f + energy * 0.11f else 0.015f + energy * 0.04f

    for (i in dots.indices) {
        val d = dots[i]
        val wave = sin(d.y * waveFreq + time * (2.6f + energy * 3.5f) + d.phase) * waveAmp
        val rMul = 1f + wave
        val px = d.x * rMul
        val py = d.y * rMul
        val pz = d.z * rMul

        // Rotate Y then X
        val x1 = px * cosY - pz * sinY
        val z1 = px * sinY + pz * cosY
        val y2 = py * cosP - z1 * sinP
        val z2 = py * sinP + z1 * cosP

        val persp = focal / (focal - z2)
        projX[i] = cx + x1 * radius * persp * 0.86f
        projY[i] = cy + y2 * radius * persp * 0.86f
        projZ[i] = z2
        projScale[i] = persp
        sortedIndices[i] = i
    }

    // Fast insertion/shell-style sort isn't needed every frame if we bucket back vs front;
    // draw back hemisphere first, then front hemisphere for clean 3D depth with zero GC!
    for (pass in 0..1) {
        val drawFront = (pass == 1)
        for (i in dots.indices) {
            val z = projZ[i]
            if (drawFront && z < 0f) continue
            if (!drawFront && z >= 0f) continue

            val d = dots[i]
            val normZ = ((z + 1.15f) / 2.3f).coerceIn(0f, 1f)
            val dotR = (1.1f + normZ.pow(1.4f) * 2.55f) * (1f + energy * 0.22f)
            val alpha = (0.14f + normZ.pow(1.6f) * 0.84f).coerceIn(0.10f, 0.98f)
            val baseColor = if (d.isGold) gold else cyan
            val pos = Offset(projX[i], projY[i])

            if (drawFront && normZ > 0.72f) {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.26f),
                    radius = dotR * 2.5f,
                    center = pos,
                    blendMode = BlendMode.Screen
                )
            }
            drawCircle(
                color = baseColor.copy(alpha = alpha),
                radius = dotR,
                center = pos
            )
            if (drawFront && normZ > 0.86f) {
                drawCircle(
                    color = Color.White.copy(alpha = alpha * 0.65f),
                    radius = dotR * 0.42f,
                    center = pos
                )
            }
        }
    }
}

private fun DrawScope.drawLiquidAuroraPlasmaOrb(
    cx: Float,
    cy: Float,
    radius: Float,
    time: Float,
    energy: Float,
    isSpeaking: Boolean,
    shader: RuntimeShader?,
    colA: FloatArray,
    colB: FloatArray,
    colC: FloatArray,
    accentColor: Color,
    secondaryColor: Color
) {
    // Soft ambient outer bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.24f + energy * 0.14f),
                secondaryColor.copy(alpha = 0.10f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = radius * 1.85f
        ),
        radius = radius * 1.85f,
        center = Offset(cx, cy)
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
        val boxSize = radius * 2.24f
        val left = cx - boxSize * 0.5f
        val top = cy - boxSize * 0.5f
        shader.setFloatUniform("iResolution", boxSize, boxSize)
        shader.setFloatUniform("iOffset", left, top)
        shader.setFloatUniform("iTime", time)
        shader.setFloatUniform("iEnergy", energy)
        shader.setFloatUniform("iColA", colA[0], colA[1], colA[2])
        shader.setFloatUniform("iColB", colB[0], colB[1], colB[2])
        shader.setFloatUniform("iColC", colC[0], colC[1], colC[2])
        drawRect(
            brush = ShaderBrush(shader),
            topLeft = Offset(left, top),
            size = Size(boxSize, boxSize)
        )
    } else {
        // Silky layered glass + fluid plasma fallback for Android 11-12
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A1024),
                    secondaryColor.copy(alpha = 0.42f),
                    accentColor.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.85f)
                ),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
        for (k in 0..3) {
            val angle = time * (0.7f + k * 0.25f) + k * 1.57f
            val ox = cx + cos(angle) * radius * 0.34f
            val oy = cy + sin(angle * 1.2f) * radius * 0.30f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (k % 2 == 0) accentColor else secondaryColor).copy(alpha = 0.58f),
                        Color.Transparent
                    ),
                    center = Offset(ox, oy),
                    radius = radius * 0.72f
                ),
                radius = radius * 0.72f,
                center = Offset(ox, oy),
                blendMode = BlendMode.Screen
            )
        }
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.75f),
                    accentColor.copy(alpha = 0.70f),
                    secondaryColor.copy(alpha = 0.70f),
                    Color.White.copy(alpha = 0.75f)
                ),
                center = Offset(cx, cy)
            ),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 3.2f)
        )
    }

    // Subtle ethereal horizontal voice filament below the glass orb
    val waveY = cy + radius * 1.28f
    val waveAmp = (if (isSpeaking) 14f + energy * 24f else 5f + energy * 10f)
    for (layer in 0..1) {
        val path = Path()
        val steps = 48
        val span = size.width * 0.86f
        val startX = (size.width - span) * 0.5f
        for (i in 0..steps) {
            val u = i.toFloat() / steps.toFloat()
            val env = sin(u * PI.toFloat()).pow(2f)
            val y = waveY + sin(u * 10f + time * (2.2f + layer * 0.9f) + layer * 1.4f) * waveAmp * env
            val x = startX + u * span
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    (if (layer == 0) accentColor else secondaryColor).copy(alpha = 0.36f + energy * 0.28f),
                    Color.Transparent
                )
            ),
            style = Stroke(width = if (layer == 0) 2.2f else 1.4f, cap = StrokeCap.Round)
        )
    }
}

private const val LIQUID_AURORA_AGSL = """
uniform float2 iResolution;
uniform float2 iOffset;
uniform float iTime;
uniform float iEnergy;
uniform float3 iColA;
uniform float3 iColB;
uniform float3 iColC;

half4 main(float2 fragCoord) {
    float2 local = fragCoord - iOffset;
    float2 uv = (local - 0.5 * iResolution) / (0.44 * min(iResolution.x, iResolution.y));
    float dist = length(uv);
    if (dist > 1.16) {
        return half4(0.0);
    }

    // Spherical normal & Fresnel glass rim
    float z = sqrt(max(0.0, 1.0 - min(dist * dist, 1.0)));
    float fresnel = pow(1.0 - z, 2.6);

    // Smooth silky flowing aurora plasma ribbons inside the glass sphere
    float t = iTime * (0.95 + iEnergy * 0.65);
    float2 p = uv * (1.55 - z * 0.35);
    float w1 = sin(p.x * 2.4 + t + sin(p.y * 2.2 - t * 0.7));
    float w2 = cos(p.y * 2.8 - t * 0.85 + cos(p.x * 2.1 + t * 0.6));
    float w3 = sin((p.x + p.y) * 3.1 - t * 1.15);

    float ribbonA = exp(-abs(p.y * 1.15 - 0.36 * w1) * (3.2 - iEnergy * 0.8));
    float ribbonB = exp(-abs(p.y * 1.10 + 0.34 * w2) * (3.0 - iEnergy * 0.7));
    float silkGlow = 0.5 + 0.5 * sin(w1 * 1.8 + w2 * 1.5 + w3);

    float3 interior = float3(0.04, 0.06, 0.14);
    interior += iColB * (0.42 + 0.28 * silkGlow);
    interior += iColA * ribbonA * (0.85 + 0.35 * iEnergy);
    interior += iColC * ribbonB * (0.78 + 0.30 * iEnergy);

    // Specular highlight & translucent glass rim
    float spec = pow(max(0.0, 1.0 - length(uv - float2(-0.34, -0.36))), 4.0) * 0.55;
    float3 rimCol = mix(iColA, iColC, 0.5 + 0.5 * sin(atan(uv.y, uv.x) * 2.0 + t));
    interior += rimCol * fresnel * 0.95 + float3(0.85, 0.93, 1.0) * (fresnel * 0.45 + spec);

    // Smooth anti-aliased sphere mask + subtle outer halo
    float sphereMask = smoothstep(1.01, 0.965, dist);
    float outerHalo = exp(-max(0.0, dist - 0.96) * 7.5) * (0.34 + iEnergy * 0.18);
    float alpha = clamp(sphereMask + outerHalo * (1.0 - sphereMask), 0.0, 1.0);
    float3 finalCol = mix(rimCol, interior, sphereMask);
    return half4(finalCol * alpha, alpha);
}
"""
