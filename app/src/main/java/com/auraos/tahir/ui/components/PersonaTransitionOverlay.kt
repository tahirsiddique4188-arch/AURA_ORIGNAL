package com.auraos.tahir.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class AuraSquadPersona(
    val id: String,
    val name: String,
    val role: String,
    val gender: String,
    val dspProfile: String,
    val soulId: String,
    val voiceName: String,
    val orbStyle: String,
    val primaryColor: Color,
    val softColor: Color,
    val entryLine: String
)

object AuraPersonaSquad {
    val ALL_PERSONAS = listOf(
        // 3 Female Personas
        AuraSquadPersona(
            id = "aura_prime",
            name = "AURA PRIME",
            role = "Master Coordinator",
            gender = "Female",
            dspProfile = "female_melodious",
            soulId = "caring_companion",
            voiceName = "Aoede",
            orbStyle = "aurora_glass",
            primaryColor = Color(0xFF4F46E5),
            softColor = Color(0xFFEDEFFE),
            entryLine = "AURA PRIME · NEURAL CORE SYNCED"
        ),
        AuraSquadPersona(
            id = "nova",
            name = "NOVA",
            role = "Speed & Tech Specialist",
            gender = "Female",
            dspProfile = "female_bright",
            soulId = "smart_friend",
            voiceName = "Leda",
            orbStyle = "quantum_wave",
            primaryColor = Color(0xFF0F766E),
            softColor = Color(0xFFCCFBF1),
            entryLine = "NOVA · FAST EXECUTION LINKED"
        ),
        AuraSquadPersona(
            id = "lyra",
            name = "LYRA",
            role = "Warm Companion",
            gender = "Female",
            dspProfile = "female_warm",
            soulId = "life_partner",
            voiceName = "Despina",
            orbStyle = "lotus_bloom",
            primaryColor = Color(0xFFBE123C),
            softColor = Color(0xFFFFE4E6),
            entryLine = "LYRA · EMOTIONAL LINK ACTIVE"
        ),
        // 3 Male Personas
        AuraSquadPersona(
            id = "apex",
            name = "APEX",
            role = "Tactical Executive",
            gender = "Male",
            dspProfile = "male_deep",
            soulId = "loyal_butler",
            voiceName = "Charon",
            orbStyle = "solar_halo",
            primaryColor = Color(0xFFB45309),
            softColor = Color(0xFFFEF3C7),
            entryLine = "APEX · COMMAND LINK SECURED"
        ),
        AuraSquadPersona(
            id = "vex",
            name = "VEX",
            role = "High-Intensity Protector",
            gender = "Male",
            dspProfile = "male_heavy_intense",
            soulId = "bold_symbiote",
            voiceName = "Fenrir",
            orbStyle = "nebula_core",
            primaryColor = Color(0xFF7E22CE),
            softColor = Color(0xFFF3E8FF),
            entryLine = "VEX · HIGH-INTENSITY MODE"
        ),
        AuraSquadPersona(
            id = "shadow",
            name = "SHADOW",
            role = "Stealth Recon Sentinel",
            gender = "Male",
            dspProfile = "male_deep",
            soulId = "stealth_shadow",
            voiceName = "Puck",
            orbStyle = "neural_swarm",
            primaryColor = Color(0xFF047857),
            softColor = Color(0xFFD1FAE5),
            entryLine = "SHADOW · STEALTH RECON ONLINE"
        ),
        AuraSquadPersona(
            id = "ultron",
            name = "ULTRON",
            role = "Heavy Tactical Core",
            gender = "Male",
            dspProfile = "ultron_metallic",
            soulId = "tactical_ultron",
            voiceName = "Orus",
            orbStyle = "pulse_reactor",
            primaryColor = Color(0xFFDC2626),
            softColor = Color(0xFFFEE2E2),
            entryLine = "ULTRON · TACTICAL OVERRIDE ONLINE"
        )
    )

    fun resolveByKeyword(query: String): AuraSquadPersona? {
        val q = query.lowercase().trim()
        return when {
            q.contains("ultron") || q.contains("আলট্রন") || q.contains("আল্ট্রন") -> ALL_PERSONAS[6]
            q.contains("shadow") || q.contains("শ্যাডো") || q.contains("স্যাডো") || q.contains("stealth") -> ALL_PERSONAS[5]
            q.contains("vex") || q.contains("ভেক্স") || q.contains("venom") || q.contains("ভেনম") || q.contains("symbiote") -> ALL_PERSONAS[4]
            q.contains("apex") || q.contains("অ্যাপেক্স") || q.contains("orion") || q.contains("butler") -> ALL_PERSONAS[3]
            q.contains("lyra") || q.contains("লায়রা") || q.contains("লাইরা") || q.contains("maya") || q.contains("মায়া") || q.contains("partner") -> ALL_PERSONAS[2]
            q.contains("nova") || q.contains("নোভা") || q.contains("friday") -> ALL_PERSONAS[1]
            q.contains("aura") || q.contains("অরা") || q.contains("prime") || q.contains("aria") -> ALL_PERSONAS[0]
            else -> null
        }
    }

    fun bySoulId(soulId: String): AuraSquadPersona {
        return ALL_PERSONAS.firstOrNull { it.soulId == soulId } ?: ALL_PERSONAS[0]
    }
}

data class PersonaTransitionEvent(
    val persona: AuraSquadPersona,
    val timestampMs: Long = System.currentTimeMillis()
)

@Composable
fun PersonaTransitionOverlay(
    event: PersonaTransitionEvent?,
    onFinished: () -> Unit
) {
    LaunchedEffect(event?.timestampMs) {
        if (event != null) {
            delay(1750L)
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = event != null,
        enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.94f, animationSpec = tween(320, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(380))
    ) {
        val persona = event?.persona ?: return@AnimatedVisibility
        val infinite = rememberInfiniteTransition(label = "persona_entry")
        val sweep by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "sweep"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            persona.softColor,
                            Color(0xFFF7F9FC),
                            persona.primaryColor.copy(alpha = 0.16f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val baseR = size.minDimension * 0.30f

                for (ring in 1..3) {
                    val r = baseR * (0.72f + ring * 0.26f)
                    drawCircle(
                        color = persona.primaryColor.copy(alpha = (0.32f / ring)),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = (4f - ring).coerceAtLeast(1.5f))
                    )
                }

                // Orbiting luminous energy nodes
                for (i in 0 until 8) {
                    val rad = Math.toRadians((sweep + i * 45f).toDouble())
                    val ox = cx + cos(rad).toFloat() * baseR * 1.15f
                    val oy = cy + sin(rad).toFloat() * baseR * 1.15f
                    drawCircle(
                        color = persona.primaryColor.copy(alpha = 0.55f),
                        radius = 7f,
                        center = Offset(ox, oy)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(28.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = persona.primaryColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = persona.role.uppercase(),
                        color = persona.primaryColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = persona.name,
                    color = Color(0xFF0F172A),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = persona.entryLine,
                    color = persona.primaryColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}
