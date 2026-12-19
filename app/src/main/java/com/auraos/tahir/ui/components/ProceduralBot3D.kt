package com.auraos.tahir.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class BotVisualPalette(
    val accent: Color,
    val accentGlow: Color,
    val shellTint: Color
)

fun botPaletteFor(agentId: String): BotVisualPalette = when (agentId) {
    "ui_navigator" -> BotVisualPalette(Color(0xFF06B6D4), Color(0xFF67E8F9), Color(0xFFE0F7FA))
    "comms_agent" -> BotVisualPalette(Color(0xFF10B981), Color(0xFF6EE7B7), Color(0xFFE6FAF3))
    "pc_commander" -> BotVisualPalette(Color(0xFF6366F1), Color(0xFFA5B4FC), Color(0xFFECEEFF))
    "vision_sense" -> BotVisualPalette(Color(0xFF3B82F6), Color(0xFF93C5FD), Color(0xFFE8F2FF))
    "web_research" -> BotVisualPalette(Color(0xFFF59E0B), Color(0xFFFCD34D), Color(0xFFFFF8E6))
    "file_media" -> BotVisualPalette(Color(0xFFEC4899), Color(0xFFF9A8D4), Color(0xFFFDECF5))
    "scheduler" -> BotVisualPalette(Color(0xFF8B5CF6), Color(0xFFC4B5FD), Color(0xFFF3EEFF))
    "system_guard" -> BotVisualPalette(Color(0xFF14B8A6), Color(0xFF5EEAD4), Color(0xFFE6FBF8))
    "workspace_agent" -> BotVisualPalette(Color(0xFF2563EB), Color(0xFF93C5FD), Color(0xFFEFF6FF))
    "youtube_agent" -> BotVisualPalette(Color(0xFFEF4444), Color(0xFFFCA5A5), Color(0xFFFEF2F2))
    "screen_recorder" -> BotVisualPalette(Color(0xFFD946EF), Color(0xFFF0ABFC), Color(0xFFFDF4FF))
    "setup_architect" -> BotVisualPalette(Color(0xFF0EA5E9), Color(0xFF7DD3FC), Color(0xFFF0F9FF))
    "screen_vision_guide" -> BotVisualPalette(Color(0xFF0284C7), Color(0xFF7DD3FC), Color(0xFFE0F2FE))
    "social_publisher" -> BotVisualPalette(Color(0xFFF97316), Color(0xFFFDBA74), Color(0xFFFFF7ED))
    "memory_keeper" -> BotVisualPalette(Color(0xFF7C3AED), Color(0xFFC4B5FD), Color(0xFFF5F3FF))
    "key_guardian" -> BotVisualPalette(Color(0xFF059669), Color(0xFF6EE7B7), Color(0xFFECFDF5))
    "brain_sync_agent" -> BotVisualPalette(Color(0xFF4F46E5), Color(0xFFA5B4FC), Color(0xFFEEF2FF))
    else -> BotVisualPalette(Color(0xFF6366F1), Color(0xFF67E8F9), Color(0xFFEEF2FF))
}

/**
 * 100% Pure Kotlin + Jetpack Compose 17-Unique-Character 3D Agent Renderer (v8.0).
 * Every single agent has its own distinct silhouette, headgear, visor, body style,
 * and supports 4-directional facing ("front", "left", "right", "back").
 */
@Composable
fun ProceduralBot3D(
    agentId: String,
    isActive: Boolean,
    animPhase: Float,
    modifier: Modifier = Modifier,
    phaseOffset: Float = 0f,
    showWalkingLegs: Boolean = true,
    facing: String = "front"
) {
    val palette = botPaletteFor(agentId)
    val armored = agentId == "pc_commander" || agentId == "system_guard" || agentId == "key_guardian"
    val hover = agentId == "vision_sense" || agentId == "screen_vision_guide" || agentId == "memory_keeper"

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val u = min(w, h)
        if (u <= 1f) return@Canvas

        val t = animPhase + phaseOffset
        val bob = sin(t * 2f) * (u * 0.022f)
        val stride = sin(t * 2.4f)
        val armSwingDeg = stride * (if (isActive) 22f else 13f)
        val lookX = cos(t * 0.9f) * (u * 0.014f)
        val eyeHeightFactor = if (sin(t * 0.55f) > 0.94f) 0.16f else 1f
        val cx = w * 0.5f

        val dirX = when (facing) {
            "left" -> -1f
            "right" -> 1f
            else -> 0f
        }
        val isProfile = facing == "left" || facing == "right"
        val isBack = facing == "back"

        // 1. Ground Shadow
        val shadowW = u * 0.54f
        val shadowH = u * 0.11f
        val shadowCy = h * 0.93f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(palette.accent.copy(alpha = 0.30f), Color(0x281E293B), Color.Transparent),
                center = Offset(cx, shadowCy),
                radius = shadowW * 0.6f
            ),
            topLeft = Offset(cx - shadowW * 0.5f, shadowCy - shadowH * 0.5f),
            size = Size(shadowW, shadowH)
        )

        // 2. Active Aura
        if (isActive) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accentGlow.copy(alpha = 0.44f), Color.Transparent),
                    center = Offset(cx, h * 0.54f + bob),
                    radius = u * 0.48f
                ),
                radius = u * 0.48f,
                center = Offset(cx, h * 0.54f + bob)
            )
        }

        val torsoW = u * (if (isProfile) 0.35f else if (armored) 0.43f else 0.39f)
        val torsoH = u * 0.27f
        val torsoTop = h * 0.49f + bob
        val torsoLeft = cx - torsoW * 0.5f

        // 3. Back Accessories (Wings, Fox Tail, Jetpack, Scholar Cape)
        if (!isBack) {
            when (agentId) {
                "scheduler", "brain_sync_agent" -> {
                    listOf(-1f, 1f).forEach { side ->
                        val wx = cx + side * torsoW * 0.44f
                        val wy = torsoTop + torsoH * 0.36f
                        val wing = Path().apply {
                            moveTo(wx, wy - u * 0.02f)
                            lineTo(wx + side * u * 0.22f, wy - u * 0.14f)
                            lineTo(wx + side * u * 0.16f, wy + u * 0.06f)
                            lineTo(wx, wy + u * 0.05f)
                            close()
                        }
                        drawPath(wing, color = palette.accentGlow.copy(alpha = 0.72f))
                        drawPath(wing, color = palette.accent, style = Stroke(width = (u * 0.013f).coerceAtLeast(1f)))
                    }
                }
                "setup_architect" -> {
                    val tSide = if (isProfile) -dirX else 1f
                    val tx = cx + tSide * torsoW * 0.36f
                    val ty = torsoTop + torsoH * 0.72f
                    val tail = Path().apply {
                        moveTo(tx, ty)
                        quadraticTo(tx + tSide * u * 0.24f, ty - u * 0.02f, tx + tSide * u * 0.16f, ty - u * 0.20f)
                        quadraticTo(tx + tSide * u * 0.08f, ty - u * 0.08f, tx, ty - u * 0.04f)
                        close()
                    }
                    drawPath(tail, color = palette.accentGlow)
                    drawPath(tail, color = palette.accent, style = Stroke(width = (u * 0.012f).coerceAtLeast(1f)))
                }
                "social_publisher" -> {
                    listOf(-1f, 1f).forEach { side ->
                        val jx = cx + side * torsoW * 0.50f
                        val jy = torsoTop + torsoH * 0.14f
                        drawRoundRect(
                            color = Color(0xFF334155),
                            topLeft = Offset(jx - u * 0.048f, jy),
                            size = Size(u * 0.096f, u * 0.18f),
                            cornerRadius = CornerRadius(u * 0.04f, u * 0.04f)
                        )
                        val flame = Path().apply {
                            moveTo(jx - u * 0.035f, jy + u * 0.18f)
                            lineTo(jx + u * 0.035f, jy + u * 0.18f)
                            lineTo(jx, jy + u * (0.28f + (if (isActive) 0.04f else 0f)))
                            close()
                        }
                        drawPath(flame, color = palette.accent)
                    }
                }
                "web_research", "memory_keeper" -> {
                    val cape = Path().apply {
                        moveTo(cx - torsoW * 0.54f, torsoTop + u * 0.03f)
                        lineTo(cx + torsoW * 0.54f, torsoTop + u * 0.03f)
                        lineTo(cx + torsoW * 0.70f, torsoTop + torsoH * 1.12f)
                        lineTo(cx - torsoW * 0.70f, torsoTop + torsoH * 1.12f)
                        close()
                    }
                    drawPath(cape, color = palette.accent.copy(alpha = 0.45f))
                }
            }
        }

        // 4. Legs or Hover Thruster Ring
        if (hover) {
            val ty = h * 0.78f + bob
            drawOval(
                color = palette.accentGlow,
                topLeft = Offset(cx - u * 0.15f, ty + u * 0.03f),
                size = Size(u * 0.30f, u * 0.09f),
                style = Stroke(width = (u * 0.025f).coerceAtLeast(1.8f))
            )
        } else if (showWalkingLegs) {
            val legW = u * (if (armored) 0.13f else 0.115f)
            val legH = u * 0.155f
            val bootW = u * (if (armored) 0.17f else 0.155f)
            val bootH = u * 0.088f
            val hipY = h * 0.72f + bob
            val leftLift = (-stride).coerceAtLeast(0f) * (u * 0.042f)
            val rightLift = stride.coerceAtLeast(0f) * (u * 0.042f)

            listOf(Triple(cx - u * 0.11f, leftLift, -1f), Triple(cx + u * 0.11f, rightLift, 1f)).forEach { (lx, lift, side) ->
                val topY = hipY - lift * 0.4f
                val bootY = topY + legH - bootH * 0.34f
                drawRoundRect(
                    color = if (armored) Color(0xFF475569) else Color(0xFFCBD5E1),
                    topLeft = Offset(lx - legW * 0.5f, topY),
                    size = Size(legW, legH),
                    cornerRadius = CornerRadius(legW * 0.42f, legW * 0.42f)
                )
                val bl = lx - bootW * 0.5f + side * u * 0.012f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        if (armored) listOf(Color(0xFF475569), Color(0xFF1E293B))
                        else listOf(Color.White, palette.shellTint, Color(0xFF94A3B8)),
                        startY = bootY,
                        endY = bootY + bootH
                    ),
                    topLeft = Offset(bl, bootY),
                    size = Size(bootW, bootH),
                    cornerRadius = CornerRadius(bootH * 0.48f, bootH * 0.48f)
                )
                drawRoundRect(
                    color = palette.accent,
                    topLeft = Offset(bl + u * 0.01f, bootY + bootH * 0.66f),
                    size = Size(bootW - u * 0.02f, bootH * 0.28f),
                    cornerRadius = CornerRadius(bootH * 0.2f, bootH * 0.2f)
                )
            }
        }

        // 5. Arms
        val armW = u * 0.11f
        val armH = u * 0.22f
        val shoulderY = torsoTop + u * 0.06f
        val leftShoulder = Offset(torsoLeft - u * 0.02f, shoulderY)
        val rightShoulder = Offset(torsoLeft + torsoW + u * 0.02f, shoulderY)
        listOf(
            Pair(leftShoulder, 14f + armSwingDeg),
            Pair(rightShoulder, if (isActive) -34f - armSwingDeg else -14f - armSwingDeg)
        ).forEach { (sh, deg) ->
            rotate(degrees = deg, pivot = sh) {
                drawCircle(palette.accent, armW * 0.46f, sh)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        if (armored) listOf(Color(0xFF475569), Color(0xFF1E293B))
                        else listOf(Color.White, palette.shellTint, Color(0xFF94A3B8)),
                        startX = sh.x - armW * 0.5f,
                        endX = sh.x + armW * 0.5f
                    ),
                    topLeft = Offset(sh.x - armW * 0.5f, sh.y),
                    size = Size(armW, armH),
                    cornerRadius = CornerRadius(armW * 0.48f, armW * 0.48f)
                )
                drawCircle(palette.accentGlow, armW * 0.34f, Offset(sh.x, sh.y + armH - armW * 0.3f))
            }
        }

        // 6. Main 3D Torso
        val torsoCorner = torsoW * (if (armored) 0.26f else 0.42f)
        drawRoundRect(
            brush = if (armored || agentId == "workspace_agent") {
                Brush.radialGradient(
                    listOf(Color(0xFF64748B), Color(0xFF1E293B), Color(0xFF0F172A)),
                    Offset(cx - torsoW * 0.2f, torsoTop + torsoH * 0.25f),
                    torsoW * 0.95f
                )
            } else {
                Brush.radialGradient(
                    listOf(Color.White, palette.shellTint, Color(0xFFC5D4EA), Color(0xFF7B8CA8)),
                    Offset(cx - torsoW * 0.2f, torsoTop + torsoH * 0.25f),
                    torsoW * 0.95f
                )
            },
            topLeft = Offset(torsoLeft, torsoTop),
            size = Size(torsoW, torsoH),
            cornerRadius = CornerRadius(torsoCorner, torsoCorner)
        )
        drawRoundRect(
            color = palette.accent.copy(alpha = if (isActive) 0.72f else 0.38f),
            topLeft = Offset(torsoLeft, torsoTop),
            size = Size(torsoW, torsoH),
            cornerRadius = CornerRadius(torsoCorner, torsoCorner),
            style = Stroke(width = (u * 0.016f).coerceAtLeast(1f))
        )

        // Signature Chest Core
        val coreCy = torsoTop + torsoH * 0.48f
        val coreCx = cx + dirX * torsoW * 0.20f
        if (!isBack) {
            when (agentId) {
                "youtube_agent" -> {
                    val r = u * 0.072f
                    drawRoundRect(palette.accent, Offset(coreCx - r * 1.1f, coreCy - r * 0.78f), Size(r * 2.2f, r * 1.56f), CornerRadius(r * 0.4f, r * 0.4f))
                    val tri = Path().apply {
                        moveTo(coreCx - r * 0.32f, coreCy - r * 0.42f)
                        lineTo(coreCx - r * 0.32f, coreCy + r * 0.42f)
                        lineTo(coreCx + r * 0.48f, coreCy)
                        close()
                    }
                    drawPath(tri, Color.White)
                }
                "file_media" -> {
                    val bars = listOf(0.45f, 0.85f, 1.0f, 0.65f, 0.88f)
                    val bw = u * 0.022f
                    val startX = coreCx - u * 0.075f
                    bars.forEachIndexed { idx, bh ->
                        val hBar = u * 0.095f * bh
                        drawRoundRect(palette.accentGlow, Offset(startX + idx * u * 0.032f, coreCy + u * 0.045f - hBar), Size(bw, hBar), CornerRadius(bw * 0.4f, bw * 0.4f))
                    }
                }
                else -> {
                    val coreR = u * 0.064f
                    drawCircle(Color(0xFF0F172A), coreR * 1.15f, Offset(coreCx, coreCy))
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White, palette.accentGlow, palette.accent), Offset(coreCx, coreCy), coreR * 1.1f),
                        radius = coreR * 0.92f,
                        center = Offset(coreCx, coreCy)
                    )
                }
            }
        }

        // 7. Neck + Head + Unique Headgear
        val neckW = u * 0.15f
        val neckH = u * 0.055f
        val neckTop = torsoTop - neckH * 0.62f
        drawRoundRect(Color(0xFF334155), Offset(cx - neckW * 0.5f, neckTop), Size(neckW, neckH), CornerRadius(neckH * 0.4f, neckH * 0.4f))

        val headW = u * (if (isProfile) 0.48f else 0.53f)
        val headH = u * 0.35f
        val headLeft = cx - headW * 0.5f
        val headTop = neckTop - headH + u * 0.025f
        val headCorner = headH * (if (armored) 0.34f else 0.46f)

        // Unique Headgear per Agent
        when (agentId) {
            "setup_architect" -> {
                // Tall Cyber-Fox Ears
                listOf(-1f, 1f).forEach { side ->
                    val bx = cx + side * headW * 0.28f
                    val ear = Path().apply {
                        moveTo(bx - side * u * 0.05f, headTop + u * 0.03f)
                        lineTo(bx + side * u * 0.08f, headTop - u * 0.16f)
                        lineTo(bx + side * u * 0.08f, headTop + u * 0.06f)
                        close()
                    }
                    drawPath(ear, Color.White)
                    drawPath(ear, palette.accent, style = Stroke(width = (u * 0.014f).coerceAtLeast(1f)))
                    val inner = Path().apply {
                        moveTo(bx - side * u * 0.02f, headTop + u * 0.02f)
                        lineTo(bx + side * u * 0.05f, headTop - u * 0.10f)
                        lineTo(bx + side * u * 0.04f, headTop + u * 0.03f)
                        close()
                    }
                    drawPath(inner, palette.accentGlow)
                }
            }
            "file_media" -> {
                // Neon Cat Ears
                listOf(-1f, 1f).forEach { side ->
                    val bx = cx + side * headW * 0.27f
                    val ear = Path().apply {
                        moveTo(bx - u * 0.065f, headTop + u * 0.04f)
                        lineTo(bx + side * u * 0.03f, headTop - u * 0.12f)
                        lineTo(bx + u * 0.065f, headTop + u * 0.05f)
                        close()
                    }
                    drawPath(ear, Color.White)
                    val inner = Path().apply {
                        moveTo(bx - u * 0.03f, headTop + u * 0.02f)
                        lineTo(bx + side * u * 0.02f, headTop - u * 0.075f)
                        lineTo(bx + u * 0.03f, headTop + u * 0.03f)
                        close()
                    }
                    drawPath(inner, palette.accent)
                }
            }
            "web_research" -> {
                // Cyber-Owl Ear Tufts
                listOf(-1f, 1f).forEach { side ->
                    val bx = cx + side * headW * 0.33f
                    val ear = Path().apply {
                        moveTo(bx - side * u * 0.04f, headTop + u * 0.03f)
                        lineTo(bx + side * u * 0.08f, headTop - u * 0.10f)
                        lineTo(bx + side * u * 0.07f, headTop + u * 0.06f)
                        close()
                    }
                    drawPath(ear, palette.accent)
                }
            }
            "scheduler" -> {
                drawOval(palette.accentGlow, Offset(cx - headW * 0.38f, headTop - u * 0.10f), Size(headW * 0.76f, u * 0.065f), style = Stroke(width = (u * 0.026f).coerceAtLeast(1.8f)))
            }
            "brain_sync_agent" -> {
                val cyC = headTop - u * 0.075f
                drawCircle(palette.accentGlow, u * 0.042f, Offset(cx - u * 0.055f, cyC + u * 0.01f))
                drawCircle(palette.accentGlow, u * 0.055f, Offset(cx, cyC - u * 0.01f))
                drawCircle(palette.accentGlow, u * 0.042f, Offset(cx + u * 0.055f, cyC + u * 0.01f))
            }
            "pc_commander" -> {
                val horn = Path().apply {
                    moveTo(cx, headTop + u * 0.01f)
                    lineTo(cx - u * 0.16f, headTop - u * 0.10f)
                    lineTo(cx, headTop - u * 0.05f)
                    lineTo(cx + u * 0.16f, headTop - u * 0.10f)
                    close()
                }
                drawPath(horn, palette.accentGlow)
            }
            "youtube_agent" -> {
                drawArc(palette.accent, 180f, 180f, true, Offset(cx - headW * 0.44f, headTop - u * 0.09f), Size(headW * 0.88f, headH * 0.55f))
            }
            "screen_recorder" -> {
                listOf(-1f, 1f).forEach { side ->
                    val rx = cx + side * headW * 0.34f
                    val ry = headTop - u * 0.04f
                    drawCircle(Color(0xFF1E293B), u * 0.068f, Offset(rx, ry))
                    drawCircle(palette.accentGlow, u * 0.068f, Offset(rx, ry), style = Stroke(width = (u * 0.018f).coerceAtLeast(1.2f)))
                }
            }
            "comms_agent" -> {
                drawArc(palette.accent, 195f, 150f, false, Offset(headLeft - u * 0.04f, headTop - u * 0.05f), Size(headW + u * 0.08f, headH * 0.9f), style = Stroke(width = (u * 0.032f).coerceAtLeast(2f), cap = StrokeCap.Round))
            }
            "memory_keeper" -> {
                drawArc(palette.accentGlow.copy(alpha = 0.72f), 180f, 180f, true, Offset(cx - headW * 0.34f, headTop - u * 0.10f), Size(headW * 0.68f, u * 0.22f))
            }
            "screen_vision_guide" -> {
                val gem = Path().apply {
                    moveTo(cx, headTop - u * 0.15f)
                    lineTo(cx + u * 0.05f, headTop - u * 0.075f)
                    lineTo(cx, headTop)
                    lineTo(cx - u * 0.05f, headTop - u * 0.075f)
                    close()
                }
                drawPath(gem, palette.accentGlow)
            }
            "ui_navigator", "social_publisher" -> {
                listOf(-1f, 1f).forEach { side ->
                    val fx = if (side < 0f) headLeft else headLeft + headW
                    val fy = headTop + headH * 0.38f
                    val fin = Path().apply {
                        moveTo(fx, fy - u * 0.03f)
                        lineTo(fx + side * u * 0.10f, fy - u * 0.12f)
                        lineTo(fx + side * u * 0.06f, fy + u * 0.05f)
                        lineTo(fx, fy + u * 0.05f)
                        close()
                    }
                    drawPath(fin, palette.accent)
                }
            }
        }

        // Main 3D Head Shell
        drawRoundRect(
            brush = if (armored) {
                Brush.radialGradient(
                    listOf(Color(0xFF64748B), Color(0xFF1E293B), Color(0xFF0F172A)),
                    Offset(cx - headW * 0.22f, headTop + headH * 0.24f),
                    headW * 0.92f
                )
            } else {
                Brush.radialGradient(
                    listOf(Color.White, palette.shellTint, Color(0xFFC8D6EA), Color(0xFF7B8CA8)),
                    Offset(cx - headW * 0.22f, headTop + headH * 0.24f),
                    headW * 0.92f
                )
            },
            topLeft = Offset(headLeft, headTop),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(headCorner, headCorner)
        )
        drawRoundRect(
            color = palette.accent.copy(alpha = if (isActive) 0.78f else 0.42f),
            topLeft = Offset(headLeft, headTop),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(headCorner, headCorner),
            style = Stroke(width = (u * 0.017f).coerceAtLeast(1.1f))
        )

        // Top-Left Specular Glass Highlight
        drawOval(
            brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.78f), Color.Transparent)),
            topLeft = Offset(headLeft + headW * 0.14f, headTop + headH * 0.06f),
            size = Size(headW * 0.42f, headH * 0.16f)
        )

        // 8. Directional Visor & Eyes
        if (isBack) {
            val bw = headW * 0.46f
            val bh = headH * 0.14f
            drawRoundRect(Color(0xFF0F172A), Offset(cx - bw * 0.5f, headTop + headH * 0.46f), Size(bw, bh), CornerRadius(bh * 0.5f, bh * 0.5f))
            drawRoundRect(palette.accentGlow, Offset(cx - bw * 0.34f, headTop + headH * 0.50f), Size(bw * 0.68f, bh * 0.45f), CornerRadius(bh * 0.25f, bh * 0.25f))
        } else {
            val visorW = headW * (if (isProfile) 0.66f else 0.78f)
            val visorH = headH * 0.62f
            val visorLeft = when (facing) {
                "left" -> headLeft + u * 0.015f
                "right" -> headLeft + headW - visorW - u * 0.015f
                else -> cx - visorW * 0.5f + lookX * 0.4f
            }
            val visorTop = headTop + headH * 0.22f
            val visorCorner = visorH * 0.45f

            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF090E1A), Color(0xFF172554), Color(0xFF0B1120))),
                topLeft = Offset(visorLeft, visorTop),
                size = Size(visorW, visorH),
                cornerRadius = CornerRadius(visorCorner, visorCorner)
            )
            drawRoundRect(
                color = palette.accentGlow.copy(alpha = 0.62f),
                topLeft = Offset(visorLeft, visorTop),
                size = Size(visorW, visorH),
                cornerRadius = CornerRadius(visorCorner, visorCorner),
                style = Stroke(width = (u * 0.014f).coerceAtLeast(0.9f))
            )

            val eyeCy = visorTop + visorH * 0.45f
            val eyeW = visorW * 0.19f
            val eyeH = (visorH * 0.40f * eyeHeightFactor).coerceAtLeast(u * 0.018f)
            when (agentId) {
                "vision_sense" -> {
                    val ecx = visorLeft + visorW * 0.5f
                    drawCircle(palette.accent, visorH * 0.34f, Offset(ecx, eyeCy))
                    drawCircle(Color(0xFF0B1120), visorH * 0.22f, Offset(ecx, eyeCy))
                    drawCircle(palette.accentGlow, visorH * 0.14f, Offset(ecx, eyeCy))
                    drawCircle(Color.White, visorH * 0.06f, Offset(ecx - visorH * 0.08f, eyeCy - visorH * 0.08f))
                }
                "ui_navigator" -> {
                    drawRoundRect(palette.accentGlow, Offset(visorLeft + visorW * 0.14f, eyeCy - visorH * 0.11f), Size(visorW * 0.72f, visorH * 0.22f), CornerRadius(visorH * 0.11f, visorH * 0.11f))
                }
                "system_guard" -> {
                    drawRoundRect(palette.accentGlow, Offset(visorLeft + visorW * 0.16f, eyeCy - visorH * 0.10f), Size(visorW * 0.68f, visorH * 0.18f), CornerRadius(visorH * 0.09f, visorH * 0.09f))
                    drawRoundRect(palette.accentGlow, Offset(cx - visorW * 0.07f, eyeCy - visorH * 0.04f), Size(visorW * 0.14f, visorH * 0.34f), CornerRadius(visorH * 0.06f, visorH * 0.06f))
                }
                else -> {
                    val lEx = visorLeft + visorW * 0.31f + lookX * 0.3f
                    val rEx = visorLeft + visorW * 0.69f + lookX * 0.3f
                    listOf(lEx, rEx).forEach { ecx ->
                        drawRoundRect(palette.accentGlow, Offset(ecx - eyeW * 0.5f, eyeCy - eyeH * 0.5f), Size(eyeW, eyeH), CornerRadius(eyeW * 0.5f, eyeW * 0.5f))
                        drawRoundRect(Color.White, Offset(ecx - eyeW * 0.24f, eyeCy - eyeH * 0.26f), Size(eyeW * 0.48f, eyeH * 0.48f), CornerRadius(eyeW * 0.25f, eyeW * 0.25f))
                    }
                    if (!isProfile) {
                        val smileW = visorW * 0.22f
                        drawArc(
                            color = palette.accentGlow.copy(alpha = 0.9f),
                            startAngle = 15f,
                            sweepAngle = 150f,
                            useCenter = false,
                            topLeft = Offset(cx - smileW * 0.5f + lookX * 0.3f, visorTop + visorH * 0.64f),
                            size = Size(smileW, smileW * 0.42f),
                            style = Stroke(width = (u * 0.015f).coerceAtLeast(1f), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
    }
}
