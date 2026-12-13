package com.auraos.tahir.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.swarm.SwarmAgentProfile
import com.auraos.tahir.swarm.SwarmAgentRegistry
import com.auraos.tahir.swarm.SwarmTaskStatus
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.Aura3DTownView
import com.auraos.tahir.ui.components.ProceduralBot3D
import com.auraos.tahir.ui.components.botPaletteFor
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SwarmScreen(viewModel: AuraViewModel) {
    val settings by viewModel.settings.collectAsState()
    val swarmTasks by viewModel.swarmTasks.collectAsState()
    val macros by viewModel.macros.collectAsState()
    val socialDraft by viewModel.socialDraft.collectAsState()
    val socialStageMsg by viewModel.socialStageMsg.collectAsState()
    val isRunningSocial by viewModel.isRunningSocial.collectAsState()
    val creatorActionMsg by viewModel.creatorActionMsg.collectAsState()
    val liveAgentFeed by viewModel.liveAgentFeed.collectAsState()
    val isRecordingScreen by viewModel.isRecordingScreen.collectAsState()
    val screenRecordStatus by viewModel.screenRecordStatus.collectAsState()
    val lastVideoUri by viewModel.lastRecordedVideoUri.collectAsState()
    val uiNavRequest by viewModel.uiNavRequest.collectAsState()
    val agentXpBonus by viewModel.agentXpBonus.collectAsState()

    var selectedHqZone by remember { mutableStateOf("overview") }
    var showLeaderboard by remember { mutableStateOf(false) }

    LaunchedEffect(uiNavRequest?.timestampMs) {
        val req = uiNavRequest ?: return@LaunchedEffect
        if (req.panel == "swarm" && req.subTarget.isNotBlank()) {
            if (req.subTarget == "leaderboard") {
                showLeaderboard = true
            } else if (req.subTarget in listOf("overview", "office", "hq", "servers", "school", "houses", "studio", "pool", "playground", "vault")) {
                showLeaderboard = false
                selectedHqZone = req.subTarget
            }
        }
    }

    var goalInput by remember { mutableStateOf("") }
    var creatorNiche by remember(settings.creatorNiche) { mutableStateOf(settings.creatorNiche) }
    var creatorPlatform by remember { mutableStateOf("YouTube Shorts") }
    var showAddMacro by remember { mutableStateOf(false) }
    var macroName by remember { mutableStateOf("") }
    var macroGoal by remember { mutableStateOf("") }

    val isApiActive = settings.hasActiveApiKey()
    val runningTask = swarmTasks.firstOrNull {
        it.status == SwarmTaskStatus.EXECUTING || it.status == SwarmTaskStatus.PLANNING
    }
    val activeSwarm = runningTask != null
    val activeAgentId = runningTask?.let {
        SwarmAgentRegistry.resolveAgentId(it.goal, settings.operationMode == "pc")
    } ?: ""

    val infiniteTransition = rememberInfiniteTransition(label = "swarm_arena")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "arena_phase"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "beam_pulse"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AuraColors.CanvasPearl)
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // HEADER
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AURA OS · 3D Town",
                        color = AuraColors.InkPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "17 Universal 3D AI Agents · OpenGL ES 3.0",
                        color = AuraColors.InkSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (settings.swarmProvider == "gemini") AuraColors.LavenderSoft else AuraColors.MintPill,
                    border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = if (settings.swarmProvider == "gemini") "GEMINI" else settings.swarmProvider.uppercase(),
                        color = if (settings.swarmProvider == "gemini") AuraColors.LavenderDeep else AuraColors.MintText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // NATIVE ANDROID OPENGL ES 3.0 ULTRA 3D AGENT TOWN (SOFT-COLOR GLASSMORPHISM)
        item {
            val clockText = remember(animPhase) {
                java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
            }
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.2.dp, AuraColors.LavenderCore.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(12.dp, RoundedCornerShape(26.dp), ambientColor = Color(0xFF38BDF8).copy(alpha = 0.16f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Soft-Color Top HUD (API-Gated Wakeup Status | Clock)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isApiActive) AuraColors.MintPill else AuraColors.AmberPill,
                            border = BorderStroke(
                                1.dp,
                                if (isApiActive) AuraColors.MintDot.copy(alpha = 0.55f) else AuraColors.AmberText.copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isApiActive) AuraColors.MintDot else AuraColors.AmberText)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        !isApiActive -> "STANDBY · ADD API KEY TO WAKE 17 AGENTS"
                                        activeSwarm -> "EXECUTING · ${activeAgentId.uppercase()}"
                                        else -> "17 UNIVERSAL 3D AGENTS LIVE"
                                    },
                                    color = if (isApiActive) AuraColors.MintText else AuraColors.AmberText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AuraColors.SoftInputBg,
                            border = BorderStroke(1.dp, AuraColors.BorderHairline)
                        ) {
                            Text(
                                text = clockText,
                                color = AuraColors.InkPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Full Interactive OpenGL ES 3.0 3D Town Viewport (360-deg Orbit + Pinch Zoom + Expandable Full View)
                    var expand3DWorld by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (expand3DWorld) 640.dp else 460.dp)
                            .clip(RoundedCornerShape(22.dp))
                    ) {
                        Aura3DTownView(
                            isApiActive = isApiActive,
                            focusZone = selectedHqZone,
                            activeAgentId = activeAgentId,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xE6FFFFFF),
                            border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clickable { expand3DWorld = !expand3DWorld }
                        ) {
                            Text(
                                text = if (expand3DWorld) "Compact View" else "Full Page 3D",
                                color = Color(0xFF1E3A5F),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xE6FFFFFF),
                            border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "Drag 360° Orbit · Pinch Zoom · ${selectedHqZone.uppercase()}",
                                color = Color(0xFF1E3A5F),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (!isApiActive) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xEBFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(10.dp)
                                    .clickable { viewModel.navigateToUi("settings") }
                            ) {
                                Text(
                                    text = "17 Agents Sleeping · Tap to Add Gemini API Key",
                                    color = Color(0xFF92400E),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Soft-Color 1-Tap 3D District Camera Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val zoneChips = listOf(
                            Triple("overview", "3D Orbit", Color(0xFF1A76E0)),
                            Triple("hq", "AURA HQ", Color(0xFF4F46E5)),
                            Triple("servers", "Servers", Color(0xFF0D9488)),
                            Triple("school", "School", Color(0xFF9333EA)),
                            Triple("houses", "Houses", Color(0xFFEA580C)),
                            Triple("studio", "ON AIR", Color(0xFFDC2626)),
                            Triple("pool", "Pool & Pitch", Color(0xFF0284C7)),
                            Triple("leaderboard", "Ranks", Color(0xFFD97706))
                        )
                        zoneChips.forEach { (zId, zLabel, zCol) ->
                            val isSel = (zId == "leaderboard" && showLeaderboard) || (zId != "leaderboard" && !showLeaderboard && selectedHqZone == zId)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSel) zCol else AuraColors.SoftInputBg,
                                border = BorderStroke(1.dp, if (isSel) zCol else AuraColors.BorderHairline),
                                modifier = Modifier.clickable {
                                    if (zId == "leaderboard") {
                                        showLeaderboard = !showLeaderboard
                                    } else {
                                        showLeaderboard = false
                                        selectedHqZone = zId
                                    }
                                }
                            ) {
                                Text(
                                    text = zLabel,
                                    color = if (isSel) Color.White else AuraColors.InkPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Toggleable Agent of the Night Leaderboard Card
                    AnimatedVisibility(visible = showLeaderboard) {
                        val ranked = remember(agentXpBonus) {
                            SwarmAgentRegistry.ALL_AGENTS
                                .map { ag -> ag to (ag.baseXp + (agentXpBonus[ag.id] ?: 0)) }
                                .sortedByDescending { it.second }
                                .take(5)
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF141E33),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "AGENT OF THE NIGHT · LEADERBOARD",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                ranked.forEachIndexed { idx, (ag, xp) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (idx == 0) Color(0x33F59E0B) else Color(0xFF1B2740))
                                            .clickable { viewModel.dispatchManualSwarm("[${ag.codename}] ${ag.sampleGoal}") }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "#${idx + 1}",
                                                color = if (idx == 0) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.width(26.dp)
                                            )
                                            Column {
                                                Text(ag.codename, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text("${ag.department} · ${ag.role}", color = Color(0xFF94A3B8), fontSize = 9.sp)
                                            }
                                        }
                                        Text("$xp XP", color = Color(0xFFFBBF24), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF111827))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("#18  ${settings.userName} (Boss · Resting while AI works)", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                    Text("0 XP", color = Color(0xFF64748B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // LIVE AUTONOMOUS AGENT ACTIVITY FEED (NEVER IDLE) + BUILT-IN SCREEN RECORDER
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AuraColors.MintDot)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("LIVE AUTONOMOUS ACTIVITY", color = AuraColors.InkPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(if (isApiActive) "17 Universal Agents Active" else "Sleeping (Add API Key)", color = if (isApiActive) AuraColors.MintText else AuraColors.AmberText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    liveAgentFeed.take(4).forEach { line ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AuraColors.SoftInputBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = line,
                                color = AuraColors.InkPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Built-in Self-Screen Recorder & Auto-Publisher
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (isRecordingScreen) viewModel.stopScreenRecording()
                                else viewModel.startScreenRecording()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecordingScreen) AuraColors.RoseText else AuraColors.LavenderDeep
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (isRecordingScreen) "Stop Recording" else "Self-Record Screen",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (lastVideoUri.isNotBlank() && !isRecordingScreen) {
                            Button(
                                onClick = {
                                    val cap = socialDraft?.let { "${it.viralTopic}\n${it.caption}\n${it.hashtags}" }
                                        ?: "Recorded autonomously with AURA OS #AURAOS #AI"
                                    viewModel.publishRecordedVideo(creatorPlatform, cap)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintText),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Publish Video", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(screenRecordStatus, color = AuraColors.InkSecondary, fontSize = 10.sp)
                }
            }
        }

        // 12 SPECIALIZED PROCEDURAL 3D ROBOT AGENT BENTO CARDS
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwarmAgentRegistry.ALL_AGENTS.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEachIndexed { colIdx, agent ->
                            val isRunningThis = activeSwarm && activeAgentId == agent.id
                            AgentBentoCard(
                                agent = agent,
                                isRunning = isRunningThis,
                                animPhase = animPhase,
                                phaseOffset = (rowIdx * 2 + colIdx) * 0.75f,
                                modifier = Modifier.weight(1f),
                                onClick = { goalInput = agent.sampleGoal }
                            )
                        }
                    }
                }
            }
        }

        // SOCIAL CREATOR STUDIO & 1-TAP APPROVAL DESK (v6.0)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(22.dp), ambientColor = AuraColors.LavenderCore.copy(alpha = 0.12f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Social Creator Studio", color = AuraColors.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Trend · Competitor · Script · 1-Tap Approval", color = AuraColors.InkSecondary, fontSize = 10.sp)
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isRunningSocial) AuraColors.AmberPill else AuraColors.MintPill
                        ) {
                            Text(
                                text = if (isRunningSocial) "RUNNING" else "OMNI v6",
                                color = if (isRunningSocial) AuraColors.AmberText else AuraColors.MintText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("YouTube Shorts", "Instagram Reels", "Facebook").forEach { plat ->
                            val sel = creatorPlatform == plat
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) AuraColors.LavenderDeep else AuraColors.SoftInputBg,
                                modifier = Modifier.clickable { creatorPlatform = plat }
                            ) {
                                Text(
                                    text = plat,
                                    color = if (sel) Color.White else AuraColors.InkPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = creatorNiche,
                        onValueChange = { creatorNiche = it },
                        placeholder = { Text("Enter niche (e.g. AI Tools, Fashion CAD, Tech)", fontSize = 12.sp, color = AuraColors.InkMuted) },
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
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { viewModel.runSocialCreatorPipeline(creatorNiche, creatorPlatform) },
                        enabled = !isRunningSocial,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isRunningSocial) "Agents Working..." else "Generate Viral Package",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    if (socialStageMsg.isNotBlank()) {
                        Text(socialStageMsg, color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }

                    socialDraft?.let { draft ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AuraColors.SoftInputBg,
                            border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("1-TAP APPROVAL DESK", color = AuraColors.LavenderDeep, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text(draft.viralTopic, color = AuraColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                if (draft.competitorFormatInsight.isNotBlank()) {
                                    Text("Format: ${draft.competitorFormatInsight}", color = AuraColors.InkSecondary, fontSize = 11.sp)
                                }
                                Text("SCORED HOOKS", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                draft.hooks.forEachIndexed { i, h ->
                                    Text("${i + 1}. [${h.score}/100] ${h.hookText}", color = AuraColors.InkPrimary, fontSize = 11.sp)
                                }
                                Text("SCRIPT", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(draft.fullScript, color = AuraColors.InkPrimary, fontSize = 11.sp)
                                if (draft.hashtags.isNotBlank()) {
                                    Text(draft.hashtags, color = AuraColors.LavenderDeep, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.approveSocialDraft(autoPublish = false) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintText),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Approve & Save", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = { viewModel.approveSocialDraft(autoPublish = true) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Auto-Publish", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (creatorActionMsg.isNotBlank()) {
                        Text(creatorActionMsg, color = AuraColors.MintText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // MANUAL GOAL DISPATCHER
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.BorderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(20.dp), ambientColor = AuraColors.LavenderCore.copy(alpha = 0.1f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DISPATCH MASTER GEMINI GOAL", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it },
                        placeholder = { Text("Command Master Gemini & Swarm bots...", fontSize = 12.sp, color = AuraColors.InkMuted) },
                        minLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = AuraColors.SoftInputBg,
                            unfocusedContainerColor = AuraColors.SoftInputBg,
                            focusedBorderColor = AuraColors.LavenderCore,
                            unfocusedBorderColor = AuraColors.BorderHairline,
                            focusedTextColor = AuraColors.InkPrimary,
                            unfocusedTextColor = AuraColors.InkPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (goalInput.isNotBlank()) {
                                    viewModel.dispatchManualSwarm(goalInput.trim())
                                    goalInput = ""
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run Swarm", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        if (activeSwarm) {
                            Button(
                                onClick = { viewModel.cancelAllSwarmTasks() },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.RosePill)
                            ) {
                                Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = AuraColors.RoseText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Halt", color = AuraColors.RoseText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // QUICK MACROS
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("QUICK MACROS", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AuraColors.LavenderSoft,
                            modifier = Modifier.clickable { showAddMacro = !showAddMacro }
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("New", color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AnimatedVisibility(visible = showAddMacro) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = macroName,
                                onValueChange = { macroName = it },
                                label = { Text("Macro Name") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = macroGoal,
                                onValueChange = { macroGoal = it },
                                label = { Text("Goal Prompt") },
                                minLines = 2,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    viewModel.addMacro(macroName, macroGoal)
                                    macroName = ""
                                    macroGoal = ""
                                    showAddMacro = false
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save Macro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    if (macros.isEmpty()) {
                        Text("No saved macros yet.", color = AuraColors.InkMuted, fontSize = 11.sp)
                    } else {
                        macros.forEach { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AuraColors.SoftInputBg)
                                    .clickable { viewModel.dispatchManualSwarm(m.goalPrompt) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.name, color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(m.goalPrompt, color = AuraColors.InkSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { viewModel.deleteMacro(m.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = AuraColors.InkMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // EXECUTION TIMELINE
        if (swarmTasks.isNotEmpty()) {
            item {
                Text("EXECUTION TIMELINE", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            items(swarmTasks, key = { it.taskId }) { task ->
                val pillBg = when (task.status) {
                    SwarmTaskStatus.COMPLETED -> AuraColors.MintPill
                    SwarmTaskStatus.FAILED, SwarmTaskStatus.CANCELLED -> AuraColors.RosePill
                    SwarmTaskStatus.EXECUTING, SwarmTaskStatus.PLANNING -> AuraColors.LavenderSoft
                    SwarmTaskStatus.QUEUED -> AuraColors.SoftInputBg
                }
                val pillFg = when (task.status) {
                    SwarmTaskStatus.COMPLETED -> AuraColors.MintText
                    SwarmTaskStatus.FAILED, SwarmTaskStatus.CANCELLED -> AuraColors.RoseText
                    SwarmTaskStatus.EXECUTING, SwarmTaskStatus.PLANNING -> AuraColors.LavenderDeep
                    SwarmTaskStatus.QUEUED -> AuraColors.InkSecondary
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AuraColors.CardWhite,
                    border = BorderStroke(1.dp, AuraColors.BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = task.goal,
                                color = AuraColors.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(shape = RoundedCornerShape(8.dp), color = pillBg) {
                                Text(
                                    text = task.status.name,
                                    color = pillFg,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (task.finalSummary.isNotBlank()) {
                            Text(task.finalSummary, color = AuraColors.InkSecondary, fontSize = 11.sp)
                        }
                        task.steps.takeLast(4).forEach { step ->
                            Text(
                                text = "${step.stepNumber}. [${step.action}] ${step.detail}",
                                color = if (step.succeeded) AuraColors.InkSecondary else AuraColors.RoseText,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AgentBentoCard(
    agent: SwarmAgentProfile,
    isRunning: Boolean,
    animPhase: Float,
    phaseOffset: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = botPaletteFor(agent.id)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AuraColors.CardWhite,
        border = BorderStroke(
            1.2.dp,
            if (isRunning) palette.accent else AuraColors.BorderHairline
        ),
        modifier = modifier
            .shadow(8.dp, RoundedCornerShape(22.dp), ambientColor = palette.accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    palette.shellTint,
                                    Color(0xFFF8FAFF)
                                )
                            )
                        )
                ) {
                    ProceduralBot3D(
                        agentId = agent.id,
                        isActive = isRunning || agent.badge == "Active",
                        animPhase = animPhase,
                        phaseOffset = phaseOffset,
                        showWalkingLegs = true,
                        modifier = Modifier
                            .size(68.dp)
                            .scale(if (isRunning) 1.07f else 1f)
                    )
                }

                val pillBg = when {
                    isRunning -> palette.accent
                    agent.badge == "Active" -> AuraColors.MintPill
                    agent.badge == "Firebase" -> AuraColors.SkySoft
                    else -> AuraColors.LavenderSoft
                }
                val pillFg = when {
                    isRunning -> Color.White
                    agent.badge == "Active" -> AuraColors.MintText
                    agent.badge == "Firebase" -> AuraColors.LavenderDeep
                    else -> AuraColors.LavenderDeep
                }
                Surface(shape = RoundedCornerShape(10.dp), color = pillBg) {
                    Text(
                        text = if (isRunning) "Running" else agent.badge,
                        color = pillFg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Column {
                Text(
                    text = "${agent.codename} · ${agent.name}",
                    color = AuraColors.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = agent.role,
                    color = AuraColors.InkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
