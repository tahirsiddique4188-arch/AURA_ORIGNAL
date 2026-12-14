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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.BuildConfig
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.GeminiKeyPool
import com.auraos.tahir.config.WorkspaceSetupHelper
import com.auraos.tahir.system.AuraLicenseManager
import com.auraos.tahir.system.PermissionCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.auraos.tahir.system.PermissionItemStatus
import com.auraos.tahir.system.PermissionManager
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AuraVoiceOrbPreview
import com.auraos.tahir.ui.theme.AuraColors
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: AuraViewModel,
    onBack: (() -> Unit)? = null,
    onRequestRuntimePermissions: (Array<String>) -> Unit
) {
    val context = LocalContext.current
    val savedSettings by viewModel.settings.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val discovery by viewModel.discoveryState.collectAsState()
    val isTesting by viewModel.isTestingApi.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val updateActionMsg by viewModel.updateActionMsg.collectAsState()
    val pcBridgeTestMsg by viewModel.pcBridgeTestMsg.collectAsState()
    val workspaceBridgeTestMsg by viewModel.workspaceBridgeTestMsg.collectAsState()

    var apiKey by remember(savedSettings) { mutableStateOf(savedSettings.apiKey) }
    var liveModel by remember(savedSettings) { mutableStateOf(savedSettings.liveModel) }
    var swarmModel by remember(savedSettings) { mutableStateOf(savedSettings.swarmModel) }
    var fastSwarmModel by remember(savedSettings) { mutableStateOf(savedSettings.fastSwarmModel) }
    var smartModelSplit by remember(savedSettings) { mutableStateOf(savedSettings.smartModelSplit) }
    var voiceName by remember(savedSettings) { mutableStateOf(savedSettings.voiceName) }
    var autoFallback by remember(savedSettings) { mutableStateOf(savedSettings.autoFallback) }
    var floatingOrb by remember(savedSettings) { mutableStateOf(savedSettings.floatingOrbEnabled) }
    var wakeWordEnabled by remember(savedSettings) { mutableStateOf(savedSettings.wakeWordEnabled) }
    var wellnessGuardian by remember(savedSettings) { mutableStateOf(savedSettings.wellnessGuardianEnabled) }
    var autoAnnounceNotif by remember(savedSettings) { mutableStateOf(savedSettings.autoAnnounceNotifications) }
    var consciousnessMode by remember(savedSettings) { mutableStateOf(savedSettings.consciousnessModeEnabled) }
    var preferredLanguage by remember(savedSettings) { mutableStateOf(savedSettings.preferredLanguage) }
    var userName by remember(savedSettings) { mutableStateOf(savedSettings.userName) }
    var directive by remember(savedSettings) { mutableStateOf(savedSettings.customDirective) }
    var updateRepo by remember(savedSettings) { mutableStateOf(savedSettings.updateRepo) }
    var soulId by remember(savedSettings) { mutableStateOf(savedSettings.soulId) }
    var moodId by remember(savedSettings) { mutableStateOf(savedSettings.moodId) }
    var dynamicEmotion by remember(savedSettings) { mutableStateOf(savedSettings.dynamicEmotionEnabled) }
    var orbStyle by remember(savedSettings) { mutableStateOf(savedSettings.orbStyle) }
    var swarmProvider by remember(savedSettings) { mutableStateOf(savedSettings.swarmProvider) }
    var externalApiKey by remember(savedSettings) { mutableStateOf(savedSettings.externalApiKey) }
    var externalBaseUrl by remember(savedSettings) { mutableStateOf(savedSettings.externalBaseUrl) }
    var externalModel by remember(savedSettings) { mutableStateOf(savedSettings.externalModel) }
    var sosContactName by remember(savedSettings) { mutableStateOf(savedSettings.sosContactName) }
    var sosContactNumber by remember(savedSettings) { mutableStateOf(savedSettings.sosContactNumber) }
    var firebaseDbUrl by remember(savedSettings) { mutableStateOf(savedSettings.firebaseDbUrl) }
    var pcPairCode by remember(savedSettings) { mutableStateOf(savedSettings.pcPairCode) }
    var firebaseAuthToken by remember(savedSettings) { mutableStateOf(savedSettings.firebaseAuthToken) }
    var backupApiKeys by remember(savedSettings) { mutableStateOf(savedSettings.backupApiKeys) }
    var workspaceBridgeUrl by remember(savedSettings) { mutableStateOf(savedSettings.workspaceBridgeUrl) }
    var workspaceBridgeToken by remember(savedSettings) { mutableStateOf(savedSettings.workspaceBridgeToken) }

    var voiceGenderFilter by rememberSaveable { mutableStateOf("All") }
    var showKey by remember { mutableStateOf(false) }
    var showExtKey by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf(false) }
    var workspaceWizardMsg by remember { mutableStateOf("") }

    // Active Modal Bottom Sheet: "engine", "workspace", "pc", "orb", "voice", "permissions", "ota", or null
    var activeSheet by remember { mutableStateOf<String?>(null) }
    val uiNavRequest by viewModel.uiNavRequest.collectAsState()
    LaunchedEffect(uiNavRequest?.timestampMs) {
        val req = uiNavRequest ?: return@LaunchedEffect
        if (req.panel == "settings" && req.subTarget in listOf("engine", "workspace", "pc", "orb", "voice", "permissions", "ota")) {
            activeSheet = req.subTarget
        }
    }

    val hasUnsavedChanges = apiKey != savedSettings.apiKey ||
        liveModel != savedSettings.liveModel ||
        swarmModel != savedSettings.swarmModel ||
        fastSwarmModel != savedSettings.fastSwarmModel ||
        smartModelSplit != savedSettings.smartModelSplit ||
        voiceName != savedSettings.voiceName ||
        autoFallback != savedSettings.autoFallback ||
        floatingOrb != savedSettings.floatingOrbEnabled ||
        wakeWordEnabled != savedSettings.wakeWordEnabled ||
        wellnessGuardian != savedSettings.wellnessGuardianEnabled ||
        autoAnnounceNotif != savedSettings.autoAnnounceNotifications ||
        consciousnessMode != savedSettings.consciousnessModeEnabled ||
        preferredLanguage != savedSettings.preferredLanguage ||
        userName != savedSettings.userName ||
        directive != savedSettings.customDirective ||
        updateRepo != savedSettings.updateRepo ||
        soulId != savedSettings.soulId ||
        moodId != savedSettings.moodId ||
        dynamicEmotion != savedSettings.dynamicEmotionEnabled ||
        orbStyle != savedSettings.orbStyle ||
        swarmProvider != savedSettings.swarmProvider ||
        externalApiKey != savedSettings.externalApiKey ||
        externalBaseUrl != savedSettings.externalBaseUrl ||
        externalModel != savedSettings.externalModel ||
        sosContactName != savedSettings.sosContactName ||
        sosContactNumber != savedSettings.sosContactNumber ||
        firebaseDbUrl != savedSettings.firebaseDbUrl ||
        pcPairCode != savedSettings.pcPairCode ||
        firebaseAuthToken != savedSettings.firebaseAuthToken ||
        backupApiKeys != savedSettings.backupApiKeys ||
        workspaceBridgeUrl != savedSettings.workspaceBridgeUrl ||
        workspaceBridgeToken != savedSettings.workspaceBridgeToken

    val grantedCount = permissions.count { it.isGranted }
    val totalCount = permissions.size.coerceAtLeast(1)

    val activeSoulShort = AuraMemoryStore.SOUL_PROFILES
        .firstOrNull { it.id == soulId }
        ?.title
        ?.substringBefore(" —")
        ?: "Aria"

    val activeMoodTitle = AuraMemoryStore.MOOD_STYLES
        .firstOrNull { it.id == moodId }
        ?.title
        ?: "Friendly"

    val activeOrbLabel = AuraConfigStore.ORB_STYLES
        .firstOrNull { it.id == orbStyle }
        ?.label
        ?: "Aurora Glass"

    val liveModelDisplay = AuraConfigStore.LIVE_MODEL_PRESETS
        .firstOrNull { it.id == liveModel }
        ?.label
        ?.substringBefore(" (")
        ?: liveModel

    fun persistAll() {
        viewModel.saveSettings(
            savedSettings.copy(
                apiKey = apiKey,
                liveModel = liveModel,
                swarmModel = swarmModel,
                fastSwarmModel = fastSwarmModel,
                smartModelSplit = smartModelSplit,
                voiceName = voiceName,
                autoFallback = autoFallback,
                floatingOrbEnabled = floatingOrb,
                wakeWordEnabled = wakeWordEnabled,
                wellnessGuardianEnabled = wellnessGuardian,
                autoAnnounceNotifications = autoAnnounceNotif,
                consciousnessModeEnabled = consciousnessMode,
                preferredLanguage = preferredLanguage,
                userName = userName,
                customDirective = directive,
                updateRepo = updateRepo,
                soulId = soulId,
                moodId = moodId,
                dynamicEmotionEnabled = dynamicEmotion,
                orbStyle = orbStyle,
                swarmProvider = swarmProvider,
                externalApiKey = externalApiKey,
                externalBaseUrl = externalBaseUrl,
                externalModel = externalModel,
                sosContactName = sosContactName,
                sosContactNumber = sosContactNumber,
                firebaseDbUrl = firebaseDbUrl,
                pcPairCode = pcPairCode,
                firebaseAuthToken = firebaseAuthToken,
                backupApiKeys = backupApiKeys,
                workspaceBridgeUrl = workspaceBridgeUrl,
                workspaceBridgeToken = workspaceBridgeToken
            )
        )
        savedBanner = true
    }

    val infiniteTransition = rememberInfiniteTransition(label = "bento_anim")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "wave_phase"
    )
    val orbPulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb_pulse"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AuraColors.CanvasPearl)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. TOP HEADER
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = AuraColors.InkPrimary)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = "Control Center",
                    color = AuraColors.InkPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (hasUnsavedChanges) AuraColors.InkPrimary else AuraColors.MintPill,
                modifier = Modifier.clickable { persistAll() }
            ) {
                Text(
                    text = if (hasUnsavedChanges) "Save" else "Saved",
                    color = if (hasUnsavedChanges) Color.White else AuraColors.MintText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }

        // v11.0 MODULAR QUICK STRUCTURE: 5-PERSONA SQUAD & AUTO-CALIBRATION
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AuraColors.CardWhite,
            border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "7-Persona Voice Squad (3F · 4M)",
                            color = AuraColors.InkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AuraColors.LavenderSoft,
                        border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.35f)),
                        modifier = Modifier.clickable { viewModel.openCalibration() }
                    ) {
                        Text(
                            text = "Calibrate",
                            color = AuraColors.LavenderDeep,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuraPersonaSquad.ALL_PERSONAS.forEach { persona ->
                        val isSelected = soulId == persona.soulId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) persona.softColor else AuraColors.SoftInputBg,
                            border = BorderStroke(
                                1.2.dp,
                                if (isSelected) persona.primaryColor else AuraColors.BorderHairline
                            ),
                            modifier = Modifier.clickable {
                                soulId = persona.soulId
                                voiceName = persona.voiceName
                                orbStyle = persona.orbStyle
                                viewModel.activatePersona(persona)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(persona.primaryColor)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = persona.name,
                                    color = if (isSelected) persona.primaryColor else AuraColors.InkPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = savedBanner) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AuraColors.MintPill,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Configuration saved. Reconnect Live to apply voice or persona updates.",
                    color = AuraColors.MintText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // 2. HERO IDENTITY CARD
        BentoCard(
            onClick = { activeSheet = "voice" },
            borderColor = AuraColors.LavenderCore.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniAuroraOrb(
                    pulse = orbPulse,
                    modifier = Modifier.size(58.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AURA OS",
                        color = AuraColors.InkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "$activeSoulShort · $voiceName Voice",
                        color = AuraColors.InkSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AuraColors.SkySoft
                    ) {
                        Text(
                            text = if (firebaseDbUrl.isNotBlank()) "Mobile + PC Ready" else "Mobile Live Ready",
                            color = AuraColors.LavenderDeep,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // 3. CLEAN FULL-WIDTH VERTICALLY SCROLLABLE CONTROL SECTIONS (ZERO CLIPPING OR OVERLAP)
        val wsLinked = workspaceBridgeUrl.trim().startsWith("https://")
        val bridgeReady = firebaseDbUrl.isNotBlank() && pcPairCode.isNotBlank()

        // CARD A: AI ENGINE & MULTI-KEY ROTATION POOL
        BentoCard(onClick = { activeSheet = "engine" }) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Engine & Key Pool", color = AuraColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (apiKey.isNotBlank()) AuraColors.MintPill else AuraColors.AmberPill
                    ) {
                        Text(
                            text = if (apiKey.isNotBlank()) "Connected" else "Add Key",
                            color = if (apiKey.isNotBlank()) AuraColors.MintText else AuraColors.AmberText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Smart Model Split & Auto-Rotation", color = AuraColors.InkSecondary, fontSize = 11.sp)
                    Switch(
                        checked = smartModelSplit,
                        onCheckedChange = { smartModelSplit = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AuraColors.LavenderCore)
                    )
                }
            }
        }

        // CARD B: GOOGLE WORKSPACE & YOUTUBE BRIDGE
        BentoCard(onClick = { activeSheet = "workspace" }) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Google Workspace & YouTube", color = AuraColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (wsLinked) AuraColors.MintPill else AuraColors.LavenderSoft
                    ) {
                        Text(
                            text = if (wsLinked) "6 Connected" else "Auto-Setup",
                            color = if (wsLinked) AuraColors.MintText else AuraColors.LavenderDeep,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // CARD C: WINDOWS PC BRIDGE (FIREBASE)
        BentoCard(onClick = { activeSheet = "pc" }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Windows PC Bridge", color = AuraColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (bridgeReady) AuraColors.MintPill else AuraColors.SoftInputBg
                ) {
                    Text(
                        text = if (bridgeReady) "Linked" else "Setup PC",
                        color = if (bridgeReady) AuraColors.MintText else AuraColors.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // CARD D: ORB VISUAL, AUTONOMY & SAFETY
        BentoCard(onClick = { activeSheet = "orb" }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    MiniAuroraOrb(pulse = orbPulse, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Orb Visual, Wake Word & Safety", color = AuraColors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text("Edit", color = AuraColors.LavenderDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 4. FULL-WIDTH VOICE & MOOD STUDIO BENTO CARD
        BentoCard(onClick = { activeSheet = "voice" }) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text("Voice & Mood Studio", color = AuraColors.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(AuraColors.LavenderDeep)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Active", color = AuraColors.InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Animated Multi-Ribbon Waveform Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            ) {
                val w = size.width
                val h = size.height
                val midY = h / 2f
                val waves = 4
                for (layer in 0 until waves) {
                    val path = Path()
                    val alpha = 0.28f + layer * 0.18f
                    val freq = 3.2f + layer * 0.6f
                    val phaseShift = wavePhase + layer * 0.8f
                    for (xInt in 0..80) {
                        val t = xInt / 80f
                        val x = t * w
                        val envelope = sin(t * Math.PI).toFloat()
                        val amp = (h * 0.42f) * envelope * (0.55f + 0.45f * sin(t * 7f - phaseShift))
                        val y = midY + sin(t * freq * Math.PI.toFloat() + phaseShift) * amp
                        if (xInt == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        brush = Brush.horizontalGradient(
                            listOf(
                                AuraColors.SkyMist.copy(alpha = alpha),
                                AuraColors.LavenderDeep.copy(alpha = alpha),
                                AuraColors.SkyMist.copy(alpha = alpha)
                            )
                        ),
                        style = Stroke(width = 2.4f, cap = StrokeCap.Round)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Female", "Male").forEach { g ->
                    val selected = voiceGenderFilter == g
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) AuraColors.LavenderSoft else AuraColors.SoftInputBg,
                        border = BorderStroke(1.dp, if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline),
                        modifier = Modifier.clickable {
                            voiceGenderFilter = g
                            activeSheet = "voice"
                        }
                    ) {
                        Text(
                            text = g,
                            color = if (selected) AuraColors.LavenderDeep else AuraColors.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            }
        }

        // 5. BOTTOM 2-COLUMN BENTO TILES: PERMISSIONS + SYSTEM & OTA
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // PERMISSIONS TILE WITH CIRCULAR RING
            BentoCard(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = { activeSheet = "permissions" }
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(56.dp)) {
                        val ratio = grantedCount.toFloat() / totalCount.toFloat()
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawArc(
                                color = AuraColors.SoftInputBg,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 9f, cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(listOf(AuraColors.SkyMist, AuraColors.LavenderDeep, AuraColors.SkyMist)),
                                startAngle = -90f,
                                sweepAngle = 360f * ratio,
                                useCenter = false,
                                style = Stroke(width = 9f, cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            text = "$grantedCount/$totalCount",
                            color = AuraColors.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text("Permissions", color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AuraColors.SoftInputBg,
                        border = BorderStroke(1.dp, AuraColors.BorderHairline),
                        modifier = Modifier.clickable {
                            onRequestRuntimePermissions(PermissionManager.getAllRuntimePermissions())
                        }
                    ) {
                        Text(
                            text = "1-Tap Grant",
                            color = AuraColors.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // SYSTEM & OTA TILE
            BentoCard(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = { activeSheet = "ota" }
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("System & OTA", color = AuraColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = AuraColors.InkPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (updateInfo?.available == true) AuraColors.LavenderDeep else AuraColors.SoftInputBg,
                        border = BorderStroke(1.dp, if (updateInfo?.available == true) AuraColors.LavenderDeep else AuraColors.BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.checkForAppUpdate(updateRepo.ifBlank { BuildConfig.UPDATE_REPO })
                                activeSheet = "ota"
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = if (updateInfo?.available == true) "Update Ready" else "Check Update",
                                color = if (updateInfo?.available == true) Color.White else AuraColors.InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 6. LIFETIME LICENSE & OWNER UPI AUTO-VERIFIER CARD
        val licState = remember(activeSheet) { AuraLicenseManager.loadState(context) }
        BentoCard(onClick = { activeSheet = "license" }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Lifetime License & Auto-UPI",
                        color = AuraColors.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (licState.isLifetimeActive) AuraColors.MintPill else AuraColors.LavenderSoft
                ) {
                    Text(
                        text = if (licState.isLifetimeActive) "LIFETIME" else "ACTIVATE",
                        color = if (licState.isLifetimeActive) AuraColors.MintText else AuraColors.LavenderDeep,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    // =========================================================================
    // MODAL BOTTOM SHEETS FOR EACH BENTO TILE (CLEAN, DEEP CONFIGURATION)
    // =========================================================================
    if (activeSheet != null) {
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = AuraColors.CardWhite,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeSheet) {
                    "license" -> {
                        val initLic = remember { AuraLicenseManager.loadState(context) }
                        var storeFbUrl by remember { mutableStateOf(initLic.storeFirebaseUrl) }
                        var licKeyIn by remember { mutableStateOf(initLic.licenseKey) }
                        var licEmailIn by remember { mutableStateOf(initLic.buyerEmail) }
                        var licStatusMsg by remember { mutableStateOf(if (initLic.isLifetimeActive) "Lifetime License Active (${initLic.licenseKey})" else "") }
                        var licBusy by remember { mutableStateOf(false) }
                        var ownerAutoOn by remember { mutableStateOf(initLic.merchantAutoVerifyEnabled) }
                        val licScope = rememberCoroutineScope()

                        SheetTitle("Lifetime License & Auto-UPI", "1-Device Lock & Owner Merchant Verifier")

                        OutlinedTextField(
                            value = storeFbUrl,
                            onValueChange = { storeFbUrl = it },
                            label = { Text("Store Firebase RTDB URL") },
                            placeholder = { Text("https://your-project-default-rtdb.firebaseio.com") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = licEmailIn,
                            onValueChange = { licEmailIn = it },
                            label = { Text("Buyer Email") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = licKeyIn,
                            onValueChange = { licKeyIn = it.uppercase() },
                            label = { Text("Lifetime License Key (AURA-LIFE-XXXX-XXXX)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                AuraLicenseManager.saveStoreFirebaseUrl(context, storeFbUrl)
                                licBusy = true
                                licStatusMsg = "Verifying Lifetime License..."
                                licScope.launch(Dispatchers.IO) {
                                    val (_, msg) = AuraLicenseManager.activateLifetimeLicense(context, licKeyIn, licEmailIn)
                                    withContext(Dispatchers.Main) {
                                        licBusy = false
                                        licStatusMsg = msg
                                    }
                                }
                            },
                            enabled = !licBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (licBusy) "Verifying..." else "Activate Lifetime License", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        if (licStatusMsg.isNotBlank()) {
                            Text(licStatusMsg, color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }

                        HorizontalDivider(color = AuraColors.BorderHairline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Owner UPI Auto-Verifier", color = AuraColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Turn ON only on merchant phone to auto-approve UPI payments from bank notifications", color = AuraColors.InkSecondary, fontSize = 11.sp)
                            }
                            Switch(
                                checked = ownerAutoOn,
                                onCheckedChange = { checked ->
                                    ownerAutoOn = checked
                                    AuraLicenseManager.saveStoreFirebaseUrl(context, storeFbUrl)
                                    AuraLicenseManager.setMerchantAutoVerify(context, checked)
                                }
                            )
                        }
                        if (initLic.lastMerchantMatchLog.isNotBlank()) {
                            Text("Last Auto-Verified: ${initLic.lastMerchantMatchLog}", color = AuraColors.MintText, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    "engine" -> {
                        SheetTitle("AI Engine & Swarm", "Gemini Live & Dual-Mode Providers")
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it; savedBanner = false },
                            label = { Text("Gemini API Key") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = AuraColors.InkSecondary
                                    )
                                }
                            },
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.testAndDiscoverModels(apiKey) },
                                enabled = !isTesting,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AuraColors.LavenderCore),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.Refresh, null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test API", color = AuraColors.LavenderDeep, fontSize = 12.sp)
                            }
                            Button(
                                onClick = { persistAll(); activeSheet = null },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Save & Close", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        discovery?.let { res ->
                            Text(res.message, color = if (res.ok) AuraColors.MintText else AuraColors.RoseText, fontSize = 11.sp)
                        }

                        val armedKeyCount = GeminiKeyPool.keyCount(savedSettings.copy(apiKey = apiKey, backupApiKeys = backupApiKeys))
                        Text(
                            text = "SEAMLESS NEURAL RELAY POOL ($armedKeyCount KEY${if (armedKeyCount == 1) "" else "S"} ARMED)",
                            color = AuraColors.MintText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = backupApiKeys,
                            onValueChange = { backupApiKeys = it; savedBanner = false },
                            label = { Text("Backup Gemini API Keys (comma or new-line)") },
                            placeholder = { Text("AIzaSy..., AIzaSy... (auto-rotates on rate limit)", fontSize = 11.sp, color = AuraColors.InkMuted) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("LIVE MODEL", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        val liveOptions = buildList {
                            AuraConfigStore.LIVE_MODEL_PRESETS.forEach { add(it.id to it.label) }
                            discovery?.liveModels?.forEach { m -> if (none { it.first == m }) add(m to m) }
                        }
                        liveOptions.take(5).forEach { (id, label) ->
                            SelectableRow(label = label, sub = id, selected = liveModel == id) { liveModel = id }
                        }

                        Text("SWARM BRAIN PROVIDER", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AuraConfigStore.SWARM_PROVIDERS.forEach { p ->
                                FilterChip(
                                    selected = swarmProvider == p.id,
                                    onClick = {
                                        swarmProvider = p.id
                                        if (p.defaultBaseUrl.isNotBlank()) externalBaseUrl = p.defaultBaseUrl
                                        if (p.defaultModel.isNotBlank()) externalModel = p.defaultModel
                                    },
                                    label = { Text(p.label, fontSize = 11.sp) },
                                    colors = softChipColors()
                                )
                            }
                        }
                        if (swarmProvider != "gemini") {
                            OutlinedTextField(
                                value = externalApiKey,
                                onValueChange = { externalApiKey = it },
                                label = { Text("${swarmProvider.uppercase()} API Key") },
                                singleLine = true,
                                visualTransformation = if (showExtKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showExtKey = !showExtKey }) {
                                        Icon(if (showExtKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = externalBaseUrl,
                                onValueChange = { externalBaseUrl = it },
                                label = { Text("Base URL") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = externalModel,
                                onValueChange = { externalModel = it },
                                label = { Text("Model ID") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        SoftToggleRow("Smart Model Split", "Fast Flash-Lite for routine UI steps", smartModelSplit) { smartModelSplit = it }
                        SoftToggleRow("Auto-Fallback Models", "Tries backup models automatically", autoFallback) { autoFallback = it }
                    }

                    "pc" -> {
                        SheetTitle("Windows PC Bridge", "Firebase Realtime DB remote control")
                        OutlinedTextField(
                            value = firebaseDbUrl,
                            onValueChange = { firebaseDbUrl = it },
                            label = { Text("Firebase Realtime DB URL") },
                            placeholder = { Text("https://your-project-rtdb.firebaseio.com", color = AuraColors.InkMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pcPairCode,
                                onValueChange = { pcPairCode = it },
                                label = { Text("Pair Code") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = firebaseAuthToken,
                                onValueChange = { firebaseAuthToken = it },
                                label = { Text("Auth Token") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.testPcBridge(savedSettings.copy(firebaseDbUrl = firebaseDbUrl, pcPairCode = pcPairCode, firebaseAuthToken = firebaseAuthToken))
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AuraColors.LavenderCore),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Test Connection", color = AuraColors.LavenderDeep, fontSize = 12.sp)
                            }
                            Button(
                                onClick = { persistAll(); activeSheet = null },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier.weight(0.8f)
                            ) {
                                Text("Save", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.runAutonomousSetup("firebase_pc"); activeSheet = null },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AuraColors.LavenderCore),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Let AURA Auto-Setup Firebase", color = AuraColors.LavenderDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (pcBridgeTestMsg.isNotBlank()) {
                            Text(pcBridgeTestMsg, color = AuraColors.MintText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    "workspace" -> {
                        SheetTitle("Google Workspace & YouTube", "Phone-Friendly No-PC Setup (6 Services)")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("Gmail", "Calendar", "YouTube", "Sheets", "Docs", "Drive").forEach { svc ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (workspaceBridgeUrl.startsWith("https://")) AuraColors.MintPill else AuraColors.SoftInputBg
                                ) {
                                    Text(
                                        text = svc,
                                        color = if (workspaceBridgeUrl.startsWith("https://")) AuraColors.MintText else AuraColors.InkSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { viewModel.runAutonomousSetup("google_workspace"); activeSheet = null },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintText),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Auto-Setup Google Workspace with AURA Swarm", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("OR MANUAL 3-TAP PHONE WIZARD", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val ensured = WorkspaceSetupHelper.copyReadyScriptToClipboard(context, workspaceBridgeToken)
                                    workspaceBridgeToken = ensured
                                    savedBanner = false
                                    workspaceWizardMsg = "Ready script copied with your secret token! Now tap Step 2."
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("1. Copy Script", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    WorkspaceSetupHelper.openAppsScriptCreatePage(context)
                                    workspaceWizardMsg = "Paste script, Deploy -> Web App (Anyone), copy /exec URL, then tap Step 3."
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AuraColors.LavenderCore),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("2. Open Script", color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val grabbed = WorkspaceSetupHelper.grabWebAppUrlFromClipboard(context)
                                if (grabbed != null) {
                                    workspaceBridgeUrl = grabbed
                                    savedBanner = false
                                    workspaceWizardMsg = "URL captured from clipboard! Tap Test & Save."
                                } else {
                                    workspaceWizardMsg = "No Apps Script /exec URL found in clipboard yet."
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AuraColors.LavenderCore),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("3. Grab Web App URL from Clipboard", color = AuraColors.LavenderDeep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (workspaceWizardMsg.isNotBlank()) {
                            Text(workspaceWizardMsg, color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }

                        OutlinedTextField(
                            value = workspaceBridgeUrl,
                            onValueChange = { workspaceBridgeUrl = it; savedBanner = false },
                            label = { Text("Apps Script Web App URL") },
                            placeholder = { Text("https://script.google.com/macros/s/.../exec", fontSize = 11.sp, color = AuraColors.InkMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = workspaceBridgeToken,
                            onValueChange = { workspaceBridgeToken = it; savedBanner = false },
                            label = { Text("Secret Token (Auto-Generated)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.testWorkspaceBridge(
                                        savedSettings.copy(
                                            workspaceBridgeUrl = workspaceBridgeUrl,
                                            workspaceBridgeToken = workspaceBridgeToken
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AuraColors.LavenderCore),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Test Connection", color = AuraColors.LavenderDeep, fontSize = 12.sp)
                            }
                            Button(
                                onClick = { persistAll(); activeSheet = null },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier.weight(0.8f)
                            ) {
                                Text("Save & Close", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        if (workspaceBridgeTestMsg.isNotBlank()) {
                            Text(workspaceBridgeTestMsg, color = AuraColors.MintText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    "orb" -> {
                        SheetTitle("3D Voice Orb Gallery & Safety", "Tap any 3D Soft-Color orb to apply live on Home")
                        AuraConfigStore.ORB_STYLES.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { style ->
                                    val selected = orbStyle == style.id
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = if (selected) AuraColors.LavenderSoft else Color.White.copy(alpha = 0.88f),
                                        border = BorderStroke(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                orbStyle = style.id
                                                viewModel.saveSettings(savedSettings.copy(orbStyle = style.id))
                                                savedBanner = true
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            AuraVoiceOrbPreview(
                                                orbStyle = style.id,
                                                modifier = Modifier.size(72.dp)
                                            )
                                            Text(
                                                text = style.label,
                                                color = if (selected) AuraColors.LavenderDeep else AuraColors.InkPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = style.subtitle,
                                                color = AuraColors.InkSecondary,
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp,
                                                maxLines = 2
                                            )
                                            if (selected) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = AuraColors.LavenderDeep
                                                ) {
                                                    Text(
                                                        text = "ACTIVE",
                                                        color = Color.White,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        SoftToggleRow("Floating Autonomous Orb", "Mini overlay while controlling apps", floatingOrb) { floatingOrb = it }
                        SoftToggleRow("Hands-Free Wake Word (Hey AURA)", "Wake AURA anytime by voice in background", wakeWordEnabled) { wakeWordEnabled = it }
                        SoftToggleRow("Proactive Wellness Guardian", "Screen-time & late-night break care", wellnessGuardian) { wellnessGuardian = it }
                        SoftToggleRow("WhatsApp & Message Co-Pilot", "Auto-announce incoming messages while Live", autoAnnounceNotif) { autoAnnounceNotif = it }
                        SoftToggleRow("Consciousness / Life-Partner Mode", "Proactive missing-you check-ins & real human bond", consciousnessMode) { consciousnessMode = it }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = sosContactName,
                                onValueChange = { sosContactName = it },
                                label = { Text("SOS Name") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = sosContactNumber,
                                onValueChange = { sosContactNumber = it },
                                label = { Text("SOS Phone") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = softFieldColors(),
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        Button(
                            onClick = { persistAll(); activeSheet = null },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply Visual & Safety", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    "voice" -> {
                        SheetTitle("Voice, Persona & Mood Studio", "6 Personas, 6 Moods & 29 Live Voices")
                        Text("PRIMARY VOICE LANGUAGE LOCK", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AuraConfigStore.LANGUAGE_PRESETS.forEach { lang ->
                                val sel = preferredLanguage == lang
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) AuraColors.LavenderDeep else AuraColors.SoftInputBg,
                                    modifier = Modifier.clickable { preferredLanguage = lang }
                                ) {
                                    Text(
                                        text = lang,
                                        color = if (sel) Color.White else AuraColors.InkPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Text("CHARACTER PERSONA", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        AuraMemoryStore.SOUL_PROFILES.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { soul ->
                                    val selected = soulId == soul.id
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) AuraColors.LavenderSoft else AuraColors.SoftInputBg,
                                        border = BorderStroke(1.dp, if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                soulId = soul.id
                                                voiceName = soul.defaultVoice
                                            }
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                text = "${soul.title.substringBefore(" —")} (${soul.genderTag.first()})",
                                                color = if (selected) AuraColors.LavenderDeep else AuraColors.InkPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = soul.title.substringAfter("— ", ""),
                                                color = AuraColors.InkSecondary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }

                        Text("MOOD STYLE", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AuraMemoryStore.MOOD_STYLES.forEach { m ->
                                FilterChip(
                                    selected = moodId == m.id,
                                    onClick = { moodId = m.id },
                                    label = { Text(m.title, fontSize = 11.sp) },
                                    colors = softChipColors()
                                )
                            }
                        }

                        SoftToggleRow("Dynamic Emotion & Smart Pause", "Waits patiently on mid-sentence pauses", dynamicEmotion) { dynamicEmotion = it }

                        Text("VOICE CATALOG ($voiceGenderFilter)", color = AuraColors.InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "Female", "Male").forEach { g ->
                                FilterChip(
                                    selected = voiceGenderFilter == g,
                                    onClick = { voiceGenderFilter = g },
                                    label = { Text(g, fontSize = 11.sp) },
                                    colors = softChipColors()
                                )
                            }
                        }
                        val filteredVoices = AuraConfigStore.ALL_VOICES.filter {
                            voiceGenderFilter == "All" || it.gender == voiceGenderFilter
                        }
                        filteredVoices.chunked(3).forEach { rowVoices ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowVoices.forEach { v ->
                                    val selected = voiceName == v.id
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) AuraColors.LavenderSoft else AuraColors.SoftInputBg,
                                        border = BorderStroke(1.dp, if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { voiceName = v.id }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = v.id,
                                                color = if (selected) AuraColors.LavenderDeep else AuraColors.InkPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(v.gender.first().toString(), color = AuraColors.InkSecondary, fontSize = 9.sp)
                                        }
                                    }
                                }
                                repeat(3 - rowVoices.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }

                        OutlinedTextField(
                            value = userName,
                            onValueChange = { userName = it },
                            label = { Text("Your Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = directive,
                            onValueChange = { directive = it },
                            label = { Text("Custom Directive") },
                            minLines = 2,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { persistAll(); activeSheet = null },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Voice & Persona", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    "permissions" -> {
                        SheetTitle("Autonomous Permissions ($grantedCount/$totalCount)", "Deep phone & system control")
                        Button(
                            onClick = { onRequestRuntimePermissions(PermissionManager.getAllRuntimePermissions()) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderSoft),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Grant All Runtime Permissions (1-Tap)", color = AuraColors.LavenderDeep, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AuraColors.AmberPill,
                            modifier = Modifier.fillMaxWidth().clickable { PermissionManager.openAppInfoForRestrictedSettings(context) }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = AuraColors.AmberText, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Android 13-15 Tip: If Accessibility is greyed out, tap here -> 3-dot menu -> Allow restricted settings.",
                                    color = AuraColors.AmberText,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        CollapsiblePermGroup("Core Autonomous", permissions.filter { it.category == PermissionCategory.CORE_AUTONOMOUS }, true) { item ->
                            if (item.isSpecialSetting) PermissionManager.openSpecialPermissionSettings(context, item.id)
                            else onRequestRuntimePermissions(item.runtimePermissions.toTypedArray())
                        }
                        CollapsiblePermGroup("System Privileged", permissions.filter { it.category == PermissionCategory.SYSTEM_PRIVILEGED }, false) { item ->
                            if (item.isSpecialSetting) PermissionManager.openSpecialPermissionSettings(context, item.id)
                            else onRequestRuntimePermissions(item.runtimePermissions.toTypedArray())
                        }
                        CollapsiblePermGroup("Communication & Sensors", permissions.filter { it.category == PermissionCategory.COMMUNICATION_SENSORS }, false) { item ->
                            if (item.isSpecialSetting) PermissionManager.openSpecialPermissionSettings(context, item.id)
                            else onRequestRuntimePermissions(item.runtimePermissions.toTypedArray())
                        }
                    }

                    "ota" -> {
                        SheetTitle("System & Instant OTA (v${BuildConfig.VERSION_NAME})", "Auto-syncs with GitHub Releases")
                        OutlinedTextField(
                            value = updateRepo,
                            onValueChange = { updateRepo = it },
                            label = { Text("GitHub Repo (owner/repo)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = softFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                persistAll()
                                viewModel.checkForAppUpdate(updateRepo.ifBlank { BuildConfig.UPDATE_REPO })
                            },
                            enabled = !isCheckingUpdate && !isDownloadingUpdate,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isCheckingUpdate) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                            else Icon(Icons.Rounded.Refresh, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check GitHub Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        updateInfo?.let { info ->
                            Text(info.message, color = if (info.available) AuraColors.LavenderDeep else AuraColors.MintText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (info.notes.isNotBlank() && info.available) {
                                Text(info.notes, color = AuraColors.InkSecondary, fontSize = 11.sp)
                            }
                            if (info.available) {
                                Button(
                                    onClick = { viewModel.installAvailableUpdate() },
                                    enabled = !isDownloadingUpdate,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintDot),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CloudDownload, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (isDownloadingUpdate) "Downloading ${(downloadProgress * 100).toInt()}%..." else "Download & Install Update",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                if (isDownloadingUpdate) {
                                    LinearProgressIndicator(
                                        progress = { downloadProgress },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                        color = AuraColors.MintDot,
                                        trackColor = AuraColors.SoftInputBg
                                    )
                                }
                            }
                        }
                        if (updateActionMsg.isNotBlank()) {
                            Text(updateActionMsg, color = AuraColors.InkSecondary, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun BentoCard(
    modifier: Modifier = Modifier,
    borderColor: Color = AuraColors.BorderHairline,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(24.dp), ambientColor = AuraColors.LavenderCore.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = AuraColors.CardWhite,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun MiniAuroraOrb(pulse: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = (size.minDimension / 2f) * pulse.coerceIn(0.85f, 1.0f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0F2FE),
                    Color(0xFF93C5FD),
                    Color(0xFFA5B4FC),
                    Color(0xFFC4B5FD)
                ),
                center = Offset(size.width * 0.35f, size.height * 0.35f),
                radius = radius * 1.4f
            ),
            radius = radius
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.65f), Color.Transparent)
            ),
            radius = radius * 0.72f,
            style = Stroke(width = 2.5f)
        )
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String) {
    Column {
        Text(title, color = AuraColors.InkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SelectableRow(label: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) AuraColors.LavenderSoft else AuraColors.SoftInputBg,
        border = BorderStroke(1.dp, if (selected) AuraColors.LavenderDeep else AuraColors.BorderHairline),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = if (selected) AuraColors.LavenderDeep else AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (selected) Icon(Icons.Rounded.Check, null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SoftToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = AuraColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AuraColors.LavenderCore)
        )
    }
}

@Composable
private fun CollapsiblePermGroup(
    heading: String,
    items: List<PermissionItemStatus>,
    initiallyExpanded: Boolean,
    onGrantClick: (PermissionItemStatus) -> Unit
) {
    if (items.isEmpty()) return
    var expanded by rememberSaveable(heading) { mutableStateOf(initiallyExpanded) }
    val readyCount = items.count { it.isGranted }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AuraColors.SoftInputBg,
        border = BorderStroke(1.dp, AuraColors.BorderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(heading, color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (readyCount == items.size) AuraColors.MintPill else AuraColors.CardWhite
                    ) {
                        Text(
                            "$readyCount/${items.size}",
                            color = if (readyCount == items.size) AuraColors.MintText else AuraColors.InkSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = AuraColors.InkSecondary, modifier = Modifier.size(18.dp))
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    items.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (item.isGranted) AuraColors.CardWhite else AuraColors.LavenderDeep,
                                modifier = Modifier.clickable { onGrantClick(item) }
                            ) {
                                Text(
                                    if (item.isGranted) "Manage" else "Enable",
                                    color = if (item.isGranted) AuraColors.InkSecondary else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                        if (idx < items.lastIndex) HorizontalDivider(color = AuraColors.BorderHairline, thickness = 0.7.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun softFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = AuraColors.SoftInputBg,
    unfocusedContainerColor = AuraColors.SoftInputBg,
    focusedBorderColor = AuraColors.LavenderCore,
    unfocusedBorderColor = AuraColors.BorderHairline,
    focusedTextColor = AuraColors.InkPrimary,
    unfocusedTextColor = AuraColors.InkPrimary,
    focusedLabelColor = AuraColors.LavenderDeep,
    unfocusedLabelColor = AuraColors.InkSecondary,
    cursorColor = AuraColors.LavenderDeep
)

@Composable
private fun softChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = AuraColors.LavenderSoft,
    selectedLabelColor = AuraColors.LavenderDeep,
    selectedTrailingIconColor = AuraColors.LavenderDeep,
    containerColor = AuraColors.SoftInputBg,
    labelColor = AuraColors.InkSecondary
)
