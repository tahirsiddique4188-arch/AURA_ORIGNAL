package com.auraos.tahir.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class PersonaSoftPalette(
    val canvasPearl: Color,
    val canvasMist: Color,
    val accentCore: Color,
    val accentSoft: Color,
    val accentDeep: Color,
    val secondaryGlow: Color
)

object AuraColors {
    var CanvasPearl by mutableStateOf(Color(0xFFF7F9FC))
    var CanvasMist by mutableStateOf(Color(0xFFEEF3FB))
    val CardWhite = Color(0xFFFFFFFF)
    val SoftInputBg = Color(0xFFF1F5F9)
    val BorderHairline = Color(0xFFE2E8F0)

    var LavenderCore by mutableStateOf(Color(0xFF8B8CF8))
    var LavenderSoft by mutableStateOf(Color(0xFFEDEFFE))
    var LavenderDeep by mutableStateOf(Color(0xFF5B5CE6))
    var SkyMist by mutableStateOf(Color(0xFF7DD3FC))
    val SkySoft = Color(0xFFE0F2FE)

    val MintText = Color(0xFF0F766E)
    val MintPill = Color(0xFFD1FAE5)
    val MintDot = Color(0xFF10B981)

    val AmberText = Color(0xFFB45309)
    val AmberPill = Color(0xFFFEF3C7)

    val RoseText = Color(0xFFBE123C)
    val RosePill = Color(0xFFFFE4E6)

    val InkPrimary = Color(0xFF0F172A)
    val InkSecondary = Color(0xFF64748B)
    val InkMuted = Color(0xFF94A3B8)

    fun paletteForSoul(soulId: String): PersonaSoftPalette = when (soulId) {
        // NOVA — Soft Mint Teal on Crisp Pearl
        "smart_friend" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF7FAFC),
            canvasMist = Color(0xFFF0F9F7),
            accentCore = Color(0xFF14B8A6),
            accentSoft = Color(0xFFCCFBF1),
            accentDeep = Color(0xFF0F766E),
            secondaryGlow = Color(0xFF5EEAD4)
        )
        // APEX — Refined Warm Indigo-Gold on Crisp Pearl (zero muddy yellow)
        "loyal_butler" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF8FAFC),
            canvasMist = Color(0xFFF4F6FA),
            accentCore = Color(0xFFD97706),
            accentSoft = Color(0xFFFEF3C7),
            accentDeep = Color(0xFFB45309),
            secondaryGlow = Color(0xFF93C5FD)
        )
        // VEX — Soft Amethyst Violet on Crisp Pearl
        "bold_symbiote" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF8F8FC),
            canvasMist = Color(0xFFF3F0FA),
            accentCore = Color(0xFF9333EA),
            accentSoft = Color(0xFFF3E8FF),
            accentDeep = Color(0xFF7E22CE),
            secondaryGlow = Color(0xFFC084FC)
        )
        // SHADOW — Stealth Emerald-Slate on Crisp Pearl
        "stealth_shadow" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF6FAF8),
            canvasMist = Color(0xFFEDF5F2),
            accentCore = Color(0xFF059669),
            accentSoft = Color(0xFFD1FAE5),
            accentDeep = Color(0xFF047857),
            secondaryGlow = Color(0xFF34D399)
        )
        // ULTRON — Crimson-Steel Accent on Crisp Pearl
        "tactical_ultron" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF9F9FB),
            canvasMist = Color(0xFFF5F1F3),
            accentCore = Color(0xFFDC2626),
            accentSoft = Color(0xFFFEE2E2),
            accentDeep = Color(0xFFB91C1C),
            secondaryGlow = Color(0xFF94A3B8)
        )
        // LYRA — Soft Rose Pearl on Crisp Alabaster
        "life_partner" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFFDF9FA),
            canvasMist = Color(0xFFF9F1F4),
            accentCore = Color(0xFFE11D48),
            accentSoft = Color(0xFFFFE4E6),
            accentDeep = Color(0xFFBE123C),
            secondaryGlow = Color(0xFFFDA4AF)
        )
        // AURA PRIME (Default) — Luxury Soft Pearl & Ice-Lavender
        else -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF8FAFC),
            canvasMist = Color(0xFFF1F5F9),
            accentCore = Color(0xFF6366F1),
            accentSoft = Color(0xFFEDEFFE),
            accentDeep = Color(0xFF4F46E5),
            secondaryGlow = Color(0xFF7DD3FC)
        )
    }
}

@Composable
fun AuraOSTheme(
    activeSoulId: String = "caring_companion",
    content: @Composable () -> Unit
) {
    val target = AuraColors.paletteForSoul(activeSoulId)
    val animCanvas by animateColorAsState(target.canvasPearl, tween(450), label = "canvas")
    val animMist by animateColorAsState(target.canvasMist, tween(450), label = "mist")
    val animCore by animateColorAsState(target.accentCore, tween(450), label = "core")
    val animSoft by animateColorAsState(target.accentSoft, tween(450), label = "soft")
    val animDeep by animateColorAsState(target.accentDeep, tween(450), label = "deep")
    val animSky by animateColorAsState(target.secondaryGlow, tween(450), label = "sky")

    AuraColors.CanvasPearl = animCanvas
    AuraColors.CanvasMist = animMist
    AuraColors.LavenderCore = animCore
    AuraColors.LavenderSoft = animSoft
    AuraColors.LavenderDeep = animDeep
    AuraColors.SkyMist = animSky

    val dynamicScheme = lightColorScheme(
        primary = animDeep,
        onPrimary = Color.White,
        secondary = animSky,
        onSecondary = AuraColors.InkPrimary,
        background = animCanvas,
        onBackground = AuraColors.InkPrimary,
        surface = AuraColors.CardWhite,
        onSurface = AuraColors.InkPrimary,
        surfaceVariant = AuraColors.SoftInputBg,
        onSurfaceVariant = AuraColors.InkSecondary,
        error = AuraColors.RoseText
    )

    MaterialTheme(
        colorScheme = dynamicScheme,
        content = content
    )
}
