package com.auraos.tahir.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AURA OS v9.2 — 12 Soft-Color 3D Voice Orb Renderer.
 * Renders all 12 distinct 3D-shaded Soft-Color orbs with live voice-amplitude reactivity:
 *  1. aurora_glass   — Aurora Glass (Original default)
 *  2. liquid_pearl   — Liquid Pearl
 *  3. solar_halo     — Solar Halo
 *  4. crystal_prism  — Crystal Prism
 *  5. neural_swarm   — Neural Swarm
 *  6. pulse_reactor  — Pulse Reactor (Original upgraded with 3D gyroscope rings)
 *  7. lotus_bloom    — Lotus Bloom
 *  8. quantum_wave   — Quantum Wave
 *  9. nebula_core    — Nebula Core
 * 10. porcelain_ring — Porcelain Ring
 * 11. liquid_core    — Liquid Core (Original classic)
 * 12. particle_swarm — Particle Swarm (Original classic)
 */
@Composable
fun AuraVoiceOrbCanvas(
    orbStyle: String,
    connectionState: LiveConnectionState,
    inputEnergy: Float,
    outputEnergy: Float,
    isMuted: Boolean,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false
) {
    val isLive = isPreview ||
        connectionState == LiveConnectionState.LIVE_LISTENING ||
        connectionState == LiveConnectionState.LIVE_THINKING ||
        connectionState == LiveConnectionState.LIVE_SPEAKING ||
        connectionState == LiveConnectionState.CONNECTING
    val isSpeaking = !isPreview && connectionState == LiveConnectionState.LIVE_SPEAKING
    val isThinking = !isPreview && connectionState == LiveConnectionState.LIVE_THINKING
    val isError = !isPreview && connectionState == LiveConnectionState.ERROR

    val transition = rememberInfiniteTransition(label = "aura_orb_${orbStyle}")

    val primaryRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    isPreview -> 9000
                    isThinking -> 2400
                    isSpeaking -> 4000
                    isLive -> 6800
                    else -> 14000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot1"
    )
    val counterRotation by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    isPreview -> 12000
                    isSpeaking -> 5400
                    isLive -> 8600
                    else -> 18000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot2"
    )
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isSpeaking) 1400 else if (isPreview) 3200 else 2600,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave"
    )
    val breath by transition.animateFloat(
        initialValue = 0.968f,
        targetValue = 1.032f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isLive && !isPreview) 1500 else 3000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val activeEnergy = when {
        isPreview -> 0.28f
        !isLive -> 0f
        isSpeaking -> outputEnergy
        isThinking -> 0.45f
        isMuted -> 0f
        else -> inputEnergy
    }
    val smoothEnergy by animateFloatAsState(
        targetValue = activeEnergy.coerceIn(0f, 1f),
        animationSpec = tween(90),
        label = "smooth_energy"
    )

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = size.minDimension * if (isPreview) 0.33f else 0.295f
        val scale = (size.minDimension / 276f).coerceIn(0.24f, 1.5f)
        val r = baseR * breath + (smoothEnergy * 16f * scale)

        when (orbStyle) {
            "silk_wave" -> drawEtherealSilkWaveOrb(cx, cy, r, wavePhase, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "liquid_pearl" -> drawLiquidPearlOrb(cx, cy, r, scale, wavePhase, primaryRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "solar_halo" -> drawSolarHaloOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "crystal_prism" -> drawCrystalPrismOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "neural_swarm" -> drawNeuralSwarmOrb(cx, cy, r, scale, wavePhase, primaryRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "pulse_reactor" -> drawPulseReactorOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "lotus_bloom" -> drawLotusBloomOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "quantum_wave" -> drawQuantumWaveOrb(cx, cy, r, scale, wavePhase, primaryRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "nebula_core" -> drawNebulaCoreOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "porcelain_ring" -> drawPorcelainRingOrb(cx, cy, r, scale, wavePhase, primaryRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy)
            "liquid_core" -> drawAuroraGlassBaseOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, variant = "liquid_core")
            "particle_swarm" -> drawAuroraGlassBaseOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, variant = "particle_swarm")
            "jarvis_particle" -> drawParticleMatrixSphereOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, persona = "jarvis")
            "ultron_particle" -> drawParticleMatrixSphereOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, persona = "ultron")
            "argus_particle" -> drawParticleMatrixSphereOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, persona = "argus")
            else -> drawAuroraGlassBaseOrb(cx, cy, r, scale, wavePhase, primaryRotation, counterRotation, isLive, isSpeaking, isThinking, isError, smoothEnergy, variant = "aurora_glass")
        }
    }
}

/**
 * Compact live animated preview used in Settings Orb Gallery cards.
 */
@Composable
fun AuraVoiceOrbPreview(
    orbStyle: String,
    modifier: Modifier = Modifier
) {
    AuraVoiceOrbCanvas(
        orbStyle = orbStyle,
        connectionState = LiveConnectionState.LIVE_LISTENING,
        inputEnergy = 0.25f,
        outputEnergy = 0.25f,
        isMuted = false,
        modifier = modifier,
        isPreview = true
    )
}

// =========================================================================
// 1, 11, 12. AURORA GLASS (Default) + LIQUID CORE + PARTICLE SWARM
// =========================================================================
private fun DrawScope.drawAuroraGlassBaseOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float,
    variant: String
) {
    val cyanSilk = when {
        isError -> Color(0xFFFDA4AF)
        isThinking -> Color(0xFFFBBF24)
        else -> Color(0xFF38BDF8)
    }
    val violetSilk = when {
        isError -> Color(0xFFFB7185)
        isThinking -> Color(0xFF8B5CF6)
        else -> Color(0xFF8B5CF6)
    }
    val roseGoldSilk = when {
        isError -> Color(0xFFFECDD3)
        isThinking -> Color(0xFFF59E0B)
        else -> Color(0xFFF472B6)
    }
    val aquaGlow = Color(0xFF67E8F9)

    // Soft ambient halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                violetSilk.copy(alpha = if (isLive) 0.24f + smoothEnergy * 0.16f else 0.12f),
                cyanSilk.copy(alpha = if (isLive) 0.16f else 0.07f),
                roseGoldSilk.copy(alpha = if (isSpeaking) 0.12f else 0.04f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = size.minDimension * 0.50f
        ),
        radius = size.minDimension * 0.50f,
        center = Offset(cx, cy)
    )

    // Concentric audio-reactive wave rings
    for (ringIndex in 0..2) {
        val ringBase = r + (14f + ringIndex * 16f) * scale + (smoothEnergy * (12f + ringIndex * 6f) * scale)
        val wavePath = Path()
        val steps = 64
        val amp = (if (isLive) (3.5f + smoothEnergy * 11f) else 2f) * scale
        val freq = 3 + ringIndex
        val phaseOffset = wavePhase + ringIndex * 1.4f
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (2.0 * PI).toFloat()
            val wobble = sin(theta * freq + phaseOffset) * amp
            val rad = ringBase + wobble
            val x = cx + cos(theta) * rad
            val y = cy + sin(theta) * rad
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        wavePath.close()
        val ringColor = when (ringIndex) {
            0 -> cyanSilk.copy(alpha = if (isLive) 0.55f else 0.22f)
            1 -> violetSilk.copy(alpha = if (isLive) 0.42f else 0.16f)
            else -> roseGoldSilk.copy(alpha = if (isSpeaking) 0.38f else if (isLive) 0.22f else 0.10f)
        }
        drawPath(
            path = wavePath,
            color = ringColor,
            style = Stroke(width = (if (ringIndex == 0) 2.6f else 1.8f) * scale.coerceAtLeast(0.55f))
        )
    }

    // Crystalline pearl glass sphere base
    val sphereClip = Path().apply {
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFEEF2FF),
                Color(0xFFE0E7FF).copy(alpha = 0.92f),
                Color(0xFFC7D2FE).copy(alpha = 0.85f)
            ),
            center = Offset(cx - r * 0.22f, cy - r * 0.25f),
            radius = r * 1.25f
        ),
        radius = r,
        center = Offset(cx, cy)
    )

    clipPath(sphereClip) {
        rotate(degrees = primaryRotation, pivot = Offset(cx, cy)) {
            drawOval(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        cyanSilk.copy(alpha = if (isLive) 0.82f else 0.45f),
                        aquaGlow.copy(alpha = if (isLive) 0.72f else 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy)
                ),
                topLeft = Offset(cx - r * 0.88f, cy - r * 0.44f),
                size = Size(r * 1.76f, r * 0.88f),
                style = Stroke(width = r * 0.26f, cap = StrokeCap.Round)
            )
        }
        rotate(degrees = counterRotation + 45f, pivot = Offset(cx, cy)) {
            drawOval(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        violetSilk.copy(alpha = if (isLive) 0.85f else 0.48f),
                        AuraColors.LavenderCore.copy(alpha = if (isLive) 0.75f else 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy)
                ),
                topLeft = Offset(cx - r * 0.82f, cy - r * 0.50f),
                size = Size(r * 1.64f, r * 1.00f),
                style = Stroke(width = r * 0.24f, cap = StrokeCap.Round)
            )
        }
        rotate(degrees = primaryRotation * 1.35f + 110f, pivot = Offset(cx, cy)) {
            drawOval(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        roseGoldSilk.copy(alpha = if (isSpeaking) 0.85f else if (isLive) 0.55f else 0.28f),
                        Color(0xFFFDE68A).copy(alpha = if (isSpeaking) 0.65f else 0.20f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy)
                ),
                topLeft = Offset(cx - r * 0.74f, cy - r * 0.38f),
                size = Size(r * 1.48f, r * 0.76f),
                style = Stroke(width = r * 0.18f, cap = StrokeCap.Round)
            )
        }
        draw3DSpecularBloom(cx, cy, r, isLive, smoothEnergy)
    }

    if (variant == "particle_swarm") {
        for (p in 0 until 26) {
            val angle = (p * 137.5f + primaryRotation * (if (p % 2 == 0) 1f else -0.7f)) * (PI / 180.0).toFloat()
            val orbitR = r * (0.48f + (p % 5) * 0.14f) + smoothEnergy * 16f * scale
            val px = cx + cos(angle) * orbitR
            val py = cy + sin(angle) * orbitR
            val pColor = when (p % 3) {
                0 -> cyanSilk
                1 -> violetSilk
                else -> roseGoldSilk
            }
            drawCircle(
                color = pColor.copy(alpha = if (isLive) 0.88f else 0.45f),
                radius = (2.5f + (p % 3) * 1.3f + smoothEnergy * 2.5f) * scale.coerceAtLeast(0.45f),
                center = Offset(px, py)
            )
        }
    } else if (variant == "liquid_core") {
        val blobPath = Path()
        val pts = 60
        for (i in 0..pts) {
            val theta = (i.toFloat() / pts) * (2.0 * PI).toFloat()
            val morph = sin(theta * 3f + wavePhase) * (6f + smoothEnergy * 16f) * scale +
                cos(theta * 5f - wavePhase * 1.3f) * (4f + smoothEnergy * 9f) * scale
            val rad = r * 0.88f + morph
            val bx = cx + cos(theta) * rad
            val by = cy + sin(theta) * rad
            if (i == 0) blobPath.moveTo(bx, by) else blobPath.lineTo(bx, by)
        }
        blobPath.close()
        drawPath(
            path = blobPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    cyanSilk.copy(alpha = if (isLive) 0.50f else 0.25f),
                    violetSilk.copy(alpha = if (isLive) 0.38f else 0.18f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r
            )
        )
    }

    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f),
                cyanSilk.copy(alpha = if (isLive) 0.65f else 0.35f),
                violetSilk.copy(alpha = if (isLive) 0.65f else 0.35f),
                Color.White.copy(alpha = 0.90f)
            ),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        ),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 3.0f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
    )
}

// =========================================================================
// 2. LIQUID PEARL — Iridescent pearl-white, mint & baby-blue morphing 3D droplet
// =========================================================================
private fun DrawScope.drawLiquidPearlOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val mintTone = if (isError) Color(0xFFFDA4AF) else if (isThinking) Color(0xFFFDE68A) else Color(0xFF99F6E4)
    val skyTone = if (isError) Color(0xFFFB7185) else Color(0xFFBAE6FD)
    val pearlLilac = Color(0xFFE9D5FF)

    // Soft pearl ambient mist
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                mintTone.copy(alpha = if (isLive) 0.32f + smoothEnergy * 0.14f else 0.16f),
                skyTone.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.55f
        ),
        radius = r * 1.55f,
        center = Offset(cx, cy)
    )

    // Soft 3D drop shadow below pearl
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF94A3B8).copy(alpha = 0.20f), Color.Transparent),
            center = Offset(cx, cy + r * 1.15f),
            radius = r * 0.72f
        ),
        topLeft = Offset(cx - r * 0.68f, cy + r * 0.95f),
        size = Size(r * 1.36f, r * 0.38f)
    )

    // Smooth morphing organic 3D liquid droplet
    val pearlPath = Path()
    val steps = 80
    val morphAmp = (4.5f + smoothEnergy * 14f) * scale
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2.0 * PI).toFloat()
        val w1 = sin(theta * 3f + wavePhase) * morphAmp
        val w2 = cos(theta * 2f - wavePhase * 0.8f) * (morphAmp * 0.7f)
        val w3 = sin(theta * 5f + wavePhase * 1.4f) * (morphAmp * 0.35f)
        val rad = r * 1.04f + w1 + w2 + w3
        val x = cx + cos(theta) * rad
        val y = cy + sin(theta) * rad
        if (i == 0) pearlPath.moveTo(x, y) else pearlPath.lineTo(x, y)
    }
    pearlPath.close()

    drawPath(
        path = pearlPath,
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFF0FDFA),
                mintTone.copy(alpha = 0.88f),
                skyTone.copy(alpha = 0.92f),
                pearlLilac.copy(alpha = 0.82f)
            ),
            center = Offset(cx - r * 0.28f, cy - r * 0.30f),
            radius = r * 1.42f
        )
    )

    // Iridescent sheen bands clipped inside liquid droplet
    clipPath(pearlPath) {
        rotate(degrees = primaryRotation * 0.6f, pivot = Offset(cx, cy)) {
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        mintTone.copy(alpha = 0.45f),
                        Color(0xFFFBCFE8).copy(alpha = if (isSpeaking) 0.55f else 0.30f),
                        Color.Transparent
                    ),
                    start = Offset(cx - r, cy - r * 0.5f),
                    end = Offset(cx + r, cy + r * 0.7f)
                ),
                topLeft = Offset(cx - r * 0.85f, cy - r * 0.32f),
                size = Size(r * 1.7f, r * 0.72f)
            )
        }
        // Glossy liquid highlight crescent
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.92f), Color.Transparent),
                center = Offset(cx - r * 0.32f, cy - r * 0.36f),
                radius = r * 0.48f
            ),
            topLeft = Offset(cx - r * 0.72f, cy - r * 0.72f),
            size = Size(r * 0.84f, r * 0.54f)
        )
    }

    drawPath(
        path = pearlPath,
        brush = Brush.linearGradient(
            colors = listOf(Color.White, mintTone, skyTone, Color.White),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        ),
        style = Stroke(width = 2.6f * scale.coerceAtLeast(0.55f))
    )
}

// =========================================================================
// 3. SOLAR HALO — Warm pastel peach-gold 3D sphere with tilted frosted rings
// =========================================================================
private fun DrawScope.drawSolarHaloOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val peach = if (isError) Color(0xFFFB7185) else Color(0xFFFDBA74)
    val gold = if (isThinking) Color(0xFFF59E0B) else Color(0xFFFDE68A)
    val coral = Color(0xFFFCA5A5)

    // Warm golden ambient aura
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                gold.copy(alpha = if (isLive) 0.36f + smoothEnergy * 0.16f else 0.18f),
                peach.copy(alpha = 0.18f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.62f
        ),
        radius = r * 1.62f,
        center = Offset(cx, cy)
    )

    // Back half of tilted frosted orbital ring 1
    val tilt1 = -24f + sin(wavePhase) * 5f
    val ring1W = r * (2.68f + smoothEnergy * 0.25f)
    val ring1H = r * 0.74f
    rotate(degrees = tilt1, pivot = Offset(cx, cy)) {
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.8f), gold.copy(alpha = 0.65f), peach.copy(alpha = 0.55f)),
                start = Offset(cx - ring1W / 2f, cy),
                end = Offset(cx + ring1W / 2f, cy)
            ),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ring1W / 2f, cy - ring1H / 2f),
            size = Size(ring1W, ring1H),
            style = Stroke(width = 7.5f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
    }

    // Back half of ring 2 (cross-tilted)
    val tilt2 = 34f + cos(wavePhase * 0.8f) * 6f
    val ring2W = r * (2.35f + smoothEnergy * 0.20f)
    val ring2H = r * 0.66f
    rotate(degrees = tilt2, pivot = Offset(cx, cy)) {
        drawArc(
            color = Color.White.copy(alpha = 0.58f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ring2W / 2f, cy - ring2H / 2f),
            size = Size(ring2W, ring2H),
            style = Stroke(width = 4.5f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
    }

    // Warm 3D peach-gold sun sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFBEB),
                gold,
                peach,
                coral.copy(alpha = 0.92f)
            ),
            center = Offset(cx - r * 0.26f, cy - r * 0.28f),
            radius = r * 1.32f
        ),
        radius = r * 0.96f,
        center = Offset(cx, cy)
    )

    // Soft glass dome reflection on sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.78f), Color.Transparent),
            center = Offset(cx - r * 0.30f, cy - r * 0.34f),
            radius = r * 0.48f
        ),
        radius = r * 0.48f,
        center = Offset(cx - r * 0.30f, cy - r * 0.34f)
    )

    // Front half of tilted frosted rings (passes in front of sphere for true 3D depth!)
    rotate(degrees = tilt1, pivot = Offset(cx, cy)) {
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.95f), gold.copy(alpha = 0.85f), peach.copy(alpha = 0.75f)),
                start = Offset(cx - ring1W / 2f, cy),
                end = Offset(cx + ring1W / 2f, cy)
            ),
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ring1W / 2f, cy - ring1H / 2f),
            size = Size(ring1W, ring1H),
            style = Stroke(width = 8.5f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        // Orbiting light bead on ring 1
        val rad1 = primaryRotation * (PI / 180.0).toFloat()
        val bx = cx + cos(rad1) * (ring1W / 2f)
        val by = cy + sin(rad1) * (ring1H / 2f)
        if (sin(rad1) >= -0.15f) {
            drawCircle(color = Color.White, radius = (4.8f + smoothEnergy * 2.5f) * scale.coerceAtLeast(0.55f), center = Offset(bx, by))
        }
    }
    rotate(degrees = tilt2, pivot = Offset(cx, cy)) {
        drawArc(
            color = Color.White.copy(alpha = if (isSpeaking) 0.92f else 0.72f),
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ring2W / 2f, cy - ring2H / 2f),
            size = Size(ring2W, ring2H),
            style = Stroke(width = 4.8f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        val rad2 = counterRotation * (PI / 180.0).toFloat()
        val bx2 = cx + cos(rad2) * (ring2W / 2f)
        val by2 = cy + sin(rad2) * (ring2H / 2f)
        if (sin(rad2) >= -0.15f) {
            drawCircle(color = gold, radius = 3.8f * scale.coerceAtLeast(0.55f), center = Offset(bx2, by2))
        }
    }
}

// =========================================================================
// 4. CRYSTAL PRISM — Faceted translucent pastel 3D crystal gem
// =========================================================================
private fun DrawScope.drawCrystalPrismOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val cyan = if (isError) Color(0xFFFDA4AF) else Color(0xFF67E8F9)
    val lilac = if (isThinking) Color(0xFFFDE047) else Color(0xFFC4B5FD)
    val pink = Color(0xFFF9A8D4)

    // Prismatic refraction glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cyan.copy(alpha = if (isLive) 0.28f + smoothEnergy * 0.16f else 0.14f),
                pink.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.6f
        ),
        radius = r * 1.6f,
        center = Offset(cx, cy)
    )

    val sides = 8
    val outerR = r * (1.08f + smoothEnergy * 0.08f)
    val innerR = r * 0.56f
    val rotRad = (primaryRotation * 0.45f) * (PI / 180.0).toFloat()
    val innerRotRad = (counterRotation * 0.35f) * (PI / 180.0).toFloat()

    val outerPts = Array(sides) { i ->
        val a = rotRad + (i.toFloat() / sides) * (2.0 * PI).toFloat()
        val pulse = 1f + sin(wavePhase + i * 1.2f) * 0.03f
        Offset(cx + cos(a) * outerR * pulse, cy + sin(a) * outerR * pulse)
    }
    val innerPts = Array(sides) { i ->
        val a = innerRotRad + ((i + 0.5f) / sides) * (2.0 * PI).toFloat()
        Offset(cx + cos(a) * innerR, cy + sin(a) * innerR)
    }

    val facetColors = listOf(
        Color(0xFFE0F2FE).copy(alpha = 0.88f),
        Color(0xFFF5D0FE).copy(alpha = 0.82f),
        Color(0xFFEDE9FE).copy(alpha = 0.86f),
        Color(0xFFCFFAFE).copy(alpha = 0.84f),
        Color(0xFFFCE7F3).copy(alpha = 0.85f),
        Color(0xFFE0E7FF).copy(alpha = 0.88f),
        Color(0xFFD1FAE5).copy(alpha = 0.80f),
        Color(0xFFF3E8FF).copy(alpha = 0.86f)
    )

    // Draw outer beveled crystal facets
    for (i in 0 until sides) {
        val next = (i + 1) % sides
        val tri = Path().apply {
            moveTo(outerPts[i].x, outerPts[i].y)
            lineTo(outerPts[next].x, outerPts[next].y)
            lineTo(innerPts[i].x, innerPts[i].y)
            close()
        }
        drawPath(path = tri, color = facetColors[i % facetColors.size])
        drawPath(path = tri, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.6f * scale.coerceAtLeast(0.55f), join = StrokeJoin.Round))

        val tri2 = Path().apply {
            moveTo(outerPts[next].x, outerPts[next].y)
            lineTo(innerPts[next].x, innerPts[next].y)
            lineTo(innerPts[i].x, innerPts[i].y)
            close()
        }
        drawPath(path = tri2, color = facetColors[(i + 3) % facetColors.size].copy(alpha = 0.72f))
        drawPath(path = tri2, color = Color.White.copy(alpha = 0.65f), style = Stroke(width = 1.2f * scale.coerceAtLeast(0.55f)))
    }

    // Center crystal table polygon
    val centerPoly = Path().apply {
        moveTo(innerPts[0].x, innerPts[0].y)
        for (i in 1 until sides) lineTo(innerPts[i].x, innerPts[i].y)
        close()
    }
    drawPath(
        path = centerPoly,
        brush = Brush.linearGradient(
            colors = listOf(Color.White.copy(alpha = 0.96f), cyan.copy(alpha = 0.55f), lilac.copy(alpha = 0.50f), pink.copy(alpha = 0.45f)),
            start = Offset(cx - innerR, cy - innerR),
            end = Offset(cx + innerR, cy + innerR)
        )
    )
    drawPath(path = centerPoly, color = Color.White.copy(alpha = 0.95f), style = Stroke(width = 2.0f * scale.coerceAtLeast(0.55f)))

    // Sparkle glints on crystal vertices
    val glintIdx = ((primaryRotation / 45f).toInt()) % sides
    val gp = outerPts[glintIdx]
    drawCircle(color = Color.White.copy(alpha = if (isSpeaking) 0.98f else 0.85f), radius = 4.5f * scale.coerceAtLeast(0.55f), center = gp)
}

// =========================================================================
// 5. NEURAL SWARM — 3D interconnected constellation sphere of glowing nodes
// =========================================================================
private fun DrawScope.drawNeuralSwarmOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val nodeBlue = if (isError) Color(0xFFFB7185) else Color(0xFF38BDF8)
    val nodeViolet = if (isThinking) Color(0xFFF59E0B) else Color(0xFF8B5CF6)
    val nodeMint = Color(0xFF34D399)

    // Frosted outer glass shell
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.82f),
                Color(0xFFEEF2FF).copy(alpha = 0.55f),
                nodeBlue.copy(alpha = 0.14f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.45f
        ),
        radius = r * 1.45f,
        center = Offset(cx, cy)
    )

    // Fibonacci sphere 3D points rotated in Y and X
    val count = 22
    val rotY = primaryRotation * (PI / 180.0).toFloat()
    val rotX = 0.42f + sin(wavePhase * 0.5f) * 0.18f
    val cosY = cos(rotY)
    val sinY = sin(rotY)
    val cosX = cos(rotX)
    val sinX = sin(rotX)

    val px = FloatArray(count)
    val py = FloatArray(count)
    val pz = FloatArray(count)
    val sphereR = r * (1.02f + smoothEnergy * 0.14f)

    val goldenAngle = 2.3999632f
    for (i in 0 until count) {
        val y0 = 1f - (i.toFloat() / (count - 1)) * 2f
        val radAtY = sqrt((1f - y0 * y0).coerceAtLeast(0f))
        val theta = goldenAngle * i
        val x0 = cos(theta) * radAtY
        val z0 = sin(theta) * radAtY

        // Rotate Y then X
        val x1 = x0 * cosY + z0 * sinY
        val z1 = -x0 * sinY + z0 * cosY
        val y2 = y0 * cosX - z1 * sinX
        val z2 = y0 * sinX + z1 * cosX

        val persp = 1f / (2.6f - z2) * 2.2f
        px[i] = cx + x1 * sphereR * persp * 0.92f
        py[i] = cy + y2 * sphereR * persp * 0.92f
        pz[i] = z2
    }

    // Draw constellation edges between nearby 3D nodes
    val maxDistSq = (r * 0.92f) * (r * 0.92f)
    for (i in 0 until count) {
        for (j in i + 1 until count) {
            val dx = px[i] - px[j]
            val dy = py[i] - py[j]
            val d2 = dx * dx + dy * dy
            if (d2 < maxDistSq) {
                val depthAlpha = (((pz[i] + pz[j]) * 0.25f + 0.55f).coerceIn(0.15f, 0.85f))
                val edgeColor = if ((i + j) % 2 == 0) nodeBlue else nodeViolet
                drawLine(
                    color = edgeColor.copy(alpha = depthAlpha * (if (isLive) 0.65f else 0.35f)),
                    start = Offset(px[i], py[i]),
                    end = Offset(px[j], py[j]),
                    strokeWidth = (1.5f + smoothEnergy * 1.2f) * scale.coerceAtLeast(0.55f)
                )
            }
        }
    }

    // Soft luminous neural core
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.9f), nodeBlue.copy(alpha = 0.32f), Color.Transparent),
            center = Offset(cx, cy),
            radius = r * 0.52f
        ),
        radius = r * 0.52f,
        center = Offset(cx, cy)
    )

    // Draw depth-sorted glowing nodes
    for (i in 0 until count) {
        val depthScale = ((pz[i] + 1.3f) / 2.3f).coerceIn(0.45f, 1.25f)
        val nodeColor = when (i % 3) {
            0 -> nodeBlue
            1 -> nodeViolet
            else -> nodeMint
        }
        val nr = (4.2f + smoothEnergy * 3.0f) * depthScale * scale.coerceAtLeast(0.50f)
        drawCircle(color = nodeColor.copy(alpha = 0.30f * depthScale), radius = nr * 1.9f, center = Offset(px[i], py[i]))
        drawCircle(color = nodeColor.copy(alpha = (0.55f + 0.45f * depthScale).coerceAtMost(1f)), radius = nr, center = Offset(px[i], py[i]))
        drawCircle(color = Color.White.copy(alpha = 0.85f), radius = nr * 0.42f, center = Offset(px[i] - nr * 0.25f, py[i] - nr * 0.25f))
    }

    if (isSpeaking) {
        drawCircle(
            color = nodeBlue.copy(alpha = 0.35f),
            radius = r * (1.16f + smoothEnergy * 0.14f),
            center = Offset(cx, cy),
            style = Stroke(width = 2.0f * scale.coerceAtLeast(0.55f))
        )
    }
}

// =========================================================================
// 6. PULSE REACTOR — Sleek white & sky-blue concentric 3D gyroscope rings
// =========================================================================
private fun DrawScope.drawPulseReactorOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val cyan = if (isError) Color(0xFFFB7185) else if (isThinking) Color(0xFFF59E0B) else Color(0xFF0EA5E9)
    val iceBlue = Color(0xFF7DD3FC)
    val porcelain = Color(0xFFF8FAFC)

    // Ambient reactor glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(cyan.copy(alpha = if (isLive) 0.30f + smoothEnergy * 0.20f else 0.14f), Color.Transparent),
            center = Offset(cx, cy),
            radius = r * 1.55f
        ),
        radius = r * 1.55f,
        center = Offset(cx, cy)
    )

    // Outer precision equalizer ticks
    val ticks = 32
    for (t in 0 until ticks) {
        val theta = (t.toFloat() / ticks) * (2.0 * PI).toFloat() + wavePhase * 0.2f
        val barLen = (6f + (sin(theta * 4f + wavePhase) * 0.5f + 0.5f) * (8f + smoothEnergy * 24f)) * scale
        val startR = r * 1.12f
        val endR = startR + barLen
        drawLine(
            color = (if (t % 2 == 0) cyan else iceBlue).copy(alpha = if (isLive) 0.72f else 0.32f),
            start = Offset(cx + cos(theta) * startR, cy + sin(theta) * startR),
            end = Offset(cx + cos(theta) * endR, cy + sin(theta) * endR),
            strokeWidth = 2.6f * scale.coerceAtLeast(0.55f),
            cap = StrokeCap.Round
        )
    }

    // 3 Concentric 3D Gyroscope Rings (white + sky-blue metallic rim)
    val ringSpecs = listOf(
        Triple(primaryRotation * 0.7f, 1.08f, 0.52f),
        Triple(counterRotation * 0.9f + 60f, 0.92f, 0.44f),
        Triple(primaryRotation * 1.2f + 120f, 0.76f, 0.38f)
    )
    ringSpecs.forEachIndexed { idx, (deg, rxFactor, ryFactor) ->
        rotate(degrees = deg, pivot = Offset(cx, cy)) {
            val rw = r * rxFactor * 2f
            val rh = r * ryFactor * 2f
            drawOval(
                color = Color(0xFF94A3B8).copy(alpha = 0.28f),
                topLeft = Offset(cx - rw / 2f, cy - rh / 2f + 2f * scale),
                size = Size(rw, rh),
                style = Stroke(width = (7.0f - idx * 1.2f) * scale.coerceAtLeast(0.55f))
            )
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(porcelain, iceBlue, Color.White, cyan.copy(alpha = 0.85f)),
                    start = Offset(cx - rw / 2f, cy - rh / 2f),
                    end = Offset(cx + rw / 2f, cy + rh / 2f)
                ),
                topLeft = Offset(cx - rw / 2f, cy - rh / 2f),
                size = Size(rw, rh),
                style = Stroke(width = (5.5f - idx * 1.0f) * scale.coerceAtLeast(0.55f))
            )
        }
    }

    // Glowing Cyan Reactor Core Sphere
    val coreR = r * (0.42f + smoothEnergy * 0.12f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, iceBlue, cyan),
            center = Offset(cx - coreR * 0.25f, cy - coreR * 0.25f),
            radius = coreR * 1.2f
        ),
        radius = coreR,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color.White.copy(alpha = if (isSpeaking) 0.95f else 0.78f),
        radius = coreR,
        center = Offset(cx, cy),
        style = Stroke(width = 2.0f * scale.coerceAtLeast(0.55f))
    )
}

// =========================================================================
// 7. LOTUS BLOOM — Layered frosted-glass 3D petals around pastel rose/lilac core
// =========================================================================
private fun DrawScope.drawLotusBloomOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val rose = if (isError) Color(0xFFFB7185) else Color(0xFFF9A8D4)
    val lilac = if (isThinking) Color(0xFFFDE047) else Color(0xFFD8B4FE)
    val blush = Color(0xFFFCE7F3)

    // Soft rose-lilac ambient bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                rose.copy(alpha = if (isLive) 0.30f + smoothEnergy * 0.16f else 0.15f),
                lilac.copy(alpha = 0.15f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.55f
        ),
        radius = r * 1.55f,
        center = Offset(cx, cy)
    )

    val bloomOpen = 1f + smoothEnergy * 0.18f + sin(wavePhase) * 0.04f

    // Outer petal ring (8 frosted translucent 3D petals)
    for (p in 0 until 8) {
        val deg = p * 45f + primaryRotation * 0.25f
        rotate(degrees = deg, pivot = Offset(cx, cy)) {
            val petalLen = r * 1.12f * bloomOpen
            val petalW = r * 0.44f
            val path = Path().apply {
                moveTo(cx, cy)
                cubicTo(cx - petalW, cy - petalLen * 0.38f, cx - petalW * 0.72f, cy - petalLen * 0.85f, cx, cy - petalLen)
                cubicTo(cx + petalW * 0.72f, cy - petalLen * 0.85f, cx + petalW, cy - petalLen * 0.38f, cx, cy)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.92f), blush.copy(alpha = 0.82f), lilac.copy(alpha = 0.58f)),
                    start = Offset(cx, cy - petalLen),
                    end = Offset(cx, cy)
                )
            )
            drawPath(path = path, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.6f * scale.coerceAtLeast(0.55f)))
        }
    }

    // Inner petal ring (6 slightly smaller rose-tinted petals rotating opposite)
    for (p in 0 until 6) {
        val deg = p * 60f + counterRotation * 0.30f + 15f
        rotate(degrees = deg, pivot = Offset(cx, cy)) {
            val petalLen = r * 0.80f * bloomOpen
            val petalW = r * 0.34f
            val path = Path().apply {
                moveTo(cx, cy)
                cubicTo(cx - petalW, cy - petalLen * 0.36f, cx - petalW * 0.65f, cy - petalLen * 0.82f, cx, cy - petalLen)
                cubicTo(cx + petalW * 0.65f, cy - petalLen * 0.82f, cx + petalW, cy - petalLen * 0.36f, cx, cy)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.95f), rose.copy(alpha = 0.72f), lilac.copy(alpha = 0.45f)),
                    start = Offset(cx, cy - petalLen),
                    end = Offset(cx, cy)
                )
            )
            drawPath(path = path, color = Color.White.copy(alpha = 0.90f), style = Stroke(width = 1.4f * scale.coerceAtLeast(0.55f)))
        }
    }

    // Luminous pearl-rose lotus heart
    val coreR = r * (0.34f + smoothEnergy * 0.08f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, Color(0xFFFDF2F8), rose),
            center = Offset(cx - coreR * 0.2f, cy - coreR * 0.2f),
            radius = coreR * 1.2f
        ),
        radius = coreR,
        center = Offset(cx, cy)
    )
    if (isSpeaking) {
        drawCircle(
            color = rose.copy(alpha = 0.45f),
            radius = r * 1.24f,
            center = Offset(cx, cy),
            style = Stroke(width = 2.0f * scale.coerceAtLeast(0.55f))
        )
    }
}

// =========================================================================
// 8. QUANTUM WAVE — Concentric 3D spherical audio ripples in mint & periwinkle
// =========================================================================
private fun DrawScope.drawQuantumWaveOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val mint = if (isError) Color(0xFFFDA4AF) else Color(0xFF2DD4BF)
    val periwinkle = if (isThinking) Color(0xFFF59E0B) else Color(0xFF818CF8)
    val aqua = Color(0xFF99F6E4)

    // Soft mint-blue glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(mint.copy(alpha = 0.24f + smoothEnergy * 0.14f), periwinkle.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(cx, cy),
            radius = r * 1.55f
        ),
        radius = r * 1.55f,
        center = Offset(cx, cy)
    )

    // 7 Expanding 3D spherical latitude/longitude quantum wave bands
    for (i in 0 until 7) {
        val progress = ((i.toFloat() / 7f) + (wavePhase / (2.0 * PI).toFloat())) % 1f
        val ringR = r * (0.28f + progress * 1.05f) + smoothEnergy * 10f * scale
        val alpha = (1f - progress).coerceIn(0f, 1f) * (if (isLive) 0.85f else 0.42f)
        val waveColor = if (i % 2 == 0) mint else periwinkle

        // Tilted 3D elliptical ripple
        val tilt = (i * 22f + primaryRotation * 0.35f) % 180f
        rotate(degrees = tilt, pivot = Offset(cx, cy)) {
            drawOval(
                color = waveColor.copy(alpha = alpha),
                topLeft = Offset(cx - ringR, cy - ringR * 0.56f),
                size = Size(ringR * 2f, ringR * 1.12f),
                style = Stroke(width = (2.8f + (1f - progress) * 2.2f) * scale.coerceAtLeast(0.55f))
            )
        }
    }

    // Center translucent acoustic glass sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, aqua.copy(alpha = 0.82f), periwinkle.copy(alpha = 0.65f)),
            center = Offset(cx - r * 0.18f, cy - r * 0.20f),
            radius = r * 0.72f
        ),
        radius = r * (0.52f + smoothEnergy * 0.10f),
        center = Offset(cx, cy)
    )
    // Live equatorial sine wave inside the glass core
    val sinePath = Path()
    val coreW = r * 0.88f
    val pts = 40
    for (s in 0..pts) {
        val t = s.toFloat() / pts
        val x = cx - coreW / 2f + t * coreW
        val env = sin(t * PI.toFloat())
        val y = cy + sin(t * 4f * PI.toFloat() + wavePhase * 2f) * (6f + smoothEnergy * 16f) * scale * env
        if (s == 0) sinePath.moveTo(x, y) else sinePath.lineTo(x, y)
    }
    drawPath(
        path = sinePath,
        color = Color.White.copy(alpha = if (isSpeaking) 0.98f else 0.82f),
        style = Stroke(width = 2.8f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
    )
}

// =========================================================================
// 9. NEBULA CORE — Swirling cotton-candy pink & sky-blue 3D galaxy glass sphere
// =========================================================================
private fun DrawScope.drawNebulaCoreOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val cottonPink = if (isError) Color(0xFFFB7185) else Color(0xFFF472B6)
    val skyBlue = Color(0xFF38BDF8)
    val galaxyViolet = if (isThinking) Color(0xFFF59E0B) else Color(0xFFA78BFA)

    // Soft cotton-candy outer halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                cottonPink.copy(alpha = if (isLive) 0.28f + smoothEnergy * 0.16f else 0.14f),
                skyBlue.copy(alpha = 0.18f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * 1.58f
        ),
        radius = r * 1.58f,
        center = Offset(cx, cy)
    )

    val sphereClip = Path().apply {
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }

    // Soft pastel nebula sphere base
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF1F2),
                Color(0xFFFCE7F3),
                Color(0xFFE0F2FE),
                Color(0xFFDDD6FE)
            ),
            center = Offset(cx - r * 0.2f, cy - r * 0.2f),
            radius = r * 1.28f
        ),
        radius = r,
        center = Offset(cx, cy)
    )

    // Swirling 3D galaxy spiral arms & stardust inside the glass sphere
    clipPath(sphereClip) {
        for (arm in 0 until 3) {
            val armColor = when (arm) {
                0 -> cottonPink
                1 -> skyBlue
                else -> galaxyViolet
            }
            val spiralPath = Path()
            val baseAngle = (primaryRotation * 0.85f + arm * 120f) * (PI / 180.0).toFloat()
            val segs = 36
            for (s in 0..segs) {
                val t = s.toFloat() / segs
                val angle = baseAngle + t * 4.2f
                val rad = t * r * (0.94f + smoothEnergy * 0.10f)
                val sx = cx + cos(angle) * rad
                val sy = cy + sin(angle) * rad * 0.84f
                if (s == 0) spiralPath.moveTo(sx, sy) else spiralPath.lineTo(sx, sy)
            }
            drawPath(
                path = spiralPath,
                color = armColor.copy(alpha = if (isLive) 0.65f else 0.38f),
                style = Stroke(width = (8.5f + smoothEnergy * 5f) * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
            )
        }

        // Twinkling pastel stardust inside nebula
        for (s in 0 until 20) {
            val a = (s * 67f + counterRotation * 0.6f) * (PI / 180.0).toFloat()
            val dist = r * (0.20f + ((s * 19) % 72) / 100f)
            val sx = cx + cos(a) * dist
            val sy = cy + sin(a) * dist
            val twinkle = 0.45f + 0.55f * abs(sin(wavePhase + s))
            drawCircle(
                color = Color.White.copy(alpha = twinkle),
                radius = (1.6f + (s % 3) * 0.9f) * scale.coerceAtLeast(0.50f),
                center = Offset(sx, sy)
            )
        }

        draw3DSpecularBloom(cx, cy, r, isLive, smoothEnergy)
    }

    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color.White, cottonPink.copy(alpha = 0.7f), skyBlue.copy(alpha = 0.7f), Color.White),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        ),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 3.0f * scale.coerceAtLeast(0.55f))
    )
}

// =========================================================================
// 10. PORCELAIN RING — Matte porcelain-white 3D sphere with single glowing cyan halo
// =========================================================================
private fun DrawScope.drawPorcelainRingOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    smoothEnergy: Float
) {
    val cyanHalo = if (isError) Color(0xFFFB7185) else if (isThinking) Color(0xFFF59E0B) else Color(0xFF22D3EE)
    val haloTilt = -18f + sin(wavePhase * 0.7f) * 6f
    val ringW = r * (2.60f + smoothEnergy * 0.24f)
    val ringH = r * 0.68f

    // Subtle cool studio shadow
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF94A3B8).copy(alpha = 0.22f), Color.Transparent),
            center = Offset(cx, cy + r * 1.12f),
            radius = r * 0.78f
        ),
        topLeft = Offset(cx - r * 0.75f, cy + r * 0.92f),
        size = Size(r * 1.5f, r * 0.40f)
    )

    // Back arc of glowing cyan halo ring
    rotate(degrees = haloTilt, pivot = Offset(cx, cy)) {
        drawArc(
            color = cyanHalo.copy(alpha = if (isLive) 0.55f else 0.28f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
            size = Size(ringW, ringH),
            style = Stroke(width = 10f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        drawArc(
            color = Color.White.copy(alpha = 0.85f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
            size = Size(ringW, ringH),
            style = Stroke(width = 3.2f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
    }

    // Minimalist glossy-matte porcelain-white 3D sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFF8FAFC),
                Color(0xFFE2E8F0),
                Color(0xFFCBD5E1)
            ),
            center = Offset(cx - r * 0.30f, cy - r * 0.32f),
            radius = r * 1.38f
        ),
        radius = r * 0.96f,
        center = Offset(cx, cy)
    )

    // Soft cyan bounce reflection on underside of porcelain sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(cyanHalo.copy(alpha = if (isLive) 0.24f + smoothEnergy * 0.16f else 0.10f), Color.Transparent),
            center = Offset(cx + r * 0.20f, cy + r * 0.36f),
            radius = r * 0.65f
        ),
        radius = r * 0.94f,
        center = Offset(cx, cy)
    )

    // Top-left studio softbox highlight
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.95f), Color.Transparent),
            center = Offset(cx - r * 0.30f, cy - r * 0.36f),
            radius = r * 0.45f
        ),
        topLeft = Offset(cx - r * 0.65f, cy - r * 0.68f),
        size = Size(r * 0.72f, r * 0.46f)
    )

    // Front arc of glowing cyan halo ring (passes in front of sphere!)
    rotate(degrees = haloTilt, pivot = Offset(cx, cy)) {
        drawArc(
            color = cyanHalo.copy(alpha = if (isSpeaking) 0.48f else 0.30f),
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
            size = Size(ringW, ringH),
            style = Stroke(width = (14f + smoothEnergy * 6f) * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        drawArc(
            color = cyanHalo.copy(alpha = if (isLive) 0.92f else 0.62f),
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
            size = Size(ringW, ringH),
            style = Stroke(width = 5.5f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        drawArc(
            color = Color.White.copy(alpha = 0.95f),
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
            size = Size(ringW, ringH),
            style = Stroke(width = 2.2f * scale.coerceAtLeast(0.55f), cap = StrokeCap.Round)
        )
        // Traveling cyan energy pulse along halo
        val rad = primaryRotation * (PI / 180.0).toFloat()
        if (sin(rad) >= -0.1f) {
            val px = cx + cos(rad) * (ringW / 2f)
            val py = cy + sin(rad) * (ringH / 2f)
            drawCircle(color = Color.White, radius = (4.5f + smoothEnergy * 2.5f) * scale.coerceAtLeast(0.55f), center = Offset(px, py))
        }
    }
}


/**
 * 3D Fibonacci-Sphere Particle Dot-Matrix Orb inspired by flagship HUD voice cores.
 * Supports three distinct persona themes:
 * - "jarvis": Warm Gold, Sky-Cyan & Coral-Magenta particle sphere with smooth orbital rings.
 * - "ultron": Crimson Red & Molten Amber particle sphere with sharp counter-rotating arc blades.
 * - "argus":  Emerald Green & Electric Teal particle sphere with live rotating radar sweep.
 */
private fun DrawScope.drawParticleMatrixSphereOrb(
    cx: Float,
    cy: Float,
    r: Float,
    scale: Float,
    wavePhase: Float,
    primaryRotation: Float,
    counterRotation: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    energy: Float,
    persona: String
) {
    val (cPrimary, cSecondary, cAccent, glowBg) = when {
        isError -> listOf(
            Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFFCA5A5), Color(0xFFDC2626)
        )
        persona == "ultron" -> listOf(
            Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFFDE047), Color(0xFF991B1B)
        )
        persona == "argus" -> listOf(
            Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF6EE7B7), Color(0xFF065F46)
        )
        else -> listOf(
            Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF38BDF8), Color(0xFFF59E0B)
        )
    }

    // Dynamic state tint shift while listening / speaking / thinking
    val coreTint = when {
        isSpeaking -> cAccent
        isThinking -> Color(0xFFFBBF24)
        isLive -> cPrimary
        else -> cSecondary
    }

    val sphereR = r * (0.94f + energy * 0.14f)

    // Soft ambient radial halo behind particle sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                glowBg.copy(alpha = if (isLive || isSpeaking) 0.42f else 0.24f),
                cPrimary.copy(alpha = 0.18f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = sphereR * 1.62f
        ),
        radius = sphereR * 1.62f,
        center = Offset(cx, cy)
    )

    // Outer precision orbital ring(s)
    val ringStroke = (if (persona == "ultron") 2.8f else 2.0f) * scale
    drawArc(
        color = coreTint.copy(alpha = 0.55f),
        startAngle = primaryRotation,
        sweepAngle = if (persona == "ultron") 115f else 250f,
        useCenter = false,
        topLeft = Offset(cx - sphereR * 1.18f, cy - sphereR * 1.18f),
        size = Size(sphereR * 2.36f, sphereR * 2.36f),
        style = Stroke(width = ringStroke, cap = StrokeCap.Round)
    )
    drawArc(
        color = cSecondary.copy(alpha = 0.42f),
        startAngle = counterRotation + 40f,
        sweepAngle = if (persona == "argus") 95f else 190f,
        useCenter = false,
        topLeft = Offset(cx - sphereR * 1.29f, cy - sphereR * 1.29f),
        size = Size(sphereR * 2.58f, sphereR * 2.58f),
        style = Stroke(width = 1.4f * scale, cap = StrokeCap.Round)
    )
    if (persona == "ultron") {
        // Mirror arc blade for Ultron
        drawArc(
            color = cAccent.copy(alpha = 0.60f),
            startAngle = primaryRotation + 180f,
            sweepAngle = 115f,
            useCenter = false,
            topLeft = Offset(cx - sphereR * 1.18f, cy - sphereR * 1.18f),
            size = Size(sphereR * 2.36f, sphereR * 2.36f),
            style = Stroke(width = ringStroke, cap = StrokeCap.Round)
        )
    }
    if (persona == "argus") {
        // Radar sweep wedge for Argus
        drawArc(
            color = cAccent.copy(alpha = 0.16f),
            startAngle = primaryRotation,
            sweepAngle = 48f,
            useCenter = true,
            topLeft = Offset(cx - sphereR * 1.16f, cy - sphereR * 1.16f),
            size = Size(sphereR * 2.32f, sphereR * 2.32f)
        )
    }

    // 3D Fibonacci-sphere particle dot matrix (220 particles, smooth depth fade)
    val count = 220
    val goldenAngle = 2.3999632f
    val rotY = primaryRotation * 0.01745329f
    val rotX = (sin(wavePhase.toDouble()).toFloat() * 0.22f) + 0.25f
    val cosY = cos(rotY)
    val sinY = sin(rotY)
    val cosX = cos(rotX)
    val sinX = sin(rotX)
    val pulseAmp = if (isSpeaking) 0.13f + energy * 0.14f else if (isThinking) 0.08f else 0.04f

    for (i in 0 until count) {
        val y0 = 1f - (i.toFloat() / (count - 1).toFloat()) * 2f
        val radAtY = sqrt((1f - y0 * y0).coerceAtLeast(0f))
        val theta = goldenAngle * i
        val x0 = cos(theta) * radAtY
        val z0 = sin(theta) * radAtY

        // Rotate around Y then X
        val x1 = x0 * cosY - z0 * sinY
        val z1 = x0 * sinY + z0 * cosY
        val y2 = y0 * cosX - z1 * sinX
        val z2 = y0 * sinX + z1 * cosX

        val wave = sin((wavePhase * 2.1f + y0 * 4.2f + theta * 0.5f).toDouble()).toFloat()
        val dynR = sphereR * (0.96f + wave * pulseAmp)

        val depth = (z2 + 1f) * 0.5f // 0 = back, 1 = front
        val px = cx + x1 * dynR
        val py = cy + y2 * dynR
        val dotSize = (1.5f + depth * 3.1f + energy * 1.4f * depth) * scale
        val alpha = (0.18f + depth * 0.78f).coerceIn(0.15f, 0.96f)

        val dotColor = when {
            i % 5 == 0 -> coreTint
            depth > 0.65f -> cAccent
            y2 > 0.15f -> cPrimary
            else -> cSecondary
        }

        drawCircle(
            color = dotColor.copy(alpha = alpha),
            radius = dotSize,
            center = Offset(px, py)
        )
    }

    // Subtle crisp inner highlight core
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isSpeaking) 0.42f else 0.22f),
                coreTint.copy(alpha = 0.10f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = sphereR * 0.52f
        ),
        radius = sphereR * 0.52f,
        center = Offset(cx, cy)
    )
}

private fun DrawScope.draw3DSpecularBloom(
    cx: Float,
    cy: Float,
    r: Float,
    isLive: Boolean,
    smoothEnergy: Float
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isLive) 0.88f else 0.72f),
                Color.White.copy(alpha = 0.25f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = r * (0.55f + smoothEnergy * 0.22f)
        ),
        radius = r * 0.75f,
        center = Offset(cx, cy)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.75f), Color.Transparent),
            center = Offset(cx - r * 0.34f, cy - r * 0.36f),
            radius = r * 0.52f
        ),
        radius = r * 0.52f,
        center = Offset(cx - r * 0.34f, cy - r * 0.36f)
    )
}

/**
 * Design 3 — Ethereal Flowing Silk Sound-Wave Ribbons (60 FPS Layered Translucent Bezier Waves).
 */
private fun DrawScope.drawEtherealSilkWaveOrb(
    cx: Float,
    cy: Float,
    r: Float,
    wavePhase: Float,
    isLive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    isError: Boolean,
    energy: Float
) {
    val spanW = size.width
    val baseAmp = r * (when {
        isSpeaking -> 0.42f + energy * 0.46f
        isThinking -> 0.34f
        isLive -> 0.24f + energy * 0.28f
        else -> 0.20f
    })

    val palettes = if (isError) {
        listOf(
            listOf(Color(0x00F43F5E), Color(0x66FB7185), Color(0x99F43F5E), Color(0x66EC4899), Color(0x00F43F5E)),
            listOf(Color(0x00FB923C), Color(0x55F97316), Color(0x88EF4444), Color(0x55FB7185), Color(0x00FB923C))
        )
    } else {
        listOf(
            listOf(Color(0x0038BDF8), Color(0x5538BDF8), Color(0x886366F1), Color(0x55EC4899), Color(0x00EC4899)),
            listOf(Color(0x0022D3EE), Color(0x6606B6D4), Color(0x998B5CF6), Color(0x66D946EF), Color(0x00D946EF)),
            listOf(Color(0x0060A5FA), Color(0x483B82F6), Color(0x77A855F7), Color(0x48F472B6), Color(0x00F472B6)),
            listOf(Color(0x000EA5E9), Color(0x5522D3EE), Color(0x886366F1), Color(0x55A855F7), Color(0x00A855F7)),
            listOf(Color(0x00818CF8), Color(0x40A78BFA), Color(0x70EC4899), Color(0x4038BDF8), Color(0x0038BDF8))
        )
    }

    val steps = 64
    for (band in 0 until 5) {
        val freq = 2.0f + band * 0.45f
        val speed = 1.0f + band * 0.28f
        val phaseShift = band * 1.18f
        val bandAmp = baseAmp * (1.0f - band * 0.11f)
        val thickness = r * (0.22f - band * 0.025f) * (1f + energy * 0.25f)

        val fillPath = Path()
        val topLine = Path()

        // Upper wave edge left-to-right
        for (i in 0..steps) {
            val u = i.toFloat() / steps.toFloat()
            val x = u * spanW
            val env = sin(u * PI.toFloat()).pow(1.35f)
            val yCenter = cy +
                sin(u * freq * 2f * PI.toFloat() + wavePhase * speed + phaseShift) * bandAmp * env +
                cos(u * (freq * 0.6f) * 2f * PI.toFloat() - wavePhase * 0.7f + phaseShift) * (bandAmp * 0.35f) * env
            val yTop = yCenter - thickness * (0.45f + 0.55f * env)
            if (i == 0) {
                fillPath.moveTo(x, yTop)
                topLine.moveTo(x, yTop)
            } else {
                fillPath.lineTo(x, yTop)
                topLine.lineTo(x, yTop)
            }
        }
        // Lower wave edge right-to-left to form translucent silk ribbon
        for (i in steps downTo 0) {
            val u = i.toFloat() / steps.toFloat()
            val x = u * spanW
            val env = sin(u * PI.toFloat()).pow(1.35f)
            val yCenter = cy +
                sin(u * freq * 2f * PI.toFloat() + wavePhase * speed + phaseShift) * bandAmp * env +
                cos(u * (freq * 0.6f) * 2f * PI.toFloat() - wavePhase * 0.7f + phaseShift) * (bandAmp * 0.35f) * env
            val yBot = yCenter + thickness * (0.45f + 0.55f * env)
            fillPath.lineTo(x, yBot)
        }
        fillPath.close()

        val colors = palettes[band % palettes.size]
        drawPath(
            path = fillPath,
            brush = Brush.horizontalGradient(colors = colors)
        )
        // Crisp luminous silk crest highlight
        drawPath(
            path = topLine,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xCC22D3EE),
                    Color(0xEEFFFFFF),
                    Color(0xCCD946EF),
                    Color.Transparent
                )
            ),
            style = Stroke(width = if (band < 2) 3.0f else 1.8f, cap = StrokeCap.Round)
        )
    }
}
