package com.auraos.tahir.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.auraos.tahir.system.AuraAiCursorOverlay
import com.auraos.tahir.system.PermissionManager
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.theme.AuraColors
import com.auraos.tahir.ui.theme.ClayCard

/**
 * AURA OS v13.3 — Colourful Claymorphism Flat Layer-by-Layer Scrollable Settings.
 * - ZERO nested modal popups: every section scrolls cleanly layer by layer.
 * - 1-Click Auto Calibrate + Save sticky clay header at top.
 * - Visual Presence (3D Orb / 2D Avatar, NO Humanoid) & 4-Agent Squad (MAYA, LYRA, NOVA, ULTRON) live right here.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    val workspaceBridgeTestMsg by viewModel.workspaceBridgeTestMsg.collectAsState()
    val brainSyncStatus by viewModel.brainSyncStatus.collectAsState()
    val directDriveConnected by viewModel.directDriveConnected.collectAsState()
    val directDriveEmail by viewModel.directDriveEmail.collectAsState()

    var apiKey by remember(savedSettings) { mutableStateOf(savedSettings.apiKey) }
    var backupApiKeys by remember(savedSettings) { mutableStateOf(savedSettings.backupApiKeys) }
    var liveModel by remember(savedSettings) { mutableStateOf(savedSettings.liveModel) }
    var swarmModel by remember(savedSettings) { mutableStateOf(savedSettings.swarmModel) }
    var autoFallback by remember(savedSettings) { mutableStateOf(savedSettings.autoFallback) }
    var operationMode by remember(savedSettings) { mutableStateOf(savedSettings.operationMode) }
    var soulId by remember(savedSettings) { mutableStateOf(savedSettings.soulId) }
    var voiceName by remember(savedSettings) { mutableStateOf(savedSettings.voiceName) }
    var moodId by remember(savedSettings) { mutableStateOf(savedSettings.moodId) }
    var voiceFilter by remember(savedSettings) { mutableStateOf(savedSettings.voiceFilter) }
    var preferredLanguage by remember(savedSettings) { mutableStateOf(savedSettings.preferredLanguage) }
    var dynamicEmotion by remember(savedSettings) { mutableStateOf(savedSettings.dynamicEmotionEnabled) }
    var liveCallAudioMode by remember(savedSettings) { mutableStateOf(savedSettings.liveCallAudioMode) }
    var consciousnessMode by remember(savedSettings) { mutableStateOf(savedSettings.consciousnessModeEnabled) }
    var floatingOrb by remember(savedSettings) { mutableStateOf(savedSettings.floatingOrbEnabled) }
    var aiCursorEnabled by remember(savedSettings) { mutableStateOf(savedSettings.aiCursorEnabled) }
    var aiCursorSizeDp by remember(savedSettings) { mutableFloatStateOf(savedSettings.aiCursorSizeDp.coerceIn(14f, 42f)) }
    var wakeWordEnabled by remember(savedSettings) { mutableStateOf(savedSettings.wakeWordEnabled) }
    var ownerVoiceLockEnabled by remember(savedSettings) { mutableStateOf(savedSettings.ownerVoiceLockEnabled) }
    var ownerVoiceStrictMode by remember(savedSettings) { mutableStateOf(savedSettings.ownerVoiceStrictMode) }
    val voiceGuardScope = rememberCoroutineScope()
    var isEnrollingVoice by remember { mutableStateOf(false) }
    var enrollProgress by remember { mutableFloatStateOf(0f) }
    var enrollStatusMsg by remember { mutableStateOf("") }
    var autoAnnounceNotif by remember(savedSettings) { mutableStateOf(savedSettings.autoAnnounceNotifications) }
    var wellnessGuardian by remember(savedSettings) { mutableStateOf(savedSettings.wellnessGuardianEnabled) }
    var userName by remember(savedSettings) { mutableStateOf(savedSettings.userName) }
    var directive by remember(savedSettings) { mutableStateOf(savedSettings.customDirective) }
    var sosContactName by remember(savedSettings) { mutableStateOf(savedSettings.sosContactName) }
    var sosContactNumber by remember(savedSettings) { mutableStateOf(savedSettings.sosContactNumber) }
    var workspaceBridgeUrl by remember(savedSettings) { mutableStateOf(savedSettings.workspaceBridgeUrl) }
    var workspaceBridgeToken by remember(savedSettings) { mutableStateOf(savedSettings.workspaceBridgeToken) }
    var directDriveClientId by remember(savedSettings) { mutableStateOf(savedSettings.directDriveOAuthClientId) }
    var directDriveClientSecret by remember(savedSettings) { mutableStateOf(savedSettings.directDriveOAuthClientSecret) }
    var showDriveSecret by remember { mutableStateOf(false) }
    var showAdvancedOAuth by remember { mutableStateOf(false) }
    var firebaseDbUrl by remember(savedSettings) { mutableStateOf(savedSettings.firebaseDbUrl) }
    var pcPairCode by remember(savedSettings) { mutableStateOf(savedSettings.pcPairCode) }
    var firebaseAuthToken by remember(savedSettings) { mutableStateOf(savedSettings.firebaseAuthToken) }
    var updateRepo by remember(savedSettings) { mutableStateOf(savedSettings.updateRepo) }
    var updateReleaseToken by remember(savedSettings) { mutableStateOf(savedSettings.updateReleaseToken) }
    var avatarVisualMode by remember(savedSettings) { mutableStateOf(savedSettings.avatarVisualMode) }
    var orbStyle by remember(savedSettings) { mutableStateOf(savedSettings.orbStyle) }
    var unlockAssistEnabled by remember(savedSettings) { mutableStateOf(savedSettings.unlockAssistEnabled) }
    var unlockMode by remember(savedSettings) { mutableStateOf(savedSettings.unlockMode) }
    var unlockSecret by remember(savedSettings) { mutableStateOf(savedSettings.unlockSecret) }
    var showUnlockSecret by remember { mutableStateOf(false) }

    var showKey by remember { mutableStateOf(false) }
    var savedTick by remember { mutableStateOf(false) }
    var activeCategory by remember { mutableStateOf<String?>(null) }



    fun persistAll() {
        viewModel.saveSettings(
            savedSettings.copy(
                apiKey = apiKey.trim(),
                backupApiKeys = backupApiKeys.trim(),
                liveModel = liveModel,
                swarmModel = swarmModel,
                autoFallback = autoFallback,
                operationMode = operationMode,
                soulId = soulId,
                voiceName = voiceName,
                moodId = moodId,
                voiceFilter = voiceFilter,
                preferredLanguage = preferredLanguage,
                dynamicEmotionEnabled = dynamicEmotion,
                liveCallAudioMode = liveCallAudioMode,
                consciousnessModeEnabled = consciousnessMode,
                floatingOrbEnabled = floatingOrb,
                aiCursorEnabled = aiCursorEnabled,
                aiCursorSizeDp = aiCursorSizeDp.coerceIn(14f, 42f),
                wakeWordEnabled = wakeWordEnabled,
                ownerVoiceLockEnabled = ownerVoiceLockEnabled,
                ownerVoiceStrictMode = ownerVoiceStrictMode,
                autoAnnounceNotifications = autoAnnounceNotif,
                wellnessGuardianEnabled = wellnessGuardian,
                userName = userName.trim().ifBlank { "Tahir" },
                customDirective = directive.trim(),
                sosContactName = sosContactName.trim(),
                sosContactNumber = sosContactNumber.trim(),
                workspaceBridgeUrl = workspaceBridgeUrl.trim(),
                workspaceBridgeToken = workspaceBridgeToken.trim(),
                directDriveOAuthClientId = directDriveClientId.trim(),
                directDriveOAuthClientSecret = directDriveClientSecret.trim(),
                firebaseDbUrl = firebaseDbUrl.trim(),
                pcPairCode = pcPairCode.trim().ifBlank { "AURA-PC-01" },
                firebaseAuthToken = firebaseAuthToken.trim(),
                updateRepo = updateRepo.trim().ifBlank { BuildConfig.UPDATE_REPO },
                updateReleaseToken = updateReleaseToken.trim(),
                avatarVisualMode = avatarVisualMode,
                orbStyle = orbStyle,
                unlockAssistEnabled = unlockAssistEnabled,
                unlockMode = unlockMode,
                unlockSecret = unlockSecret.filter { it.isDigit() }.take(12)
            )
        )
        savedTick = true
    }

    val grantedCount = permissions.count { it.isGranted }
    val totalCount = permissions.size.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        AuraColors.CanvasPearl,
                        AuraColors.ClayLavender.copy(alpha = 0.45f),
                        AuraColors.CanvasMist
                    )
                )
            )
            .statusBarsPadding()
    ) {
        // STICKY COLOURFUL CLAY TOP BAR: Title + 1-Click Auto Calibrate + Save
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val headerTitle = when (activeCategory) {
                "agents" -> "Agents & Emotions"
                "visual" -> "Visual & Avatar"
                "models" -> "AI Models & Keys"
                "language" -> "Language & Profile"
                "permissions" -> "Permissions"
                "system" -> "System & Wellness"
                "workspace" -> "Workspace & PC"
                "updates" -> "Updates & About"
                else -> "Settings"
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                if (activeCategory != null || onBack != null) {
                    Surface(
                        shape = CircleShape,
                        color = AuraColors.CardWhite,
                        border = BorderStroke(1.5.dp, Color.White),
                        modifier = Modifier
                            .size(38.dp)
                            .shadow(6.dp, CircleShape, ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.18f))
                            .clip(CircleShape)
                            .clickable {
                                if (activeCategory != null) {
                                    activeCategory = null
                                } else {
                                    onBack?.invoke()
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = AuraColors.InkPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = headerTitle,
                    color = AuraColors.InkPrimary,
                    fontSize = if (activeCategory != null) 17.sp else 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Save Clay Pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AuraColors.LavenderDeep,
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(20.dp), ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.35f))
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { persistAll() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (savedTick) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = if (savedTick) "Saved" else "Save",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // LAYER-BY-LAYER SCROLLABLE CLAYMORPHISM SECTIONS (ZERO NESTED POPUPS)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(2.dp))

            when (activeCategory) {
                null -> {
                    val activeAgentName = AuraPersonaSquad.ALL_PERSONAS.firstOrNull { it.soulId == soulId }?.name ?: "MAYA"
                    val activeMoodTitle = AuraMemoryStore.getMoodById(moodId).title
                    val visualSummary = when (avatarVisualMode.lowercase()) {
                        "2d" -> "2D Live2D Avatar · Active"
                        "3d" -> "3D Tactical HUD · Active"
                        "orb" -> "Glowing Energy Orb · Active"
                        else -> "Auto (2D Live2D / 3D HUD / Orb)"
                    }
                    val grantedCount = permissions.count { it.isGranted }
                    val totalPerms = permissions.size

                    ClayMenuButtonCard(
                        title = "Agents & Emotions",
                        subtitle = "$activeAgentName · $activeMoodTitle",
                        icon = Icons.Rounded.Favorite,
                        containerColor = AuraColors.ClayCoral,
                        accentColor = AuraColors.RoseText,
                        onClick = { activeCategory = "agents" }
                    )
                    ClayMenuButtonCard(
                        title = "Visual & Avatar",
                        subtitle = visualSummary,
                        icon = Icons.Rounded.AutoAwesome,
                        containerColor = AuraColors.ClayLavender,
                        accentColor = AuraColors.LavenderDeep,
                        onClick = { activeCategory = "visual" }
                    )
                    ClayMenuButtonCard(
                        title = "Voice Enrollment & Wake",
                        subtitle = if (wakeWordEnabled) "Voiceprint Active · Offline Wake Word" else "Enroll My Voice (5s) · Owner Voice Lock",
                        icon = Icons.Rounded.RecordVoiceOver,
                        containerColor = AuraColors.ClayAmber,
                        accentColor = AuraColors.AmberText,
                        onClick = { activeCategory = "system" }
                    )
                    ClayMenuButtonCard(
                        title = "AI Models & Keys",
                        subtitle = "$liveModel · ${if (apiKey.isNotBlank()) "Key Ready" else "Add API Key"}",
                        icon = Icons.Rounded.Memory,
                        containerColor = AuraColors.ClaySky,
                        accentColor = Color(0xFF0284C7),
                        onClick = { activeCategory = "models" }
                    )
                    ClayMenuButtonCard(
                        title = "Language & Profile",
                        subtitle = "$preferredLanguage · $userName",
                        icon = Icons.Rounded.Translate,
                        containerColor = AuraColors.ClayCoral,
                        accentColor = Color(0xFFDB2777),
                        onClick = { activeCategory = "language" }
                    )
                    ClayMenuButtonCard(
                        title = "Permissions",
                        subtitle = "$grantedCount of $totalPerms Permissions Active",
                        icon = Icons.Rounded.VerifiedUser,
                        containerColor = AuraColors.ClayMint,
                        accentColor = AuraColors.MintText,
                        onClick = { activeCategory = "permissions" }
                    )
                    ClayMenuButtonCard(
                        title = "System & Wellness",
                        subtitle = "Floating Orb · Wake Word · Wellness · SOS",
                        icon = Icons.Rounded.Tune,
                        containerColor = AuraColors.ClayAmber,
                        accentColor = AuraColors.AmberText,
                        onClick = { activeCategory = "system" }
                    )
                    ClayMenuButtonCard(
                        title = "Workspace & PC",
                        subtitle = "Google Bridge · Firebase PC · Cloud Brain",
                        icon = Icons.Rounded.CloudSync,
                        containerColor = AuraColors.ClayLavender,
                        accentColor = AuraColors.LavenderDeep,
                        onClick = { activeCategory = "workspace" }
                    )
                    ClayMenuButtonCard(
                        title = "Updates & About",
                        subtitle = "AURA OS v${BuildConfig.VERSION_NAME} · Check OTA",
                        icon = Icons.Rounded.CloudDownload,
                        containerColor = AuraColors.ClayPeach,
                        accentColor = Color(0xFFEA580C),
                        onClick = { activeCategory = "updates" }
                    )
                }

                "visual" -> {
            // ---------------------------------------------------------
            // LAYER 1: VISUAL PRESENCE & MODE (Lavender Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayLavender,
                shadowTint = AuraColors.LavenderDeep
            ) {
                ClaySectionTitle("Visual Presence & Mode", AuraColors.LavenderDeep)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf("orb" to "3D Orb", "2d" to "2D Avatar").forEach { (id, label) ->
                        val sel = if (id == "orb") {
                            avatarVisualMode.equals("orb", ignoreCase = true) || avatarVisualMode.equals("3d", ignoreCase = true)
                        } else {
                            !avatarVisualMode.equals("orb", ignoreCase = true) && !avatarVisualMode.equals("3d", ignoreCase = true)
                        }
                        ClayChoicePill(
                            label = label,
                            selected = sel,
                            activeColor = Color(0xFFEA580C),
                            onClick = {
                                avatarVisualMode = id
                                savedTick = false
                                viewModel.setAvatarVisualMode(id)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                // Mobile Mode vs PC Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf("mobile" to "Mobile Mode", "pc" to "PC Mode").forEach { (id, label) ->
                        val sel = operationMode == id
                        ClayChoicePill(
                            label = label,
                            selected = sel,
                            activeColor = Color(0xFF0284C7),
                            onClick = {
                                operationMode = id
                                savedTick = false
                                viewModel.setOperationMode(id)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "3D Orb Showcase (Tap Orb to Switch)",
                    color = AuraColors.InkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(10.dp))

                // Featured Large Live Preview Card (Original AuraVoiceOrbPreview)
                val activeOrbMeta = AuraConfigStore.ORB_STYLES.firstOrNull { it.id == orbStyle }
                    ?: AuraConfigStore.ORB_STYLES.first()
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = AuraColors.CardWhite,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.22f))
                        .clip(RoundedCornerShape(26.dp))
                        .clickable {
                            val list = AuraConfigStore.ORB_STYLES
                            val idx = list.indexOfFirst { it.id == orbStyle }.coerceAtLeast(0)
                            val nextOrb = list[(idx + 1) % list.size]
                            orbStyle = nextOrb.id
                            avatarVisualMode = "orb"
                            savedTick = false
                            viewModel.setOrbStyle(nextOrb.id)
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        com.auraos.tahir.ui.components.AuraVoiceOrbPreview(
                            orbStyle = activeOrbMeta.id,
                            modifier = Modifier.size(168.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = activeOrbMeta.label,
                            color = AuraColors.InkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = activeOrbMeta.subtitle,
                            color = AuraColors.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 2-Column Original 12-Orb Gallery Grid
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AuraConfigStore.ORB_STYLES.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { item ->
                                val isPicked = orbStyle.equals(item.id, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isPicked) Color(0xFFEA580C) else Color.White,
                                    border = BorderStroke(1.2.dp, if (isPicked) Color(0xFFEA580C) else Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .shadow(
                                            elevation = if (isPicked) 8.dp else 4.dp,
                                            shape = RoundedCornerShape(20.dp),
                                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.18f)
                                        )
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable {
                                            orbStyle = item.id
                                            avatarVisualMode = "orb"
                                            savedTick = false
                                            viewModel.setOrbStyle(item.id)
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        com.auraos.tahir.ui.components.AuraVoiceOrbPreview(
                                            orbStyle = item.id,
                                            modifier = Modifier.size(72.dp)
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = item.label,
                                            color = if (isPicked) Color.White else AuraColors.InkPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = item.subtitle,
                                            color = if (isPicked) Color.White.copy(alpha = 0.88f) else AuraColors.InkMuted,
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
                }


            }


                }

                "agents" -> {
            // ---------------------------------------------------------
            // LAYER 2: 4-AGENT SQUAD & MOOD (Coral Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayCoral,
                shadowTint = AuraColors.RoseText
            ) {
                ClaySectionTitle("7-Agent Living Squad & Mood", AuraColors.RoseText)
                Spacer(Modifier.height(10.dp))

                // 2x2 Grid of 4 Agents (MAYA, LYRA, NOVA, ULTRON)
                val squad = AuraPersonaSquad.ALL_PERSONAS
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    squad.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { agent ->
                                val selected = soulId == agent.soulId
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = if (selected) agent.primaryColor else AuraColors.CardWhite,
                                    border = BorderStroke(1.5.dp, Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .shadow(
                                            elevation = if (selected) 10.dp else 5.dp,
                                            shape = RoundedCornerShape(22.dp),
                                            ambientColor = agent.primaryColor.copy(alpha = 0.25f)
                                        )
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable {
                                            soulId = agent.soulId
                                            voiceName = agent.voiceName
                                            savedTick = false
                                            viewModel.activatePersona(agent)
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = agent.name,
                                            color = if (selected) Color.White else AuraColors.InkPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${agent.gender} · ${agent.role}",
                                            color = if (selected) Color.White.copy(alpha = 0.88f) else AuraColors.InkSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Active Mood",
                    color = AuraColors.InkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AuraMemoryStore.MOOD_STYLES.forEach { mood ->
                        val sel = moodId == mood.id
                        ClaySmallChip(
                            label = mood.title,
                            selected = sel,
                            activeColor = AuraColors.RoseText,
                            onClick = {
                                moodId = mood.id
                                savedTick = false
                            }
                        )
                    }
                }


                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Studio Voice Filter",
                    color = AuraColors.InkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AuraConfigStore.VOICE_FILTER_PRESETS.forEach { (id, label) ->
                        ClaySmallChip(
                            label = label,
                            selected = voiceFilter == id,
                            activeColor = AuraColors.RoseText,
                            onClick = {
                                voiceFilter = id
                                savedTick = false
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                ClayToggleRow("Dynamic Emotion", dynamicEmotion) { dynamicEmotion = it; savedTick = false }
                ClayToggleRow("Life-Partner Consciousness", consciousnessMode) { consciousnessMode = it; savedTick = false }
                ClayToggleRow("Live Call Speaker Bar (Hardware AEC)", liveCallAudioMode) { liveCallAudioMode = it; savedTick = false }
            }


                }

                "language" -> {
                    ClayCard(
                        containerColor = AuraColors.ClayCoral,
                        shadowTint = Color(0xFFDB2777)
                    ) {
                        ClaySectionTitle("Language & Personal Profile", Color(0xFFDB2777))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Preferred Language",
                            color = AuraColors.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            AuraConfigStore.LANGUAGE_PRESETS.forEach { lang ->
                                ClaySmallChip(
                                    label = lang,
                                    selected = preferredLanguage.equals(lang, ignoreCase = true),
                                    activeColor = Color(0xFFDB2777),
                                    onClick = {
                                        preferredLanguage = lang
                                        savedTick = false
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        ClayInputField(
                            value = userName,
                            onValueChange = { userName = it; savedTick = false },
                            label = "Your Name"
                        )
                        Spacer(Modifier.height(10.dp))
                        ClayInputField(
                            value = directive,
                            onValueChange = { directive = it; savedTick = false },
                            label = "Custom Personality / Relationship Directive"
                        )
                    }
                }

                "models" -> {
            // ---------------------------------------------------------
            // LAYER 3: GEMINI AI ENGINE & API KEYS (Sky Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClaySky,
                shadowTint = Color(0xFF0284C7)
            ) {
                ClaySectionTitle("Gemini AI Engine", Color(0xFF0284C7))
                Spacer(Modifier.height(10.dp))

                ClayInputField(
                    value = apiKey,
                    onValueChange = { apiKey = it; savedTick = false },
                    label = "Primary Gemini API Key",
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle Key",
                                tint = AuraColors.InkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                )

                Spacer(Modifier.height(8.dp))
                ClayInputField(
                    value = backupApiKeys,
                    onValueChange = { backupApiKeys = it; savedTick = false },
                    label = "Backup API Keys (comma separated)"
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.testAndDiscoverModels(apiKey) },
                        enabled = !isTesting && apiKey.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = if (isTesting) "Scanning..." else "Discover Models",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    discovery?.let { d ->
                        Text(
                            text = if (d.ok) "${d.liveModels.size} Live Ready" else d.message.take(40),
                            color = if (d.ok) AuraColors.MintText else AuraColors.RoseText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Live Voice Model", color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AuraConfigStore.LIVE_MODEL_PRESETS.forEach { preset ->
                        ClaySmallChip(
                            label = preset.label.substringBefore(" ("),
                            selected = liveModel == preset.id,
                            activeColor = Color(0xFF0284C7),
                            onClick = { liveModel = preset.id; savedTick = false }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Fast Action Model", color = AuraColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AuraConfigStore.SWARM_MODEL_PRESETS.forEach { preset ->
                        ClaySmallChip(
                            label = preset.label.substringBefore(" ("),
                            selected = swarmModel == preset.id,
                            activeColor = Color(0xFF0284C7),
                            onClick = { swarmModel = preset.id; savedTick = false }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                ClayToggleRow("Auto Fallback Model Relay", autoFallback) { autoFallback = it; savedTick = false }
            }


                }

                "permissions" -> {
            // ---------------------------------------------------------
            // LAYER 4: PERMISSIONS & QUICK ACCESS (Mint Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayMint,
                shadowTint = AuraColors.MintText
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClaySectionTitle("Permissions ($grantedCount/$totalCount)", AuraColors.MintText)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AuraColors.MintText,
                            modifier = Modifier.clickable {
                                onRequestRuntimePermissions(PermissionManager.getAllRuntimePermissions())
                            }
                        ) {
                            Text(
                                text = "Grant All",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = AuraColors.CardWhite,
                            modifier = Modifier
                                .size(28.dp)
                                .clickable { viewModel.refreshPermissions() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh",
                                    tint = AuraColors.MintText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    permissions.forEach { perm ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AuraColors.CardWhite,
                            border = BorderStroke(1.dp, Color.White)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = perm.title,
                                    color = AuraColors.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (perm.isGranted) AuraColors.MintPill else AuraColors.AmberPill,
                                    modifier = Modifier.clickable {
                                        if (!perm.isGranted) {
                                            if (perm.isSpecialSetting) {
                                                PermissionManager.openSpecialPermissionSettings(context, perm.id)
                                            } else if (perm.runtimePermissions.isNotEmpty()) {
                                                onRequestRuntimePermissions(perm.runtimePermissions.toTypedArray())
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (perm.isGranted) "Active" else "Enable",
                                        color = if (perm.isGranted) AuraColors.MintText else AuraColors.AmberText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }


                }

                "system" -> {
            // ---------------------------------------------------------
            // LAYER 5: SYSTEM, WAKE WORD & WELLNESS (Amber Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayAmber,
                shadowTint = AuraColors.AmberText
            ) {
                ClaySectionTitle("System & Hands-Free", AuraColors.AmberText)
                Spacer(Modifier.height(6.dp))
                ClayToggleRow("Floating Orb Overlay", floatingOrb) { floatingOrb = it; savedTick = false }
                ClayToggleRow("AI Screen Cursor", aiCursorEnabled) { enabled ->
                    aiCursorEnabled = enabled
                    AuraAiCursorOverlay.applySettings(context, enabled, aiCursorSizeDp)
                    savedTick = false
                }
                if (aiCursorEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cursor Size",
                                color = AuraColors.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${aiCursorSizeDp.roundToInt()} dp",
                                color = AuraColors.AmberText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = aiCursorSizeDp,
                            onValueChange = { newVal ->
                                aiCursorSizeDp = newVal.coerceIn(14f, 42f)
                                savedTick = false
                            },
                            onValueChangeFinished = {
                                AuraAiCursorOverlay.applySettings(context, aiCursorEnabled, aiCursorSizeDp)
                            },
                            valueRange = 14f..42f,
                            colors = SliderDefaults.colors(
                                thumbColor = AuraColors.AmberText,
                                activeTrackColor = AuraColors.AmberText,
                                inactiveTrackColor = Color.White.copy(alpha = 0.65f)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("Small" to 16f, "Medium" to 22f, "Large" to 32f, "XL" to 40f).forEach { (label, presetDp) ->
                                val selected = kotlin.math.abs(aiCursorSizeDp - presetDp) <= 1.5f
                                Surface(
                                    color = if (selected) AuraColors.AmberText else Color.White.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            aiCursorSizeDp = presetDp
                                            AuraAiCursorOverlay.applySettings(context, aiCursorEnabled, presetDp)
                                            savedTick = false
                                        }
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color.White else AuraColors.InkPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AuraColors.CardWhite.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, AuraColors.SkyText.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        ClayToggleRow("Hands-Free Screen Unlock", unlockAssistEnabled) {
                            unlockAssistEnabled = it
                            savedTick = false
                        }
                        Text(
                            text = "Optional PIN or 3x3 Pattern (1-9) stored locally with AES-256 encryption. Used only when you ask AURA to unlock your phone via Accessibility.",
                            color = AuraColors.InkSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                        if (unlockAssistEnabled) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ClayChoicePill(
                                    label = "PIN Code",
                                    selected = unlockMode != "pattern",
                                    activeColor = AuraColors.SkyText,
                                    onClick = { unlockMode = "pin"; savedTick = false },
                                    modifier = Modifier.weight(1f)
                                )
                                ClayChoicePill(
                                    label = "3x3 Pattern",
                                    selected = unlockMode == "pattern",
                                    activeColor = AuraColors.SkyText,
                                    onClick = { unlockMode = "pattern"; savedTick = false },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (unlockMode != "pattern") {
                                OutlinedTextField(
                                    value = unlockSecret,
                                    onValueChange = { raw ->
                                        unlockSecret = raw.filter { it.isDigit() }.take(12)
                                        savedTick = false
                                    },
                                    label = { Text("Device Lock PIN (4-12 digits)", fontSize = 12.sp) },
                                    singleLine = true,
                                    visualTransformation = if (showUnlockSecret) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showUnlockSecret = !showUnlockSecret }) {
                                            Icon(
                                                imageVector = if (showUnlockSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = null,
                                                tint = AuraColors.InkSecondary
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = AuraColors.SkyText,
                                        unfocusedBorderColor = AuraColors.InkSecondary.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = if (unlockSecret.isBlank()) "Tap dots 1 to 9 in your unlock pattern order:"
                                    else "Pattern saved: ${if (showUnlockSecret) unlockSecret.toCharArray().joinToString("-") else "*".repeat(unlockSecret.length)} (${unlockSecret.length} dots)",
                                    color = AuraColors.InkPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(8.dp))
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    for (row in 0..2) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                            for (col in 0..2) {
                                                val dotNum = (row * 3 + col + 1).toString()
                                                val orderIdx = unlockSecret.indexOf(dotNum)
                                                val selected = orderIdx >= 0
                                                Surface(
                                                    shape = CircleShape,
                                                    color = if (selected) AuraColors.SkyText else AuraColors.ClaySky,
                                                    border = BorderStroke(1.5.dp, AuraColors.SkyText.copy(alpha = if (selected) 1f else 0.35f)),
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .clickable {
                                                            if (!selected && unlockSecret.length < 9) {
                                                                unlockSecret += dotNum
                                                                savedTick = false
                                                            }
                                                        }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = if (selected) "${orderIdx + 1}" else dotNum,
                                                            color = if (selected) Color.White else AuraColors.SkyText,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.ExtraBold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = AuraColors.ClaySky,
                                        modifier = Modifier.clickable { showUnlockSecret = !showUnlockSecret }
                                    ) {
                                        Text(
                                            text = if (showUnlockSecret) "Hide Sequence" else "Show Sequence",
                                            color = AuraColors.SkyText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = AuraColors.ClayAmber,
                                        modifier = Modifier.clickable {
                                            unlockSecret = ""
                                            savedTick = false
                                        }
                                    ) {
                                        Text(
                                            text = "Clear Pattern",
                                            color = AuraColors.AmberText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                ClayToggleRow("Auto-Announce Messages", autoAnnounceNotif) { autoAnnounceNotif = it; savedTick = false }

                Spacer(Modifier.height(8.dp))
                ClayInputField(
                    value = userName,
                    onValueChange = { userName = it; savedTick = false },
                    label = "Your Name"
                )
                Spacer(Modifier.height(8.dp))
                ClayInputField(
                    value = directive,
                    onValueChange = { directive = it; savedTick = false },
                    label = "Custom Directive"
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClayInputField(
                        value = sosContactName,
                        onValueChange = { sosContactName = it; savedTick = false },
                        label = "SOS Name",
                        modifier = Modifier.weight(1f)
                    )
                    ClayInputField(
                        value = sosContactNumber,
                        onValueChange = { sosContactNumber = it; savedTick = false },
                        label = "SOS Number",
                        modifier = Modifier.weight(1f)
                    )
                }
            }


                }

                "workspace" -> {
            // ---------------------------------------------------------
            // LAYER 6: WORKSPACE & PC BRIDGE (Lavender Clay)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayLavender,
                shadowTint = AuraColors.LavenderDeep
            ) {
                ClaySectionTitle("Direct Google Drive Brain (AURA_OS_Brain)", AuraColors.LavenderDeep)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (directDriveConnected) {
                        val who = directDriveEmail.ifBlank { "Google Drive" }
                        "Connected: $who (Folder: AURA_OS_Brain)"
                    } else {
                        "1-Tap Google Sign-In: automatically creates AURA_OS_Brain in your Google Drive and restores all memories on any new phone."
                    },
                    color = if (directDriveConnected) AuraColors.MintText else AuraColors.InkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!directDriveConnected) {
                        ClayActionPill("Connect Gmail Drive", AuraColors.LavenderDeep) {
                            persistAll()
                            viewModel.connectDirectDriveOAuth(directDriveClientId, directDriveClientSecret)
                        }
                    } else {
                        ClayActionPill("Disconnect Drive", AuraColors.AmberText) {
                            viewModel.disconnectDirectDrive()
                        }
                    }
                    ClayActionPill("Train & Sync Brain", AuraColors.MintText) {
                        viewModel.syncBrainToDrive()
                    }
                    ClayActionPill("Restore Brain", Color(0xFF0284C7)) {
                        viewModel.restoreBrainFromDrive()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (showAdvancedOAuth) "Hide Advanced OAuth Config" else "Advanced OAuth Config (Developer)",
                    color = AuraColors.LavenderDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { showAdvancedOAuth = !showAdvancedOAuth }
                )
                if (showAdvancedOAuth) {
                    Spacer(Modifier.height(8.dp))
                    ClayInputField(
                        value = directDriveClientId,
                        onValueChange = { directDriveClientId = it; savedTick = false },
                        label = "Google OAuth Client ID (Desktop/Installed)"
                    )
                    Spacer(Modifier.height(8.dp))
                    ClayInputField(
                        value = directDriveClientSecret,
                        onValueChange = { directDriveClientSecret = it; savedTick = false },
                        label = "Google OAuth Client Secret (Desktop)",
                        visualTransformation = if (showDriveSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showDriveSecret = !showDriveSecret }) {
                                Icon(
                                    imageVector = if (showDriveSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle Secret",
                                    tint = AuraColors.InkSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    )
                }

            }


                }

                "updates" -> {
            // ---------------------------------------------------------
            // LAYER 7: SOFTWARE UPDATE & ABOUT AURA OS (Repo Hidden)
            // ---------------------------------------------------------
            ClayCard(
                containerColor = AuraColors.ClayPeach,
                shadowTint = Color(0xFFEA580C)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClaySectionTitle("Software Update", Color(0xFFEA580C))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AuraColors.CardWhite
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = Color(0xFFEA580C),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Official AURA OS OTA channel. Verified updates install directly with automatic version matching.",
                    color = AuraColors.InkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { persistAll(); viewModel.checkForAppUpdate(BuildConfig.UPDATE_REPO, "") },
                        enabled = !isCheckingUpdate,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA580C))
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isCheckingUpdate) "Checking..." else "Check Update",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (updateInfo?.available == true) {
                        Button(
                            onClick = { viewModel.installAvailableUpdate() },
                            enabled = !isDownloadingUpdate,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintText)
                        ) {
                            Text("Install ${updateInfo?.versionName}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (isDownloadingUpdate) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = Color(0xFFEA580C),
                        trackColor = AuraColors.CardWhite
                    )
                }
                if (updateActionMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(updateActionMsg, color = AuraColors.MintText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(14.dp))

            ClayCard(
                containerColor = AuraColors.ClaySky,
                shadowTint = AuraColors.SkyText
            ) {
                ClaySectionTitle("About AURA OS", AuraColors.SkyText)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "AURA OS v${BuildConfig.VERSION_NAME} is an autonomous Android AI companion engineered for real-time voice conversation, pixel-accurate screen automation, and long-term neural memory.",
                    color = AuraColors.InkPrimary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(10.dp))
                val features = listOf(
                    "High-Voltage 3D GPU Cores for ULTRON, JARVIS, and ARGUS plus expressive Live2D companions",
                    "24-Step Dynamic Screen Automation for any installed app with zero hardcoded package limits",
                    "Cute Sky-Drive AI Cursor that stays active throughout live voice sessions",
                    "AES-256 Encrypted Hands-Free Screen Unlock Assist (PIN & 3x3 Pattern)",
                    "Google Drive Neural Brain Sync, PC Bridge, and Seamless Multi-Model Fallback"
                )
                features.forEach { feat ->
                    Row(
                        modifier = Modifier.padding(vertical = 3.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(AuraColors.SkyText)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = feat,
                            color = AuraColors.InkSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ClaySectionTitle(title: String, tint: Color) {
    Text(
        text = title,
        color = tint,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.4.sp
    )
}

@Composable
private fun ClayChoicePill(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) activeColor else AuraColors.CardWhite,
        border = BorderStroke(1.5.dp, Color.White),
        modifier = modifier
            .shadow(
                elevation = if (selected) 9.dp else 4.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = activeColor.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) Color.White else AuraColors.InkPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun ClaySmallChip(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) activeColor else AuraColors.CardWhite,
        border = BorderStroke(1.dp, Color.White),
        modifier = Modifier
            .shadow(if (selected) 6.dp else 2.dp, RoundedCornerShape(16.dp), ambientColor = activeColor.copy(alpha = 0.2f))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else AuraColors.InkPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ClayActionPill(label: String, color: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
        modifier = Modifier
            .shadow(6.dp, RoundedCornerShape(16.dp), ambientColor = color.copy(alpha = 0.28f))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun ClayToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = AuraColors.InkPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AuraColors.LavenderDeep,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = AuraColors.InkMuted.copy(alpha = 0.35f)
            )
        )
    }
}

@Composable
private fun ClayInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
        singleLine = true,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = AuraColors.CardWhite,
            unfocusedContainerColor = AuraColors.CardWhite,
            focusedBorderColor = AuraColors.LavenderDeep,
            unfocusedBorderColor = Color.White,
            focusedTextColor = AuraColors.InkPrimary,
            unfocusedTextColor = AuraColors.InkPrimary
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ClayMenuButtonCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = containerColor,
        border = BorderStroke(1.5.dp, Color.White),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = accentColor.copy(alpha = 0.22f),
                spotColor = accentColor.copy(alpha = 0.26f)
            )
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = AuraColors.CardWhite,
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier
                    .size(44.dp)
                    .shadow(6.dp, CircleShape, ambientColor = accentColor.copy(alpha = 0.25f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = AuraColors.InkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = AuraColors.InkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = AuraColors.CardWhite.copy(alpha = 0.90f),
                modifier = Modifier.size(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
