package com.auraos.tahir.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.swarm.SwarmTaskStatus
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraHumanoidCanvas
import com.auraos.tahir.ui.components.AuraLiveAvatarCanvas
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraVoiceOrbCanvas
import com.auraos.tahir.ui.theme.AuraColors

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
    val inputAmp by viewModel.inputAmplitude.collectAsState()
    val outputAmp by viewModel.outputAmplitude.collectAsState()
    val isMuted by viewModel.isMuted.collectAsState()
    val swarmTasks by viewModel.swarmTasks.collectAsState()

    val activeSwarm = swarmTasks.any {
        it.status == SwarmTaskStatus.EXECUTING || it.status == SwarmTaskStatus.PLANNING
    }

    val activeSquadPersona = AuraPersonaSquad.bySoulId(settings.soulId)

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
        // CLEAN TOP HEADER: AURA OS + Status Pill (Left) & Single Settings Gear (Right)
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

            // Single Clean Settings Icon
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = AuraColors.InkPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        // MOBILE MODE | PC MODE SWITCHER
        Spacer(Modifier.height(6.dp))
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
        Spacer(Modifier.height(8.dp))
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

        // FULL-FIT CLEAN CENTER STAGE (ZERO TRANSCRIPT BOX, ZERO TINY DESCRIPTIONS)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 24.dp),
            contentAlignment = Alignment.Center
        ) {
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
                    onClick = onToggleLive,
                    modifier = Modifier.fillMaxSize()
                )
                "avatar" -> AuraLiveAvatarCanvas(
                    persona = activeSquadPersona,
                    moodId = settings.moodId,
                    connectionState = connectionState,
                    inputEnergy = inputAmp,
                    outputEnergy = outputAmp,
                    isMuted = isMuted,
                    onClick = onToggleLive,
                    modifier = Modifier.fillMaxSize()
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

            if (activeSwarm) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AuraColors.RosePill,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .clickable { viewModel.cancelAllSwarmTasks() }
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
}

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
            .size(330.dp)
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
