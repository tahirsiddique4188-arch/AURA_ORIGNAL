package com.auraos.tahir.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.AuraLiveForegroundService
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.swarm.SwarmTaskStatus
import com.auraos.tahir.system.AuraHaptics
import com.auraos.tahir.system.AuraPhysicalGesture
import com.auraos.tahir.system.AuraPhysicalMotionEngine
import com.auraos.tahir.system.AuraTiltVector
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.ActiveReactionEvent
import com.auraos.tahir.ui.components.AuraLiveAvatarCanvas
import com.auraos.tahir.ui.components.NativeLive2DController
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraReactionOverlay
import com.auraos.tahir.ui.components.TacticalGpu3DHud
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.sqrt

/**
 * Ultra-Clean Colourful Claymorphism Front Home Screen (AURA OS v16.2):
 * - Top bar ONLY: AURA OS + Status Pill (left) & Plush 3D Clay Settings button (right).
 * - Center Stage ONLY: 3D Orb or 2D Live2D Avatar with Eilik-Style Physical Sensor Reactions,
 *   Gravity Tilt Parallax, Android 11+ Tactile Haptics & Vector Particle Overlay.
 */
@Composable
fun HomeScreen(
    viewModel: AuraViewModel,
    onOpenSettings: () -> Unit,
    onRequestMicPermission: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val inputAmp by viewModel.inputAmplitude.collectAsState()
    val outputAmp by viewModel.outputAmplitude.collectAsState()
    val isMuted by viewModel.isMuted.collectAsState()
    val swarmTasks by viewModel.swarmTasks.collectAsState()
    val transcript by viewModel.transcript.collectAsState()

    val activeSwarm = swarmTasks.any {
        it.status == SwarmTaskStatus.EXECUTING || it.status == SwarmTaskStatus.PLANNING
    }

    val activeSquadPersona = AuraPersonaSquad.bySoulId(settings.soulId)
    val isOrbMode = settings.avatarVisualMode.equals("orb", ignoreCase = true) ||
        settings.avatarVisualMode.equals("3d", ignoreCase = true)
    val isTacticalHud = false
    val latestIsTacticalHud by rememberUpdatedState(isTacticalHud || isOrbMode)

    // Pre-warm Live2D model bytes off the main thread for instant zero-lag avatar loading
    LaunchedEffect(Unit) {
        NativeLive2DController.prewarmModelAsync(context, "mayra")
        NativeLive2DController.prewarmModelAsync(context, "march7th")
        NativeLive2DController.prewarmModelAsync(context, "mao")
    }

    // Physical reaction state (Eilik-style sensors + touch gestures)
    var activeReaction by remember { mutableStateOf<ActiveReactionEvent?>(null) }
    var tiltVector by remember { mutableStateOf(AuraTiltVector()) }
    var lastVoiceCueMs by remember { mutableLongStateOf(0L) }
    val emotionBurst by AuraRuntimeHub.emotionBurstEvent.collectAsState()

    LaunchedEffect(emotionBurst?.second) {
        val burst = emotionBurst ?: return@LaunchedEffect
        val mapped = AuraPhysicalGesture.values().firstOrNull { it.id == burst.first }
            ?: AuraPhysicalGesture.ANGRY_FLAME
        activeReaction = ActiveReactionEvent(gesture = mapped, id = burst.second)
        AuraHaptics.play(context, mapped)
        if (!latestIsTacticalHud) {
            NativeLive2DController.triggerGesture(mapped.id)
        }
    }

    val latestConnState by rememberUpdatedState(connectionState)

    val triggerPhysicalReaction: (AuraPhysicalGesture) -> Unit = remember(context) {
        { gesture ->
            val now = SystemClock.uptimeMillis()
            activeReaction = ActiveReactionEvent(gesture = gesture, id = now)
            AuraHaptics.play(context, gesture)

            if (!latestIsTacticalHud) {
                NativeLive2DController.triggerGesture(gesture.id)
            }

            val isLiveConnected = latestConnState == LiveConnectionState.LIVE_LISTENING ||
                latestConnState == LiveConnectionState.LIVE_SPEAKING ||
                latestConnState == LiveConnectionState.LIVE_THINKING

            if (gesture == AuraPhysicalGesture.FLIP_SLEEP) {
                if (isLiveConnected) {
                    AuraLiveForegroundService.stopLive(context)
                }
            } else if (isLiveConnected && gesture.livePromptHint.isNotBlank() && (now - lastVoiceCueMs) > 4500L) {
                lastVoiceCueMs = now
                AuraLiveForegroundService.sendText(context, gesture.livePromptHint)
            }
        }
    }

    // Attach lightweight hardware sensors only while HomeScreen is visible
    DisposableEffect(context) {
        val motionEngine = AuraPhysicalMotionEngine(
            context = context,
            onGesture = { gesture -> triggerPhysicalReaction(gesture) },
            onTilt = { vec ->
                tiltVector = vec
                if (!latestIsTacticalHud) {
                    NativeLive2DController.pushTilt(vec.x, vec.y)
                }
            }
        )
        motionEngine.start()
        onDispose {
            motionEngine.stop()
        }
    }


    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isTacticalHud) {
                    when (activeSquadPersona.id) {
                        "jarvis" -> Brush.verticalGradient(listOf(Color(0xFF040914), Color(0xFF061B2E), Color(0xFF030710)))
                        "argus" -> Brush.verticalGradient(listOf(Color(0xFF050A08), Color(0xFF042116), Color(0xFF040806)))
                        else -> Brush.verticalGradient(listOf(Color(0xFF070709), Color(0xFF140508), Color(0xFF060608)))
                    }
                } else {
                    Brush.verticalGradient(
                        listOf(
                            AuraColors.CanvasPearl,
                            AuraColors.CanvasMist,
                            AuraColors.ClayPeach.copy(alpha = 0.35f)
                        )
                    )
                }
            )
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ULTRA-CLEAN TOP BAR: AURA OS + Status Pill (Left) & Settings Gear (Right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "AURA OS",
                    color = if (isTacticalHud) Color.White else AuraColors.InkPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = when (connectionState) {
                        LiveConnectionState.ERROR -> AuraColors.RosePill
                        LiveConnectionState.LIVE_THINKING -> AuraColors.AmberPill
                        LiveConnectionState.LIVE_SPEAKING -> AuraColors.ClayLavender
                        LiveConnectionState.LIVE_LISTENING -> AuraColors.ClayMint
                        else -> AuraColors.CardWhite
                    },
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier.shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(20.dp),
                        ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.16f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when (connectionState) {
                                        LiveConnectionState.ERROR -> AuraColors.RoseText
                                        LiveConnectionState.LIVE_THINKING -> AuraColors.AmberText
                                        LiveConnectionState.LIVE_SPEAKING -> AuraColors.LavenderDeep
                                        LiveConnectionState.LIVE_LISTENING -> AuraColors.MintDot
                                        else -> AuraColors.InkMuted
                                    }
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when (connectionState) {
                                LiveConnectionState.LIVE_SPEAKING -> "Speaking"
                                LiveConnectionState.LIVE_THINKING -> "Thinking"
                                LiveConnectionState.LIVE_LISTENING -> "Listening"
                                LiveConnectionState.CONNECTING -> "Syncing"
                                LiveConnectionState.ERROR -> "Error"
                                LiveConnectionState.OFFLINE -> "Standby"
                            },
                            color = when (connectionState) {
                                LiveConnectionState.ERROR -> AuraColors.RoseText
                                LiveConnectionState.LIVE_THINKING -> AuraColors.AmberText
                                LiveConnectionState.LIVE_SPEAKING -> AuraColors.LavenderDeep
                                LiveConnectionState.LIVE_LISTENING -> AuraColors.MintText
                                else -> AuraColors.InkSecondary
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Plush 3D Clay Settings Button
            Surface(
                shape = CircleShape,
                color = AuraColors.ClayLavender,
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier
                    .size(44.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = CircleShape,
                        ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.25f)
                    )
                    .clip(CircleShape)
                    .clickable(onClick = onOpenSettings)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = AuraColors.LavenderDeep,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // CLEAN FULL-FOCUS CENTER STAGE (Orb or 2D Avatar + Physical Reaction Overlay)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 22.dp),
            contentAlignment = Alignment.Center
        ) {
            val onToggleLive = {
                viewModel.toggleLiveCore(
                    onNeedMicPermission = onRequestMicPermission,
                    onNeedApiKey = onOpenSettings
                )
            }

            val showLive2D = !isTacticalHud

            LaunchedEffect(showLive2D) {
                if (!showLive2D) {
                    NativeLive2DController.setPaused(true)
                }
            }

            if (isOrbMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(34.dp))
                        .background(AuraColors.CanvasPearl)
                        .clickable { onToggleLive() },
                    contentAlignment = Alignment.Center
                ) {
                    com.auraos.tahir.ui.components.AuraVoiceOrbCanvas(
                        orbStyle = settings.orbStyle,
                        connectionState = connectionState,
                        inputEnergy = inputAmp,
                        outputEnergy = outputAmp,
                        isMuted = isMuted,
                        modifier = Modifier.size(300.dp)
                    )
                }
            } else {
                AuraLiveAvatarCanvas(
                    persona = activeSquadPersona,
                    moodId = settings.moodId,
                    connectionState = connectionState,
                    inputEnergy = inputAmp,
                    outputEnergy = outputAmp,
                    isMuted = isMuted,
                    onClick = onToggleLive,
                    modifier = Modifier.fillMaxSize(),
                    latestAiText = transcript.lastOrNull()?.text ?: "",
                    onAvatarGesture = { gestureId ->
                        val mapped = AuraPhysicalGesture.values().firstOrNull { it.id == gestureId }
                        if (mapped != null) {
                            triggerPhysicalReaction(mapped)
                        }
                    }
                )
            }

            // Vector Particle & Glass Pill Reaction Overlay
            AuraReactionOverlay(
                event = activeReaction,
                modifier = Modifier.fillMaxSize()
            )

            if (activeSwarm) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = AuraColors.RosePill,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .shadow(8.dp, RoundedCornerShape(22.dp), ambientColor = AuraColors.RoseText.copy(alpha = 0.25f))
                        .clickable { viewModel.cancelAllSwarmTasks() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.StopCircle,
                            contentDescription = null,
                            tint = AuraColors.RoseText,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Halt Task",
                            color = AuraColors.RoseText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
