package com.auraos.tahir.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class AuraSquadPersona(
    val id: String,
    val name: String,
    val role: String,
    val gender: String,
    val dspProfile: String,
    val soulId: String,
    val voiceName: String,
    val primaryColor: Color,
    val softColor: Color,
    val entryLine: String,
    val isTactical3DHud: Boolean = false
)

/**
 * AURA OS v18.3.0 — 7-Agent Living Squad (3 Tactical 3D GPU HUDs + 4 Live2D Interactive Avatars):
 * - ULTRON (Male   · Crimson Obsidian 3D GPU HUD · Dangerous Tactical Core · Orus)
 * - JARVIS (Male   · Sapphire Arc-Gold 3D GPU HUD · High-Tech Architect   · Charon)
 * - ARGUS  (Male   · Emerald Carbon 3D GPU HUD   · Dangerous Sentinel     · Fenrir)
 * - MAYRA  (Female · Live2D Villhaze Model       · Fiery Angry + GF Mode  · Kore)
 * - MAYA   (Female · Live2D March 7th Model      · Lead Life Partner      · Aoede)
 * - LYRA   (Female · Live2D Mao Model            · Warm Caring Soul       · Despina)
 * - NOVA   (Male   · Live2D Asuka Model          · Chill Tech Best Friend · Achird)
 */
object AuraPersonaSquad {
    val ALL_PERSONAS = listOf(
        AuraSquadPersona(
            id = "ultron",
            name = "ULTRON",
            role = "Tactical Dark Core",
            gender = "Male",
            dspProfile = "ultron_metallic",
            soulId = "tactical_ultron",
            voiceName = "Orus",
            primaryColor = Color(0xFFFF1E38),
            softColor = Color(0xFFFFE4E6),
            entryLine = "ULTRON · TACTICAL CORE ONLINE",
            isTactical3DHud = true
        ),
        AuraSquadPersona(
            id = "jarvis",
            name = "JARVIS",
            role = "High-Tech Architect",
            gender = "Male",
            dspProfile = "jarvis_hologram",
            soulId = "tactical_jarvis",
            voiceName = "Charon",
            primaryColor = Color(0xFF0EA5E9),
            softColor = Color(0xFFE0F2FE),
            entryLine = "JARVIS · MARK IX ONLINE",
            isTactical3DHud = true
        ),
        AuraSquadPersona(
            id = "argus",
            name = "ARGUS",
            role = "Dangerous Sentinel",
            gender = "Male",
            dspProfile = "argus_sentinel",
            soulId = "tactical_argus",
            voiceName = "Fenrir",
            primaryColor = Color(0xFF10B981),
            softColor = Color(0xFFD1FAE5),
            entryLine = "ARGUS · SENTINEL LOCKED",
            isTactical3DHud = true
        ),
        AuraSquadPersona(
            id = "mayra",
            name = "MAYRA",
            role = "Fiery GF Core",
            gender = "Female",
            dspProfile = "mayra_silky",
            soulId = "mayra_gf",
            voiceName = "Kore",
            primaryColor = Color(0xFFA855F7),
            softColor = Color(0xFFF3E8FF),
            entryLine = "MAYRA · LIVE2D ONLINE",
            isTactical3DHud = false
        ),
        AuraSquadPersona(
            id = "maya",
            name = "MAYA",
            role = "Lead Companion",
            gender = "Female",
            dspProfile = "female_melodious",
            soulId = "life_partner",
            voiceName = "Aoede",
            primaryColor = Color(0xFFE11D48),
            softColor = Color(0xFFFFE4E6),
            entryLine = "MAYA · ONLINE",
            isTactical3DHud = false
        ),
        AuraSquadPersona(
            id = "lyra",
            name = "LYRA",
            role = "Warm Companion",
            gender = "Female",
            dspProfile = "female_warm",
            soulId = "caring_companion",
            voiceName = "Leda",
            primaryColor = Color(0xFF0D9488),
            softColor = Color(0xFFCCFBF1),
            entryLine = "LYRA · ONLINE",
            isTactical3DHud = false
        ),
        AuraSquadPersona(
            id = "nova",
            name = "NOVA",
            role = "Speed & Tech",
            gender = "Male",
            dspProfile = "male_bright",
            soulId = "smart_friend",
            voiceName = "Puck",
            primaryColor = Color(0xFF2563EB),
            softColor = Color(0xFFDBEAFE),
            entryLine = "NOVA · ONLINE",
            isTactical3DHud = false
        )
    )

    fun resolveByKeyword(query: String): AuraSquadPersona? {
        val q = query.lowercase().trim()
        if (q.isBlank()) return null
        return when {
            // Check MAYRA before MAYA so "mayra" / "মায়রা" never matches "maya"
            q.contains("mayra") || q.contains("maira") || q.contains("myra") ||
                q.contains("মায়রা") || q.contains("মায়রা") || q.contains("মাইরা") ||
                q.contains("villhaze") || q.contains("kore") -> byId("mayra")
            q.contains("jarvis") || q.contains("জারভিস") || q.contains("জার্ভিস") ||
                q.contains("charon") -> byId("jarvis")
            q.contains("argus") || q.contains("aurgas") || q.contains("argas") ||
                q.contains("আরগাস") || q.contains("আর্গাস") || q.contains("fenrir") -> byId("argus")
            q.contains("ultron") || q.contains("আলট্রন") || q.contains("আল্ট্রন") ||
                q.contains("orus") -> byId("ultron")
            q.contains("nova") || q.contains("নোভা") || q.contains("achird") -> byId("nova")
            q.contains("lyra") || q.contains("লায়রা") || q.contains("লাইরা") ||
                q.contains("লাযরা") || q.contains("despina") -> byId("lyra")
            q.contains("maya") || q.contains("মায়া") || q.contains("মায়া") ||
                q.contains("aoede") -> byId("maya")
            else -> null
        }
    }

    fun byId(id: String): AuraSquadPersona {
        return ALL_PERSONAS.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ALL_PERSONAS[0]
    }

    fun bySoulId(soulId: String): AuraSquadPersona {
        return ALL_PERSONAS.firstOrNull { it.soulId == soulId } ?: ALL_PERSONAS[0]
    }
}

data class PersonaTransitionEvent(
    val persona: AuraSquadPersona,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * AURA OS v18.3.0 — Cinematic 820ms Portal Arrival Animation:
 * Smooth glass/obsidian energy veil, dual counter-rotating orbital rings, expanding pulse ring,
 * and crisp persona emblem + role reveal — zero harsh blinding flash.
 */
@Composable
fun PersonaTransitionOverlay(
    event: PersonaTransitionEvent?,
    onFinished: () -> Unit
) {
    val persona = event?.persona ?: return
    val veilAlpha = remember(event.timestampMs) { Animatable(0f) }
    val ringProgress = remember(event.timestampMs) { Animatable(0f) }
    val spinAngle = remember(event.timestampMs) { Animatable(0f) }
    val badgeAlpha = remember(event.timestampMs) { Animatable(0f) }
    val badgeScale = remember(event.timestampMs) { Animatable(0.82f) }

    LaunchedEffect(event.timestampMs) {
        val ringJob = launch {
            ringProgress.animateTo(1f, tween(durationMillis = 760, easing = LinearOutSlowInEasing))
        }
        val spinJob = launch {
            spinAngle.animateTo(220f, tween(durationMillis = 800, easing = LinearEasing))
        }
        val badgeJob = launch {
            launch { badgeScale.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing)) }
            badgeAlpha.animateTo(1f, tween(durationMillis = 160))
            delay(360L)
            badgeAlpha.animateTo(0f, tween(durationMillis = 280, easing = LinearOutSlowInEasing))
        }
        // Smooth cinematic veil rise -> hold -> dissolve into the newly arrived persona
        veilAlpha.animateTo(0.88f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
        delay(240L)
        veilAlpha.animateTo(0f, tween(durationMillis = 420, easing = LinearOutSlowInEasing))
        ringJob.join()
        spinJob.join()
        badgeJob.join()
        onFinished()
    }

    val isDarkCore = persona.isTactical3DHud
    val backdropCenter = if (isDarkCore) Color(0xFF0A0D14) else Color(0xFFFDFBFF)
    val backdropMid = if (isDarkCore) persona.primaryColor.copy(alpha = 0.24f) else persona.softColor.copy(alpha = 0.94f)
    val backdropEdge = if (isDarkCore) Color(0xFF05070B) else persona.primaryColor.copy(alpha = 0.34f)
    val titleColor = if (isDarkCore) Color.White else Color(0xFF0F172A)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Cinematic radial energy backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = veilAlpha.value }
                .background(
                    Brush.radialGradient(
                        colors = listOf(backdropCenter, backdropMid, backdropEdge)
                    )
                )
        )

        // Dual counter-rotating orbital arcs + expanding portal shockwave
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = ringProgress.value
            val rot = spinAngle.value
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = size.minDimension * 0.28f
            val expandR = size.maxDimension * 0.65f * p
            val ringAlpha = (1f - p).coerceIn(0f, 1f)

            // Expanding shockwave
            drawCircle(
                color = persona.primaryColor.copy(alpha = ringAlpha * 0.72f),
                radius = expandR,
                center = Offset(cx, cy),
                style = Stroke(width = (10f * (1f - p * 0.65f)).coerceAtLeast(2f))
            )

            // Outer rotating orbital arc
            val outerR = baseR * (0.92f + 0.35f * p)
            drawArc(
                color = persona.primaryColor.copy(alpha = badgeAlpha.value * 0.85f),
                startAngle = rot,
                sweepAngle = 115f,
                useCenter = false,
                topLeft = Offset(cx - outerR, cy - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(width = 7f, cap = StrokeCap.Round)
            )
            drawArc(
                color = persona.primaryColor.copy(alpha = badgeAlpha.value * 0.55f),
                startAngle = rot + 180f,
                sweepAngle = 115f,
                useCenter = false,
                topLeft = Offset(cx - outerR, cy - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(width = 7f, cap = StrokeCap.Round)
            )

            // Inner counter-rotating precision arc
            val innerR = baseR * 0.76f
            drawArc(
                color = (if (isDarkCore) Color.White else persona.primaryColor).copy(alpha = badgeAlpha.value * 0.78f),
                startAngle = -rot * 1.4f,
                sweepAngle = 95f,
                useCenter = false,
                topLeft = Offset(cx - innerR, cy - innerR),
                size = Size(innerR * 2f, innerR * 2f),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )
            drawArc(
                color = (if (isDarkCore) Color.White else persona.primaryColor).copy(alpha = badgeAlpha.value * 0.45f),
                startAngle = -rot * 1.4f + 180f,
                sweepAngle = 95f,
                useCenter = false,
                topLeft = Offset(cx - innerR, cy - innerR),
                size = Size(innerR * 2f, innerR * 2f),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )
        }

        // Crisp persona callout card
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(28.dp)
                .graphicsLayer {
                    alpha = badgeAlpha.value
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                }
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = persona.primaryColor.copy(alpha = if (isDarkCore) 0.22f else 0.14f),
                border = BorderStroke(1.2.dp, persona.primaryColor.copy(alpha = 0.65f))
            ) {
                Text(
                    text = persona.entryLine,
                    color = if (isDarkCore) Color.White else persona.primaryColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.6.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = persona.name,
                color = titleColor,
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = persona.role.uppercase(),
                color = persona.primaryColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.2.sp
            )
        }
    }
}
