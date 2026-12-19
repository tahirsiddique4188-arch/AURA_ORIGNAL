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
import com.auraos.tahir.system.OwnerVoiceGuard
import com.auraos.tahir.system.PermissionManager
import kotlinx.coroutines.launch
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.components.AvatarPlaybackMode
import com.auraos.tahir.ui.components.AvatarVideoManager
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
    val pcBridgeTestMsg by viewModel.pcBridgeTestMsg.collectAsState()
    val workspaceBridgeTestMsg by viewModel.workspaceBridgeTestMsg.collectAsState()
    val brainSyncStatus by viewModel.brainSyncStatus.collectAsState()
    val directDriveConnected by viewModel.directDriveConnected.collectAsState()
    val directDriveEmail by viewModel.directDriveEmail.collectAsState()
    val playbackMode by AvatarVideoManager.playbackMode.collectAsState()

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
    var consciousnessMode by remember(savedSettings) { mutableStateOf(savedSettings.consciousnessModeEnabled) }
    var floatingOrb by remember(savedSettings) { mutableStateOf(savedSettings.floatingOrbEnabled) }
    var wakeWordEnabled by remember(savedSettings) { mutableStateOf(savedSettings.wakeWordEnabled) }
    var ownerVoiceLockEnabled by remember(savedSettings) { mutableStateOf(savedSettings.ownerVoiceLockEnabled) }
    var ownerVoiceStrictMode by remember(savedSettings) { mutableStateOf(savedSettings.ownerVoiceStrictMode) }
    val voiceGuardScope = rememberCoroutineScope()
    var hasVoiceprint by remember { mutableStateOf(OwnerVoiceGuard.hasEnrolledVoiceprint(context)) }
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
                consciousnessModeEnabled = consciousnessMode,
                floatingOrbEnabled = floatingOrb,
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
                orbStyle = orbStyle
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
                // 1-Click Auto Calibrate Clay Pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AuraColors.MintPill,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(20.dp), ambientColor = AuraColors.MintDot.copy(alpha = 0.30f))
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            persistAll()
                            viewModel.runOneClickAutoCalibrate(apiKey)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Auto Calibrate",
                            tint = AuraColors.MintText,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Auto Calibrate",
                            color = AuraColors.MintText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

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
                        subtitle = if (hasVoiceprint) "Voiceprint Active · Offline Wake Word" else "Enroll My Voice (5s) · Owner Voice Lock",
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

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "2D Code-Driven Motion",
                    color = AuraColors.InkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        AvatarPlaybackMode.ALWAYS_PAUSE to "Calm",
                        AvatarPlaybackMode.AUTO to "Natural",
                        AvatarPlaybackMode.ALWAYS_PLAY to "Expressive"
                    ).forEach { (mode, lbl) ->
                        val sel = playbackMode == mode
                        ClayChoicePill(
                            label = lbl,
                            selected = sel,
                            activeColor = AuraColors.LavenderDeep,
                            onClick = { AvatarVideoManager.setPlaybackMode(mode) },
                            modifier = Modifier.weight(1f)
                        )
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
                ClayToggleRow("Offline Sherpa Wake Word", wakeWordEnabled) { enabled ->
                    val statusMsg = viewModel.setWakeWordEnabled(enabled)
                    wakeWordEnabled = viewModel.settings.value.wakeWordEnabled
                    enrollStatusMsg = statusMsg
                    savedTick = false
                }
                Text(
                    text = if (wakeWordEnabled) {
                        "Active · Say AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS, or NOVA"
                    } else {
                        "Direct Names (No 'Hey' needed): AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS, NOVA"
                    },
                    color = if (wakeWordEnabled) AuraColors.MintText else AuraColors.InkSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (wakeWordEnabled) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ClayToggleRow("Owner Voice Lock (Wake + Live)", ownerVoiceLockEnabled) {
                    ownerVoiceLockEnabled = it
                    savedTick = false
                }
                if (ownerVoiceLockEnabled || hasVoiceprint) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (!ownerVoiceStrictMode) AuraColors.AmberText else Color.White.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { ownerVoiceStrictMode = false; savedTick = false }
                        ) {
                            Text(
                                text = "Balanced (OK Google)",
                                color = if (!ownerVoiceStrictMode) Color.White else AuraColors.InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                        Surface(
                            color = if (ownerVoiceStrictMode) AuraColors.AmberText else Color.White.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { ownerVoiceStrictMode = true; savedTick = false }
                        ) {
                            Text(
                                text = "Strict (Noisy Room)",
                                color = if (ownerVoiceStrictMode) Color.White else AuraColors.InkPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (!isEnrollingVoice) {
                                if (!com.auraos.tahir.system.PermissionManager.hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
                                    enrollStatusMsg = "Grant Microphone permission in Permissions tab first, then tap Enroll."
                                    return@Button
                                }
                                isEnrollingVoice = true
                                enrollProgress = 0f
                                enrollStatusMsg = "Speak naturally for 5 seconds (e.g., Aura, Maya, Ultron, Jarvis)..."
                                voiceGuardScope.launch {
                                    val res = OwnerVoiceGuard.recordAndEnrollOwnerVoice(
                                        context = context,
                                        durationMs = 5000L,
                                        onProgress = { pVal -> enrollProgress = pVal }
                                    )
                                    hasVoiceprint = OwnerVoiceGuard.hasEnrolledVoiceprint(context)
                                    if (res.success && !ownerVoiceLockEnabled) {
                                        ownerVoiceLockEnabled = true
                                        savedTick = false
                                    }
                                    enrollStatusMsg = res.message
                                    isEnrollingVoice = false
                                }
                            }
                        },
                        enabled = !isEnrollingVoice,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuraColors.AmberText,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isEnrollingVoice) {
                                "Recording ${(enrollProgress * 100).toInt()}%"
                            } else if (hasVoiceprint) {
                                "Re-Enroll Voice (5s)"
                            } else {
                                "Enroll My Voice (5s)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (hasVoiceprint && !isEnrollingVoice) {
                        Surface(
                            color = Color.White.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AuraColors.AmberText.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable {
                                OwnerVoiceGuard.clearVoiceprint(context)
                                hasVoiceprint = false
                                ownerVoiceLockEnabled = false
                                enrollStatusMsg = "Voiceprint cleared."
                                savedTick = false
                            }
                        ) {
                            Text(
                                text = "Clear",
                                color = AuraColors.AmberText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                if (isEnrollingVoice) {
                    LinearProgressIndicator(
                        progress = { enrollProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = AuraColors.AmberText,
                        trackColor = Color.White.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (enrollStatusMsg.isNotBlank() || hasVoiceprint) {
                    Text(
                        text = enrollStatusMsg.ifBlank { "Owner Voiceprint Active · Other voices blocked" },
                        color = if (hasVoiceprint) AuraColors.MintText else AuraColors.InkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                ClayToggleRow("Auto-Announce Messages", autoAnnounceNotif) { autoAnnounceNotif = it; savedTick = false }
                ClayToggleRow("Wellness Guardian", wellnessGuardian) { wellnessGuardian = it; savedTick = false }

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

                Spacer(Modifier.height(16.dp))
                ClaySectionTitle("Encrypted Firebase PC Bridge", AuraColors.LavenderDeep)
                Spacer(Modifier.height(10.dp))
                if (brainSyncStatus.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(brainSyncStatus, color = AuraColors.MintText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(14.dp))
                ClayInputField(
                    value = firebaseDbUrl,
                    onValueChange = { firebaseDbUrl = it; savedTick = false },
                    label = "Firebase PC Bridge URL"
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClayInputField(
                        value = pcPairCode,
                        onValueChange = { pcPairCode = it; savedTick = false },
                        label = "PC Pair Code",
                        modifier = Modifier.weight(1f)
                    )
                    ClayInputField(
                        value = firebaseAuthToken,
                        onValueChange = { firebaseAuthToken = it; savedTick = false },
                        label = "Auth Token",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                ClayActionPill("Test PC Bridge", AuraColors.LavenderDeep) {
                    persistAll()
                    viewModel.testPcBridge()
                }
                if (pcBridgeTestMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(pcBridgeTestMsg, color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }


                }

                "updates" -> {
            // ---------------------------------------------------------
            // LAYER 7: APP UPDATE & VERSION (Peach Clay)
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
                    ClaySectionTitle("AURA OS Update", Color(0xFFEA580C))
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
                Spacer(Modifier.height(10.dp))
                ClayInputField(
                    value = updateRepo,
                    onValueChange = { updateRepo = it; savedTick = false },
                    label = "Any GitHub Repo (owner/repo or URL)"
                )
                Spacer(Modifier.height(8.dp))
                ClayInputField(
                    value = updateReleaseToken,
                    onValueChange = { updateReleaseToken = it; savedTick = false },
                    label = "Release Key / GitHub Token (Optional, Private Repo)"
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { persistAll(); viewModel.checkForAppUpdate(updateRepo, updateReleaseToken) },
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
