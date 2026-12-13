package com.auraos.tahir.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val COS30 = 0.8660254f
private const val SIN30 = 0.5f

private data class IsoAgentNode(
    val id: String,
    val codename: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val accent: Color,
    val glow: Color,
    val facing: String,
    val sitting: Boolean,
    val badgeText: String?,
    val badgeColor: Color
)

/**
 * 100% Pure Kotlin + Jetpack Compose 30-degree Isometric 3D Phone HQ World (v8.0).
 * Renders Office Bays, Central AURA CORE Particle Pit, Gurukul Agent School,
 * Kavach Shield & Server Vault, Swimming Pool Deck, and Green Playground Park
 * with all 17 named agents, pinch-zoom, pan, and 1-tap voice zone focus.
 */
@Composable
fun IsometricHqWorld(
    focusZone: String,
    activeAgentId: String,
    animPhase: Float,
    pulsePhase: Float,
    modifier: Modifier = Modifier
) {
    var userPanX by remember { mutableFloatStateOf(0f) }
    var userPanY by remember { mutableFloatStateOf(0f) }
    var userZoom by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(focusZone) {
        userPanX = 0f
        userPanY = 0f
        userZoom = 1f
    }

    val targetZoom = when (focusZone) {
        "office" -> 1.55f
        "school" -> 1.75f
        "vault" -> 1.70f
        "pool" -> 1.80f
        "playground" -> 1.80f
        else -> 1.0f
    }
    val targetShiftX = when (focusZone) {
        "office" -> 0.04f
        "school" -> 0.28f
        "vault" -> -0.26f
        "pool" -> 0.30f
        "playground" -> -0.18f
        else -> 0f
    }
    val targetShiftY = when (focusZone) {
        "office" -> 0.24f
        "school" -> -0.08f
        "vault" -> -0.08f
        "pool" -> -0.34f
        "playground" -> -0.34f
        else -> 0f
    }

    val animZoom by animateFloatAsState(targetZoom, tween(480), label = "hq_zoom")
    val animShiftX by animateFloatAsState(targetShiftX, tween(480), label = "hq_sx")
    val animShiftY by animateFloatAsState(targetShiftY, tween(480), label = "hq_sy")

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFF0F172A).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val badgePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    Box(
        modifier = modifier
            .background(Color(0xFF111622))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    userZoom = (userZoom * zoom).coerceIn(0.75f, 2.6f)
                    userPanX = (userPanX + pan.x).coerceIn(-460f, 460f)
                    userPanY = (userPanY + pan.y).coerceIn(-460f, 460f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas

            val totalZoom = animZoom * userZoom
            val baseScale = (min(w, h) / 34.5f) * totalZoom
            val originX = w * 0.51f + animShiftX * w + userPanX
            val originY = h * 0.17f + animShiftY * h + userPanY

            fun pt(x: Float, y: Float, z: Float = 0f): Offset = Offset(
                originX + (x - y) * COS30 * baseScale,
                originY + (x + y) * SIN30 * baseScale - z * baseScale
            )

            fun quad(
                x: Float,
                y: Float,
                qw: Float,
                qd: Float,
                z: Float = 0f,
                fill: Color,
                stroke: Color? = null,
                strokeW: Float = 1.2f
            ) {
                val p = Path().apply {
                    val a = pt(x, y, z)
                    val b = pt(x + qw, y, z)
                    val c = pt(x + qw, y + qd, z)
                    val d = pt(x, y + qd, z)
                    moveTo(a.x, a.y)
                    lineTo(b.x, b.y)
                    lineTo(c.x, c.y)
                    lineTo(d.x, d.y)
                    close()
                }
                drawPath(p, color = fill)
                if (stroke != null) {
                    drawPath(p, color = stroke, style = Stroke(width = strokeW))
                }
            }

            fun isoBox(
                x: Float,
                y: Float,
                z: Float,
                bw: Float,
                bd: Float,
                bh: Float,
                top: Color,
                left: Color,
                right: Color
            ) {
                val pRight = Path().apply {
                    val a = pt(x + bw, y, z)
                    val b = pt(x + bw, y + bd, z)
                    val c = pt(x + bw, y + bd, z + bh)
                    val d = pt(x + bw, y, z + bh)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(pRight, color = right)

                val pLeft = Path().apply {
                    val a = pt(x, y + bd, z)
                    val b = pt(x + bw, y + bd, z)
                    val c = pt(x + bw, y + bd, z + bh)
                    val d = pt(x, y + bd, z + bh)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(pLeft, color = left)

                val pTop = Path().apply {
                    val a = pt(x, y, z + bh)
                    val b = pt(x + bw, y, z + bh)
                    val c = pt(x + bw, y + bd, z + bh)
                    val d = pt(x, y + bd, z + bh)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(pTop, color = top)
            }

            fun drawDesk(x: Float, y: Float, screenCol: Color) {
                quad(x + 0.1f, y + 0.1f, 1.35f, 0.85f, 0.01f, Color(0x200F172A))
                isoBox(x + 0.08f, y + 0.08f, 0f, 0.10f, 0.10f, 0.42f, Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
                isoBox(x + 1.12f, y + 0.08f, 0f, 0.10f, 0.10f, 0.42f, Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
                isoBox(x + 0.08f, y + 0.62f, 0f, 0.10f, 0.10f, 0.42f, Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
                isoBox(x + 1.12f, y + 0.62f, 0f, 0.10f, 0.10f, 0.42f, Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
                isoBox(x, y, 0.42f, 1.30f, 0.78f, 0.10f, Color.White, Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                isoBox(x + 0.30f, y + 0.12f, 0.52f, 0.70f, 0.10f, 0.44f, Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF020617))
                val pScr = Path().apply {
                    val a = pt(x + 0.34f, y + 0.23f, 0.56f)
                    val b = pt(x + 0.96f, y + 0.23f, 0.56f)
                    val c = pt(x + 0.96f, y + 0.23f, 0.92f)
                    val d = pt(x + 0.34f, y + 0.23f, 0.92f)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(pScr, color = screenCol.copy(alpha = 0.95f))
            }

            fun drawTree(x: Float, y: Float, sc: Float = 1f) {
                val p = pt(x, y, 0f)
                val r = baseScale * 0.38f * sc
                isoBox(x - 0.12f, y - 0.12f, 0f, 0.24f, 0.24f, 0.55f * sc, Color(0xFF92400E), Color(0xFF78350F), Color(0xFF451A03))
                drawCircle(Color(0xFF15803D), r * 0.65f, Offset(p.x - r * 0.30f, p.y - r * 1.12f))
                drawCircle(Color(0xFF16A34A), r * 0.62f, Offset(p.x + r * 0.32f, p.y - r * 1.16f))
                drawCircle(Color(0xFF22C55E), r * 0.74f, Offset(p.x, p.y - r * 1.52f))
            }

            // 1. Main HQ Isometric Floor Slab (20 x 22)
            isoBox(0f, 0f, -0.65f, 20f, 22f, 0.65f, Color(0xFFF2F0EB), Color(0xFFCBD5E1), Color(0xFF94A3B8))

            // 2. Back Architectural Walls + Glowing Data-Wall Screens
            isoBox(0f, 0f, 0f, 20f, 0.45f, 2.2f, Color(0xFFE2E8F0), Color(0xFFCBD5E1), Color(0xFF94A3B8))
            isoBox(0f, 0f, 0f, 0.45f, 22f, 2.2f, Color(0xFFE2E8F0), Color(0xFFCBD5E1), Color(0xFF94A3B8))
            listOf(2.0f, 6.2f, 11.4f, 15.6f).forEach { wx ->
                isoBox(wx, 0.42f, 0.5f, 3.6f, 0.14f, 1.35f, Color(0xFF0F172A), Color(0xFF090E1A), Color(0xFF020617))
                for (i in 0 until 6) {
                    val barH = 0.28f + ((i + (pulsePhase * 4f).toInt()) % 3) * 0.22f
                    isoBox(wx + 0.30f + i * 0.52f, 0.54f, 0.72f, 0.30f, 0.04f, barH, Color(0xFF38BDF8), Color(0xFF38BDF8), Color(0xFF38BDF8))
                }
            }

            // 3. Zone 1 & 2: OPS & STUDIO OFFICES
            quad(1.0f, 1.2f, 8.2f, 7.6f, 0.02f, Color(0xFFFAF9F6), Color(0xFFE2E8F0), 1f)
            quad(1.0f, 8.5f, 8.2f, 0.25f, 0.03f, Color(0xFF6366F1))
            quad(10.8f, 1.2f, 8.2f, 7.6f, 0.02f, Color(0xFFFAF9F6), Color(0xFFE2E8F0), 1f)
            quad(10.8f, 8.5f, 8.2f, 0.25f, 0.03f, Color(0xFFEC4899))

            // 4. Central AURA CORE Pit + Rotating Particle Orb
            val corePt = pt(10.0f, 10.2f, 0.05f)
            val pitRx = baseScale * 2.55f
            val pitRy = pitRx * 0.58f
            drawOval(Color(0xFF091124), Offset(corePt.x - pitRx, corePt.y - pitRy), Size(pitRx * 2f, pitRy * 2f))
            drawOval(Color(0xFF38BDF8), Offset(corePt.x - pitRx, corePt.y - pitRy), Size(pitRx * 2f, pitRy * 2f), style = Stroke(width = 2.6f))
            listOf(0.80f, 0.56f).forEach { frac ->
                val rx = pitRx * frac
                val ry = pitRy * frac
                drawOval(Color(0x9967E8F9), Offset(corePt.x - rx, corePt.y - ry), Size(rx * 2f, ry * 2f), style = Stroke(width = 1.4f))
            }
            val orbCenter = Offset(corePt.x, corePt.y - baseScale * 0.85f + sin(animPhase * 2f) * (baseScale * 0.12f))
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xAA38BDF8), Color(0x3338BDF8), Color.Transparent), orbCenter, baseScale * 1.95f),
                radius = baseScale * 1.95f,
                center = orbCenter
            )
            for (i in 0 until 42) {
                val ang = animPhase + i * 0.47f
                val rad = baseScale * (0.22f + (i % 7) * 0.10f)
                val px = orbCenter.x + cos(ang) * rad
                val py = orbCenter.y + sin(ang * 1.3f) * rad * 0.85f
                drawCircle(
                    color = if (i % 3 == 0) Color.White else Color(0xFF67E8F9),
                    radius = (baseScale * 0.08f).coerceAtLeast(1.4f),
                    center = Offset(px, py)
                )
            }

            // 5. Zone 3: GURUKUL / AGENT SCHOOL
            quad(1.0f, 10.4f, 7.6f, 5.4f, 0.02f, Color(0xFFF5F3FF), Color(0xFFDDD6FE), 1.2f)
            quad(1.0f, 15.6f, 7.6f, 0.22f, 0.03f, Color(0xFF8B5CF6))
            isoBox(2.2f, 10.6f, 0.3f, 4.8f, 0.16f, 1.6f, Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF1E1B4B))
            isoBox(2.35f, 10.74f, 0.45f, 4.5f, 0.04f, 1.3f, Color(0xFFA855F7), Color(0xFF4C1D95), Color(0xFF4C1D95))
            val padPt = pt(7.2f, 14.4f, 0.04f)
            val padR = baseScale * 0.72f
            drawOval(Color(0x55F59E0B), Offset(padPt.x - padR, padPt.y - padR * 0.58f), Size(padR * 2f, padR * 1.16f))
            drawOval(Color(0xFFFBBF24), Offset(padPt.x - padR, padPt.y - padR * 0.58f), Size(padR * 2f, padR * 1.16f), style = Stroke(width = 2f))

            // 6. Zone 4: KAVACH SHIELD & SERVER VAULT
            quad(11.4f, 10.4f, 7.6f, 5.4f, 0.02f, Color(0xFFECFDF5), Color(0xFFA7F3D0), 1.2f)
            quad(11.4f, 15.6f, 7.6f, 0.22f, 0.03f, Color(0xFF10B981))
            listOf(12.2f, 14.0f, 15.8f).forEachIndexed { idx, sx ->
                isoBox(sx, 10.8f, 0f, 0.95f, 0.75f, 1.75f, Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF020617))
                val ledCol = if ((idx + (pulsePhase * 3).toInt()) % 2 == 0) Color(0xFF10B981) else Color(0xFF38BDF8)
                isoBox(sx + 0.15f, 11.53f, 1.2f, 0.65f, 0.04f, 0.16f, ledCol, ledCol, ledCol)
                isoBox(sx + 0.15f, 11.53f, 0.7f, 0.65f, 0.04f, 0.16f, Color(0xFF38BDF8), Color(0xFF38BDF8), Color(0xFF38BDF8))
            }

            // 7. Zone 5: SWIMMING POOL & WOODEN DECK
            quad(1.0f, 16.5f, 8.4f, 4.8f, 0.02f, Color(0xFFE7D5BE), Color(0xFFC4A484), 1.2f)
            quad(1.7f, 17.2f, 6.2f, 3.3f, 0.03f, Color(0xFF0284C7))
            quad(1.85f, 17.35f, 5.9f, 3.0f, 0.04f, Color(0xFF38BDF8))
            val rippleShift = sin(animPhase * 2f) * 0.25f
            listOf(17.9f, 18.7f, 19.5f).forEach { wy ->
                drawLine(Color(0x88FFFFFF), pt(2.3f + rippleShift, wy, 0.05f), pt(7.0f + rippleShift, wy, 0.05f), strokeWidth = 1.8f)
            }
            isoBox(8.1f, 17.4f, 0f, 0.95f, 1.35f, 0.22f, Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFF94A3B8))
            isoBox(8.1f, 19.2f, 0f, 0.95f, 1.35f, 0.22f, Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFF94A3B8))

            // 8. Zone 6: GREEN PLAYGROUND & TURF PARK
            quad(10.4f, 16.5f, 8.6f, 4.8f, 0.02f, Color(0xFF4ADE80), Color(0xFF16A34A), 1.5f)
            quad(10.7f, 16.8f, 8.0f, 4.2f, 0.03f, Color(0xFF22C55E))
            drawLine(Color(0xBBFFFFFF), pt(14.7f, 16.8f, 0.04f), pt(14.7f, 21.0f, 0.04f), strokeWidth = 1.8f)
            val courtC = pt(14.7f, 18.9f, 0.04f)
            val courtR = baseScale * 0.9f
            drawOval(Color(0xBBFFFFFF), Offset(courtC.x - courtR, courtC.y - courtR * 0.58f), Size(courtR * 2f, courtR * 1.16f), style = Stroke(width = 1.6f))
            drawTree(11.1f, 17.2f, 0.95f)
            drawTree(18.3f, 17.2f, 0.95f)
            drawTree(18.3f, 20.6f, 0.90f)
            drawTree(1.2f, 20.7f, 0.85f)

            // 9. Office Desks (8 Workstations)
            val desks = listOf(
                Triple(2.0f, 2.2f, Color(0xFF6366F1)),
                Triple(5.5f, 2.2f, Color(0xFF2563EB)),
                Triple(2.0f, 5.4f, Color(0xFF0EA5E9)),
                Triple(5.5f, 5.4f, Color(0xFF06B6D4)),
                Triple(11.8f, 2.2f, Color(0xFFEF4444)),
                Triple(15.3f, 2.2f, Color(0xFFD946EF)),
                Triple(11.8f, 5.4f, Color(0xFFF97316)),
                Triple(15.3f, 5.4f, Color(0xFFF59E0B))
            )
            desks.forEach { (dx, dy, sc) -> drawDesk(dx, dy, sc) }

            // 10. All 17 Unique Named Agents with natural motion & live energy beam to active agent!
            val playWalk = sin(animPhase * 1.4f) * 0.85f
            val swimBob = sin(animPhase * 2.2f) * 0.14f
            val agents = listOf(
                IsoAgentNode("pc_commander", "Rex", 2.65f, 3.35f, 0f, Color(0xFF6366F1), Color(0xFFA5B4FC), "ne", true, null, Color(0xFF6366F1)),
                IsoAgentNode("workspace_agent", "Vance", 6.15f, 3.35f, 0f, Color(0xFF2563EB), Color(0xFF93C5FD), "ne", true, "SEND ✓", Color(0xFF2563EB)),
                IsoAgentNode("setup_architect", "Foxy", 2.65f, 6.55f, 0f, Color(0xFF0EA5E9), Color(0xFF7DD3FC), "ne", true, "LIVE ✓", Color(0xFF10B981)),
                IsoAgentNode("ui_navigator", "Nova", 6.15f, 6.55f, 0f, Color(0xFF06B6D4), Color(0xFF67E8F9), "ne", true, null, Color(0xFF06B6D4)),
                IsoAgentNode("youtube_agent", "Blaze", 12.45f, 3.35f, 0f, Color(0xFFEF4444), Color(0xFFFCA5A5), "ne", true, "HOOK #3", Color(0xFFEC4899)),
                IsoAgentNode("screen_recorder", "Kira", 15.95f, 3.35f, 0f, Color(0xFFD946EF), Color(0xFFF0ABFC), "ne", true, null, Color(0xFFD946EF)),
                IsoAgentNode("social_publisher", "Spark", 12.45f, 6.55f, 0f, Color(0xFFF97316), Color(0xFFFDBA74), "ne", true, null, Color(0xFFF97316)),
                IsoAgentNode("web_research", "Sage", 15.95f, 6.55f, 0f, Color(0xFFF59E0B), Color(0xFFFCD34D), "ne", true, null, Color(0xFFF59E0B)),
                IsoAgentNode("memory_keeper", "Oracle", 4.6f, 11.4f, 0f, Color(0xFF7C3AED), Color(0xFFC4B5FD), "se", false, "TEACHER", Color(0xFF7C3AED)),
                IsoAgentNode("comms_agent", "Aria", 2.4f, 13.4f, 0f, Color(0xFF10B981), Color(0xFF6EE7B7), "ne", true, "+18 XP", Color(0xFF8B5CF6)),
                IsoAgentNode("screen_vision_guide", "Lumina", 4.6f, 13.4f, 0f, Color(0xFF0284C7), Color(0xFF7DD3FC), "ne", true, "Lv 14 ▲", Color(0xFF10B981)),
                IsoAgentNode("scheduler", "Chrono", 6.8f, 13.4f, 0f, Color(0xFF8B5CF6), Color(0xFFC4B5FD), "ne", true, "+24 XP", Color(0xFF8B5CF6)),
                IsoAgentNode("system_guard", "Titan", 13.0f, 13.6f, 0f, Color(0xFF14B8A6), Color(0xFF5EEAD4), "sw", false, "SHIELD", Color(0xFF059669)),
                IsoAgentNode("key_guardian", "Cipher", 15.2f, 13.6f, 0f, Color(0xFF059669), Color(0xFF6EE7B7), "nw", false, null, Color(0xFF059669)),
                IsoAgentNode("brain_sync_agent", "Cloudy", 17.4f, 13.6f, 0f, Color(0xFF4F46E5), Color(0xFFA5B4FC), "nw", false, "SYNC ✓", Color(0xFF4F46E5)),
                IsoAgentNode("file_media", "Milo", 4.8f + swimBob, 18.6f, 0.02f, Color(0xFFEC4899), Color(0xFFF9A8D4), "se", false, "POOL", Color(0xFF0284C7)),
                IsoAgentNode("vision_sense", "Iris", 13.8f + playWalk, 18.9f, 0.04f, Color(0xFF3B82F6), Color(0xFF93C5FD), if (playWalk >= 0f) "se" else "nw", false, "PLAY", Color(0xFF16A34A))
            )

            // Draw pulsing energy beam from AURA CORE to any active agent
            val activeNode = agents.firstOrNull { it.id == activeAgentId }
            if (activeNode != null) {
                val targetPt = pt(activeNode.x, activeNode.y, 0.6f)
                drawLine(activeNode.glow.copy(alpha = 0.72f), orbCenter, targetPt, strokeWidth = 3.2f)
                val packetPt = Offset(
                    orbCenter.x + (targetPt.x - orbCenter.x) * pulsePhase,
                    orbCenter.y + (targetPt.y - orbCenter.y) * pulsePhase
                )
                drawCircle(Color.White, radius = (baseScale * 0.22f).coerceAtLeast(3.5f), center = packetPt)
            }

            // Draw all 17 agents sorted back-to-front by (x + y) for proper 3D isometric occlusion!
            agents.sortedBy { it.x + it.y }.forEach { ag ->
                val isWorking = ag.id == activeAgentId
                val bob = sin(animPhase * 2.2f + ag.x) * (baseScale * 0.05f)
                val p = pt(ag.x, ag.y, ag.z)
                val r = baseScale * 0.27f

                if (isWorking) {
                    drawCircle(
                        brush = Brush.radialGradient(listOf(ag.glow.copy(alpha = 0.6f), Color.Transparent), p, r * 2.6f),
                        radius = r * 2.6f,
                        center = p
                    )
                }

                // Chair if sitting
                if (ag.sitting) {
                    isoBox(ag.x - 0.24f, ag.y - 0.24f, 0f, 0.48f, 0.48f, 0.30f, Color(0xFF334155), Color(0xFF1E293B), Color(0xFF0F172A))
                }

                val lift = r * (if (ag.sitting) 0.90f else 0.55f) - bob
                // Torso
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color.White, ag.accent, Color(0xFF1E293B))),
                    topLeft = Offset(p.x - r * 0.80f, p.y - lift - r * 1.12f),
                    size = Size(r * 1.60f, r * 1.22f),
                    cornerRadius = CornerRadius(r * 0.62f, r * 0.62f)
                )

                // 3D Head
                val hy = p.y - lift - r * 1.68f
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.White, Color(0xFFE2E8F0), Color(0xFF64748B)), Offset(p.x - r * 0.26f, hy - r * 0.26f), r * 1.1f),
                    radius = r * 0.86f,
                    center = Offset(p.x, hy)
                )
                drawCircle(ag.accent, r * 0.86f, Offset(p.x, hy), style = Stroke(width = (r * 0.14f).coerceAtLeast(1.1f)))

                // Directional Visor
                if (ag.facing != "ne") {
                    val vxOff = when (ag.facing) {
                        "nw" -> -r * 0.22f
                        "se" -> r * 0.22f
                        else -> 0f
                    }
                    drawRoundRect(
                        color = Color(0xFF0B1120),
                        topLeft = Offset(p.x - r * 0.54f + vxOff, hy - r * 0.26f),
                        size = Size(r * 1.08f, r * 0.50f),
                        cornerRadius = CornerRadius(r * 0.22f, r * 0.22f)
                    )
                    drawCircle(ag.glow, r * 0.13f, Offset(p.x - r * 0.20f + vxOff, hy - r * 0.02f))
                    drawCircle(ag.glow, r * 0.13f, Offset(p.x + r * 0.20f + vxOff, hy - r * 0.02f))
                } else {
                    // Back-of-helmet glowing core strip (facing monitor!)
                    drawRoundRect(
                        color = ag.glow,
                        topLeft = Offset(p.x - r * 0.34f, hy - r * 0.10f),
                        size = Size(r * 0.68f, r * 0.20f),
                        cornerRadius = CornerRadius(r * 0.10f, r * 0.10f)
                    )
                }

                // Crisp Name + Floating XP/Status Badge
                drawIntoCanvas { canvas ->
                    labelPaint.textSize = (baseScale * 0.42f).coerceIn(16f, 34f)
                    canvas.nativeCanvas.drawText(ag.codename, p.x, p.y + r * 1.12f, labelPaint)

                    val activeBadge = if (isWorking) "ACTIVE" else ag.badgeText
                    if (activeBadge != null && baseScale >= 12f) {
                        badgePaint.textSize = (baseScale * 0.36f).coerceIn(14f, 28f)
                        val tw = badgePaint.measureText(activeBadge)
                        val bw = tw + 18f
                        val bh = badgePaint.textSize + 10f
                        val bx = p.x - bw * 0.5f
                        val by = hy - r * 1.25f - bh
                        drawRoundRect(
                            color = if (isWorking) Color(0xFF10B981) else ag.badgeColor,
                            topLeft = Offset(bx, by),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(8f, 8f)
                        )
                        canvas.nativeCanvas.drawText(activeBadge, p.x, by + bh - 6f, badgePaint)
                    }
                }
            }
        }
    }
}
