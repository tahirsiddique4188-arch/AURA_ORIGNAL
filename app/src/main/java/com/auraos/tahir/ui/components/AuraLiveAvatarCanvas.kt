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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.LiveConnectionState
import kotlin.math.PI
import kotlin.math.sin

private data class AvatarPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val hairDark: Color,
    val hairLight: Color,
    val eyeMain: Color,
    val eyeGlow: Color,
    val outfitMain: Color,
    val outfitAccent: Color,
    val skinLight: Color,
    val skinShade: Color
)

/**
 * AURA OS v12.2 — 100% Pure-Code Live2D-Style Soft Half-Body Companion Avatar Engine.
 * ZERO static images (no PNG/WebP). Built entirely with smooth procedural Bezier rigging:
 * - Clean, balanced half-body framing (head, neck, shoulders, upper torso — ZERO awkward hands!)
 * - Spring-delayed hair physics (back hair, side locks, bangs sway naturally with head tilt)
 * - Multi-layer expressive anime eyes (sclera, gradient iris, specular catchlights, real eyelid blinking & gaze drift)
 * - Real-time audio-reactive lip-sync mouth morphing (natural closed smile -> dynamic spoken vowel shapes)
 * - Mood-reactive eyebrows, cheek blush & breathing motion for all 6 personas (3 Female + 3 Male).
 */
@Composable
fun AuraLiveAvatarCanvas(
    persona: AuraSquadPersona,
    moodId: String,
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

    val mLow = moodId.lowercase()
    val isAngry = mLow.contains("angry") || mLow.contains("fierce")
    val isSpicy = mLow.contains("spicy") || mLow.contains("jealous") || mLow.contains("obhiman")
    val isHappy = mLow.contains("happy") || mLow.contains("cheerful") || mLow.contains("playful") || mLow.contains("romantic") || mLow.contains("partner")

    val rawVoice = when {
        isSpeaking -> (0.24f + outputEnergy * 1.25f).coerceIn(0.12f, 1.0f)
        isListening -> (0.10f + inputEnergy * 0.70f).coerceIn(0f, 0.85f)
        else -> 0f
    }
    val voiceAmp by animateFloatAsState(
        targetValue = rawVoice,
        animationSpec = tween(65),
        label = "live2DMouth"
    )

    val inf = rememberInfiniteTransition(label = "live2DClock")
    val breath by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "live2DBreath"
    )
    val swayPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart),
        label = "live2DSway"
    )
    val speechCadence by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(720, easing = LinearEasing), RepeatMode.Restart),
        label = "live2DCadence"
    )
    val blinkClock by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing), RepeatMode.Restart),
        label = "live2DBlink"
    )

    // Smooth natural eyelid blink (1f = fully open, 0.04f = closed)
    val eyeOpen = when {
        blinkClock in 0.90f..0.935f -> 1f - ((blinkClock - 0.90f) / 0.035f)
        blinkClock in 0.935f..0.97f -> (blinkClock - 0.935f) / 0.035f
        else -> 1f
    }.coerceIn(0.05f, 1f)

    val pal = remember(persona.id) {
        when (persona.id) {
            "aura_prime" -> AvatarPalette(
                bgTop = Color(0xFFF6F7FF), bgBottom = Color(0xFFE4E7FF),
                hairDark = Color(0xFF1F223A), hairLight = Color(0xFF4F5588),
                eyeMain = Color(0xFF4F46E5), eyeGlow = Color(0xFFA5B4FC),
                outfitMain = Color(0xFF8B85D6), outfitAccent = Color(0xFFFFFFFF),
                skinLight = Color(0xFFFFEFE6), skinShade = Color(0xFFF4D1C0)
            )
            "nova" -> AvatarPalette(
                bgTop = Color(0xFFF2FDFB), bgBottom = Color(0xFFD5F5EE),
                hairDark = Color(0xFF163238), hairLight = Color(0xFF2D7A7E),
                eyeMain = Color(0xFF0D9488), eyeGlow = Color(0xFF5EEAD4),
                outfitMain = Color(0xFFFFFFFF), outfitAccent = Color(0xFF14B8A6),
                skinLight = Color(0xFFFFF0E8), skinShade = Color(0xFFF3D4C5)
            )
            "lyra" -> AvatarPalette(
                bgTop = Color(0xFFFFF5F7), bgBottom = Color(0xFFFEE2E8),
                hairDark = Color(0xFF432824), hairLight = Color(0xFF8A5449),
                eyeMain = Color(0xFFE11D48), eyeGlow = Color(0xFFFDA4AF),
                outfitMain = Color(0xFFF8B4C4), outfitAccent = Color(0xFFFFF1F2),
                skinLight = Color(0xFFFFF0E8), skinShade = Color(0xFFF6D2C3)
            )
            "apex" -> AvatarPalette(
                bgTop = Color(0xFFFFFBF2), bgBottom = Color(0xFFFEF0D1),
                hairDark = Color(0xFF1F2430), hairLight = Color(0xFF4B5563),
                eyeMain = Color(0xFFD97706), eyeGlow = Color(0xFFFCD34D),
                outfitMain = Color(0xFF263042), outfitAccent = Color(0xFFD97706),
                skinLight = Color(0xFFFFECDF), skinShade = Color(0xFFECC6B1)
            )
            "vex" -> AvatarPalette(
                bgTop = Color(0xFFF8F5FF), bgBottom = Color(0xFFE8DEFF),
                hairDark = Color(0xFF181426), hairLight = Color(0xFF5B3A8C),
                eyeMain = Color(0xFF9333EA), eyeGlow = Color(0xFFD8B4FE),
                outfitMain = Color(0xFF1E1B2E), outfitAccent = Color(0xFFA855F7),
                skinLight = Color(0xFFFCECE2), skinShade = Color(0xFFEAC8B8)
            )
            "shadow" -> AvatarPalette(
                bgTop = Color(0xFFF2FBF7), bgBottom = Color(0xFFD8F3E8),
                hairDark = Color(0xFF0F1A1C), hairLight = Color(0xFF284B47),
                eyeMain = Color(0xFF059669), eyeGlow = Color(0xFF6EE7B7),
                outfitMain = Color(0xFF132226), outfitAccent = Color(0xFF10B981),
                skinLight = Color(0xFFFBEDE4), skinShade = Color(0xFFE7C8B8)
            )
            else -> AvatarPalette( // ULTRON
                bgTop = Color(0xFFF8F4F5), bgBottom = Color(0xFFECD8DC),
                hairDark = Color(0xFF333945), hairLight = Color(0xFF8B95A5),
                eyeMain = Color(0xFFDC2626), eyeGlow = Color(0xFFFCA5A5),
                outfitMain = Color(0xFF232730), outfitAccent = Color(0xFFEF4444),
                skinLight = Color(0xFFF9EAE2), skinShade = Color(0xFFE4C5B6)
            )
        }
    }

    val lineColor = Color(0xFF2A2633)
    val frameShape = RoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .shadow(
                elevation = if (isSpeaking) 20.dp else 12.dp,
                shape = frameShape,
                ambientColor = pal.eyeMain.copy(alpha = 0.28f),
                spotColor = pal.eyeMain.copy(alpha = 0.38f)
            )
            .clip(frameShape)
            .background(Brush.verticalGradient(listOf(pal.bgTop, pal.bgBottom)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f

            val breathY = (breath - 0.5f) * -4.2f
            val headTilt = sin(swayPhase) * (2.6f + if (isSpeaking) voiceAmp * 2.2f else 0f)
            val hairLag = sin(swayPhase - 0.55f) * (5.5f + if (isSpeaking) voiceAmp * 3.0f else 0f)
            val gazeX = sin(swayPhase * 0.8f) * 2.8f
            val gazeY = if (isThinking) -2.2f else sin(swayPhase * 0.5f) * 1.1f

            // 1. Soft Luxury Pearl Studio Gradient Background
            drawRect(
                brush = Brush.verticalGradient(listOf(pal.bgTop, pal.bgBottom))
            )
            // Soft ambient halo behind head
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        pal.eyeGlow.copy(alpha = 0.34f + voiceAmp * 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(cx, h * 0.42f),
                    radius = w * 0.44f
                ),
                radius = w * 0.44f,
                center = Offset(cx, h * 0.42f)
            )

            // 2. Back Hair Layer (Female long flowing hair with delayed spring sway)
            val headCy = h * 0.41f + breathY
            val headRx = w * (if (isFemale) 0.195f else 0.188f)
            val headRy = h * (if (isFemale) 0.215f else 0.218f)

            if (isFemale) {
                val backHair = Path().apply {
                    moveTo(cx - headRx * 1.24f, headCy - headRy * 0.20f)
                    cubicTo(
                        cx - headRx * 1.55f + hairLag * 0.6f, headCy + headRy * 0.70f,
                        cx - headRx * 1.42f + hairLag, headCy + headRy * 1.65f,
                        cx - headRx * 0.92f + hairLag * 1.1f, h * 0.98f
                    )
                    lineTo(cx + headRx * 0.92f + hairLag * 1.1f, h * 0.98f)
                    cubicTo(
                        cx + headRx * 1.42f + hairLag, headCy + headRy * 1.65f,
                        cx + headRx * 1.55f + hairLag * 0.6f, headCy + headRy * 0.70f,
                        cx + headRx * 1.24f, headCy - headRy * 0.20f
                    )
                    close()
                }
                drawPath(
                    backHair,
                    brush = Brush.verticalGradient(listOf(pal.hairDark, pal.hairLight, pal.hairDark))
                )
                drawPath(backHair, color = lineColor.copy(alpha = 0.45f), style = Stroke(2.2f))
            }

            // 3. Clean Half-Body Shoulders & Modern Outfit (Relaxed natural posture, ZERO awkward hands)
            val shoulderTopY = h * 0.675f + breathY * 0.65f
            val shoulderW = w * (if (isFemale) 0.34f else 0.41f)
            val torsoPath = Path().apply {
                moveTo(cx - shoulderW * 0.42f, shoulderTopY)
                quadraticBezierTo(cx - shoulderW * 0.92f, shoulderTopY + h * 0.03f, cx - shoulderW, shoulderTopY + h * 0.14f)
                lineTo(cx - shoulderW * 1.04f, h * 1.05f)
                lineTo(cx + shoulderW * 1.04f, h * 1.05f)
                lineTo(cx + shoulderW, shoulderTopY + h * 0.14f)
                quadraticBezierTo(cx + shoulderW * 0.92f, shoulderTopY + h * 0.03f, cx + shoulderW * 0.42f, shoulderTopY)
                close()
            }
            drawPath(
                torsoPath,
                brush = Brush.verticalGradient(
                    listOf(pal.outfitMain, pal.outfitMain.copy(alpha = 0.88f)),
                    startY = shoulderTopY,
                    endY = h
                )
            )
            drawPath(torsoPath, color = lineColor.copy(alpha = 0.55f), style = Stroke(2.4f, join = StrokeJoin.Round))

            // Clean Inner Shirt / Collar / Tactical Trim
            val innerCollar = Path().apply {
                moveTo(cx - w * 0.105f, shoulderTopY + 2f)
                quadraticBezierTo(cx, shoulderTopY + h * 0.14f, cx + w * 0.105f, shoulderTopY + 2f)
                lineTo(cx + w * 0.085f, h * 1.04f)
                lineTo(cx - w * 0.085f, h * 1.04f)
                close()
            }
            drawPath(innerCollar, color = pal.outfitAccent.copy(alpha = if (isFemale) 0.95f else 0.22f))
            // Crisp collar / lapel lines
            drawLine(
                color = pal.outfitAccent.copy(alpha = 0.85f),
                start = Offset(cx - w * 0.11f, shoulderTopY + 2f),
                end = Offset(cx, shoulderTopY + h * 0.125f),
                strokeWidth = 3.2f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = pal.outfitAccent.copy(alpha = 0.85f),
                start = Offset(cx + w * 0.11f, shoulderTopY + 2f),
                end = Offset(cx, shoulderTopY + h * 0.125f),
                strokeWidth = 3.2f,
                cap = StrokeCap.Round
            )

            // 4. Clean Sculpted Neck + Soft Chin Shadow
            val neckW = w * (if (isFemale) 0.072f else 0.092f)
            val neckPath = Path().apply {
                moveTo(cx - neckW, headCy + headRy * 0.72f)
                lineTo(cx - neckW * 1.12f, shoulderTopY + h * 0.045f)
                quadraticBezierTo(cx, shoulderTopY + h * 0.095f, cx + neckW * 1.12f, shoulderTopY + h * 0.045f)
                lineTo(cx + neckW, headCy + headRy * 0.72f)
                close()
            }
            drawPath(
                neckPath,
                brush = Brush.verticalGradient(
                    listOf(pal.skinShade, pal.skinLight),
                    startY = headCy + headRy * 0.72f,
                    endY = shoulderTopY + h * 0.08f
                )
            )
            drawPath(neckPath, color = lineColor.copy(alpha = 0.38f), style = Stroke(1.8f))

            // 5. Head Rig (Rotates smoothly around neck pivot with natural head tilt)
            rotate(degrees = headTilt, pivot = Offset(cx, headCy + headRy * 0.85f)) {
                // Soft Ears
                for (side in listOf(-1f, 1f)) {
                    drawOval(
                        color = pal.skinShade,
                        topLeft = Offset(cx + side * headRx * 0.92f - 7f, headCy + headRy * 0.02f),
                        size = Size(14f, 22f)
                    )
                }

                // Clean Soft-Anime Face Contour (smooth tapered jawline & chin)
                val facePath = Path().apply {
                    moveTo(cx - headRx, headCy - headRy * 0.15f)
                    cubicTo(
                        cx - headRx * 1.02f, headCy - headRy * 1.05f,
                        cx + headRx * 1.02f, headCy - headRy * 1.05f,
                        cx + headRx, headCy - headRy * 0.15f
                    )
                    cubicTo(
                        cx + headRx * 0.96f, headCy + headRy * 0.54f,
                        cx + headRx * (if (isFemale) 0.44f else 0.52f), headCy + headRy * 0.95f,
                        cx, headCy + headRy * 1.02f
                    )
                    cubicTo(
                        cx - headRx * (if (isFemale) 0.44f else 0.52f), headCy + headRy * 0.95f,
                        cx - headRx * 0.96f, headCy + headRy * 0.54f,
                        cx - headRx, headCy - headRy * 0.15f
                    )
                    close()
                }
                drawPath(
                    facePath,
                    brush = Brush.verticalGradient(
                        listOf(pal.skinLight, pal.skinLight, pal.skinShade.copy(alpha = 0.85f)),
                        startY = headCy - headRy,
                        endY = headCy + headRy * 1.05f
                    )
                )
                drawPath(facePath, color = lineColor.copy(alpha = 0.52f), style = Stroke(2.2f))

                // Soft Cheek Blush (warmer when happy/spicy/romantic)
                val blushAlpha = when {
                    isSpicy -> 0.42f
                    isHappy -> 0.30f
                    isFemale -> 0.22f
                    else -> 0.10f
                }
                for (side in listOf(-1f, 1f)) {
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFFF7A90).copy(alpha = blushAlpha), Color.Transparent),
                            center = Offset(cx + side * headRx * 0.50f, headCy + headRy * 0.26f),
                            radius = headRx * 0.30f
                        ),
                        topLeft = Offset(cx + side * headRx * 0.50f - headRx * 0.28f, headCy + headRy * 0.14f),
                        size = Size(headRx * 0.56f, headRy * 0.24f)
                    )
                }

                // Subtle Ultron Cyber-Line Accent on Temple
                if (isUltron) {
                    val mark = Path().apply {
                        moveTo(cx + headRx * 0.65f, headCy - headRy * 0.25f)
                        lineTo(cx + headRx * 0.80f, headCy - headRy * 0.08f)
                        lineTo(cx + headRx * 0.72f, headCy + headRy * 0.15f)
                    }
                    drawPath(mark, color = Color(0xFFEF4444).copy(alpha = 0.80f), style = Stroke(2.2f, cap = StrokeCap.Round))
                }

                // 6. Multi-Layer Expressive Anime Eyes + Real Eyelid Blinking
                val eyeY = headCy + headRy * 0.06f
                val eyeSpacing = headRx * 0.44f
                val eyeW = headRx * (if (isFemale) 0.28f else 0.25f)
                val eyeH = headRy * (if (isFemale) 0.23f else 0.17f) * eyeOpen

                for (side in listOf(-1f, 1f)) {
                    val ex = cx + side * eyeSpacing
                    if (eyeOpen < 0.18f) {
                        // Crisp closed blink lash curve
                        val closed = Path().apply {
                            moveTo(ex - eyeW, eyeY)
                            quadraticBezierTo(ex, eyeY + (if (isHappy) -5f else 5f), ex + eyeW, eyeY)
                        }
                        drawPath(closed, color = lineColor, style = Stroke(3.0f, cap = StrokeCap.Round))
                    } else {
                        // Sclera (soft white)
                        drawOval(
                            color = Color.White,
                            topLeft = Offset(ex - eyeW, eyeY - eyeH),
                            size = Size(eyeW * 2f, eyeH * 2f)
                        )
                        // Gradient Iris
                        val irisR = (eyeH * 0.86f).coerceAtMost(eyeW * 0.72f)
                        val ix = ex + gazeX
                        val iy = eyeY + gazeY
                        drawCircle(
                            brush = Brush.verticalGradient(
                                listOf(pal.eyeMain, pal.eyeGlow),
                                startY = iy - irisR,
                                endY = iy + irisR
                            ),
                            radius = irisR,
                            center = Offset(ix, iy)
                        )
                        // Deep Pupil
                        drawCircle(
                            color = Color(0xFF14111F),
                            radius = irisR * 0.46f,
                            center = Offset(ix, iy)
                        )
                        // Dual Anime Specular Catchlights
                        drawCircle(
                            color = Color.White.copy(alpha = 0.96f),
                            radius = irisR * 0.28f,
                            center = Offset(ix - irisR * 0.34f, iy - irisR * 0.32f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.75f),
                            radius = irisR * 0.14f,
                            center = Offset(ix + irisR * 0.30f, iy + irisR * 0.28f)
                        )
                        // Curved Upper Eyelash Arc
                        val lash = Path().apply {
                            moveTo(ex - eyeW * 1.06f, eyeY - eyeH * 0.12f)
                            quadraticBezierTo(ex, eyeY - eyeH * 1.32f, ex + eyeW * 1.06f, eyeY - eyeH * 0.12f)
                        }
                        drawPath(lash, color = lineColor, style = Stroke(if (isFemale) 3.6f else 3.0f, cap = StrokeCap.Round))
                    }

                    // Dynamic Mood-Reactive Eyebrows
                    val browY = eyeY - headRy * 0.30f - (if (isHappy) 2.5f else 0f)
                    val innerDrop = when {
                        isAngry -> 6.5f
                        isSpicy -> 3.8f
                        isThinking && side > 0 -> -3.5f
                        else -> 0f
                    }
                    val brow = Path().apply {
                        moveTo(ex - side * eyeW * 0.92f, browY + innerDrop)
                        quadraticBezierTo(ex, browY - 4.5f, ex + side * eyeW * 0.95f, browY - innerDrop * 0.35f)
                    }
                    drawPath(brow, color = pal.hairDark, style = Stroke(if (isFemale) 2.4f else 3.2f, cap = StrokeCap.Round))
                }

                // Delicate Minimalist Nose
                drawLine(
                    color = pal.skinShade.copy(alpha = 0.95f),
                    start = Offset(cx, headCy + headRy * 0.26f),
                    end = Offset(cx - 1.5f, headCy + headRy * 0.35f),
                    strokeWidth = 2.0f,
                    cap = StrokeCap.Round
                )

                // 7. Real-Time Audio-Reactive Lip-Sync Mouth (Zero Glitch, Smooth Vowel Morphing)
                val mouthY = headCy + headRy * 0.58f
                val cadence = 0.45f + 0.55f * ((sin(speechCadence) + 1f) * 0.5f)
                val openAmt = if (isSpeaking) (voiceAmp * cadence).coerceIn(0.08f, 1.0f) else 0f

                if (openAmt > 0.10f) {
                    val mW = headRx * (0.20f + openAmt * 0.16f)
                    val mH = headRy * (0.06f + openAmt * 0.18f)
                    val mouthShape = Path().apply {
                        moveTo(cx - mW, mouthY)
                        quadraticBezierTo(cx, mouthY - mH * 0.45f, cx + mW, mouthY)
                        quadraticBezierTo(cx, mouthY + mH * 1.45f, cx - mW, mouthY)
                        close()
                    }
                    drawPath(mouthShape, color = Color(0xFF7F2438))
                    // Soft inner tongue highlight
                    drawOval(
                        color = Color(0xFFE56B84),
                        topLeft = Offset(cx - mW * 0.52f, mouthY + mH * 0.28f),
                        size = Size(mW * 1.04f, mH * 0.65f)
                    )
                    // Upper teeth highlight when wide open
                    if (openAmt > 0.42f) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.92f),
                            start = Offset(cx - mW * 0.55f, mouthY + 1.2f),
                            end = Offset(cx + mW * 0.55f, mouthY + 1.2f),
                            strokeWidth = 2.6f,
                            cap = StrokeCap.Round
                        )
                    }
                    drawPath(mouthShape, color = lineColor.copy(alpha = 0.72f), style = Stroke(1.9f, join = StrokeJoin.Round))
                } else {
                    // Clean Natural Expression Smile / Attitude Curve
                    val mW = headRx * 0.22f
                    val smileCurve = when {
                        isAngry -> -4.5f
                        isSpicy -> 1.8f
                        isHappy -> 7.0f
                        else -> 4.5f
                    }
                    val smile = Path().apply {
                        moveTo(cx - mW, mouthY)
                        quadraticBezierTo(cx, mouthY + smileCurve, cx + mW, mouthY)
                    }
                    drawPath(smile, color = Color(0xFF6B3A42), style = Stroke(2.4f, cap = StrokeCap.Round))
                }

                // 8. Front Hair Crown, Layered Bangs & Side Locks (with Spring-Delayed Sway)
                val crownPath = Path().apply {
                    moveTo(cx - headRx * 1.15f, headCy - headRy * 0.05f)
                    cubicTo(
                        cx - headRx * 1.22f, headCy - headRy * 1.25f,
                        cx + headRx * 1.22f, headCy - headRy * 1.25f,
                        cx + headRx * 1.15f, headCy - headRy * 0.05f
                    )
                    // Sweeping front bangs across forehead
                    quadraticBezierTo(cx + headRx * 0.75f, headCy - headRy * 0.42f, cx + headRx * 0.45f + hairLag * 0.2f, headCy - headRy * 0.16f)
                    quadraticBezierTo(cx + headRx * 0.15f, headCy - headRy * 0.45f, cx + hairLag * 0.25f, headCy - headRy * 0.12f)
                    quadraticBezierTo(cx - headRx * 0.28f, headCy - headRy * 0.48f, cx - headRx * 0.55f + hairLag * 0.2f, headCy - headRy * 0.16f)
                    quadraticBezierTo(cx - headRx * 0.85f, headCy - headRy * 0.40f, cx - headRx * 1.15f, headCy - headRy * 0.05f)
                    close()
                }
                drawPath(
                    crownPath,
                    brush = Brush.verticalGradient(
                        listOf(pal.hairDark, pal.hairLight, pal.hairDark),
                        startY = headCy - headRy * 1.18f,
                        endY = headCy
                    )
                )
                drawPath(crownPath, color = lineColor.copy(alpha = 0.55f), style = Stroke(2.0f, join = StrokeJoin.Round))

                // Soft Hair Shine Highlight Arc
                val shine = Path().apply {
                    moveTo(cx - headRx * 0.58f, headCy - headRy * 0.68f)
                    quadraticBezierTo(cx, headCy - headRy * 0.82f, cx + headRx * 0.58f, headCy - headRy * 0.68f)
                }
                drawPath(shine, color = Color.White.copy(alpha = 0.22f), style = Stroke(4.5f, cap = StrokeCap.Round))

                // Framing Side Hair Locks (Female: sleek shoulder locks; Male: neat temple taper)
                for (side in listOf(-1f, 1f)) {
                    val lockLen = if (isFemale) headRy * 1.55f else headRy * 0.52f
                    val lock = Path().apply {
                        moveTo(cx + side * headRx * 0.96f, headCy - headRy * 0.24f)
                        quadraticBezierTo(
                            cx + side * headRx * 1.24f + hairLag * 0.35f,
                            headCy + lockLen * 0.45f,
                            cx + side * headRx * (if (isFemale) 0.88f else 0.92f) + hairLag * 0.55f,
                            headCy + lockLen
                        )
                        quadraticBezierTo(
                            cx + side * headRx * 0.82f,
                            headCy + lockLen * 0.40f,
                            cx + side * headRx * 0.78f,
                            headCy - headRy * 0.18f
                        )
                        close()
                    }
                    drawPath(lock, color = pal.hairDark)
                }
            }

            // 9. Clean Outer Mood-Reactive Pearl Border
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(
                        pal.eyeMain.copy(alpha = 0.35f + voiceAmp * 0.45f),
                        pal.eyeGlow.copy(alpha = 0.45f + voiceAmp * 0.35f),
                        pal.eyeMain.copy(alpha = 0.35f + voiceAmp * 0.45f)
                    )
                ),
                cornerRadius = CornerRadius(34.dp.toPx(), 34.dp.toPx()),
                style = Stroke(width = if (isSpeaking) 4.5f else 2.5f)
            )
        }

        // Crisp Status Badge
        val stateTag = when {
            isSpeaking -> "SPEAKING"
            isThinking -> "THINKING"
            isListening -> "LISTENING"
            else -> "LIVE 2D"
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xE8FFFFFF),
            border = BorderStroke(1.dp, pal.eyeMain.copy(alpha = 0.38f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        ) {
            Text(
                text = "${persona.name} · $stateTag",
                color = Color(0xFF1E293B),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
            )
        }
    }
}
