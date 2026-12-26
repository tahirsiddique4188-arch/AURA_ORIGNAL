package com.auraos.tahir.ui.components

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.auraos.tahir.R
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.ui.theme.AuraColors
import java.util.Locale

/**
 * AURA OS v17.0.0 — 100% Native Dual-Avatar Stage (Zero WebView / Zero HTML / Zero JS)
 * - Female Team (AURA / LYRA): Native OpenGL ES 2.0 Live2D (CubismSdkForJava + Live2DCubismCore.aar)
 * - Male Team (NOVA / ULTRON): Native 60fps Jetpack Compose Animated Avatar
 */
@Composable
fun AuraLiveAvatarCanvas(
    persona: AuraSquadPersona,
    moodId: String,
    connectionState: LiveConnectionState,
    inputEnergy: Float,
    outputEnergy: Float,
    isMuted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    latestAiText: String = "",
    onAvatarGesture: (String) -> Unit = {},
    forceLive2D: Boolean = false
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnGesture by rememberUpdatedState(onAvatarGesture)
    val modelLoaded by NativeLive2DController.isModelLoaded
    val loadError by NativeLive2DController.loadError

    val isMalePersona = persona.isTactical3DHud && !forceLive2D
    val isSpeaking = connectionState == LiveConnectionState.LIVE_SPEAKING
    val isListening = connectionState == LiveConnectionState.LIVE_LISTENING && !isMuted
    val isThinking = connectionState == LiveConnectionState.LIVE_THINKING
    val aiActive = isSpeaking || isListening || isThinking

    val motionScale = 0.95f

    val effectiveMood = remember(moodId, latestAiText, isThinking) {
        val txt = latestAiText.lowercase(Locale.ROOT)
        when {
            isThinking -> "thinking"
            txt.contains("angry") || txt.contains("rag") || txt.contains("mejaj") ||
                txt.contains("রাগ") || txt.contains("মেজাজ") || txt.contains("বিরক্ত") || txt.contains("চুপ") || txt.contains("ধূর") || txt.contains("বকা") -> "angry"
            txt.contains("spicy") || txt.contains("jhal") || txt.contains("ঝাল") -> "spicy"
            txt.contains("obhiman") || txt.contains("sad") || txt.contains("cry") || txt.contains("sorry") || txt.contains("hurt") ||
                txt.contains("অভিমান") || txt.contains("কান্না") || txt.contains("কাঁদ") || txt.contains("দুঃখ") || txt.contains("কষ্ট") || txt.contains("মন খারাপ") || txt.contains("কথা বলব না") -> "sad"
            txt.contains("shy") || txt.contains("লজ্জা") || txt.contains("পাগল") -> "shy"
            txt.contains("love") || txt.contains("miss") || txt.contains("dear") || txt.contains("blush") || txt.contains("caring") ||
                txt.contains("ভালোবাস") || txt.contains("পাশে আছি") || txt.contains("খেয়েছ") || txt.contains("ঘুমাও") || txt.contains("খেয়াল") || txt.contains("মিস") -> "romantic"
            txt.contains("wow") || txt.contains("amazing") || txt.contains("awesome") || txt.contains("দারুণ") || txt.contains("অসাধারণ") || txt.contains("বাহ") -> "starry"
            txt.contains("haha") || txt.contains("glad") || txt.contains("happy") || txt.contains("খুশি") || txt.contains("হাসি") || txt.contains("মজা") -> "happy"
            moodId == "obhiman" || moodId == "sad_cry" -> "sad"
            moodId == "spicy" -> "spicy"
            moodId == "angry" -> "angry"
            moodId == "caring" || moodId == "affectionate_partner" || moodId == "romantic" -> "romantic"
            moodId == "playful" || moodId == "cheerful" || moodId == "friendly" -> "happy"
            else -> moodId
        }
    }

    val accentGlow = when (persona.id) {
        "mayra" -> Color(0xFFA855F7)
        "lyra" -> Color(0xFF0D9488)
        "maya" -> Color(0xFFE11D48)
        "nova" -> Color(0xFF2563EB)
        "jarvis" -> Color(0xFF0EA5E9)
        "argus" -> Color(0xFF10B981)
        else -> Color(0xFFFF1E38)
    }

    val moodAuraColor = when (effectiveMood) {
        "angry" -> Color(0xFFEF4444)
        "spicy" -> Color(0xFFF97316)
        "sad" -> Color(0xFF6366F1)
        "romantic", "shy" -> Color(0xFFEC4899)
        "starry", "happy" -> Color(0xFF10B981)
        else -> accentGlow
    }

    LaunchedEffect(isMalePersona, persona.id) {
        NativeLive2DController.setPaused(isMalePersona)
        if (!isMalePersona) {
            NativeLive2DController.setModelKey(
                when (persona.id) {
                    "mayra" -> "mayra"
                    "lyra" -> "mao"
                    "nova" -> "asuka"
                    else -> "march7th"
                }
            )
        }
    }

    LaunchedEffect(currentOnClick, currentOnGesture) {
        NativeLive2DController.updateHandlers(
            onTap = { currentOnClick() },
            onGesture = { currentOnGesture(it) }
        )
    }

    var lastPushMs by remember { mutableLongStateOf(0L) }
    var lastDiscreteKey by remember { mutableStateOf("") }

    LaunchedEffect(isMalePersona, aiActive, isSpeaking, outputEnergy, effectiveMood, motionScale) {
        if (isMalePersona) return@LaunchedEffect
        val discreteKey = "$aiActive|$isSpeaking|$effectiveMood|$motionScale"
        val now = SystemClock.uptimeMillis()
        val discreteChanged = discreteKey != lastDiscreteKey
        if (!discreteChanged && (now - lastPushMs) < 50L) {
            return@LaunchedEffect
        }
        lastDiscreteKey = discreteKey
        lastPushMs = now
        val clampedEnergy = if (isSpeaking) outputEnergy.coerceIn(0.16f, 1f) else 0f
        NativeLive2DController.setState(aiActive, isSpeaking, clampedEnergy, effectiveMood, motionScale)
    }

    // Borderless full-screen floating stage (matches NativeLive2D clear color #F9FAFD seamlessly)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        if (persona.id == "jarvis" || persona.id == "argus" || persona.id == "ultron") {
            AuraWebGlCoreView(
                personaId = persona.id,
                isSpeaking = isSpeaking,
                isListening = isListening,
                isThinking = isThinking,
                outputEnergy = outputEnergy,
                inputEnergy = inputEnergy,
                onTap = { currentOnClick() },
                onDoubleTap = { currentOnGesture("poke_tickle") },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            if (loadError != null && !modelLoaded) {
                // Programmatic glowing orb fallback (static avatar drawables removed)
                AuraVoiceOrbCanvas(
                    orbStyle = "sphere",
                    connectionState = connectionState,
                    inputEnergy = inputEnergy,
                    outputEnergy = outputEnergy,
                    isMuted = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { currentOnClick() },
                                onDoubleTap = { currentOnGesture("poke_tickle") }
                            )
                        }
                )
            } else {
                var glViewRef by remember { mutableStateOf<NativeLive2DGLSurfaceView?>(null) }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        NativeLive2DGLSurfaceView(ctx).also { view ->
                            glViewRef = view
                            NativeLive2DController.attachGlView(view)
                        }
                    }
                )
                DisposableEffect(Unit) {
                    onDispose {
                        glViewRef?.let { v ->
                            v.onPause()
                            NativeLive2DController.detachGlView(v)
                        }
                    }
                }
                if (!modelLoaded) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, moodAuraColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Loading ${persona.name}...",
                                color = AuraColors.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = if (isMalePersona) {
                            listOf(Color.Transparent, Color(0x99060910), Color(0xE6060910))
                        } else {
                            listOf(Color.Transparent, Color(0xB8F9FAFD), Color(0xF2F9FAFD))
                        }
                    )
                )
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (latestAiText.isNotBlank() && aiActive) {
                Text(
                    text = latestAiText,
                    color = AuraColors.InkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, moodAuraColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isSpeaking -> moodAuraColor
                                    isListening -> AuraColors.MintDot
                                    isThinking -> AuraColors.AmberText
                                    else -> Color(0xFF94A3B8)
                                }
                            )
                    )
                    Text(
                        text = when {
                            isSpeaking -> "${persona.name} is speaking"
                            isListening -> "${persona.name} is listening"
                            isThinking -> "${persona.name} is thinking"
                            else -> "${persona.name} · Standby (Tap to wake)"
                        },
                        color = AuraColors.InkPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                }
            }
        }
    }
}

