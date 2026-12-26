package com.auraos.tahir.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class PersonaSoftPalette(
    val canvasPearl: Color,
    val canvasMist: Color,
    val accentCore: Color,
    val accentSoft: Color,
    val accentDeep: Color,
    val secondaryGlow: Color
)

object AuraColors {
    val SkyText = Color(0xFF0284C7)
    var CanvasPearl by mutableStateOf(Color(0xFFF6F4FF))
    var CanvasMist by mutableStateOf(Color(0xFFEEF6FF))
    val CardWhite = Color(0xFFFFFFFF)
    val SoftInputBg = Color(0xFFF3F4F9)
    val BorderHairline = Color(0xFFE5E9F2)

    // Colourful Claymorphism Pastel Card Surfaces
    val ClayLavender = Color(0xFFF2EEFF)
    val ClaySky = Color(0xFFE8F4FF)
    val ClayMint = Color(0xFFE6FAF3)
    val ClayCoral = Color(0xFFFFEEF2)
    val ClayAmber = Color(0xFFFFF5E4)
    val ClayPeach = Color(0xFFFFEFE7)

    var LavenderCore by mutableStateOf(Color(0xFF8B8CF8))
    var LavenderSoft by mutableStateOf(Color(0xFFEDEFFE))
    var LavenderDeep by mutableStateOf(Color(0xFF5B5CE6))
    var SkyMist by mutableStateOf(Color(0xFF38BDF8))
    val SkySoft = Color(0xFFE0F2FE)

    val MintText = Color(0xFF0F766E)
    val MintPill = Color(0xFFD1FAE5)
    val MintDot = Color(0xFF10B981)

    val AmberText = Color(0xFFB45309)
    val AmberPill = Color(0xFFFEF3C7)

    val RoseText = Color(0xFFBE123C)
    val RosePill = Color(0xFFFFE4E6)

    val InkPrimary = Color(0xFF1E293B)
    val InkSecondary = Color(0xFF526075)
    val InkMuted = Color(0xFF8A98AD)

    fun paletteForSoul(soulId: String): PersonaSoftPalette = when (soulId) {
        // NOVA (Male) — Electric Sky-Blue Clay on Soft Pearl
        "smart_friend" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF4F8FF),
            canvasMist = Color(0xFFE8F2FF),
            accentCore = Color(0xFF3B82F6),
            accentSoft = Color(0xFFDBEAFE),
            accentDeep = Color(0xFF2563EB),
            secondaryGlow = Color(0xFF38BDF8)
        )
        // ULTRON (Male) — Warm Tactical Amber-Orange Clay on Soft Pearl
        "tactical_ultron" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFFFF8F3),
            canvasMist = Color(0xFFFFEFE4),
            accentCore = Color(0xFFF97316),
            accentSoft = Color(0xFFFFEDD5),
            accentDeep = Color(0xFFEA580C),
            secondaryGlow = Color(0xFFFBBF24)
        )
        // JARVIS (Male) — High-Tech Sapphire Blue & Arc-Gold
        "tactical_jarvis" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF0F9FF),
            canvasMist = Color(0xFFE0F2FE),
            accentCore = Color(0xFF0EA5E9),
            accentSoft = Color(0xFFBAE6FD),
            accentDeep = Color(0xFF0284C7),
            secondaryGlow = Color(0xFFF59E0B)
        )
        // ARGUS (Male) — Cyber Emerald Tactical Sentinel
        "tactical_argus" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFECFDF5),
            canvasMist = Color(0xFFD1FAE5),
            accentCore = Color(0xFF10B981),
            accentSoft = Color(0xFFA7F3D0),
            accentDeep = Color(0xFF059669),
            secondaryGlow = Color(0xFF84CC16)
        )
        // MAYRA (Female) — Pastel Lavender & Rose-Gold GF Mode
        "mayra_gf" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFFAF5FF),
            canvasMist = Color(0xFFF3E8FF),
            accentCore = Color(0xFFA855F7),
            accentSoft = Color(0xFFE9D5FF),
            accentDeep = Color(0xFF7E22CE),
            secondaryGlow = Color(0xFFF472B6)
        )
        // LYRA (Female) — Fresh Mint-Teal Clay on Soft Pearl
        "life_partner" -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF3FCF9),
            canvasMist = Color(0xFFE6F8F2),
            accentCore = Color(0xFF14B8A6),
            accentSoft = Color(0xFFCCFBF1),
            accentDeep = Color(0xFF0D9488),
            secondaryGlow = Color(0xFF5EEAD4)
        )
        // AURA (Default Female) — Plush Coral-Lavender Clay on Soft Pearl
        else -> PersonaSoftPalette(
            canvasPearl = Color(0xFFF8F4FF),
            canvasMist = Color(0xFFFFF1F5),
            accentCore = Color(0xFF8B5CF6),
            accentSoft = Color(0xFFEDE9FE),
            accentDeep = Color(0xFF6D28D9),
            secondaryGlow = Color(0xFFF472B6)
        )
    }
}

/**
 * Reusable Plush Colourful Claymorphism Card Container.
 * Gives every section and sub-panel soft 3D depth, pastel fill, white top highlight border,
 * and tinted ambient drop shadow.
 */
@Composable
fun ClayCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AuraColors.CardWhite,
    shadowTint: Color = AuraColors.LavenderDeep,
    cornerRadius: Dp = 26.dp,
    elevation: Dp = 10.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = shadowTint.copy(alpha = 0.22f),
                spotColor = shadowTint.copy(alpha = 0.26f)
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.92f))
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun AuraOSTheme(
    activeSoulId: String = "caring_companion",
    content: @Composable () -> Unit
) {
    val target = AuraColors.paletteForSoul(activeSoulId)
    val animCanvas by animateColorAsState(target.canvasPearl, tween(420), label = "canvas")
    val animMist by animateColorAsState(target.canvasMist, tween(420), label = "mist")
    val animCore by animateColorAsState(target.accentCore, tween(420), label = "core")
    val animSoft by animateColorAsState(target.accentSoft, tween(420), label = "soft")
    val animDeep by animateColorAsState(target.accentDeep, tween(420), label = "deep")
    val animSky by animateColorAsState(target.secondaryGlow, tween(420), label = "sky")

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
