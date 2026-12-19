package com.auraos.tahir.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.brain.AuraCustomSkill
import com.auraos.tahir.brain.AuraMemoryFact
import com.auraos.tahir.brain.AuraNote
import com.auraos.tahir.brain.AuraTaskItem
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private data class BrainLobeMeta(
    val id: String,
    val label: String,
    val color: Color,
    val softBg: Color,
    val anchorX: Float,
    val anchorY: Float,
    val anchorZ: Float
)

private data class BrainInspectorNode(
    val lobeId: String,
    val title: String,
    val detail: String,
    val px: Float,
    val py: Float,
    val pz: Float
)

private data class BrainDot(
    val x: Float,
    val y: Float,
    val z: Float,
    val lobeId: String,
    val color: Color,
    val sizeWeight: Float,
    val phaseOffset: Float
)

private data class SynapticLink(
    val a: Int,
    val b: Int,
    val lobeId: String,
    val color: Color
)

private val BRAIN_LOBES = listOf(
    BrainLobeMeta("ALL", "All Core", Color(0xFF6366F1), Color(0xFFEEF1FF), 0f, 0f, 0f),
    BrainLobeMeta("LOGIC", "Logic & Goals", Color(0xFF0284C7), Color(0xFFE6F7FF), 0.36f, -0.24f, 0.28f),
    BrainLobeMeta("MEMORY", "Core Memory", Color(0xFF7C3AED), Color(0xFFF3EEFF), -0.36f, -0.24f, 0.18f),
    BrainLobeMeta("EMOTION", "Emotion", Color(0xFFEC4899), Color(0xFFFDECF6), 0.0f, 0.14f, 0.34f),
    BrainLobeMeta("LANG", "Language", Color(0xFFF97316), Color(0xFFFFF2E6), -0.44f, 0.08f, 0.06f),
    BrainLobeMeta("VISION", "Vision", Color(0xFF10B981), Color(0xFFE6FAF7), 0.34f, 0.16f, -0.42f)
)

/**
 * AURA OS v18.4.0 — Soft Pastel Claymorphism Crystalline 3D Neural Brain
 * Bright airy pearl-white frosted glass viewport housing a translucent crystalline 3D brain
 * with pastel lavender, sky-blue, rose-pink, warm-peach, and mint-teal synaptic threads,
 * 360° touch rotation, 1.0x–4.5x pinch zoom, and live Encrypted Drive node inspection.
 */
@Composable
fun Aura3DBrainView(
    memories: List<AuraMemoryFact>,
    notes: List<AuraNote>,
    tasks: List<AuraTaskItem>,
    skills: List<AuraCustomSkill>,
    driveConnected: Boolean,
    isAutoSyncing: Boolean = false,
    onSyncDrive: () -> Unit,
    onRestoreDrive: () -> Unit,
    viewportHeightDp: Int = 390
) {
    var activeLobe by remember { mutableStateOf("ALL") }
    var zoomLevel by remember { mutableFloatStateOf(1.0f) }
    var rotY by remember { mutableFloatStateOf(-0.32f) }
    var rotX by remember { mutableFloatStateOf(0.14f) }
    var selectedNodeIndex by remember { mutableIntStateOf(0) }

    val infiniteTransition = rememberInfiniteTransition(label = "aura_brain_3d_pastel")
    val autoOrbit by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbit"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    // Precompute Cinema-Grade Anatomical 3D Volumetric Neural Dot-Matrix Brain (~1,120 dots + synaptic mesh + sparks)
    val brainGeometry = remember {
        val dots = mutableListOf<BrainDot>()
        val lobeList = BRAIN_LOBES.drop(1)
        val goldenAngle = 2.3999632f

        // Smooth inverse-distance weighted multi-color blending so the brain has a lush holographic gradient
        fun blendLobeColor(px: Float, py: Float, pz: Float): Pair<String, Color> {
            var nearest = lobeList.first()
            var minD2 = Float.MAX_VALUE
            var wSum = 0f
            var rSum = 0f
            var gSum = 0f
            var bSum = 0f
            for (l in lobeList) {
                val dx = px - l.anchorX
                val dy = py - l.anchorY
                val dz = pz - l.anchorZ
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 < minD2) {
                    minD2 = d2
                    nearest = l
                }
                val w = 1f / (d2 + 0.095f)
                wSum += w
                rSum += l.color.red * w
                gSum += l.color.green * w
                bSum += l.color.blue * w
            }
            val blended = Color(
                red = (rSum / wSum).coerceIn(0f, 1f),
                green = (gSum / wSum).coerceIn(0f, 1f),
                blue = (bSum / wSum).coerceIn(0f, 1f),
                alpha = 1f
            )
            return nearest.id to blended
        }

        // 1. Left & Right Anatomically Sculpted Cerebral Hemispheres (460 dots per side = 920 cortical dots)
        val perHemi = 460
        for (side in listOf(-1f, 1f)) {
            for (i in 0 until perHemi) {
                val t = (i + 0.5f) / perHemi.toFloat()
                val uy = 1f - 2f * t // -1 (crown) .. +1 (base)
                val rRing = kotlin.math.sqrt((1f - uy * uy).coerceAtLeast(0f))
                val theta = i * goldenAngle
                val ux = kotlin.math.abs(cos(theta) * rRing) // 0..1 outward from midline
                val uz = sin(theta) * rRing // -1 (occipital back) .. +1 (frontal pole)

                // Deep central longitudinal fissure dip near midline on crown
                val fissureDip = if (ux < 0.24f && uy < 0.25f) (0.24f - ux) * 0.36f else 0f
                // Temporal lobe side bulge (lower-middle sides) & subtle Sylvian notch
                val temporalBulge = if (uy in -0.05f..0.55f && uz in -0.45f..0.45f) {
                    0.09f * sin(((uy + 0.05f) / 0.60f) * PI.toFloat())
                } else 0f
                // Natural orbital base flattening + gentle frontal pole taper
                val baseY = if (uy > 0f) uy * 0.72f else uy * 0.98f
                val frontTaper = if (uz > 0.22f) 1f - (uz - 0.22f) * 0.18f else 1f
                // 3D meandering cortical gyri/sulci brain folds
                val gyri = 1f + 0.052f * sin(ux * 13.5f + uz * 4.2f) * cos(uy * 12.8f - uz * 3.6f) +
                    0.026f * cos(uz * 16.0f + ux * 6.0f)

                val x = side * (0.036f + (ux * 0.56f * frontTaper + temporalBulge)) * gyri
                val y = (baseY * 0.49f - 0.08f + fissureDip) * gyri
                val z = (uz * 0.74f) * gyri

                val (lobeId, blendedColor) = blendLobeColor(x, y, z)
                val onRidge = gyri > 1.022f
                dots.add(
                    BrainDot(
                        x = x,
                        y = y,
                        z = z,
                        lobeId = lobeId,
                        color = blendedColor,
                        sizeWeight = when {
                            i % 13 == 0 -> 1.38f
                            onRidge -> 1.08f
                            else -> 0.80f
                        },
                        phaseOffset = i * 0.29f + if (side > 0f) 0f else 1.7f
                    )
                )
            }
        }

        // 2. Inner Sub-Cortical Volumetric Glow Dots (72 deep core dots for lush 3D density)
        for (i in 0 until 72) {
            val t = (i + 0.5f) / 72f
            val uy = 1f - 2f * t
            val rRing = kotlin.math.sqrt((1f - uy * uy).coerceAtLeast(0f))
            val theta = i * goldenAngle
            val x = cos(theta) * rRing * 0.34f
            val y = uy * 0.24f - 0.06f
            val z = sin(theta) * rRing * 0.42f
            val (lobeId, blendedColor) = blendLobeColor(x, y, z)
            dots.add(
                BrainDot(
                    x = x,
                    y = y,
                    z = z,
                    lobeId = lobeId,
                    color = blendedColor,
                    sizeWeight = 0.72f,
                    phaseOffset = i * 0.52f
                )
            )
        }

        // 3. Sculpted Striated Double-Lobed Cerebellum tucked cleanly at lower-back (96 dots)
        val perCereb = 48
        for (side in listOf(-1f, 1f)) {
            for (i in 0 until perCereb) {
                val t = (i + 0.5f) / perCereb.toFloat()
                val uy = 1f - 2f * t
                val rRing = kotlin.math.sqrt((1f - uy * uy).coerceAtLeast(0f))
                val theta = i * goldenAngle
                val ux = kotlin.math.abs(cos(theta) * rRing)
                val uz = sin(theta) * rRing
                val folia = 1f + 0.04f * sin(uy * 22f)

                val x = side * (0.035f + ux * 0.27f) * folia
                val y = (0.35f + uy * 0.135f) * folia
                val z = (-0.36f + uz * 0.23f) * folia
                dots.add(
                    BrainDot(
                        x = x,
                        y = y,
                        z = z,
                        lobeId = "VISION",
                        color = Color(0xFF10B981),
                        sizeWeight = if (i % 5 == 0) 1.05f else 0.78f,
                        phaseOffset = i * 0.41f
                    )
                )
            }
        }

        // 4. Clean Tapered Brainstem Dot Column (36 dots)
        for (ring in 0 until 6) {
            val frac = ring / 5f
            val y = 0.36f + frac * 0.32f
            val rad = 0.095f * (1f - frac * 0.30f)
            for (k in 0 until 6) {
                val a = k * (PI.toFloat() / 3f) + ring * 0.32f
                dots.add(
                    BrainDot(
                        x = cos(a) * rad,
                        y = y,
                        z = -0.10f + sin(a) * rad,
                        lobeId = "EMOTION",
                        color = Color(0xFF6366F1),
                        sizeWeight = 0.76f,
                        phaseOffset = ring * 0.55f + k
                    )
                )
            }
        }

        // 5. Crisp Local Synaptic Mesh Links across cortical folds (~280 lightweight links for 60fps)
        val links = mutableListOf<SynapticLink>()
        val maxDistSq = 0.165f * 0.165f
        for (i in 0 until 920 step 3) {
            val a = dots[i]
            var connected = 0
            for (j in i + 1 until 920) {
                val b = dots[j]
                val dx = a.x - b.x
                val dy = a.y - b.y
                val dz = a.z - b.z
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 in 0.0035f..maxDistSq) {
                    links.add(SynapticLink(i, j, a.lobeId, a.color))
                    connected++
                    if (connected >= 2) break
                }
            }
        }
        dots to links
    }
    val brainDots = brainGeometry.first
    val brainLinks = brainGeometry.second

    // Internal glowing pastel synaptic nodes
    val allNodes = remember(memories, notes, tasks, skills) {
        val list = mutableListOf<BrainInspectorNode>()
        fun addNode(lobeId: String, title: String, detail: String, idx: Int) {
            val meta = BRAIN_LOBES.firstOrNull { it.id == lobeId } ?: BRAIN_LOBES[2]
            val a = idx * 2.39996f + 0.6f
            val spread = 0.14f + (idx % 4) * 0.045f
            list.add(
                BrainInspectorNode(
                    lobeId = lobeId,
                    title = title,
                    detail = detail,
                    px = meta.anchorX * 0.72f + cos(a) * spread,
                    py = meta.anchorY * 0.72f + sin(a * 1.3f) * spread * 0.7f,
                    pz = meta.anchorZ * 0.72f + sin(a) * spread
                )
            )
        }
        tasks.take(12).forEachIndexed { i, t ->
            addNode(
                "LOGIC",
                t.title.ifBlank { "Active Goal" },
                if (t.isDone) "Completed goal auto-synced in encrypted Drive vault." else "Active goal tracked by AURA Swarm.",
                i
            )
        }
        memories.take(24).forEachIndexed { i, m ->
            addNode("MEMORY", "Long-Term Memory", m.fact, i)
        }
        notes.take(14).forEachIndexed { i, n ->
            addNode("LANG", n.title.ifBlank { "Knowledge Note" }, n.content, i)
        }
        skills.take(10).forEachIndexed { i, s ->
            addNode(
                "VISION",
                s.name.ifBlank { "Learned Skill" },
                s.instruction.ifBlank { "Autonomous skill ready for unlimited Swarm execution." },
                i
            )
        }
        if (list.none { it.lobeId == "LOGIC" }) {
            addNode("LOGIC", "Executive Reasoning", "Unlimited Swarm step planner & real-time visual precision core.", 0)
        }
        if (list.none { it.lobeId == "MEMORY" }) {
            addNode("MEMORY", "AES-256 Drive Vault", "A-to-Z encrypted conversation & identity recall auto-syncing live.", 0)
        }
        addNode("EMOTION", "Affective Resonance", "Persona-isolated vocal tone, natural breathing & adaptive mood.", 0)
        if (list.none { it.lobeId == "LANG" }) {
            addNode("LANG", "Multilingual Engine", "Bengali, Hindi, English & 13+ language live neural speech.", 0)
        }
        if (list.none { it.lobeId == "VISION" }) {
            addNode("VISION", "Screen & Spatial Vision", "Live per-step screenshot vision + Accessibility UI precision.", 0)
        }
        list
    }

    val filteredNodes = remember(allNodes, activeLobe) {
        if (activeLobe == "ALL") allNodes else allNodes.filter { it.lobeId == activeLobe }.ifEmpty { allNodes }
    }
    val safeIdx = selectedNodeIndex.coerceIn(0, (filteredNodes.size - 1).coerceAtLeast(0))
    val activeNode = filteredNodes.getOrNull(safeIdx)
    val activeLobeMeta = BRAIN_LOBES.firstOrNull { it.id == (activeNode?.lobeId ?: activeLobe) } ?: BRAIN_LOBES.first()

    val effectiveRotY = rotY + autoOrbit * 0.25f

    fun project3D(x: Float, y: Float, z: Float, cx: Float, cy: Float, scaleBase: Float): Triple<Float, Float, Float> {
        val cyRot = cos(effectiveRotY)
        val syRot = sin(effectiveRotY)
        val x1 = x * cyRot - z * syRot
        val z1 = x * syRot + z * cyRot
        val cxRot = cos(rotX)
        val sxRot = sin(rotX)
        val y2 = y * cxRot - z1 * sxRot
        val z2 = y * sxRot + z1 * cxRot
        val camDist = 3.25f / zoomLevel.coerceIn(1.0f, 4.5f)
        val persp = (2.35f / (camDist - z2).coerceAtLeast(0.55f)) * scaleBase
        return Triple(cx + x1 * persp, cy + y2 * persp, z2)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Frosted Pearl-White Claymorphism 3D Crystalline Brain Card
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color(0xFFFCFBFD),
            border = BorderStroke(1.5.dp, Color(0xFFE7E2F6)),
            modifier = Modifier
                .fillMaxWidth()
                .height(viewportHeightDp.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(30.dp),
                    ambientColor = Color(0xFFC4B5FD).copy(alpha = 0.28f),
                    spotColor = Color(0xFF93C5FD).copy(alpha = 0.24f)
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFF6F2FD),
                                Color(0xFFEDF6FC)
                            )
                        )
                    )
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            rotY += pan.x * 0.011f
                            rotX = (rotX + pan.y * 0.008f).coerceIn(-0.85f, 0.85f)
                            if (zoomChange != 1f) {
                                zoomLevel = (zoomLevel * zoomChange).coerceIn(1.0f, 4.5f)
                            }
                        }
                    }
                    .pointerInput(allNodes, activeLobe) {
                        detectTapGestures { tapOffset ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.47f
                            val scaleBase = min(size.width, size.height) * 0.42f
                            var bestIdx = -1
                            var bestLobe = ""
                            var bestDist = 72f
                            allNodes.forEachIndexed { idx, node ->
                                val (sx, sy, _) = project3D(node.px, node.py, node.pz, cx, cy, scaleBase)
                                val d = hypot(tapOffset.x - sx, tapOffset.y - sy)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestIdx = idx
                                    bestLobe = node.lobeId
                                }
                            }
                            if (bestIdx >= 0) {
                                activeLobe = bestLobe
                                val lobeMatches = allNodes.filter { it.lobeId == bestLobe }
                                selectedNodeIndex = lobeMatches.indexOfFirst { it === allNodes[bestIdx] }.coerceAtLeast(0)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.47f
                    val scaleBase = min(size.width, size.height) * 0.42f
                    val breath = 1f + sin(pulsePhase) * 0.018f

                    // 1. Soft Pastel Frosted Pedestal Halo beneath Brainstem
                    val basePos = project3D(0f, 0.84f, -0.05f, cx, cy, scaleBase)
                    val ringRx = min(size.width * 0.28f, 96f * zoomLevel.coerceAtMost(1.45f))
                    val ringRy = ringRx * 0.25f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFC4B5FD).copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(basePos.first, basePos.second),
                            radius = ringRx * 1.4f
                        ),
                        topLeft = Offset(basePos.first - ringRx * 1.35f, basePos.second - ringRy * 1.35f),
                        size = Size(ringRx * 2.70f, ringRy * 2.70f)
                    )
                    drawOval(
                        color = Color(0xFF93C5FD).copy(alpha = 0.55f),
                        topLeft = Offset(basePos.first - ringRx, basePos.second - ringRy),
                        size = Size(ringRx * 2f, ringRy * 2f),
                        style = Stroke(width = 2.0f)
                    )
                    drawOval(
                        color = Color(0xFFC4B5FD).copy(alpha = 0.36f),
                        topLeft = Offset(basePos.first - ringRx * 1.28f, basePos.second - ringRy * 1.28f),
                        size = Size(ringRx * 2.56f, ringRy * 2.56f),
                        style = Stroke(width = 1.2f)
                    )

                    // 2. Volumetric Translucent Dual-Hemisphere Holographic Glow on Crisp White Page
                    val shellR = scaleBase * 0.96f * zoomLevel.coerceAtMost(1.85f) * breath
                    val leftHemiGlow = project3D(-0.26f, -0.06f, 0.04f, cx, cy, scaleBase)
                    val rightHemiGlow = project3D(0.26f, -0.06f, 0.04f, cx, cy, scaleBase)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color(0xFF8B5CF6).copy(alpha = 0.16f),
                                Color(0xFFF97316).copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(leftHemiGlow.first, leftHemiGlow.second),
                            radius = shellR * 0.78f
                        ),
                        radius = shellR * 0.78f,
                        center = Offset(leftHemiGlow.first, leftHemiGlow.second)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color(0xFF0EA5E9).copy(alpha = 0.16f),
                                Color(0xFF10B981).copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(rightHemiGlow.first, rightHemiGlow.second),
                            radius = shellR * 0.78f
                        ),
                        radius = shellR * 0.78f,
                        center = Offset(rightHemiGlow.first, rightHemiGlow.second)
                    )

                    // 3. Project all ~600 3D Neural Dots once per frame
                    val projectedDots = brainDots.mapIndexed { idx, dot ->
                        val p = project3D(dot.x * breath, dot.y * breath, dot.z * breath, cx, cy, scaleBase)
                        Triple(idx, dot, p)
                    }

                    // 4. Crisp Subtle Synaptic Lattice Lines between nearby cortical dots
                    brainLinks.forEach { link ->
                        val pa = projectedDots[link.a].third
                        val pb = projectedDots[link.b].third
                        val avgZ = (pa.third + pb.third) * 0.5f
                        if (avgZ > -0.25f) {
                            val depthNorm = ((avgZ + 0.85f) * 0.58f).coerceIn(0.12f, 1.0f)
                            val isFocus = activeLobe == "ALL" || activeLobe == link.lobeId
                            val lineAlpha = if (isFocus) 0.10f + depthNorm * 0.18f else 0.04f
                            drawLine(
                                color = link.color.copy(alpha = lineAlpha),
                                start = Offset(pa.first, pa.second),
                                end = Offset(pb.first, pb.second),
                                strokeWidth = 0.95f * zoomLevel.coerceAtMost(1.5f)
                            )
                        }
                    }

                    // 4b. Live Racing Synaptic Impulse Sparks firing across the 3D cortex
                    if (brainLinks.isNotEmpty()) {
                        val sparkStep = (brainLinks.size / 18).coerceAtLeast(1)
                        var idxSpark = 0
                        while (idxSpark < brainLinks.size) {
                            val link = brainLinks[idxSpark]
                            val isFocus = activeLobe == "ALL" || activeLobe == link.lobeId
                            if (isFocus) {
                                val pa = projectedDots[link.a].third
                                val pb = projectedDots[link.b].third
                                if ((pa.third + pb.third) * 0.5f > -0.15f) {
                                    val frac = ((pulsePhase / (2f * PI.toFloat())) + idxSpark * 0.13f) % 1f
                                    val sx = pa.first + (pb.first - pa.first) * frac
                                    val sy = pa.second + (pb.second - pa.second) * frac
                                    drawCircle(
                                        color = link.color.copy(alpha = 0.42f),
                                        radius = 5.4f * zoomLevel.coerceIn(1f, 1.8f),
                                        center = Offset(sx, sy)
                                    )
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.95f),
                                        radius = 2.0f * zoomLevel.coerceIn(1f, 1.8f),
                                        center = Offset(sx, sy)
                                    )
                                }
                            }
                            idxSpark += sparkStep
                        }
                    }

                    // 5. Depth-Sorted Colorful 3D Neural Dots (back-to-front painter's order)
                    val sortedDots = projectedDots.sortedBy { it.third.third }
                    val zoomDotScale = zoomLevel.coerceIn(1.0f, 2.2f)
                    sortedDots.forEach { (_, dot, p) ->
                        val depthNorm = ((p.third + 0.85f) / 1.70f).coerceIn(0.08f, 1.0f)
                        val isFocus = activeLobe == "ALL" || activeLobe == dot.lobeId
                        val spark = 0.82f + 0.18f * sin(pulsePhase * 1.4f + dot.phaseOffset)
                        val baseRadius = (1.55f + depthNorm * 2.35f) * dot.sizeWeight * zoomDotScale * spark
                        val dotAlpha = if (isFocus) (0.24f + depthNorm * 0.74f).coerceIn(0.20f, 0.98f) else (0.08f + depthNorm * 0.12f)

                        // Soft colorful glow halo on foreground dots
                        if (depthNorm > 0.45f && isFocus) {
                            drawCircle(
                                color = dot.color.copy(alpha = dotAlpha * 0.24f),
                                radius = baseRadius * 2.15f,
                                center = Offset(p.first, p.second)
                            )
                        }
                        // Crisp vibrant neural dot
                        drawCircle(
                            color = dot.color.copy(alpha = dotAlpha),
                            radius = baseRadius,
                            center = Offset(p.first, p.second)
                        )
                        // Bright glossy specular pinpoint on nearest front dots
                        if (depthNorm > 0.72f && isFocus) {
                            drawCircle(
                                color = Color.White.copy(alpha = dotAlpha * 0.72f),
                                radius = baseRadius * 0.38f,
                                center = Offset(p.first - baseRadius * 0.18f, p.second - baseRadius * 0.18f)
                            )
                        }
                    }

                    // 6. Shimmering Pastel Synaptic Threads & Pearl-Core Memory Nodes
                    val projectedNodes = allNodes.mapIndexed { idx, node ->
                        val p = project3D(node.px, node.py, node.pz, cx, cy, scaleBase)
                        Triple(idx, node, p)
                    }.sortedBy { it.third.third }

                    for (i in 0 until projectedNodes.size - 1) {
                        val a = projectedNodes[i]
                        val b = projectedNodes[i + 1]
                        if (a.second.lobeId == b.second.lobeId) {
                            val lobeColor = BRAIN_LOBES.firstOrNull { it.id == a.second.lobeId }?.color ?: Color(0xFF7C8CF8)
                            val dim = activeLobe != "ALL" && activeLobe != a.second.lobeId
                            drawLine(
                                color = lobeColor.copy(alpha = if (dim) 0.08f else 0.44f),
                                start = Offset(a.third.first, a.third.second),
                                end = Offset(b.third.first, b.third.second),
                                strokeWidth = 1.6f
                            )
                        }
                    }

                    projectedNodes.forEach { (_, node, p) ->
                        val lobeColor = BRAIN_LOBES.firstOrNull { it.id == node.lobeId }?.color ?: Color(0xFF7C8CF8)
                        val isSelected = activeNode === node
                        val dim = activeLobe != "ALL" && activeLobe != node.lobeId
                        val shimmer = 0.78f + 0.22f * sin(pulsePhase + p.first * 0.05f)
                        val r = (if (isSelected) 14f else 8.5f) * zoomLevel.coerceAtMost(1.6f) * shimmer
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(
                                    lobeColor.copy(alpha = if (dim) 0.16f else 0.78f),
                                    lobeColor.copy(alpha = if (dim) 0.05f else 0.24f),
                                    Color.Transparent
                                ),
                                center = Offset(p.first, p.second),
                                radius = r
                            ),
                            radius = r,
                            center = Offset(p.first, p.second)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = if (dim) 0.45f else 0.96f),
                            radius = (if (isSelected) 4.2f else 2.6f) * zoomLevel.coerceAtMost(1.5f),
                            center = Offset(p.first, p.second)
                        )
                    }

                    // 7. Delicate Leader Lines from 3D Lobes to Frosted Callout Pills
                    val leaderTargets = listOf(
                        Triple("MEMORY", Offset(92f, 154f), BRAIN_LOBES[2]),
                        Triple("LOGIC", Offset(size.width - 96f, 162f), BRAIN_LOBES[1]),
                        Triple("LANG", Offset(86f, size.height - 155f), BRAIN_LOBES[4]),
                        Triple("VISION", Offset(size.width - 82f, size.height - 152f), BRAIN_LOBES[5])
                    )
                    leaderTargets.forEach { (id, pillAnchor, meta) ->
                        val p = project3D(meta.anchorX * 0.72f, meta.anchorY * 0.72f, meta.anchorZ * 0.72f, cx, cy, scaleBase)
                        val isAct = activeLobe == id
                        drawLine(
                            color = if (isAct) meta.color else Color(0xFFCBD5E1).copy(alpha = 0.75f),
                            start = pillAnchor,
                            end = Offset(p.first, p.second),
                            strokeWidth = if (isAct) 2.2f else 1.2f
                        )
                        drawCircle(
                            color = meta.color,
                            radius = if (isAct) 5.2f else 3.6f,
                            center = Offset(p.first, p.second)
                        )
                    }
                }

                // Floating Frosted Pearl-White Callout Labels
                FloatingLobeCallout(
                    label = "Core Memory",
                    dotColor = Color(0xFFA78BFA),
                    selected = activeLobe == "MEMORY",
                    onClick = { activeLobe = if (activeLobe == "MEMORY") "ALL" else "MEMORY"; selectedNodeIndex = 0 },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 12.dp, top = 54.dp)
                )
                FloatingLobeCallout(
                    label = "Logic & Goals",
                    dotColor = Color(0xFF38BDF8),
                    selected = activeLobe == "LOGIC",
                    onClick = { activeLobe = if (activeLobe == "LOGIC") "ALL" else "LOGIC"; selectedNodeIndex = 0 },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp, top = 58.dp)
                )
                FloatingLobeCallout(
                    label = "Language",
                    dotColor = Color(0xFFFB923C),
                    selected = activeLobe == "LANG",
                    onClick = { activeLobe = if (activeLobe == "LANG") "ALL" else "LANG"; selectedNodeIndex = 0 },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 58.dp)
                )
                FloatingLobeCallout(
                    label = "Emotion",
                    dotColor = Color(0xFFF472B6),
                    selected = activeLobe == "EMOTION",
                    onClick = { activeLobe = if (activeLobe == "EMOTION") "ALL" else "EMOTION"; selectedNodeIndex = 0 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 54.dp)
                )
                FloatingLobeCallout(
                    label = "Vision",
                    dotColor = Color(0xFF2DD4BF),
                    selected = activeLobe == "VISION",
                    onClick = { activeLobe = if (activeLobe == "VISION") "ALL" else "VISION"; selectedNodeIndex = 0 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 58.dp)
                )

                // Top Frosted Glass HUD Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, Color(0xFFE2DCF7))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(activeLobeMeta.color)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "NEURAL DOTS · ${String.format("%.1f", zoomLevel)}x",
                                color = Color(0xFF1E293B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF3EEFF).copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, Color(0xFFC4B5FD)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { zoomLevel = if (zoomLevel > 3.2f) 1.0f else 4.0f }
                        ) {
                            Text(
                                text = if (zoomLevel > 3.2f) "1x View" else "4x Dive",
                                color = Color(0xFF6D28D9),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.90f),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    activeLobe = "ALL"
                                    zoomLevel = 1.0f
                                    rotY = -0.32f
                                    rotX = 0.14f
                                    selectedNodeIndex = 0
                                }
                        ) {
                            Text(
                                text = "Reset",
                                color = Color(0xFF475569),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Bottom Frosted Zoom Slider Bar inside Viewport
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xFFF7F5FC).copy(alpha = 0.92f))
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1.0x", color = Color(0xFF64748B), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = zoomLevel,
                        onValueChange = { zoomLevel = it },
                        valueRange = 1.0f..4.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF8B5CF6),
                            activeTrackColor = Color(0xFFA78BFA),
                            inactiveTrackColor = Color(0xFFE2DCF7)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Text("4.5x", color = Color(0xFF7C3AED), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Soft Pastel Claymorphism Lobe Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BRAIN_LOBES.forEach { lobe ->
                val selected = activeLobe == lobe.id
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) lobe.softBg else Color.White,
                    border = BorderStroke(
                        1.2.dp,
                        if (selected) lobe.color else Color(0xFFE5E7EB)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            activeLobe = lobe.id
                            selectedNodeIndex = 0
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(lobe.color)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = lobe.label,
                            color = if (selected) Color(0xFF1E293B) else Color(0xFF475569),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Plush Pearl-White Claymorphism Memory Node Inspector Card
        if (activeNode != null) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.White,
                border = BorderStroke(1.2.dp, activeLobeMeta.color.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(22.dp),
                        ambientColor = activeLobeMeta.color.copy(alpha = 0.16f),
                        spotColor = activeLobeMeta.color.copy(alpha = 0.16f)
                    )
                    .clip(RoundedCornerShape(22.dp))
                    .clickable {
                        if (filteredNodes.isNotEmpty()) {
                            selectedNodeIndex = (safeIdx + 1) % filteredNodes.size
                        }
                    }
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = activeLobeMeta.softBg
                        ) {
                            Text(
                                text = "${activeLobeMeta.label.uppercase()} · ${filteredNodes.size} NODES",
                                color = Color(0xFF334155),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "Tap for next node",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = activeNode.title,
                        color = Color(0xFF0F172A),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = activeNode.detail,
                        color = Color(0xFF475569),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Automatic Continuous Drive Sync Controls (Optional Manual Force / Restore)
        if (driveConnected) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSyncDrive,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C6CF6)),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Text(
                        text = if (isAutoSyncing) "Auto-Syncing..." else "Sync Now",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onRestoreDrive,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, Color(0xFFC4B5FD)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Text(
                        text = "Restore Backup",
                        color = Color(0xFF5B21B6),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingLobeCallout(
    label: String,
    dotColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color.White else Color.White.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, if (selected) dotColor else Color(0xFFE2E8F0)),
        modifier = modifier
            .shadow(
                elevation = if (selected) 6.dp else 2.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = dotColor.copy(alpha = 0.22f),
                spotColor = dotColor.copy(alpha = 0.22f)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) Color(0xFF0F172A) else Color(0xFF475569),
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
