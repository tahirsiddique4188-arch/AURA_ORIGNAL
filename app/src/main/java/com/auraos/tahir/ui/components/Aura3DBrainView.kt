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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class BrainNeuronNode(
    val id: String,
    val category: String,
    val label: String,
    val color: Color,
    val x: Float,
    val y: Float,
    val z: Float
)

private data class BrainShellPoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val size: Float,
    val isIndigo: Boolean
)

@Composable
fun Aura3DBrainView(
    memories: List<AuraMemoryFact>,
    notes: List<AuraNote>,
    tasks: List<AuraTaskItem>,
    skills: List<AuraCustomSkill>,
    driveConnected: Boolean,
    onSyncDrive: () -> Unit,
    onRestoreDrive: () -> Unit,
    modifier: Modifier = Modifier
) {
    var rotYOffset by remember { mutableFloatStateOf(0.45f) }
    var rotX by remember { mutableFloatStateOf(0.14f) }
    var zoom by remember { mutableFloatStateOf(1.06f) }
    var activeCategory by remember { mutableStateOf("All") }
    var selectedNode by remember { mutableStateOf<BrainNeuronNode?>(null) }

    val categories = remember {
        listOf(
            "All" to Color(0xFF38BDF8),
            "Memory" to Color(0xFFA78BFA),
            "Notes" to Color(0xFFFBBF24),
            "Tasks" to Color(0xFF34D399),
            "Skills" to Color(0xFFFB7185)
        )
    }

    val shellPoints = remember {
        val rng = Random(4242)
        val pts = ArrayList<BrainShellPoint>(1150)
        // Left & right cerebral hemispheres with cortical folds
        for (i in 0 until 860) {
            val hemi = if (i % 2 == 0) 1f else -1f
            val u = rng.nextFloat() * (2f * PI.toFloat())
            val v = acos(2f * rng.nextFloat() - 1f)
            val layer = if (rng.nextFloat() < 0.18f) 0.62f + rng.nextFloat() * 0.18f else 0.85f + rng.nextFloat() * 0.16f
            var x = sin(v) * cos(u) * 1.02f * layer
            var y = cos(v) * 0.68f * layer - 0.10f
            val z = (kotlin.math.abs(sin(v) * sin(u)) * 0.48f + 0.055f) * hemi * layer
            if (x > 0.25f) y += (x - 0.25f) * 0.09f
            val fold = sin(x * 12f + z * 6f) * cos(y * 11f) * 0.032f
            pts.add(BrainShellPoint(x + fold, y + fold, z, 0.9f + rng.nextFloat() * 1.25f, rng.nextFloat() < 0.28f))
        }
        // Cerebellum (back-lower lobe)
        for (i in 0 until 180) {
            val u = rng.nextFloat() * (2f * PI.toFloat())
            val v = acos(2f * rng.nextFloat() - 1f)
            val r = 0.24f + rng.nextFloat() * 0.10f
            pts.add(
                BrainShellPoint(
                    sin(v) * cos(u) * r - 0.46f,
                    cos(v) * r * 0.70f + 0.34f,
                    sin(v) * sin(u) * r * 0.92f,
                    0.85f + rng.nextFloat() * 0.95f,
                    false
                )
            )
        }
        // Brainstem
        for (i in 0 until 90) {
            val t = rng.nextFloat()
            val ang = rng.nextFloat() * (2f * PI.toFloat())
            val rad = 0.13f - t * 0.035f
            pts.add(
                BrainShellPoint(
                    -0.15f - t * 0.14f + cos(ang) * rad,
                    0.24f + t * 0.48f,
                    sin(ang) * rad * 0.9f,
                    0.8f + rng.nextFloat() * 0.85f,
                    true
                )
            )
        }
        pts
    }

    val allNodes = remember(memories, notes, tasks, skills) {
        val list = mutableListOf<BrainNeuronNode>()
        fun hashOffset(seed: String, salt: Int): Float {
            val h = (seed.hashCode() xor (salt * 31)) and 0x7FFFFFFF
            return ((h % 1000) / 1000f) - 0.5f
        }
        memories.take(12).forEachIndexed { idx, m ->
            list.add(
                BrainNeuronNode(
                    id = "mem_${m.id}",
                    category = "Memory",
                    label = m.fact,
                    color = Color(0xFFA78BFA),
                    x = -0.32f + hashOffset(m.id, idx + 1) * 0.40f,
                    y = -0.20f + hashOffset(m.fact, idx + 7) * 0.28f,
                    z = 0.22f + hashOffset(m.id, idx + 19) * 0.36f
                )
            )
        }
        notes.take(10).forEachIndexed { idx, n ->
            list.add(
                BrainNeuronNode(
                    id = "note_${n.id}",
                    category = "Notes",
                    label = "${n.title}: ${n.content}".trim(':').trim(),
                    color = Color(0xFFFBBF24),
                    x = 0.30f + hashOffset(n.id, idx + 3) * 0.40f,
                    y = -0.14f + hashOffset(n.title, idx + 11) * 0.28f,
                    z = -0.18f + hashOffset(n.id, idx + 23) * 0.36f
                )
            )
        }
        tasks.take(10).forEachIndexed { idx, t ->
            list.add(
                BrainNeuronNode(
                    id = "task_${t.id}",
                    category = "Tasks",
                    label = t.title,
                    color = Color(0xFF34D399),
                    x = 0.04f + hashOffset(t.id, idx + 5) * 0.38f,
                    y = 0.22f + hashOffset(t.title, idx + 13) * 0.26f,
                    z = 0.16f + hashOffset(t.id, idx + 29) * 0.34f
                )
            )
        }
        skills.take(8).forEachIndexed { idx, s ->
            list.add(
                BrainNeuronNode(
                    id = "skill_${s.id}",
                    category = "Skills",
                    label = "${s.name}: ${s.instruction}",
                    color = Color(0xFFFB7185),
                    x = -0.24f + hashOffset(s.id, idx + 9) * 0.38f,
                    y = 0.14f + hashOffset(s.name, idx + 17) * 0.26f,
                    z = -0.22f + hashOffset(s.id, idx + 31) * 0.34f
                )
            )
        }
        list
    }

    val visibleNodes = remember(allNodes, activeCategory) {
        if (activeCategory == "All") allNodes else allNodes.filter { it.category == activeCategory }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "brain3d")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(22000, easing = LinearEasing), RepeatMode.Restart),
        label = "rot"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = AuraColors.CardWhite,
        border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.32f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Header inside Soft-Color Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "3D Neural Memory Brain",
                        color = AuraColors.InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${allNodes.size} Active Neurons · Drag to rotate",
                        color = AuraColors.InkSecondary,
                        fontSize = 11.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (driveConnected) AuraColors.MintPill else AuraColors.RosePill
                ) {
                    Text(
                        text = if (driveConnected) "Drive Connected" else "Drive Offline",
                        color = if (driveConnected) AuraColors.MintText else AuraColors.RoseText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Deep Holographic 3D Brain Viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0E204B), Color(0xFF060C1E), Color(0xFF02040B))
                        )
                    )
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            rotYOffset += dragAmount.x * 0.008f
                            rotX = (rotX + dragAmount.y * 0.006f).coerceIn(-0.9f, 0.9f)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cx = w * 0.5f
                    val cy = h * 0.47f
                    val scale = min(w, h) * 0.36f * zoom
                    val totalRotY = rotYOffset + animPhase

                    val cosY = cos(totalRotY)
                    val sinY = sin(totalRotY)
                    val cosX = cos(rotX)
                    val sinX = sin(rotX)

                    fun project(px: Float, py: Float, pz: Float): Triple<Float, Float, Float> {
                        val x1 = px * cosY - pz * sinY
                        val z1 = px * sinY + pz * cosY
                        val y2 = py * cosX - z1 * sinX
                        val z2 = py * sinX + z1 * cosX
                        val p = 2.75f / (2.75f - z2)
                        return Triple(cx + x1 * scale * p, cy + y2 * scale * p, z2)
                    }

                    // Concentric Hologram Pedestal Rings
                    val ringY = cy + scale * 0.88f
                    drawOval(
                        color = Color(0xFF38BDF8).copy(alpha = 0.24f),
                        topLeft = Offset(cx - scale * 0.78f, ringY - scale * 0.14f),
                        size = Size(scale * 1.56f, scale * 0.28f),
                        style = Stroke(width = 2.2f)
                    )
                    drawOval(
                        color = Color(0xFF7DD3FC).copy(alpha = 0.38f),
                        topLeft = Offset(cx - scale * 0.48f, ringY - scale * 0.085f),
                        size = Size(scale * 0.96f, scale * 0.17f),
                        style = Stroke(width = 1.6f)
                    )

                    // Volumetric 3D Brain Shell Particles
                    for (i in shellPoints.indices) {
                        val pt = shellPoints[i]
                        val (sx, sy, sz) = project(pt.x, pt.y, pt.z)
                        val alpha = ((sz + 1.15f) * 0.34f).coerceIn(0.08f, 0.78f)
                        val c = if (pt.isIndigo) Color(0xFF818CF8) else Color(0xFF56CCFF)
                        drawCircle(
                            color = c.copy(alpha = alpha),
                            radius = pt.size * (2.6f / (2.6f - sz)).coerceIn(0.7f, 1.5f),
                            center = Offset(sx, sy),
                            blendMode = BlendMode.Screen
                        )
                    }

                    // Project Active Memory Neurons
                    val projected = visibleNodes.map { node ->
                        val (sx, sy, sz) = project(node.x, node.y, node.z)
                        Pair(node, Triple(sx, sy, sz))
                    }

                    // Curved Synaptic Pathways + Traveling Signal Pulses
                    for (i in projected.indices) {
                        for (j in i + 1 until projected.size) {
                            val (na, pa) = projected[i]
                            val (nb, pb) = projected[j]
                            val sameCat = na.category == nb.category
                            if (sameCat || (i < 5 && j == i + 1)) {
                                val mx = (pa.first + pb.first) / 2f
                                val my = (pa.second + pb.second) / 2f - if (sameCat) 20f else 10f
                                val path = Path().apply {
                                    moveTo(pa.first, pa.second)
                                    quadraticTo(mx, my, pb.first, pb.second)
                                }
                                drawPath(
                                    path = path,
                                    color = na.color.copy(alpha = if (sameCat) 0.58f else 0.22f),
                                    style = Stroke(width = if (sameCat) 2.2f else 1.1f, cap = StrokeCap.Round),
                                    blendMode = BlendMode.Screen
                                )
                                val u = (pulsePhase + i * 0.17f + j * 0.11f) % 1f
                                val inv = 1f - u
                                val px = inv * inv * pa.first + 2f * inv * u * mx + u * u * pb.first
                                val py = inv * inv * pa.second + 2f * inv * u * my + u * u * pb.second
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.9f),
                                    radius = 2.4f,
                                    center = Offset(px, py),
                                    blendMode = BlendMode.Screen
                                )
                            }
                        }
                    }

                    // Render Glowing Neuron Cores
                    projected.sortedBy { it.second.third }.forEach { (node, pos) ->
                        val isSel = selectedNode?.id == node.id
                        val r = if (isSel) 9.5f else 6.2f
                        if (isSel) {
                            val ringR = r * (2.2f + sin(pulsePhase * 2f * PI.toFloat()) * 0.35f)
                            drawCircle(
                                color = node.color.copy(alpha = 0.85f),
                                radius = ringR,
                                center = Offset(pos.first, pos.second),
                                style = Stroke(width = 2.4f)
                            )
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, node.color, Color.Transparent),
                                center = Offset(pos.first, pos.second),
                                radius = r * 3.1f
                            ),
                            radius = r * 3.1f,
                            center = Offset(pos.first, pos.second),
                            blendMode = BlendMode.Screen
                        )
                        drawCircle(
                            color = Color.White,
                            radius = r * 0.5f,
                            center = Offset(pos.first, pos.second)
                        )
                    }
                }

                // Zoom / Reset Mini Controls overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("+" to { zoom = (zoom + 0.18f).coerceAtMost(1.8f) },
                        "-" to { zoom = (zoom - 0.18f).coerceAtLeast(0.7f) },
                        "Reset" to { rotYOffset = 0.45f; rotX = 0.14f; zoom = 1.06f }
                    ).forEach { (lbl, act) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF0F172A).copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.35f)),
                            modifier = Modifier.clickable { act() }
                        ) {
                            Text(
                                text = lbl,
                                color = Color(0xFFE0F2FE),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Category Chips (Soft-Color Style)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(categories) { (cat, dotColor) ->
                    val selected = activeCategory == cat
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) AuraColors.LavenderSoft else AuraColors.SoftInputBg,
                        border = BorderStroke(
                            1.dp,
                            if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline
                        ),
                        modifier = Modifier.clickable {
                            activeCategory = cat
                            selectedNode = null
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = cat,
                                color = if (selected) AuraColors.LavenderDeep else AuraColors.InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Active Memory Node Preview + Drive Sync Buttons
            if (visibleNodes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                val preview = selectedNode ?: visibleNodes.first()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AuraColors.CanvasPearl,
                    border = BorderStroke(1.dp, AuraColors.BorderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val nextIdx = (visibleNodes.indexOfFirst { it.id == preview.id } + 1) % visibleNodes.size
                            selectedNode = visibleNodes[nextIdx]
                        }
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "INSPECTOR · ${preview.category.uppercase()} (Tap for next)",
                            color = AuraColors.LavenderDeep,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = preview.label,
                            color = AuraColors.InkPrimary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Quick Drive Sync & Restore Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AuraColors.LavenderDeep,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSyncDrive() }
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Drive Sync",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AuraColors.LavenderSoft,
                    border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onRestoreDrive() }
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Restore Drive",
                            color = AuraColors.LavenderDeep,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
