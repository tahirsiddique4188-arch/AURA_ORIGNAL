package com.auraos.tahir.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoodBad
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.system.AuraPhysicalGesture
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class ActiveReactionEvent(
    val gesture: AuraPhysicalGesture,
    val id: Long
)

/**
 * Pure vector Compose particle & glass pill overlay for AURA OS v16.3 Physical & Emotional Reactions.
 */
@Composable
fun AuraReactionOverlay(
    event: ActiveReactionEvent?,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(1f) }

    LaunchedEffect(event?.id) {
        if (event != null) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 2000, easing = LinearEasing)
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (event != null && progress.value < 0.99f) {
            val p = progress.value
            val fade = (1f - p).coerceIn(0f, 1f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.44f
                val minDim = minOf(size.width, size.height)

                when (event.gesture) {
                    AuraPhysicalGesture.HEAD_PAT, AuraPhysicalGesture.BLUSH_HEART -> {
                        val offsets = listOf(-0.24f, -0.10f, 0.04f, 0.16f, 0.26f)
                        offsets.forEachIndexed { idx, xFrac ->
                            val localP = ((p * 1.25f) - idx * 0.08f).coerceIn(0f, 1f)
                            if (localP > 0f) {
                                val hx = cx + xFrac * minDim + sin(localP * 6f + idx) * 14f
                                val hy = cy - minDim * 0.12f - localP * minDim * 0.28f
                                val alpha = (1f - localP) * 0.9f
                                drawVectorHeart(
                                    center = Offset(hx, hy),
                                    radius = (11f + (idx % 3) * 4f) * (0.7f + 0.3f * sin(localP * PI.toFloat())),
                                    color = if (idx % 2 == 0) Color(0xFFF472B6).copy(alpha = alpha) else Color(0xFFFB7185).copy(alpha = alpha)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.ANGRY_FLAME, AuraPhysicalGesture.JEALOUS_GLARE -> {
                        // Fiery crimson/orange shockwave + rising anger sparks
                        for (ring in 0 until 2) {
                            val rp = ((p * 1.5f) - ring * 0.18f).coerceIn(0f, 1f)
                            if (rp > 0f && rp < 1f) {
                                drawCircle(
                                    color = Color(0xFFEF4444).copy(alpha = (1f - rp) * 0.7f),
                                    radius = minDim * (0.12f + rp * 0.40f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 5f * (1f - rp) + 1.5f)
                                )
                            }
                        }
                        val offsets = listOf(-0.26f, -0.14f, 0.0f, 0.14f, 0.26f)
                        offsets.forEachIndexed { idx, xFrac ->
                            val localP = ((p * 1.3f) - idx * 0.06f).coerceIn(0f, 1f)
                            if (localP > 0f) {
                                val fx = cx + xFrac * minDim + sin(localP * 10f + idx) * 10f
                                val fy = cy - localP * minDim * 0.34f
                                drawVectorSparkle(
                                    center = Offset(fx, fy),
                                    radius = (12f - localP * 5f).coerceAtLeast(3f),
                                    color = if (idx % 2 == 0) Color(0xFFEF4444).copy(alpha = 1f - localP) else Color(0xFFF97316).copy(alpha = 1f - localP)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.SPICY_SPARK -> {
                        for (i in 0 until 8) {
                            val angle = i * (2.0 * PI / 8.0) + p * 2.2
                            val dist = minDim * (0.10f + p * 0.32f)
                            val sx = cx + (cos(angle) * dist).toFloat()
                            val sy = cy + (sin(angle) * dist).toFloat()
                            drawVectorSparkle(
                                center = Offset(sx, sy),
                                radius = 11f * fade + 3f,
                                color = if (i % 2 == 0) Color(0xFFF59E0B).copy(alpha = fade) else Color(0xFFEC4899).copy(alpha = fade)
                            )
                        }
                    }

                    AuraPhysicalGesture.OBHIMAN_POUT -> {
                        for (ring in 0 until 2) {
                            val rp = ((p * 1.1f) - ring * 0.2f).coerceIn(0f, 1f)
                            if (rp > 0f && rp < 1f) {
                                drawCircle(
                                    color = Color(0xFF6366F1).copy(alpha = (1f - rp) * 0.45f),
                                    radius = minDim * (0.14f + rp * 0.30f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 3.5f * (1f - rp) + 1f)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.TEARY_SAD -> {
                        val drops = listOf(-0.18f, -0.06f, 0.06f, 0.18f)
                        drops.forEachIndexed { idx, xFrac ->
                            val localP = ((p * 1.2f) - idx * 0.1f).coerceIn(0f, 1f)
                            if (localP > 0f) {
                                val dx = cx + xFrac * minDim
                                val dy = cy - minDim * 0.15f + localP * minDim * 0.32f
                                drawCircle(
                                    color = Color(0xFF38BDF8).copy(alpha = (1f - localP) * 0.8f),
                                    radius = 6f,
                                    center = Offset(dx, dy)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.SHAKE_DIZZY -> {
                        val orbitRx = minDim * 0.26f
                        val orbitRy = minDim * 0.09f
                        val topY = cy - minDim * 0.22f
                        drawOvalRing(cx, topY, orbitRx, orbitRy, Color(0xFF38BDF8).copy(alpha = fade * 0.45f))
                        for (i in 0 until 5) {
                            val angle = p * 4.5 * PI + (i * 2.0 * PI / 5.0)
                            val sx = cx + (cos(angle) * orbitRx).toFloat()
                            val sy = topY + (sin(angle) * orbitRy).toFloat()
                            drawVectorSparkle(
                                center = Offset(sx, sy),
                                radius = 10f + (i % 2) * 4f,
                                color = if (i % 2 == 0) Color(0xFFFBBF24).copy(alpha = fade) else Color(0xFF22D3EE).copy(alpha = fade)
                            )
                        }
                    }

                    AuraPhysicalGesture.BACK_TAP -> {
                        for (ring in 0 until 3) {
                            val rp = ((p * 1.35f) - ring * 0.16f).coerceIn(0f, 1f)
                            if (rp > 0f && rp < 1f) {
                                drawCircle(
                                    color = Color(0xFF38BDF8).copy(alpha = (1f - rp) * 0.65f),
                                    radius = minDim * (0.10f + rp * 0.38f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 4f * (1f - rp) + 1.2f)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.PROXIMITY_WAVE -> {
                        for (i in 0 until 6) {
                            val angle = -PI * 0.85 + (i * PI * 0.7 / 5.0)
                            val dist = minDim * (0.14f + p * 0.24f)
                            val sx = cx + (cos(angle) * dist).toFloat()
                            val sy = cy - minDim * 0.10f + (sin(angle) * dist).toFloat()
                            drawVectorSparkle(
                                center = Offset(sx, sy),
                                radius = 12f * fade + 3f,
                                color = Color(0xFFA78BFA).copy(alpha = fade * 0.9f)
                            )
                        }
                    }

                    AuraPhysicalGesture.POKE_TICKLE -> {
                        for (i in 0 until 8) {
                            val angle = i * (2.0 * PI / 8.0) + p * 1.4
                            val dist = minDim * (0.08f + p * 0.28f)
                            val sx = cx + (cos(angle) * dist).toFloat()
                            val sy = cy + (sin(angle) * dist).toFloat()
                            drawCircle(
                                color = if (i % 2 == 0) Color(0xFFF472B6).copy(alpha = fade) else Color(0xFF38BDF8).copy(alpha = fade),
                                radius = 6f * fade + 2f,
                                center = Offset(sx, sy)
                            )
                        }
                    }

                    AuraPhysicalGesture.CHARGING_SURGE -> {
                        for (ring in 0 until 3) {
                            val rp = ((p * 1.4f) - ring * 0.18f).coerceIn(0f, 1f)
                            if (rp > 0f && rp < 1f) {
                                drawCircle(
                                    color = Color(0xFF10B981).copy(alpha = (1f - rp) * 0.72f),
                                    radius = minDim * (0.12f + rp * 0.40f),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 5f * (1f - rp) + 1.5f)
                                )
                            }
                        }
                    }

                    AuraPhysicalGesture.FLIP_SLEEP -> {
                        drawCircle(
                            color = Color(0xFF818CF8).copy(alpha = fade * 0.35f),
                            radius = minDim * (0.18f + p * 0.22f),
                            center = Offset(cx, cy),
                            style = Stroke(width = 3f)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = event != null && progress.value < 0.92f,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
            exit = fadeOut(tween(260)) + scaleOut(targetScale = 0.9f, animationSpec = tween(260)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp)
        ) {
            val g = event?.gesture ?: AuraPhysicalGesture.HEAD_PAT
            val tint = when (g) {
                AuraPhysicalGesture.HEAD_PAT, AuraPhysicalGesture.BLUSH_HEART -> Color(0xFFEC4899)
                AuraPhysicalGesture.ANGRY_FLAME, AuraPhysicalGesture.JEALOUS_GLARE -> Color(0xFFDC2626)
                AuraPhysicalGesture.SPICY_SPARK -> Color(0xFFEA580C)
                AuraPhysicalGesture.OBHIMAN_POUT -> Color(0xFF6366F1)
                AuraPhysicalGesture.TEARY_SAD -> Color(0xFF0284C7)
                AuraPhysicalGesture.SHAKE_DIZZY -> Color(0xFFF59E0B)
                AuraPhysicalGesture.BACK_TAP -> Color(0xFF0284C7)
                AuraPhysicalGesture.PROXIMITY_WAVE -> Color(0xFF7C3AED)
                AuraPhysicalGesture.POKE_TICKLE -> Color(0xFFDB2777)
                AuraPhysicalGesture.CHARGING_SURGE -> Color(0xFF059669)
                AuraPhysicalGesture.FLIP_SLEEP -> Color(0xFF4F46E5)
            }
            val icon = when (g) {
                AuraPhysicalGesture.HEAD_PAT, AuraPhysicalGesture.BLUSH_HEART -> Icons.Rounded.Favorite
                AuraPhysicalGesture.ANGRY_FLAME, AuraPhysicalGesture.JEALOUS_GLARE -> Icons.Rounded.LocalFireDepartment
                AuraPhysicalGesture.SPICY_SPARK -> Icons.Rounded.Whatshot
                AuraPhysicalGesture.OBHIMAN_POUT -> Icons.Rounded.MoodBad
                AuraPhysicalGesture.TEARY_SAD -> Icons.Rounded.WaterDrop
                AuraPhysicalGesture.SHAKE_DIZZY -> Icons.Rounded.Vibration
                AuraPhysicalGesture.BACK_TAP -> Icons.Rounded.Sensors
                AuraPhysicalGesture.PROXIMITY_WAVE -> Icons.Rounded.AutoAwesome
                AuraPhysicalGesture.POKE_TICKLE -> Icons.Rounded.TouchApp
                AuraPhysicalGesture.CHARGING_SURGE -> Icons.Rounded.Bolt
                AuraPhysicalGesture.FLIP_SLEEP -> Icons.Rounded.Bedtime
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.93f),
                border = BorderStroke(1.2.dp, tint.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = g.label,
                        color = AuraColors.InkPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawVectorHeart(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        val x = center.x
        val y = center.y
        moveTo(x, y + radius * 0.75f)
        cubicTo(
            x - radius * 1.2f, y + radius * 0.05f,
            x - radius * 1.15f, y - radius * 0.95f,
            x, y - radius * 0.30f
        )
        cubicTo(
            x + radius * 1.15f, y - radius * 0.95f,
            x + radius * 1.2f, y + radius * 0.05f,
            x, y + radius * 0.75f
        )
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawVectorSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        val x = center.x
        val y = center.y
        val inner = radius * 0.28f
        moveTo(x, y - radius)
        lineTo(x + inner, y - inner)
        lineTo(x + radius, y)
        lineTo(x + inner, y + inner)
        lineTo(x, y + radius)
        lineTo(x - inner, y + inner)
        lineTo(x - radius, y)
        lineTo(x - inner, y - inner)
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawOvalRing(cx: Float, cy: Float, rx: Float, ry: Float, color: Color) {
    val path = Path()
    val steps = 36
    for (i in 0..steps) {
        val a = i * (2.0 * PI / steps)
        val px = cx + (cos(a) * rx).toFloat()
        val py = cy + (sin(a) * ry).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    drawPath(path = path, color = color, style = Stroke(width = 2.5f))
}
