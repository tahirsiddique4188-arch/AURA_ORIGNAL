package com.auraos.tahir.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.swarm.SwarmTaskStatus
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraHumanoidCanvas
import com.auraos.tahir.ui.components.AuraLiveAvatarCanvas
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraVoiceOrbCanvas
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HomeScreen(
    viewModel: AuraViewModel,
    onOpenHub: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestCameraPermission: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val activeModel by viewModel.activeModel.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val inputAmp by viewModel.inputAmplitude.collectAsState()
    val outputAmp by viewModel.outputAmplitude.collectAsState()
    val isMuted by viewModel.isMuted.collectAsState()
    val isVisionActive by viewModel.isVisionActive.collectAsState()
    val txCount by viewModel.txAudioCount.collectAsState()
    val rxCount by viewModel.rxAudioCount.collectAsState()
    val transcript by viewModel.transcript.collectAsState()
    val swarmTasks by viewModel.swarmTasks.collectAsState()

    var quickText by remember { mutableStateOf("") }
    var showQuickInput by remember { mutableStateOf(false) }

    val isLive = connectionState == LiveConnectionState.LIVE_LISTENING ||
        connectionState == LiveConnectionState.LIVE_THINKING ||
        connectionState == LiveConnectionState.LIVE_SPEAKING ||
        connectionState == LiveConnectionState.CONNECTING

    val activeSwarm = swarmTasks.any {
        it.status == SwarmTaskStatus.EXECUTING || it.status == SwarmTaskStatus.PLANNING
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(AuraColors.CanvasPearl, AuraColors.CanvasMist)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // TOP BAR: AURA OS + Live Status Pill + Brain Hub & Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "AURA OS",
                    color = AuraColors.InkPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = when (connectionState) {
                        LiveConnectionState.ERROR -> AuraColors.RosePill
                        LiveConnectionState.LIVE_THINKING -> AuraColors.AmberPill
                        LiveConnectionState.LIVE_SPEAKING -> AuraColors.LavenderSoft
                        LiveConnectionState.LIVE_LISTENING -> AuraColors.MintPill
                        else -> AuraColors.SoftInputBg
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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
                        Spacer(Modifier.width(5.dp))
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
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOpenHub) {
                    Icon(
                        imageVector = Icons.Rounded.Dashboard,
                        contentDescription = "Brain Hub",
                        tint = AuraColors.LavenderDeep,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = AuraColors.InkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // MOBILE MODE | PC MODE SWITCHER
        Spacer(Modifier.height(4.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardWhite,
            border = BorderStroke(1.dp, AuraColors.BorderHairline)
        ) {
            Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("mobile" to "Mobile Mode", "pc" to "PC Mode").forEach { (modeId, label) ->
                    val selected = settings.operationMode == modeId
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) AuraColors.LavenderSoft else Color.Transparent,
                        modifier = Modifier.clickable { viewModel.setOperationMode(modeId) }
                    ) {
                        Text(
                            text = label,
                            color = if (selected) AuraColors.LavenderDeep else AuraColors.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 3-IN-1 VISUAL MODE SWITCHER (Orb | Humanoid | Avatar)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("orb" to "Orb", "humanoid" to "Humanoid", "avatar" to "Avatar").forEach { (vId, vLbl) ->
                val vSel = settings.visualMode == vId
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (vSel) AuraColors.LavenderDeep else AuraColors.CardWhite,
                    border = BorderStroke(1.dp, if (vSel) AuraColors.LavenderDeep else AuraColors.BorderHairline),
                    modifier = Modifier.clickable { viewModel.setVisualMode(vId) }
                ) {
                    Text(
                        text = vLbl,
                        color = if (vSel) Color.White else AuraColors.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // CENTER HERO: Dynamic 3-in-1 Live Presence (Orb / Holographic Humanoid / Animated Avatar)
        val activeSquadPersona = AuraPersonaSquad.bySoulId(settings.soulId)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val onToggleLive = {
                    viewModel.toggleLiveCore(
                        onNeedMicPermission = onRequestMicPermission,
                        onNeedApiKey = onOpenSettings
                    )
                }
                when (settings.visualMode) {
                    "humanoid" -> AuraHumanoidCanvas(
                        persona = activeSquadPersona,
                        connectionState = connectionState,
                        inputEnergy = inputAmp,
                        outputEnergy = outputAmp,
                        isMuted = isMuted,
                        onClick = onToggleLive
                    )
                    "avatar" -> AuraLiveAvatarCanvas(
                        persona = activeSquadPersona,
                        moodId = settings.moodId,
                        connectionState = connectionState,
                        inputEnergy = inputAmp,
                        outputEnergy = outputAmp,
                        isMuted = isMuted,
                        onClick = onToggleLive
                    )
                    else -> KineticAuroraOrb(
                        orbStyle = settings.orbStyle,
                        connectionState = connectionState,
                        inputEnergy = inputAmp,
                        outputEnergy = outputAmp,
                        isMuted = isMuted,
                        onClick = onToggleLive
                    )
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = statusMessage,
                    color = if (connectionState == LiveConnectionState.ERROR) AuraColors.RoseText else AuraColors.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(6.dp))
                val activeSoul = AuraMemoryStore.getSoulById(settings.soulId)
                val activeMood = AuraMemoryStore.getMoodById(settings.moodId)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AuraColors.LavenderSoft.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = "${activeSoul.title.substringBefore(" —")}  •  ${activeMood.title}  •  ${settings.voiceName}",
                        color = AuraColors.LavenderDeep,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                if (isLive && activeModel.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$activeModel  •  TX $txCount | RX $rxCount",
                        color = AuraColors.InkMuted,
                        fontSize = 10.sp
                    )
                }

                if (activeSwarm) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = AuraColors.RosePill,
                        modifier = Modifier.clickable { viewModel.cancelAllSwarmTasks() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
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
                                text = "Halt Swarm",
                                color = AuraColors.RoseText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // ACTIVE SWARM BANNER (Only visible when a goal actually ran Swarm)
        val latestTask = swarmTasks.firstOrNull()
        if (latestTask != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(18.dp),
                        ambientColor = AuraColors.LavenderCore.copy(alpha = 0.12f),
                        spotColor = AuraColors.LavenderCore.copy(alpha = 0.12f)
                    ),
                shape = RoundedCornerShape(18.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.BorderHairline)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SWARM  •  ${latestTask.activeSubAgent}",
                            color = AuraColors.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                        val dotColor = when (latestTask.status) {
                            SwarmTaskStatus.EXECUTING, SwarmTaskStatus.PLANNING -> AuraColors.LavenderDeep
                            SwarmTaskStatus.COMPLETED -> AuraColors.MintDot
                            SwarmTaskStatus.FAILED -> AuraColors.RoseText
                            else -> AuraColors.InkMuted
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    val stepInfo = latestTask.finalSummary.ifBlank {
                        latestTask.steps.lastOrNull()?.let { "Step ${it.stepNumber}: ${it.action}" }
                            ?: latestTask.goal
                    }
                    Text(
                        text = stepInfo,
                        color = AuraColors.InkSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // FLOATING FROSTED GLASS LIVE TRANSCRIPT CARD
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(22.dp),
                    ambientColor = AuraColors.LavenderCore.copy(alpha = 0.12f),
                    spotColor = AuraColors.LavenderCore.copy(alpha = 0.12f)
                ),
            shape = RoundedCornerShape(22.dp),
            color = AuraColors.CardWhite.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, AuraColors.BorderHairline)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MiniWaveformBars(energy = if (isLive) maxOf(inputAmp, outputAmp) else 0f)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                !isLive -> "AURA  •  Standby"
                                isMuted -> "AURA  •  Mic Muted"
                                connectionState == LiveConnectionState.LIVE_SPEAKING -> "AURA  •  Speaking..."
                                connectionState == LiveConnectionState.LIVE_THINKING -> "AURA  •  Thinking..."
                                connectionState == LiveConnectionState.CONNECTING -> "AURA  •  Connecting..."
                                else -> "AURA  •  Listening..."
                            },
                            color = AuraColors.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (isLive) {
                        IconButton(
                            onClick = { showQuickInput = !showQuickInput },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = "Type Message",
                                tint = if (showQuickInput) AuraColors.LavenderDeep else AuraColors.InkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (transcript.isEmpty()) {
                    Text(
                        text = if (isLive) "Speak naturally at any speed—AURA is streaming live."
                        else "Tap the Aurora Orb or power button below to start live voice.",
                        color = AuraColors.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                } else {
                    val recentEntries = transcript.takeLast(12)
                    val listState = rememberLazyListState()
                    LaunchedEffect(recentEntries.size) {
                        if (recentEntries.isNotEmpty()) {
                            listState.animateScrollToItem(recentEntries.lastIndex)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp, max = 114.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(recentEntries) { entry ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${entry.speaker}: ",
                                    color = if (entry.speaker == "AURA") AuraColors.LavenderDeep else AuraColors.MintText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 17.sp
                                )
                                Text(
                                    text = entry.text,
                                    color = AuraColors.InkPrimary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = isLive && showQuickInput) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = quickText,
                            onValueChange = { quickText = it },
                            placeholder = { Text("Type to AURA Live...", fontSize = 12.sp, color = AuraColors.InkMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = AuraColors.SoftInputBg,
                                unfocusedContainerColor = AuraColors.SoftInputBg,
                                focusedBorderColor = AuraColors.LavenderCore,
                                unfocusedBorderColor = AuraColors.BorderHairline,
                                focusedTextColor = AuraColors.InkPrimary,
                                unfocusedTextColor = AuraColors.InkPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                if (quickText.isNotBlank()) {
                                    viewModel.sendQuickText(quickText)
                                    quickText = ""
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send",
                                tint = AuraColors.LavenderDeep
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // FLOATING TACTILE GLASS CONTROL DOCK: Mute | Live Mic ON/OFF | AURA Eye
        Surface(
            shape = RoundedCornerShape(34.dp),
            color = AuraColors.CardWhite.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, AuraColors.BorderHairline),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth(0.84f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT: MUTE BUTTON
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            !isLive -> AuraColors.SoftInputBg
                            isMuted -> AuraColors.RosePill
                            else -> AuraColors.SoftInputBg
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isLive && isMuted) AuraColors.RoseText.copy(alpha = 0.35f) else AuraColors.BorderHairline
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = isLive) { viewModel.toggleMute() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = when {
                                    !isLive -> AuraColors.InkMuted
                                    isMuted -> AuraColors.RoseText
                                    else -> AuraColors.InkPrimary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (isMuted) "Muted" else "Mute",
                        color = if (isLive && isMuted) AuraColors.RoseText else AuraColors.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // CENTER: LIVE MIC ON/OFF POWER BUTTON
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .shadow(
                                elevation = if (isLive) 12.dp else 4.dp,
                                shape = CircleShape,
                                ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.45f),
                                spotColor = AuraColors.LavenderDeep.copy(alpha = 0.45f)
                            )
                            .clip(CircleShape)
                            .background(
                                if (isLive) {
                                    Brush.linearGradient(
                                        listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFF38BDF8))
                                    )
                                } else {
                                    Brush.linearGradient(
                                        listOf(Color(0xFFE2E8F0), Color(0xFFF1F5F9))
                                    )
                                }
                            )
                            .clickable {
                                viewModel.toggleLiveCore(
                                    onNeedMicPermission = onRequestMicPermission,
                                    onNeedApiKey = onOpenSettings
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isLive) "Turn Live Off" else "Turn Live On",
                            tint = if (isLive) Color.White else AuraColors.InkPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (isLive) "Live On" else "Live Off",
                        color = if (isLive) AuraColors.LavenderDeep else AuraColors.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // RIGHT: AURA EYE CAMERA VISION TOGGLE
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            !isLive -> AuraColors.SoftInputBg
                            isVisionActive -> AuraColors.SkySoft
                            else -> AuraColors.SoftInputBg
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isLive && isVisionActive) Color(0xFF38BDF8) else AuraColors.BorderHairline
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = isLive) { viewModel.toggleVision(onRequestCameraPermission) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isVisionActive) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "AURA Eye Vision",
                                tint = when {
                                    !isLive -> AuraColors.InkMuted
                                    isVisionActive -> Color(0xFF0284C7)
                                    else -> AuraColors.InkPrimary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (isVisionActive) "Eye On" else "AURA Eye",
                        color = if (isLive && isVisionActive) Color(0xFF0284C7) else AuraColors.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniWaveformBars(energy: Float) {
    val heights = listOf(0.35f, 0.75f, 1.0f, 0.55f, 0.85f, 0.45f)
    Canvas(modifier = Modifier.width(34.dp).height(14.dp)) {
        val barWidth = 3.dp.toPx()
        val gap = (size.width - barWidth * heights.size) / (heights.size - 1)
        val scale = 0.28f + (energy.coerceIn(0f, 1f) * 0.72f)
        heights.forEachIndexed { idx, h ->
            val bh = (size.height * h * scale).coerceAtLeast(3.dp.toPx())
            val x = idx * (barWidth + gap)
            val y = (size.height - bh) / 2f
            drawRoundRect(
                color = if (idx % 2 == 0) AuraColors.LavenderCore else Color(0xFF38BDF8),
                topLeft = Offset(x, y),
                size = Size(barWidth, bh),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Kinetic Aurora-Glass Orb (v3.0):
 * Translucent crystalline pearl sphere with rotating fluid cyan, periwinkle violet,
 * and rose-gold silk energy ribbons orbiting smoothly inside + concentric audio-reactive wave rings.
 */
@Composable
private fun KineticAuroraOrb(
    orbStyle: String,
    connectionState: LiveConnectionState,
    inputEnergy: Float,
    outputEnergy: Float,
    isMuted: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(276.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AuraVoiceOrbCanvas(
            orbStyle = orbStyle,
            connectionState = connectionState,
            inputEnergy = inputEnergy,
            outputEnergy = outputEnergy,
            isMuted = isMuted,
            modifier = Modifier.fillMaxSize()
        )
    }
}
