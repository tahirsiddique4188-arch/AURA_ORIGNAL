package com.auraos.tahir.ui.components

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.LiveConnectionState
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class TacticalHudPalette(
    val id: String,
    val badgeLabel: String,
    val bgTopGlow: Color,
    val bgDeep: Color,
    val bgCarbon: Color,
    val primary: Color,
    val bright: Color,
    val dark: Color,
    val secondary: Color,
    val steel: Color,
    val steelHighlight: Color,
    val badgeBg: Color,
    val coreHotWhite: Color
)

private fun paletteForTacticalCore(personaId: String): TacticalHudPalette = when (personaId.lowercase(Locale.ROOT)) {
    "jarvis" -> TacticalHudPalette(
        id = "jarvis",
        badgeLabel = "J.A.R.V.I.S · MARK IX",
        bgTopGlow = Color(0xFF061B2E),
        bgDeep = Color(0xFF040914),
        bgCarbon = Color(0xFF0D1829),
        primary = Color(0xFF0EA5E9),
        bright = Color(0xFF38BDF8),
        dark = Color(0xFF0369A1),
        secondary = Color(0xFFF59E0B), // Arc-Gold
        steel = Color(0xFF1E2D45),
        steelHighlight = Color(0xFF60A5FA),
        badgeBg = Color(0xFF071A2F),
        coreHotWhite = Color(0xFFE0F7FF)
    )
    "argus" -> TacticalHudPalette(
        id = "argus",
        badgeLabel = "ARGUS · SENTINEL",
        bgTopGlow = Color(0xFF042116),
        bgDeep = Color(0xFF050A08),
        bgCarbon = Color(0xFF0E1A15),
        primary = Color(0xFF10B981),
        bright = Color(0xFF34D399),
        dark = Color(0xFF047857),
        secondary = Color(0xFF84CC16), // Toxic Cyber Lime
        steel = Color(0xFF1E3129),
        steelHighlight = Color(0xFF4ADE80),
        badgeBg = Color(0xFF061E15),
        coreHotWhite = Color(0xFFD1FAE5)
    )
    else -> TacticalHudPalette(
        id = "ultron",
        badgeLabel = "ULTRON",
        bgTopGlow = Color(0xFF1F060A),
        bgDeep = Color(0xFF070709),
        bgCarbon = Color(0xFF121217),
        primary = Color(0xFFFF1E38),
        bright = Color(0xFFFF5268),
        dark = Color(0xFF6B0915),
        secondary = Color(0xFFFF8A00),
        steel = Color(0xFF2B2D36),
        steelHighlight = Color(0xFF565B6B),
        badgeBg = Color(0xFF190609),
        coreHotWhite = Color(0xFFFFD6DC)
    )
}

private data class LiveGpuTelemetry(
    val gpuLoadPct: Int = 38,
    val clockGhz: Float = 2.1f,
    val ramUsedGb: Float = 6.4f,
    val ramTotalGb: Float = 12.0f,
    val tempC: Int = 36
)

private fun readDeviceTelemetry(
    context: Context,
    isOverdrive: Boolean,
    voiceEnergy: Float
): LiveGpuTelemetry {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)
    val totalGb = (memInfo.totalMem.toFloat() / (1024f * 1024f * 1024f)).coerceAtLeast(4f)
    val usedGb = ((memInfo.totalMem - memInfo.availMem).toFloat() / (1024f * 1024f * 1024f))
        .coerceIn(1.2f, totalGb)

    val battIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val rawTemp = battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 350) ?: 350
    val baseTemp = (rawTemp / 10).coerceIn(26, 55)
    val displayTemp = if (isOverdrive) (baseTemp + 6).coerceAtMost(58) else baseTemp

    val cpuGhz = runCatching {
        val raw = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq").readText().trim().toLong()
        (raw / 1_000_000f).coerceIn(1.1f, 3.8f)
    }.getOrElse { if (isOverdrive) 3.6f else 2.1f }

    val boostGhz = if (isOverdrive) {
        (cpuGhz + 0.7f + voiceEnergy * 0.5f).coerceIn(3.1f, 3.9f)
    } else {
        cpuGhz.coerceIn(1.6f, 2.5f)
    }

    val loadPct = if (isOverdrive) {
        (84 + (voiceEnergy * 14f).toInt()).coerceIn(82, 99)
    } else {
        (32 + (voiceEnergy * 18f).toInt()).coerceIn(28, 54)
    }

    return LiveGpuTelemetry(
        gpuLoadPct = loadPct,
        clockGhz = boostGhz,
        ramUsedGb = usedGb,
        ramTotalGb = totalGb,
        tempC = displayTemp
    )
}

/**
 * AURA OS v18.3.0 — Multi-Core Tactical 3D GPU Machine HUD:
 * - ULTRON: Crimson & Obsidian Titanium Gyro + High-Voltage Plasma Lightning
 * - JARVIS: Sapphire Blue & Arc-Gold Precision Orbital Arc-Reactor + Holographic Reticle
 * - ARGUS:  Cyber Emerald & Carbon Hexagonal Optical Sentinel Iris + 360° Radar Sweep
 */
@Composable
fun TacticalGpu3DHud(
    personaId: String,
    connectionState: LiveConnectionState,
    inputEnergy: Float,
    outputEnergy: Float,
    isMuted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = remember(personaId) { paletteForTacticalCore(personaId) }
    val isSpeaking = connectionState == LiveConnectionState.LIVE_SPEAKING
    val isThinking = connectionState == LiveConnectionState.LIVE_THINKING
    val isListening = connectionState == LiveConnectionState.LIVE_LISTENING && !isMuted
    val isOverdrive = isSpeaking || isThinking
    val activeEnergy = when {
        isSpeaking -> outputEnergy.coerceIn(0.35f, 1f)
        isThinking -> 0.65f
        isListening -> inputEnergy.coerceIn(0.12f, 0.85f)
        else -> 0.08f
    }

    var gpuLoad by remember { mutableIntStateOf(38) }
    var clockGhz by remember { mutableFloatStateOf(2.1f) }
    var ramUsed by remember { mutableFloatStateOf(6.4f) }
    var ramTotal by remember { mutableFloatStateOf(12.0f) }
    var tempC by remember { mutableIntStateOf(36) }

    LaunchedEffect(isOverdrive, connectionState) {
        while (true) {
            val t = readDeviceTelemetry(context, isOverdrive, activeEnergy)
            gpuLoad = t.gpuLoadPct
            clockGhz = t.clockGhz
            ramUsed = t.ramUsedGb
            ramTotal = t.ramTotalGb
            tempC = t.tempC
            delay(850L)
        }
    }

    val smoothGpu by animateFloatAsState(targetValue = gpuLoad / 100f, animationSpec = tween(550), label = "gpu")
    val smoothClock by animateFloatAsState(targetValue = (clockGhz / 4.0f).coerceIn(0.2f, 1f), animationSpec = tween(550), label = "clk")
    val smoothRam by animateFloatAsState(targetValue = (ramUsed / ramTotal).coerceIn(0.15f, 0.96f), animationSpec = tween(600), label = "ram")
    val smoothTemp by animateFloatAsState(targetValue = ((tempC - 20f) / 45f).coerceIn(0.15f, 0.96f), animationSpec = tween(600), label = "temp")
    val overdriveAlpha by animateFloatAsState(targetValue = if (isOverdrive) 1f else 0f, animationSpec = tween(420), label = "od")

    val infinite = rememberInfiniteTransition(label = "tactical_loop")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isOverdrive) 2400 else 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gyro_phase"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val statusText = when (connectionState) {
        LiveConnectionState.LIVE_SPEAKING -> "SPEAKING"
        LiveConnectionState.LIVE_THINKING -> "EXECUTING"
        LiveConnectionState.LIVE_LISTENING -> if (isMuted) "MUTED" else "LISTENING"
        LiveConnectionState.CONNECTING -> "SYNCING"
        LiveConnectionState.ERROR -> "FAULT"
        LiveConnectionState.OFFLINE -> "STANDBY"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        palette.bgTopGlow,
                        palette.bgDeep,
                        Color(0xFF030406)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        // Layer 1: Full-3D Background Perspective Grid, Circuit Traces & Metallic Heatsink Frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawTacticalChassisAndCircuits(palette, phase, pulse, overdriveAlpha)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Tactical Core Badge + Mode Status
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.badgeBg,
                border = BorderStroke(1.2.dp, palette.primary.copy(alpha = 0.82f))
            ) {
                Text(
                    text = palette.badgeLabel,
                    color = palette.bright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.0.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusText,
                color = if (isOverdrive) palette.bright else Color(0xFFB5B8C4),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp
            )

            Spacer(Modifier.height(10.dp))

            // Top Dual Radial Telemetry Dials (GPU % and GHz Clock)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadialGpuDial(
                    label = "GPU",
                    valueText = "$gpuLoad%",
                    progress = smoothGpu,
                    isHot = isOverdrive,
                    palette = palette
                )
                RadialGpuDial(
                    label = "GHz",
                    valueText = String.format(Locale.US, "%.1f", clockGhz),
                    progress = smoothClock,
                    isHot = isOverdrive,
                    palette = palette
                )
            }

            // Center Stage: Left RAM Bar | Distinct 3D Tactical Core | Right TEMP Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                VerticalTelemetryBar(
                    label = "RAM",
                    valueText = String.format(Locale.US, "%.1fGB", ramUsed),
                    progress = smoothRam,
                    isHot = isOverdrive,
                    palette = palette
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        when (palette.id) {
                            "jarvis" -> drawJarvisArcReactorCore(
                                palette = palette,
                                phase = phase,
                                pulse = pulse,
                                energy = activeEnergy,
                                overdrive = overdriveAlpha
                            )
                            "argus" -> drawArgusSentinelIrisCore(
                                palette = palette,
                                phase = phase,
                                pulse = pulse,
                                energy = activeEnergy,
                                overdrive = overdriveAlpha
                            )
                            else -> drawUltron3DGyroCore(
                                palette = palette,
                                phase = phase,
                                pulse = pulse,
                                energy = activeEnergy,
                                overdrive = overdriveAlpha
                            )
                        }
                    }
                }

                VerticalTelemetryBar(
                    label = "TEMP",
                    valueText = "${tempC}C",
                    progress = smoothTemp,
                    isHot = tempC >= 43 || isOverdrive,
                    palette = palette
                )
            }

            // Bottom Live Oscilloscope Wave + Voice Equalizer
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
            ) {
                drawTacticalOscilloscopeAndEq(
                    palette = palette,
                    phase = phase,
                    energy = activeEnergy,
                    overdrive = overdriveAlpha
                )
            }
        }
    }
}

@Composable
private fun RadialGpuDial(
    label: String,
    valueText: String,
    progress: Float,
    isHot: Boolean,
    palette: TacticalHudPalette
) {
    Box(
        modifier = Modifier.size(74.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 5.5.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            drawArc(
                color = palette.steel,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(palette.dark, palette.primary, palette.bright)
                ),
                startAngle = 135f,
                sweepAngle = 270f * progress.coerceIn(0.05f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                color = if (isHot) palette.bright else Color.White,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = label,
                color = Color(0xFF9EA3B0),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun VerticalTelemetryBar(
    label: String,
    valueText: String,
    progress: Float,
    isHot: Boolean,
    palette: TacticalHudPalette
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(50.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(12.dp)
                .height(112.dp)
        ) {
            drawRoundRect(
                color = palette.bgCarbon,
                cornerRadius = CornerRadius(6.dp.toPx()),
                size = size
            )
            drawRoundRect(
                color = palette.steelHighlight.copy(alpha = 0.55f),
                cornerRadius = CornerRadius(6.dp.toPx()),
                size = size,
                style = Stroke(width = 1.dp.toPx())
            )
            val fillH = (size.height - 6.dp.toPx()) * progress.coerceIn(0.08f, 1f)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = if (isHot) {
                        listOf(palette.bright, palette.primary, palette.dark)
                    } else {
                        listOf(palette.primary, palette.dark)
                    }
                ),
                topLeft = Offset(3.dp.toPx(), size.height - 3.dp.toPx() - fillH),
                size = Size(size.width - 6.dp.toPx(), fillH),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = Color(0xFF8F95A6),
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = valueText,
            color = if (isHot) palette.bright else Color.White,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

private fun DrawScope.drawTacticalChassisAndCircuits(
    palette: TacticalHudPalette,
    phase: Float,
    pulse: Float,
    overdrive: Float
) {
    val w = size.width
    val h = size.height
    val gridColor = palette.primary.copy(alpha = 0.08f + overdrive * 0.09f)

    val horizonY = h * 0.64f
    for (i in 0..8) {
        val t = i / 8f
        val y = horizonY + (h - horizonY) * (t * t)
        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
    }
    for (i in -4..4) {
        val topX = w * 0.5f + i * (w * 0.07f)
        val botX = w * 0.5f + i * (w * 0.24f)
        drawLine(gridColor, Offset(topX, horizonY), Offset(botX, h), strokeWidth = 1f)
    }

    val cornerLen = 34.dp.toPx()
    val traceAlpha = 0.28f + pulse * 0.35f + overdrive * 0.25f
    val traceColor = palette.primary.copy(alpha = traceAlpha.coerceAtMost(0.95f))
    val strokeW = 2.dp.toPx()

    drawLine(traceColor, Offset(12f, 12f), Offset(12f + cornerLen, 12f), strokeW)
    drawLine(traceColor, Offset(12f, 12f), Offset(12f, 12f + cornerLen), strokeW)
    drawLine(traceColor, Offset(w - 12f, 12f), Offset(w - 12f - cornerLen, 12f), strokeW)
    drawLine(traceColor, Offset(w - 12f, 12f), Offset(w - 12f, 12f + cornerLen), strokeW)

    val pktProgress = ((phase / (2f * PI.toFloat())) % 1f)
    val dotColor = if (palette.id == "jarvis") palette.secondary else palette.bright
    drawCircle(
        color = dotColor,
        radius = 3.dp.toPx(),
        center = Offset(12f + cornerLen * pktProgress, 12f)
    )
    drawCircle(
        color = dotColor,
        radius = 3.dp.toPx(),
        center = Offset(w - 12f - cornerLen * pktProgress, 12f)
    )
}

/**
 * ULTRON Core: 3D Obsidian-Crimson Multi-Axis Gyroscope + Plasma Lightning Arcs
 */
private fun DrawScope.drawUltron3DGyroCore(
    palette: TacticalHudPalette,
    phase: Float,
    pulse: Float,
    energy: Float,
    overdrive: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val baseRadius = (minOf(size.width, size.height) * 0.42f).coerceAtLeast(48f)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.primary.copy(alpha = (0.34f + overdrive * 0.28f + energy * 0.18f).coerceAtMost(0.85f)),
                palette.dark.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * (1.42f + pulse * 0.12f)
        ),
        radius = baseRadius * 1.48f,
        center = Offset(cx, cy)
    )

    if (overdrive > 0.05f) {
        val ticks = 48
        for (i in 0 until ticks) {
            val ang = (i.toFloat() / ticks) * 2f * PI.toFloat() + phase * 0.4f
            val spike = (0.5f + 0.5f * sin(ang * 5f + phase * 3f)) * energy * 18.dp.toPx() * overdrive
            val rIn = baseRadius * 1.04f
            val rOut = rIn + 4.dp.toPx() + spike
            drawLine(
                color = palette.bright.copy(alpha = 0.55f * overdrive),
                start = Offset(cx + cos(ang) * rIn, cy + sin(ang) * rIn),
                end = Offset(cx + cos(ang) * rOut, cy + sin(ang) * rOut),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }

    val ringConfigs = listOf(
        Triple(phase, 0.36f, baseRadius * 0.96f),
        Triple(-phase * 1.25f + 1.05f, 0.48f, baseRadius * 0.84f),
        Triple(phase * 1.55f + 2.1f, 0.62f, baseRadius * 0.72f)
    )
    for ((rot, tilt, r) in ringConfigs) {
        val path = Path()
        val steps = 64
        for (s in 0..steps) {
            val theta = (s.toFloat() / steps) * 2f * PI.toFloat()
            val x3 = cos(theta) * r
            val y3 = sin(theta) * r * tilt
            val rx = x3 * cos(rot) - y3 * sin(rot)
            val ry = x3 * sin(rot) + y3 * cos(rot)
            if (s == 0) path.moveTo(cx + rx, cy + ry) else path.lineTo(cx + rx, cy + ry)
        }
        drawPath(path = path, color = Color(0xFF1A1B22), style = Stroke(width = 7.dp.toPx()))
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(
                    palette.steelHighlight,
                    palette.primary.copy(alpha = 0.65f + overdrive * 0.35f),
                    Color(0xFF14151A)
                ),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r)
            ),
            style = Stroke(width = 2.2.dp.toPx())
        )
    }

    val coreR = baseRadius * (0.30f + energy * 0.08f + pulse * 0.03f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(palette.coreHotWhite, palette.bright, palette.primary, palette.dark),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy)
    )

    if (overdrive > 0.1f) {
        val boltCount = 5
        for (b in 0 until boltCount) {
            val baseAng = (b * 2f * PI.toFloat() / boltCount) + phase * 1.4f
            val boltPath = Path()
            boltPath.moveTo(cx, cy)
            var curR = coreR * 0.6f
            for (seg in 1..5) {
                curR += (baseRadius * 0.88f) / 5f
                val jitter = sin(phase * 9f + b * 3.1f + seg * 2.4f) * 0.22f
                val ang = baseAng + jitter
                boltPath.lineTo(cx + cos(ang) * curR, cy + sin(ang) * curR)
            }
            drawPath(
                path = boltPath,
                color = palette.coreHotWhite.copy(alpha = 0.85f * overdrive),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                path = boltPath,
                color = palette.primary.copy(alpha = 0.5f * overdrive),
                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * JARVIS Core: High-Tech Sapphire Blue & Arc-Gold Precision Orbital Arc-Reactor HUD
 */
private fun DrawScope.drawJarvisArcReactorCore(
    palette: TacticalHudPalette,
    phase: Float,
    pulse: Float,
    energy: Float,
    overdrive: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val baseRadius = (minOf(size.width, size.height) * 0.43f).coerceAtLeast(48f)
    val deg = (phase * 180f / PI.toFloat())

    // Sapphire holographic halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.primary.copy(alpha = (0.36f + overdrive * 0.26f + energy * 0.18f).coerceAtMost(0.86f)),
                palette.secondary.copy(alpha = 0.12f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * (1.46f + pulse * 0.1f)
        ),
        radius = baseRadius * 1.5f,
        center = Offset(cx, cy)
    )

    // Outer calibrated degree ticks (36 precision ticks, gold cardinal accents)
    val ticks = 36
    for (i in 0 until ticks) {
        val ang = (i.toFloat() / ticks) * 2f * PI.toFloat() + phase * 0.22f
        val isMajor = i % 9 == 0
        val rIn = baseRadius * 0.96f
        val rOut = rIn + (if (isMajor) 12.dp.toPx() else 6.dp.toPx()) + energy * 8.dp.toPx()
        drawLine(
            color = if (isMajor) palette.secondary.copy(alpha = 0.92f) else palette.bright.copy(alpha = 0.52f),
            start = Offset(cx + cos(ang) * rIn, cy + sin(ang) * rIn),
            end = Offset(cx + cos(ang) * rOut, cy + sin(ang) * rOut),
            strokeWidth = if (isMajor) 2.6.dp.toPx() else 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // Concentric counter-rotating Arc-Reactor segmented rings (Sapphire + Arc-Gold)
    val r1 = baseRadius * 0.88f
    for (s in 0 until 4) {
        drawArc(
            color = palette.primary.copy(alpha = 0.85f),
            startAngle = deg + s * 90f,
            sweepAngle = 56f,
            useCenter = false,
            topLeft = Offset(cx - r1, cy - r1),
            size = Size(r1 * 2f, r1 * 2f),
            style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    val r2 = baseRadius * 0.72f
    for (s in 0 until 3) {
        drawArc(
            color = palette.secondary.copy(alpha = 0.88f),
            startAngle = -deg * 1.35f + s * 120f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(cx - r2, cy - r2),
            size = Size(r2 * 2f, r2 * 2f),
            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    val r3 = baseRadius * 0.54f
    drawCircle(
        color = palette.bright.copy(alpha = 0.45f),
        radius = r3,
        center = Offset(cx, cy),
        style = Stroke(width = 1.6.dp.toPx())
    )
    for (s in 0 until 6) {
        drawArc(
            color = palette.coreHotWhite.copy(alpha = 0.75f),
            startAngle = deg * 1.8f + s * 60f,
            sweepAngle = 32f,
            useCenter = false,
            topLeft = Offset(cx - r3, cy - r3),
            size = Size(r3 * 2f, r3 * 2f),
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // Luminous Arc-Reactor Core
    val coreR = baseRadius * (0.30f + energy * 0.09f + pulse * 0.03f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, palette.coreHotWhite, palette.bright, palette.primary, palette.dark),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy)
    )
}

/**
 * ARGUS Core: Dangerous Cyber-Emerald Hexagonal Optical Sentinel Iris + 360° Radar Sweep
 */
private fun DrawScope.drawArgusSentinelIrisCore(
    palette: TacticalHudPalette,
    phase: Float,
    pulse: Float,
    energy: Float,
    overdrive: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val baseRadius = (minOf(size.width, size.height) * 0.43f).coerceAtLeast(48f)
    val deg = (phase * 180f / PI.toFloat())

    // Emerald tactical glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.primary.copy(alpha = (0.34f + overdrive * 0.30f + energy * 0.20f).coerceAtMost(0.88f)),
                palette.dark.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * (1.46f + pulse * 0.12f)
        ),
        radius = baseRadius * 1.5f,
        center = Offset(cx, cy)
    )

    // 360-degree rotating radar sweep wedge
    drawArc(
        brush = Brush.sweepGradient(
            colors = listOf(
                Color.Transparent,
                palette.primary.copy(alpha = 0.08f),
                palette.bright.copy(alpha = 0.38f + overdrive * 0.25f)
            )
        ),
        startAngle = deg * 1.4f,
        sweepAngle = 78f,
        useCenter = true,
        topLeft = Offset(cx - baseRadius, cy - baseRadius),
        size = Size(baseRadius * 2f, baseRadius * 2f)
    )

    // Outer & Inner counter-rotating Hexagonal Armor Frames
    fun drawHexFrame(radius: Float, rot: Float, color: Color, strokeW: Float) {
        val hex = Path()
        for (i in 0..6) {
            val a = rot + i * (PI.toFloat() / 3f)
            val x = cx + cos(a) * radius
            val y = cy + sin(a) * radius
            if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
        }
        drawPath(path = hex, color = color, style = Stroke(width = strokeW))
    }

    drawHexFrame(baseRadius * 0.96f, phase * 0.45f, Color(0xFF14241D), 8.dp.toPx())
    drawHexFrame(baseRadius * 0.96f, phase * 0.45f, palette.primary.copy(alpha = 0.85f), 2.5.dp.toPx())
    drawHexFrame(baseRadius * 0.72f, -phase * 0.85f, palette.secondary.copy(alpha = 0.72f), 2.2.dp.toPx())

    // 4 Tactical Target-Lock Crosshair Brackets
    val lockR = baseRadius * (0.58f + energy * 0.08f)
    for (k in 0 until 4) {
        val a = k * (PI.toFloat() / 2f) + PI.toFloat() / 4f
        val x1 = cx + cos(a) * lockR
        val y1 = cy + sin(a) * lockR
        val x2 = cx + cos(a) * (lockR + 14.dp.toPx())
        val y2 = cy + sin(a) * (lockR + 14.dp.toPx())
        drawLine(
            color = palette.bright.copy(alpha = 0.9f),
            start = Offset(x1, y1),
            end = Offset(x2, y2),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // Menacing Emerald Optical Sentinel Iris Core
    val coreR = baseRadius * (0.31f + energy * 0.09f + pulse * 0.03f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(palette.coreHotWhite, palette.bright, palette.primary, palette.dark),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy)
    )
    // Inner dark pupil slit for lethal sentinel look
    drawCircle(
        color = Color(0xFF04140D),
        radius = coreR * (0.34f - energy * 0.08f).coerceAtLeast(0.18f),
        center = Offset(cx, cy)
    )
}

private fun DrawScope.drawTacticalOscilloscopeAndEq(
    palette: TacticalHudPalette,
    phase: Float,
    energy: Float,
    overdrive: Float
) {
    val w = size.width
    val h = size.height
    val oscCenterY = h * 0.30f
    val amp = (10.dp.toPx() + energy * 18.dp.toPx() * (0.6f + overdrive * 0.7f))

    val wavePath = Path()
    val samples = 72
    for (i in 0..samples) {
        val x = (i.toFloat() / samples) * w
        val norm = i.toFloat() / samples
        val envelope = sin(norm * PI.toFloat())
        val freq = if (overdrive > 0.3f) 14f else 6f
        val y = oscCenterY + sin(norm * freq + phase * 2.2f) *
            cos(norm * (freq * 0.45f) - phase) * amp * envelope
        if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
    }
    drawPath(
        path = wavePath,
        color = palette.primary.copy(alpha = 0.32f),
        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
    )
    drawPath(
        path = wavePath,
        color = palette.bright,
        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
    )

    val eqCenterY = h * 0.78f
    val bars = 36
    val barSpacing = w / bars
    for (i in 0 until bars) {
        val norm = i.toFloat() / bars
        val env = sin(norm * PI.toFloat())
        val mag = abs(sin(norm * 10f + phase * 3f)) * (0.28f + energy * 0.9f) * env
        val barH = (3.dp.toPx() + mag * 22.dp.toPx())
        val x = i * barSpacing + barSpacing * 0.5f
        val barColor = if (palette.id == "jarvis" && i % 4 == 0) {
            palette.secondary.copy(alpha = 0.88f)
        } else if (overdrive > 0.3f) {
            palette.bright
        } else {
            palette.primary.copy(alpha = 0.78f)
        }
        drawLine(
            color = barColor,
            start = Offset(x, eqCenterY - barH),
            end = Offset(x, eqCenterY + barH),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
